package com.yensf.market.product;
import com.yensf.market.common.*;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
@Configuration public class SecurityConfig{
  @Bean SecurityFilterChain chain(HttpSecurity http,JwtUtil jwt) throws Exception{
    return SecuritySupport.chain(http,jwt,"GET /api/products","GET /api/products/**");
  }
}
