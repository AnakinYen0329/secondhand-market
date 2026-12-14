package com.yensf.market.order;
import com.yensf.market.common.JwtAuthFilter;
import com.yensf.market.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
@Tag(name="訂單",description="下單預扣、訂單查詢與狀態流轉")
@RestController @RequestMapping("/api/orders") public class OrderController{
  private final PurchaseService purchase; private final OrderService orders; private final NotificationService notifications;
  public OrderController(PurchaseService p,OrderService o,NotificationService n){purchase=p;orders=o;notifications=n;}
  @Operation(summary="下單購買（只有一件）",description="Redis 原子預扣成功回 202，Kafka 非同步建單；帶 Idempotency-Key 防重複下單")
  @PostMapping("/{productId}") @ResponseStatus(HttpStatus.ACCEPTED)
  public PurchaseService.PurchaseResult buy(@PathVariable String productId,
      @RequestHeader(value="Idempotency-Key",required=false) String key){
    return purchase.purchase(JwtAuthFilter.current(),productId,key);
  }
  @Operation(summary="我買的訂單（分頁）")
  @GetMapping public PageResponse<OrderEntity> mine(
      @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){
    return orders.mine(JwtAuthFilter.current(),page,size);
  }
  @Operation(summary="我賣的訂單（分頁）")
  @GetMapping("/sold") public PageResponse<OrderEntity> sold(
      @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){
    return orders.sold(JwtAuthFilter.current(),page,size);
  }
  @Operation(summary="我的站內通知（Kafka 訂單事件產生）")
  @GetMapping("/notifications/mine") public java.util.List<NotificationEntity> myNotifications(){
    return notifications.mine(JwtAuthFilter.current().id());
  }
  @Operation(summary="訂單詳情")
  @GetMapping("/{id}") public OrderEntity get(@PathVariable String id){
    return orders.get(JwtAuthFilter.current(),id);
  }
  @Operation(summary="取消訂單（買家，CREATED 狀態）")
  @PostMapping("/{id}/cancel") public OrderEntity cancel(@PathVariable String id){
    return orders.cancel(JwtAuthFilter.current(),id);
  }
  @Operation(summary="賣家出貨（CREATED -> SHIPPED）")
  @PostMapping("/{id}/ship") public OrderEntity ship(@PathVariable String id){
    return orders.ship(JwtAuthFilter.current(),id);
  }
  @Operation(summary="買家確認完成（SHIPPED -> COMPLETED）")
  @PostMapping("/{id}/complete") public OrderEntity complete(@PathVariable String id){
    return orders.complete(JwtAuthFilter.current(),id);
  }
}
