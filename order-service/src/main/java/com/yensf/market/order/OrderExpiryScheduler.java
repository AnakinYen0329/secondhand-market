package com.yensf.market.order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;
/** 預扣逾時回收排程：每小時掃描一次（可調），CREATED 超過 24 小時自動取消釋放。 */
@Component public class OrderExpiryScheduler{
  private static final Logger log=LoggerFactory.getLogger(OrderExpiryScheduler.class);
  private final OrderService orders; private final Duration ttl;
  public OrderExpiryScheduler(OrderService orders,
      @Value("${order.expiry.ttl-hours:24}") long ttlHours){this.orders=orders;ttl=Duration.ofHours(ttlHours);}
  @Scheduled(fixedDelayString="${order.expiry.check-interval-ms:3600000}",
             initialDelayString="${order.expiry.initial-delay-ms:60000}")
  public void run(){
    int n=orders.expireStaleOrders(Instant.now(),ttl);
    if(n>0) log.info("expired {} stale orders (ttl={})",n,ttl);
  }
}
