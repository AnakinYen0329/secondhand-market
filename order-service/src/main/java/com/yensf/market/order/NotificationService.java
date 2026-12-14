package com.yensf.market.order;
import com.yensf.market.common.OrderEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
/** Kafka 通知事件處理：同一事件重複投遞靠唯一約束+exists 檢查冪等，不重複通知。 */
@Service public class NotificationService{
  private final NotificationRepository repo;
  public NotificationService(NotificationRepository r){repo=r;}
  @Transactional public boolean handle(OrderEvent e){
    long recipient; String message;
    switch(e.type()){
      case OrderEvent.CREATED -> {recipient=e.sellerId();message="你的商品「"+e.title()+"」已被下單，請出貨";}
      case OrderEvent.SHIPPED -> {recipient=e.buyerId();message="你買的「"+e.title()+"」已出貨";}
      case OrderEvent.COMPLETED -> {recipient=e.sellerId();message="「"+e.title()+"」交易完成";}
      case OrderEvent.CANCELLED -> {recipient=e.sellerId();message="「"+e.title()+"」訂單已取消，商品回到可購買";}
      default -> {return false;}
    }
    if(repo.existsByOrderIdAndEventTypeAndRecipientId(e.orderId(),e.type(),recipient)) return false;
    repo.save(new NotificationEntity(recipient,e.orderId(),e.type(),message));
    return true;
  }
  public List<NotificationEntity> mine(long userId){return repo.findByRecipientIdOrderByCreatedAtDesc(userId);}
}
