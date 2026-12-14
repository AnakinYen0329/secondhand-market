package com.yensf.market.order;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yensf.market.common.OrderEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** 獨立 consumer group 消費 order-events 產生站內通知，與建單/商品同步互不影響。 */
@Component public class NotificationEventConsumer{
  private final NotificationService service; private final ObjectMapper mapper=new ObjectMapper();
  public NotificationEventConsumer(NotificationService s){service=s;}
  @KafkaListener(topics="order-events",groupId="notification-service")
  public void onEvent(String json) throws Exception{
    service.handle(mapper.readValue(json,OrderEvent.class));
  }
}
