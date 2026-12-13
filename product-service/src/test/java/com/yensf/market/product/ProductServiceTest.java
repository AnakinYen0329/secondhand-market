package com.yensf.market.product;
import com.yensf.market.common.AuthUser;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ProductServiceTest{
  ProductRepository repo=mock(ProductRepository.class);
  org.springframework.data.mongodb.core.MongoTemplate mongo=mock(org.springframework.data.mongodb.core.MongoTemplate.class);
  ProductService svc=new ProductService(repo,mongo);
  AuthUser seller=new AuthUser(2,"seller");
  @Test void createSetsSeller(){
    when(repo.save(any())).thenAnswer(i->i.getArgument(0));
    Product p=svc.create(seller,"iPhone","desc",new BigDecimal("100"),"手機","九成新");
    assertEquals(2,p.getSellerId()); assertEquals(Product.Status.AVAILABLE,p.getStatus());
  }
  @Test void nonOwnerCannotDelete(){
    Product p=new Product("x","d",BigDecimal.TEN,"c","九成新",2,"seller");
    when(repo.findById("1")).thenReturn(Optional.of(p));
    assertEquals(403,assertThrows(ResponseStatusException.class,()->svc.delete(new AuthUser(9,"other"),"1")).getStatusCode().value());
  }
  @Test void searchDelegates(){ when(mongo.find(any(),eq(Product.class))).thenReturn(List.of()); assertTrue(svc.list("phone","手機").isEmpty()); }
  @Test void missingProduct404(){ when(repo.findById("x")).thenReturn(Optional.empty());
    assertEquals(404,assertThrows(ResponseStatusException.class,()->svc.get("x")).getStatusCode().value()); }

  @Test void nonOwnerCannotUpdate(){
    Product p=new Product("iPhone","d",BigDecimal.TEN,"手機","九成新",2,"seller");
    when(repo.findById("1")).thenReturn(Optional.of(p));
    assertEquals(403,assertThrows(ResponseStatusException.class,
      ()->svc.update(new AuthUser(9,"other"),"1","hacked","d",BigDecimal.ONE,"手機","全新")).getStatusCode().value());
    assertEquals("iPhone",p.getTitle(),"被拒後商品內容不變");
    verify(repo,never()).save(any());
  }
}
