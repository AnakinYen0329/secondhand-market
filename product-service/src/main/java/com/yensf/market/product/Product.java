package com.yensf.market.product;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
@Document("products") public class Product{
  public enum Status{AVAILABLE,RESERVED,SOLD}
  @Id private String id;
  private String title; private String description; private BigDecimal price;
  private String category; private String condition;
  private long sellerId; private String sellerName;
  /** 商品圖片 URL（外部物件儲存連結）；空清單時前端顯示分類佔位圖，不冒充實拍。 */
  private List<String> imageUrls=List.of();
  /** 賣家評分與成交數快照（預留欄位，由評價系統回填；種子賣家為示範值）。 */
  private Double sellerRating; private int sellerSalesCount;
  private String location;
  private Status status=Status.AVAILABLE;
  private Instant createdAt=Instant.now(); private Instant updatedAt=Instant.now();
  protected Product(){}
  public Product(String t,String d,BigDecimal p,String c,String cond,long sid,String sname){
    this(t,d,p,c,cond,sid,sname,List.of(),null);}
  public Product(String t,String d,BigDecimal p,String c,String cond,long sid,String sname,
                 List<String> images,String loc){
    title=t;description=d;price=p;category=c;condition=cond;sellerId=sid;sellerName=sname;
    imageUrls=images==null?List.of():List.copyOf(images);location=loc;}
  public String getId(){return id;} public String getTitle(){return title;}
  public String getDescription(){return description;} public BigDecimal getPrice(){return price;}
  public String getCategory(){return category;} public String getCondition(){return condition;}
  public long getSellerId(){return sellerId;} public String getSellerName(){return sellerName;}
  public List<String> getImageUrls(){return imageUrls;}
  public Double getSellerRating(){return sellerRating;} public int getSellerSalesCount(){return sellerSalesCount;}
  public String getLocation(){return location;}
  public Status getStatus(){return status;}
  public void setStatus(Status s){status=s;updatedAt=Instant.now();}
  public Instant getCreatedAt(){return createdAt;} public Instant getUpdatedAt(){return updatedAt;}
  public void setSellerStats(Double rating,int sales){sellerRating=rating;sellerSalesCount=sales;}
  public void update(String t,String d,BigDecimal p,String c,String cond){update(t,d,p,c,cond,imageUrls,location);}
  public void update(String t,String d,BigDecimal p,String c,String cond,List<String> images,String loc){
    title=t;description=d;price=p;category=c;condition=cond;
    imageUrls=images==null?List.of():List.copyOf(images);location=loc;updatedAt=Instant.now();}
}
