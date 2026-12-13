package com.yensf.market.user;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="users",uniqueConstraints={@UniqueConstraint(columnNames="username"),@UniqueConstraint(columnNames="email")})
public class UserEntity{
  @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
  @Column(nullable=false,length=30) private String username;
  @Column(nullable=false) private String email;
  @Column(nullable=false) private String passwordHash;
  private Instant createdAt=Instant.now();
  /** 賣家評分與成交數（預留，由評價／訂單完成事件回填）。 */
  private Double rating; private int salesCount;
  protected UserEntity(){}
  public UserEntity(String u,String e,String h){username=u;email=e;passwordHash=h;}
  public Long getId(){return id;} public String getUsername(){return username;}
  public String getEmail(){return email;}
  public Double getRating(){return rating;} public int getSalesCount(){return salesCount;}
  public Instant getCreatedAt(){return createdAt;} public String getPasswordHash(){return passwordHash;}
}
