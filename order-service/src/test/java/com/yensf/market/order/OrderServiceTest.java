package com.yensf.market.order;
import com.yensf.market.common.AuthUser;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class OrderServiceTest{
  OrderRepository repo=mock(OrderRepository.class);
  ReservationStore store=mock(ReservationStore.class);
  List<com.yensf.market.common.OrderEvent> events=new ArrayList<>();
  OrderService svc=new OrderService(repo,store,events::add);
  OrderEntity order=new OrderEntity("o1","p1",5,2,"iPhone",new BigDecimal("14500"),"k1");
  @Test void cancelReleasesAndPublishes(){
    when(repo.findById("o1")).thenReturn(Optional.of(order));
    var cancelled=svc.cancel(new AuthUser(5,"buyer"),"o1");
    assertEquals(OrderEntity.Status.CANCELLED,cancelled.getStatus());
    verify(store).release("p1","o1");
    assertEquals(1,events.size());
  }
  @Test void strangerCannotView(){
    when(repo.findById("o1")).thenReturn(Optional.of(order));
    assertEquals(403,assertThrows(org.springframework.web.server.ResponseStatusException.class,
      ()->svc.get(new AuthUser(99,"x"),"o1")).getStatusCode().value());
  }
  @Test void consumerIdempotent() throws Exception{
    OrderEventConsumer consumer=new OrderEventConsumer(repo);
    when(repo.existsById("o1")).thenReturn(true);
    consumer.onEvent("{\"type\":\"ORDER_CREATED\",\"orderId\":\"o1\",\"productId\":\"p1\",\"buyerId\":5,\"sellerId\":2,\"title\":\"iPhone\",\"price\":14500,\"idempotencyKey\":\"k1\"}");
    verify(repo,never()).save(any());
  }

  @Test void shipThenCompleteStateMachine(){
    when(repo.findById("o1")).thenReturn(Optional.of(order));
    assertEquals(OrderEntity.Status.SHIPPED,svc.ship(new AuthUser(2,"seller"),"o1").getStatus());
    assertEquals(OrderEntity.Status.COMPLETED,svc.complete(new AuthUser(5,"buyer"),"o1").getStatus());
    assertEquals(409,assertThrows(org.springframework.web.server.ResponseStatusException.class,
      ()->svc.cancel(new AuthUser(5,"buyer"),"o1")).getStatusCode().value());
    assertEquals(2,events.size());
  }
  @Test void buyerCannotShip(){
    when(repo.findById("o1")).thenReturn(Optional.of(order));
    assertEquals(403,assertThrows(org.springframework.web.server.ResponseStatusException.class,
      ()->svc.ship(new AuthUser(5,"buyer"),"o1")).getStatusCode().value());
  }

  @Test void consumerRepeatedDeliveryCreatesOneOrder() throws Exception{
    OrderEventConsumer consumer=new OrderEventConsumer(repo);
    // Kafka at-least-once：同一事件投遞 10 次，第一次建單、之後 orderId 已存在跳過
    when(repo.existsById("o1")).thenReturn(false,true,true,true,true,true,true,true,true,true);
    String json="{\"type\":\"ORDER_CREATED\",\"orderId\":\"o1\",\"productId\":\"p1\",\"buyerId\":5,\"sellerId\":2,\"title\":\"iPhone\",\"price\":14500,\"idempotencyKey\":\"k1\"}";
    for(int i=0;i<10;i++) consumer.onEvent(json);
    verify(repo,times(1)).save(any());
  }
  @Test void strangerAndSellerCannotCancelOthersOrder(){
    when(repo.findById("o1")).thenReturn(Optional.of(order));
    assertEquals(403,assertThrows(org.springframework.web.server.ResponseStatusException.class,
      ()->svc.cancel(new AuthUser(99,"stranger"),"o1")).getStatusCode().value());
    assertEquals(403,assertThrows(org.springframework.web.server.ResponseStatusException.class,
      ()->svc.cancel(new AuthUser(2,"seller"),"o1")).getStatusCode().value());
    assertEquals(OrderEntity.Status.CREATED,order.getStatus(),"被拒後訂單狀態不變");
    verify(store,never()).release(any(),any());
    assertTrue(events.isEmpty(),"被拒後不應發取消事件");
  }
}
