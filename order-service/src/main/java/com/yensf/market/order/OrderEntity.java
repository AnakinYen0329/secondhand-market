package com.yensf.market.order;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
@Entity @Table(name="orders",uniqueConstraints=@UniqueConstraint(columnNames={"buyer_id","idempotency_key"}))
public class OrderEntity{
  /** 訂單狀態機：CREATED -> SHIPPED -> COMPLETED；CREATED -> CANCELLED。其餘轉移一律拒絕。 */
  public enum Status{CREATED,SHIPPED,COMPLETED,CANCELLED}
  @Id private String id;
  @Column(nullable=false) private String productId;
  @Column(name="buyer_id",nullable=false) private long buyerId;
  @Column(nullable=false) private long sellerId;
  private String title; private BigDecimal price;
  @Enumerated(EnumType.STRING) private Status status=Status.CREATED;
  @Column(name="idempotency_key") private String idempotencyKey;
  private Instant createdAt=Instant.now(); private Instant updatedAt=Instant.now();
  private Instant shippedAt; private Instant completedAt; private Instant cancelledAt;
  protected OrderEntity(){}
  public OrderEntity(String id,String pid,long b,long s,String t,BigDecimal p,String key){
    this.id=id;productId=pid;buyerId=b;sellerId=s;title=t;price=p;idempotencyKey=key;}
  public boolean canTransitionTo(Status next){
    return switch(status){
      case CREATED->next==Status.SHIPPED||next==Status.CANCELLED;
      case SHIPPED->next==Status.COMPLETED;
      case COMPLETED,CANCELLED->false;
    };
  }
  /** 執行狀態轉移並記錄時間；不合法轉移回 false，由 service 轉成 409。 */
  public boolean transitionTo(Status next){
    if(!canTransitionTo(next)) return false;
    status=next; updatedAt=Instant.now();
    switch(next){
      case SHIPPED->shippedAt=updatedAt;
      case COMPLETED->completedAt=updatedAt;
      case CANCELLED->cancelledAt=updatedAt;
      default->{}
    }
    return true;
  }
  public String getId(){return id;} public String getProductId(){return productId;}
  public long getBuyerId(){return buyerId;} public long getSellerId(){return sellerId;}
  public String getTitle(){return title;} public BigDecimal getPrice(){return price;}
  public Status getStatus(){return status;}
  public void setStatus(Status s){status=s;updatedAt=Instant.now();}
  void setCreatedAt(Instant t){createdAt=t;}
  public Instant getCreatedAt(){return createdAt;} public Instant getUpdatedAt(){return updatedAt;}
  public Instant getShippedAt(){return shippedAt;}
  public Instant getCompletedAt(){return completedAt;}
  public Instant getCancelledAt(){return cancelledAt;}
}
