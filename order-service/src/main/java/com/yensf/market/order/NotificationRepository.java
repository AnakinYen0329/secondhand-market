package com.yensf.market.order;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface NotificationRepository extends JpaRepository<NotificationEntity,Long>{
  boolean existsByOrderIdAndEventTypeAndRecipientId(String orderId,String eventType,long recipientId);
  List<NotificationEntity> findByRecipientIdOrderByCreatedAtDesc(long recipientId);
}
