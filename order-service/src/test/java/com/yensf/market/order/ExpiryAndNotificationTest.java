package com.yensf.market.order;
import com.yensf.market.common.OrderEvent;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ExpiryAndNotificationTest{
  @Test void staleCreatedOrderExpiredAndReleased(){
    OrderRepository repo=mock(OrderRepository.class);
    ReservationStore store=mock(ReservationStore.class);
    List<OrderEvent> events=new ArrayList<>();
    OrderService svc=new OrderService(repo,store,events::add);
    OrderEntity stale=new OrderEntity("o-old","p1",5,2,"iPhone",new BigDecimal("100"),"k1");
    stale.setCreatedAt(Instant.now().minus(Duration.ofHours(25)));
    when(repo.findByStatusAndCreatedAtBefore(eq(OrderEntity.Status.CREATED),any()))
      .thenReturn(List.of(stale));
    int n=svc.expireStaleOrders(Instant.now(),Duration.ofHours(24));
    assertEquals(1,n);
    assertEquals(OrderEntity.Status.CANCELLED,stale.getStatus());
    assertNotNull(stale.getCancelledAt());
    verify(store).release("p1","o-old");
    assertEquals(OrderEvent.CANCELLED,events.get(0).type());
  }
  @Test void freshOrdersNotExpired(){
    OrderRepository repo=mock(OrderRepository.class);
    ReservationStore store=mock(ReservationStore.class);
    OrderService svc=new OrderService(repo,store,e->{});
    when(repo.findByStatusAndCreatedAtBefore(eq(OrderEntity.Status.CREATED),any()))
      .thenReturn(List.of());
    assertEquals(0,svc.expireStaleOrders(Instant.now(),Duration.ofHours(24)));
    verify(store,never()).release(any(),any());
  }
  @Test void notificationRecipientsAndDedup(){
    NotificationRepository repo=mock(NotificationRepository.class);
    NotificationService svc=new NotificationService(repo);
    var created=new OrderEvent(OrderEvent.CREATED,"o1","p1",5,2,"iPhone",new BigDecimal("100"),"k1");
    when(repo.existsByOrderIdAndEventTypeAndRecipientId("o1",OrderEvent.CREATED,2L)).thenReturn(false,true);
    assertTrue(svc.handle(created));   // 通知賣家
    assertFalse(svc.handle(created));  // 重複投遞冪等
    var shipped=new OrderEvent(OrderEvent.SHIPPED,"o1","p1",5,2,"iPhone",new BigDecimal("100"),null);
    when(repo.existsByOrderIdAndEventTypeAndRecipientId("o1",OrderEvent.SHIPPED,5L)).thenReturn(false);
    assertTrue(svc.handle(shipped));   // 通知買家
    verify(repo,times(2)).save(any());
  }
}
