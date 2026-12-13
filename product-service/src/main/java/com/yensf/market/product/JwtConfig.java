package com.yensf.market.product;
import com.yensf.market.common.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
@Configuration public class JwtConfig{
  @Bean JwtUtil jwtUtil(@Value("${JWT_SECRET}") String s,@Value("${JWT_TTL_MS:1800000}") long ttl){return new JwtUtil(s,ttl);}
}
