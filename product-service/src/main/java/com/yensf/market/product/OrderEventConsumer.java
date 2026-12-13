package com.yensf.market.product;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yensf.market.common.OrderEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
@Component public class OrderEventConsumer{
  private final ProductRepository repo; private final ObjectMapper mapper=new ObjectMapper();
  public OrderEventConsumer(ProductRepository r){repo=r;}
  @KafkaListener(topics="order-events",groupId="product-service")
  public void onEvent(String json) throws Exception{
    OrderEvent e=mapper.readValue(json,OrderEvent.class);
    repo.findById(e.productId()).ifPresent(p->{
      p.setStatus(switch(e.type()){
        case OrderEvent.COMPLETED -> Product.Status.SOLD;
        case OrderEvent.CANCELLED -> Product.Status.AVAILABLE;
        default -> Product.Status.RESERVED;
      });
      repo.save(p);
    });
  }
}
