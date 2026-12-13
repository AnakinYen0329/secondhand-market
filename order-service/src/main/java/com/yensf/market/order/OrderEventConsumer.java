package com.yensf.market.order;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yensf.market.common.OrderEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
@Component public class OrderEventConsumer{
  private final OrderRepository repo; private final ObjectMapper mapper=new ObjectMapper();
  public OrderEventConsumer(OrderRepository r){repo=r;}
  /** 冪等建單：同一 orderId 重複消費只建一筆（Kafka at-least-once）。 */
  @KafkaListener(topics="order-events",groupId="order-service")
  @Transactional public void onEvent(String json) throws Exception{
    OrderEvent e=mapper.readValue(json,OrderEvent.class);
    if(OrderEvent.CREATED.equals(e.type())&&!repo.existsById(e.orderId())){
      repo.save(new OrderEntity(e.orderId(),e.productId(),e.buyerId(),e.sellerId(),e.title(),e.price(),e.idempotencyKey()));
    }
  }
}
