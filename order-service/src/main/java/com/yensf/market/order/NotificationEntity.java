package com.yensf.market.order;
import jakarta.persistence.*;
import java.time.Instant;
/** 站內通知：由 Kafka order-events 消費產生（訂單成立通知賣家、出貨/完成/取消通知買家）。 */
@Entity @Table(name="notifications",
  uniqueConstraints=@UniqueConstraint(columnNames={"order_id","event_type","recipient_id"}))
public class NotificationEntity{
  @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
  @Column(name="recipient_id",nullable=false) private long recipientId;
  @Column(name="order_id",nullable=false) private String orderId;
  @Column(name="event_type",nullable=false) private String eventType;
  @Column(nullable=false) private String message;
  private boolean readFlag=false;
  private Instant createdAt=Instant.now();
  protected NotificationEntity(){}
  public NotificationEntity(long recipientId,String orderId,String eventType,String message){
    this.recipientId=recipientId;this.orderId=orderId;this.eventType=eventType;this.message=message;}
  public Long getId(){return id;} public long getRecipientId(){return recipientId;}
  public String getOrderId(){return orderId;} public String getEventType(){return eventType;}
  public String getMessage(){return message;} public boolean isReadFlag(){return readFlag;}
  public Instant getCreatedAt(){return createdAt;}
}
