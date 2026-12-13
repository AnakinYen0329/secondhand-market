package com.yensf.market.order;
import com.yensf.market.common.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** 本機無 Redis/Kafka：以相同語意的 in-memory store 驗證核心邏輯（Lua 腳本在 CI Docker 驗證）。 */
class PurchaseServiceTest{
  static class InMemoryStore implements ReservationStore{
    final Map<String,String> reserved=new ConcurrentHashMap<>();
    final Map<String,String> idem=new ConcurrentHashMap<>();
    public synchronized Outcome tryReserve(String pid,long buyer,String orderId,String key){
      String prev=idem.get(buyer+":"+key);
      if(prev!=null) return new Outcome(Result.IDEMPOTENT_REPLAY,prev);
      if(reserved.putIfAbsent(pid,orderId)!=null) return new Outcome(Result.ALREADY_TAKEN,null);
      idem.put(buyer+":"+key,orderId);
      return new Outcome(Result.RESERVED,orderId);
    }
    public synchronized void release(String pid,String orderId){ reserved.remove(pid,orderId); }
  }
  ProductClient.ProductView product=new ProductClient.ProductView("p1","iPhone",new BigDecimal("14500"),2,"AVAILABLE");
  List<OrderEvent> published=Collections.synchronizedList(new ArrayList<>());
  PurchaseService svc(ReservationStore s){return new PurchaseService(s,id->product,published::add);}

  @Test void concurrentBuyersOnlyOneWins() throws Exception{
    PurchaseService svc=svc(new InMemoryStore());
    int n=20; ExecutorService pool=Executors.newFixedThreadPool(n);
    CountDownLatch start=new CountDownLatch(1);
    List<Future<Boolean>> fs=new ArrayList<>();
    for(int i=0;i<n;i++){ long uid=100+i;
      fs.add(pool.submit(()->{start.await();
        try{svc.purchase(new AuthUser(uid,"u"+uid),"p1","k"+uid);return true;}
        catch(ResponseStatusException e){assertEquals(409,e.getStatusCode().value());return false;}}));
    }
    start.countDown();
    long wins=0; for(var f:fs) if(f.get()) wins++;
    pool.shutdown();
    assertEquals(1,wins,"同一商品只能一人買到，不超賣");
    assertEquals(1,published.size());
  }
  @Test void idempotentReplayReturnsSameOrder(){
    PurchaseService svc=svc(new InMemoryStore());
    AuthUser buyer=new AuthUser(5,"buyer");
    var a=svc.purchase(buyer,"p1","same-key");
    var b=svc.purchase(buyer,"p1","same-key");
    assertEquals(a.orderId(),b.orderId()); assertEquals(1,published.size());
  }
  @Test void sellerCannotBuyOwn(){
    PurchaseService svc=svc(new InMemoryStore());
    assertEquals(400,assertThrows(ResponseStatusException.class,
      ()->svc.purchase(new AuthUser(2,"seller"),"p1","k")).getStatusCode().value());
  }
  @Test void publishFailureReleasesReservation(){
    InMemoryStore store=new InMemoryStore();
    PurchaseService bad=new PurchaseService(store,id->product,e->{throw new RuntimeException("kafka down");});
    assertThrows(RuntimeException.class,()->bad.purchase(new AuthUser(5,"b"),"p1","k1"));
    // 釋放後其他人可買
    assertNotNull(svc(store).purchase(new AuthUser(6,"c"),"p1","k2").orderId());
  }

  @Test void sameIdempotencyKeyResentTenTimesCreatesOneOrder(){
    PurchaseService svc=svc(new InMemoryStore());
    AuthUser buyer=new AuthUser(5,"buyer");
    String orderId=svc.purchase(buyer,"p1","retry-key").orderId();
    for(int i=0;i<9;i++)
      assertEquals(orderId,svc.purchase(buyer,"p1","retry-key").orderId(),
        "同 Idempotency-Key 第 "+(i+2)+" 次重送應回同一訂單");
    assertEquals(1,published.size(),"重送 10 次只應發一筆建單事件");
  }
  @Test void cancelReleasesProductSoSecondBuyerCanPurchase(){
    InMemoryStore store=new InMemoryStore();
    PurchaseService svc=svc(store);
    AuthUser first=new AuthUser(5,"first");
    String firstOrderId=svc.purchase(first,"p1","k1").orderId();
    // 商品已被預扣：第二人此時買不到
    assertEquals(409,assertThrows(ResponseStatusException.class,
      ()->svc.purchase(new AuthUser(6,"second"),"p1","k2")).getStatusCode().value());
    // 第一位買家取消訂單（釋放預扣＋發取消事件同步商品回 AVAILABLE）
    OrderRepository repo=mock(OrderRepository.class);
    OrderEntity entity=new OrderEntity(firstOrderId,"p1",5,2,"iPhone",new BigDecimal("14500"),"k1");
    when(repo.findById(firstOrderId)).thenReturn(Optional.of(entity));
    List<OrderEvent> cancelEvents=new ArrayList<>();
    OrderService orders=new OrderService(repo,store,cancelEvents::add);
    assertEquals(OrderEntity.Status.CANCELLED,orders.cancel(first,firstOrderId).getStatus());
    assertEquals(1,cancelEvents.size());
    assertEquals(OrderEvent.CANCELLED,cancelEvents.get(0).type());
    // 釋放後第二人買得到，且是新訂單
    String secondOrderId=svc.purchase(new AuthUser(6,"second"),"p1","k2").orderId();
    assertNotEquals(firstOrderId,secondOrderId);
    assertEquals(2,published.size(),"取消前後各一筆建單事件");
  }
}
