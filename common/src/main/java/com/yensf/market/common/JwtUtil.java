package com.yensf.market.common;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
public class JwtUtil {
  private final SecretKey key; private final long ttlMs;
  public JwtUtil(String secret,long ttlMs){
    if(secret==null||secret.getBytes(StandardCharsets.UTF_8).length<32) throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
    this.key=Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)); this.ttlMs=ttlMs;
  }
  public String issue(long userId,String username){
    Date now=new Date();
    return Jwts.builder().subject(username).claim("uid",userId).issuedAt(now)
      .expiration(new Date(now.getTime()+ttlMs)).signWith(key).compact();
  }
  public AuthUser parse(String token){
    Claims c=Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    return new AuthUser(((Number)c.get("uid")).longValue(),c.getSubject());
  }
}
