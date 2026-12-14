package com.yensf.market.order;
import com.yensf.market.common.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
@Service public class OrderService{
  private final OrderRepository repo; private final ReservationStore store;
  private final java.util.function.Consumer<OrderEvent> publisher;
  @org.springframework.beans.factory.annotation.Autowired public OrderService(OrderRepository r,ReservationStore s,EventPublisher p){this(r,s,p::publish);}
  OrderService(OrderRepository r,ReservationStore s,java.util.function.Consumer<OrderEvent> pub){
    repo=r;store=s;publisher=pub;}
  public List<OrderEntity> mine(AuthUser u){return repo.findByBuyerIdOrderByCreatedAtDesc(u.id());}
  public List<OrderEntity> sold(AuthUser u){return repo.findBySellerIdOrderByCreatedAtDesc(u.id());}
  public PageResponse<OrderEntity> mine(AuthUser u,int page,int size){
    Page<OrderEntity> p=repo.findByBuyerId(u.id(),pageable(page,size));
    return PageResponse.of(p.getContent(),p.getNumber(),p.getSize(),p.getTotalElements());
  }
  public PageResponse<OrderEntity> sold(AuthUser u,int page,int size){
    Page<OrderEntity> p=repo.findBySellerId(u.id(),pageable(page,size));
    return PageResponse.of(p.getContent(),p.getNumber(),p.getSize(),p.getTotalElements());
  }
  private PageRequest pageable(int page,int size){
    return PageRequest.of(PageResponse.clampPage(page),PageResponse.clampSize(size),
      Sort.by(Sort.Direction.DESC,"createdAt"));
  }
  public OrderEntity get(AuthUser u,String id){
    OrderEntity o=repo.findById(id)
      .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"order not found"));
    if(u.id()!=o.getBuyerId()&&u.id()!=o.getSellerId())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"not your order");
    return o;
  }
  @Transactional public OrderEntity cancel(AuthUser u,String id){
    OrderEntity o=get(u,id);
    if(u.id()!=o.getBuyerId())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"only buyer can cancel");
    if(!o.transitionTo(OrderEntity.Status.CANCELLED))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"order not cancellable");
    repo.save(o);
    store.release(o.getProductId(),o.getId());
    publish(OrderEvent.CANCELLED,o);
    return o;
  }
  /** 賣家出貨：CREATED -> SHIPPED。 */
  @Transactional public OrderEntity ship(AuthUser u,String id){
    OrderEntity o=get(u,id);
    if(u.id()!=o.getSellerId())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"only seller can ship");
    if(!o.transitionTo(OrderEntity.Status.SHIPPED))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"order not shippable");
    repo.save(o); publish(OrderEvent.SHIPPED,o); return o;
  }
  /** 買家確認完成：SHIPPED -> COMPLETED，商品同步為已售出。 */
  @Transactional public OrderEntity complete(AuthUser u,String id){
    OrderEntity o=get(u,id);
    if(u.id()!=o.getBuyerId())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"only buyer can complete");
    if(!o.transitionTo(OrderEntity.Status.COMPLETED))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"order not completable");
    repo.save(o); publish(OrderEvent.COMPLETED,o); return o;
  }
  /** 逾時回收：CREATED 超過 TTL（預設 24 小時）未出貨視為未付款逾時，
      自動取消、釋放 Redis 預扣、發取消事件同步商品回 AVAILABLE。回回收筆數。 */
  @Transactional public int expireStaleOrders(java.time.Instant now,java.time.Duration ttl){
    var stale=repo.findByStatusAndCreatedAtBefore(OrderEntity.Status.CREATED,now.minus(ttl));
    int count=0;
    for(OrderEntity o:stale){
      if(!o.transitionTo(OrderEntity.Status.CANCELLED)) continue;
      repo.save(o);
      store.release(o.getProductId(),o.getId());
      publish(OrderEvent.CANCELLED,o);
      count++;
    }
    return count;
  }
  private void publish(String type,OrderEntity o){
    publisher.accept(new OrderEvent(type,o.getId(),o.getProductId(),o.getBuyerId(),
      o.getSellerId(),o.getTitle(),o.getPrice(),null));
  }
}
