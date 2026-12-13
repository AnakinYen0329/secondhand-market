package com.yensf.market.product;
import com.yensf.market.common.JwtAuthFilter;
import com.yensf.market.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;
@Tag(name="商品",description="二手商品上架、搜尋與狀態")
@RestController @RequestMapping("/api/products") public class ProductController{
  private final ProductService svc; public ProductController(ProductService s){svc=s;}
  public record ProductReq(@NotBlank @Size(max=100) String title,@Size(max=2000) String description,
    @NotNull @Positive BigDecimal price,@NotBlank @Size(max=30) String category,
    @NotBlank @Size(max=30) String condition,
    @Size(max=5) List<@Pattern(regexp="https?://.+",message="image url must be http(s)") String> imageUrls,
    @Size(max=60) String location){}
  @Operation(summary="商品列表（分頁）",description="keyword／category／status 篩選，sort=newest|priceAsc|priceDesc")
  @GetMapping public PageResponse<Product> list(
      @RequestParam(required=false) String keyword,
      @RequestParam(required=false) String category,
      @RequestParam(required=false) String status,
      @RequestParam(defaultValue="newest") String sort,
      @RequestParam(defaultValue="0") int page,
      @RequestParam(defaultValue="24") int size){
    return svc.list(keyword,category,status,sort,page,size);
  }
  @Operation(summary="商品詳情")
  @GetMapping("/{id}") public Product get(@PathVariable String id){return svc.get(id);}
  @Operation(summary="上架商品（需登入）")
  @PostMapping @ResponseStatus(HttpStatus.CREATED)
  public Product create(@jakarta.validation.Valid @RequestBody ProductReq r){
    return svc.create(JwtAuthFilter.current(),r.title(),r.description(),r.price(),r.category(),
      r.condition(),r.imageUrls(),r.location());
  }
  @Operation(summary="編輯自己的商品")
  @PutMapping("/{id}") public Product update(@PathVariable String id,@jakarta.validation.Valid @RequestBody ProductReq r){
    return svc.update(JwtAuthFilter.current(),id,r.title(),r.description(),r.price(),r.category(),
      r.condition(),r.imageUrls(),r.location());
  }
  @Operation(summary="下架自己的商品")
  @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable String id){svc.delete(JwtAuthFilter.current(),id);}
}
