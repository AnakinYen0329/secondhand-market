package com.yensf.market.user;
import com.yensf.market.common.*;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
@Configuration public class SecurityConfig{
  @Bean PasswordEncoder encoder(){return new BCryptPasswordEncoder();}
  @Bean SecurityFilterChain chain(HttpSecurity http,JwtUtil jwt) throws Exception{
    return SecuritySupport.chain(http,jwt,"POST /api/auth/register","POST /api/auth/login");
  }
}
