package com.yensf.market.product;
import com.yensf.market.common.AuthUser;
import com.yensf.market.common.PageResponse;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;
@Service public class ProductService{
  private final ProductRepository repo;
  private final MongoTemplate mongo;
  public ProductService(ProductRepository r,MongoTemplate m){repo=r;mongo=m;}
  /** 分頁查詢：keyword／category／status 篩選，sort=newest|priceAsc|priceDesc。 */
  public PageResponse<Product> list(String keyword,String category,String status,String sort,int page,int size){
    int p=PageResponse.clampPage(page), s=PageResponse.clampSize(size);
    Query q=new Query();
    if(keyword!=null&&!keyword.isBlank()){
      Pattern rx=Pattern.compile(Pattern.quote(keyword),Pattern.CASE_INSENSITIVE);
      q.addCriteria(new Criteria().orOperator(
        Criteria.where("title").regex(rx),Criteria.where("description").regex(rx)));
    }
    if(category!=null&&!category.isBlank()) q.addCriteria(Criteria.where("category").is(category));
    if(status!=null&&!status.isBlank()){
      try{ q.addCriteria(Criteria.where("status").is(Product.Status.valueOf(status))); }
      catch(IllegalArgumentException e){ throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"invalid status"); }
    }
    Sort sorting=switch(sort==null?"newest":sort){
      case "priceAsc"->Sort.by(Sort.Direction.ASC,"price");
      case "priceDesc"->Sort.by(Sort.Direction.DESC,"price");
      case "newest"->Sort.by(Sort.Direction.DESC,"createdAt");
      default->throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"invalid sort");
    };
    long total=mongo.count(q,Product.class);
    q.with(sorting).skip((long)p*s).limit(s);
    return PageResponse.of(mongo.find(q,Product.class),p,s,total);
  }
  public List<Product> list(String keyword,String category){
    return list(keyword,category,null,"newest",0,100).content();
  }
  public Product get(String id){return repo.findById(id)
    .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"product not found"));}
  public Product create(AuthUser seller,String t,String d,BigDecimal p,String c,String cond){
    return create(seller,t,d,p,c,cond,List.of(),null);
  }
  public Product create(AuthUser seller,String t,String d,BigDecimal p,String c,String cond,
                        List<String> imageUrls,String location){
    return repo.save(new Product(t,d,p,c,cond,seller.id(),seller.username(),imageUrls,location));
  }
  public Product update(AuthUser user,String id,String t,String d,BigDecimal p,String c,String cond){
    return update(user,id,t,d,p,c,cond,null,null);
  }
  public Product update(AuthUser user,String id,String t,String d,BigDecimal p,String c,String cond,
                        List<String> imageUrls,String location){
    Product pr=get(id); requireOwner(user,pr);
    if(pr.getStatus()!=Product.Status.AVAILABLE)
      throw new ResponseStatusException(HttpStatus.CONFLICT,"product not available");
    pr.update(t,d,p,c,cond,imageUrls==null?pr.getImageUrls():imageUrls,
      location==null?pr.getLocation():location);
    return repo.save(pr);
  }
  public void delete(AuthUser user,String id){Product pr=get(id);requireOwner(user,pr);repo.delete(pr);}
  private void requireOwner(AuthUser u,Product p){
    if(u.id()!=p.getSellerId()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"not your product");
  }
}
