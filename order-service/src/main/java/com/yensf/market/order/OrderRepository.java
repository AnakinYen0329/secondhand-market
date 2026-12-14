package com.yensf.market.order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.time.Instant;
public interface OrderRepository extends JpaRepository<OrderEntity,String>{
  List<OrderEntity> findByBuyerIdOrderByCreatedAtDesc(long buyerId);
  List<OrderEntity> findBySellerIdOrderByCreatedAtDesc(long sellerId);
  Page<OrderEntity> findByBuyerId(long buyerId,Pageable pageable);
  Page<OrderEntity> findBySellerId(long sellerId,Pageable pageable);
  List<OrderEntity> findByStatusAndCreatedAtBefore(OrderEntity.Status status,Instant cutoff);
}
