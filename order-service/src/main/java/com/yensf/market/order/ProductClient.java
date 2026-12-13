package com.yensf.market.order;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.math.BigDecimal;
@Component public class ProductClient{
  public record ProductView(String id,String title,BigDecimal price,long sellerId,String status){}
  private final RestClient client;
  public ProductClient(@Value("${PRODUCT_SERVICE_URL:http://localhost:8082}") String base){
    client=RestClient.create(base);
  }
  public ProductView get(String productId){
    try{ return client.get().uri("/api/products/{id}",productId).retrieve().body(ProductView.class); }
    catch(org.springframework.web.client.HttpClientErrorException.NotFound e){ return null; }
  }
}
