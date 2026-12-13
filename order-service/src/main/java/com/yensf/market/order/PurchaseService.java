package com.yensf.market.order;
import com.yensf.market.common.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;
import java.util.function.Function;
@Service public class PurchaseService{
  private final ReservationStore store;
  private final Function<String,ProductClient.ProductView> productLookup;
  private final java.util.function.Consumer<OrderEvent> publisher;
  @org.springframework.beans.factory.annotation.Autowired public PurchaseService(ReservationStore store,ProductClient client,EventPublisher pub){
    this(store,client::get,pub::publish);
  }
  PurchaseService(ReservationStore store,Function<String,ProductClient.ProductView> lookup,
                  java.util.function.Consumer<OrderEvent> publisher){
    this.store=store;this.productLookup=lookup;this.publisher=publisher;
  }
  public record PurchaseResult(String orderId,String status){}
  /** 下單：查商品 -> Redis 原子預扣 -> Kafka 非同步建單。回 202，訂單稍後可查。 */
  public PurchaseResult purchase(AuthUser buyer,String productId,String idempotencyKey){
    ProductClient.ProductView p=productLookup.apply(productId);
    if(p==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"product not found");
    if(p.sellerId()==buyer.id()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"cannot buy your own product");
    if(!"AVAILABLE".equals(p.status())) throw new ResponseStatusException(HttpStatus.CONFLICT,"product not available");
    String key=(idempotencyKey==null||idempotencyKey.isBlank())?UUID.randomUUID().toString():idempotencyKey;
    String orderId=UUID.randomUUID().toString();
    ReservationStore.Outcome o=store.tryReserve(productId,buyer.id(),orderId,key);
    switch(o.result()){
      case ALREADY_TAKEN -> throw new ResponseStatusException(HttpStatus.CONFLICT,"already purchased by someone else");
      case IDEMPOTENT_REPLAY -> { return new PurchaseResult(o.orderId(),"ACCEPTED"); }
      case RESERVED -> {
        try{
          publisher.accept(new OrderEvent(OrderEvent.CREATED,orderId,productId,buyer.id(),p.sellerId(),p.title(),p.price(),key));
        }catch(RuntimeException ex){
          store.release(productId,orderId); // 發送失敗釋放預扣，避免商品被鎖死
          throw ex;
        }
        return new PurchaseResult(orderId,"ACCEPTED");
      }
    }
    throw new IllegalStateException("unreachable");
  }
}
