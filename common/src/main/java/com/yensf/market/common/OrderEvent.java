package com.yensf.market.common;
import java.math.BigDecimal;
public record OrderEvent(String type,String orderId,String productId,long buyerId,long sellerId,
    String title,BigDecimal price,String idempotencyKey){
  public static final String CREATED="ORDER_CREATED";
  public static final String CANCELLED="ORDER_CANCELLED";
  public static final String SHIPPED="ORDER_SHIPPED";
  public static final String COMPLETED="ORDER_COMPLETED";
}
