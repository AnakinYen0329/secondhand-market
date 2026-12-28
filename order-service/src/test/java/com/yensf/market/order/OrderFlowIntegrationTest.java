package com.yensf.market.order;

import com.yensf.market.common.AuthUser;
import com.yensf.market.common.OrderEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 整合測試：真實 Redis + Kafka 容器（Testcontainers 自動啟停，不需手動起服務）。
 * 驗證單元測試（in-memory store / mock publisher）覆蓋不到的兩層：
 *   1. Redis Lua 原子預扣在真實 Redis 上同時搶購只有一筆成功（防超賣）。
 *   2. Kafka 非同步建單：下單回 ACCEPTED 後，consumer 真的把訂單寫進 DB，
 *      且同一事件重複消費（at-least-once）只建一筆。
 * 本機沒有 Docker 時整支跳過（disabledWithoutDocker），CI（ubuntu-latest）會真的跑。
 * DB 用 H2（test scope 已有），不驗證 PostgreSQL 特有行為。
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:order-it;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "JWT_SECRET=integration-test-secret-at-least-32-bytes",
    "order.expiry.check-interval-ms=3600000",
    "order.expiry.initial-delay-ms=3600000"
})
@Testcontainers(disabledWithoutDocker = true)
class OrderFlowIntegrationTest {

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

  @Container
  static final KafkaContainer KAFKA =
      new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.0").asCompatibleSubstituteFor("confluentinc/cp-kafka"));

  @DynamicPropertySource
  static void containerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
  }

  /** 商品查詢是跨服務 HTTP，整合範圍只到 Redis/Kafka，這裡以 mock 回 AVAILABLE 商品。 */
  @MockitoBean ProductClient productClient;

  @Autowired PurchaseService purchaseService;
  @Autowired OrderRepository orderRepository;
  @Autowired EventPublisher eventPublisher;
  @Autowired StringRedisTemplate redis;

  @BeforeEach
  void setUp() {
    orderRepository.deleteAll();
    redis.getConnectionFactory().getConnection().serverCommands().flushDb();
    when(productClient.get(anyString())).thenAnswer(invocation ->
        new ProductClient.ProductView(invocation.getArgument(0), "iPhone",
            new BigDecimal("14500"), 2L, "AVAILABLE"));
  }

  @Test
  void concurrentBuyersOnlyOneReservationWinsOnRealRedis() throws Exception {
    String productId = "it-race-" + UUID.randomUUID();
    int buyers = 50;
    ExecutorService pool = Executors.newFixedThreadPool(buyers);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<String>> futures = new ArrayList<>();
    for (int i = 0; i < buyers; i++) {
      long buyerId = 100L + i;
      futures.add(pool.submit(() -> {
        start.await();
        try {
          return purchaseService.purchase(
              new AuthUser(buyerId, "u" + buyerId), productId, "key-" + buyerId).orderId();
        } catch (ResponseStatusException e) {
          assertEquals(409, e.getStatusCode().value(), "輸家應收到 409 已被買走");
          return null;
        }
      }));
    }
    start.countDown();
    List<String> winners = new ArrayList<>();
    for (Future<String> f : futures) {
      String orderId = f.get();
      if (orderId != null) winners.add(orderId);
    }
    pool.shutdown();

    assertEquals(1, winners.size(), "50 人同時搶同一件，真實 Redis Lua 預扣只能一人成功");
    assertNotNull(redis.opsForValue().get("product:" + productId + ":reserved"),
        "贏家的預扣鍵應存在於 Redis");
    // 贏家的建單事件經 Kafka 非同步落 DB，且只有一筆
    awaitTrue(() -> orderRepository.count() == 1, Duration.ofSeconds(30),
        "Kafka consumer 應在 30 秒內建立恰好一筆訂單");
    assertEquals(winners.get(0), orderRepository.findAll().get(0).getId());
  }

  @Test
  void kafkaAsyncOrderCreationIsIdempotentOnRedelivery() {
    String productId = "it-kafka-" + UUID.randomUUID();
    var result = purchaseService.purchase(new AuthUser(5L, "buyer"), productId, "kafka-key");
    assertEquals("ACCEPTED", result.status(), "下單先回 ACCEPTED，建單走 Kafka 非同步");

    awaitTrue(() -> orderRepository.existsById(result.orderId()), Duration.ofSeconds(30),
        "consumer 應把訂單寫進 DB");
    OrderEntity order = orderRepository.findById(result.orderId()).orElseThrow();
    assertEquals(productId, order.getProductId());
    assertEquals(5L, order.getBuyerId());
    assertEquals(OrderEntity.Status.CREATED, order.getStatus());

    // 模擬 Kafka at-least-once 重送同一筆建單事件：不可建出第二筆
    eventPublisher.publish(new OrderEvent(OrderEvent.CREATED, result.orderId(), productId,
        5L, 2L, "iPhone", new BigDecimal("14500"), "kafka-key"));
    awaitTrue(() -> orderRepository.count() == 1, Duration.ofSeconds(10),
        "重複消費同一 orderId 仍應只有一筆訂單");
    // 給 consumer 一段時間真的消費到重送事件，再確認筆數不變
    sleep(Duration.ofSeconds(3));
    assertEquals(1, orderRepository.count(), "重送事件消費後訂單筆數仍為 1");
  }

  @Test
  void sameIdempotencyKeyReplayReturnsSameOrderOnRealRedis() {
    String productId = "it-idem-" + UUID.randomUUID();
    AuthUser buyer = new AuthUser(7L, "buyer");
    var first = purchaseService.purchase(buyer, productId, "retry-key");
    var replay = purchaseService.purchase(buyer, productId, "retry-key");
    assertEquals(first.orderId(), replay.orderId(),
        "同 Idempotency-Key 重送應由 Lua 冪等鍵回原訂單，不重複預扣");
    awaitTrue(() -> orderRepository.count() == 1, Duration.ofSeconds(30),
        "重送不應多建訂單");
  }

  private static void awaitTrue(BooleanSupplier condition, Duration timeout, String message) {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < deadline) {
      if (condition.getAsBoolean()) return;
      sleep(Duration.ofMillis(200));
    }
    fail(message + "（逾時 " + timeout.toSeconds() + " 秒）");
  }

  private static void sleep(Duration duration) {
    try {
      Thread.sleep(duration.toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
