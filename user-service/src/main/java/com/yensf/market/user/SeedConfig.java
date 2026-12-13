package com.yensf.market.user;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
import org.springframework.security.crypto.password.PasswordEncoder;
@Configuration public class SeedConfig{
  @Bean CommandLineRunner seed(UserRepository repo,PasswordEncoder enc,@Value("${DEMO_SEED_ENABLED:false}") boolean on){
    return args->{ if(!on) return;
      if(!repo.existsByUsername("demo")) repo.save(new UserEntity("demo","demo@example.com",enc.encode("demo1234")));
      if(!repo.existsByUsername("seller")) repo.save(new UserEntity("seller","seller@example.com",enc.encode("seller1234")));
    };
  }
}
