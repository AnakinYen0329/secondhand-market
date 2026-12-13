package com.yensf.market.order;
/** 二手商品每件只有 1 件：原子預扣，同一商品只能一人成功。 */
public interface ReservationStore{
  enum Result{RESERVED,ALREADY_TAKEN,IDEMPOTENT_REPLAY}
  record Outcome(Result result,String orderId){}
  Outcome tryReserve(String productId,long buyerId,String orderId,String idempotencyKey);
  void release(String productId,String orderId);
}
