package com.yensf.market.order;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yensf.market.common.OrderEvent;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
@Component public class EventPublisher{
  private final KafkaTemplate<String,String> kafka; private final ObjectMapper mapper=new ObjectMapper();
  public EventPublisher(KafkaTemplate<String,String> k){kafka=k;}
  public void publish(OrderEvent e){
    try{ kafka.send("order-events",e.productId(),mapper.writeValueAsString(e)).get(); }
    catch(Exception ex){ throw new IllegalStateException("kafka publish failed",ex); }
  }
}
