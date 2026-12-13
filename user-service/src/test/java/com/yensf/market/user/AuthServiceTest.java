package com.yensf.market.user;
import com.yensf.market.common.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AuthServiceTest{
  UserRepository repo=mock(UserRepository.class);
  AuthService svc=new AuthService(repo,new BCryptPasswordEncoder(),new JwtUtil("test-secret-at-least-32-bytes-long!!",60000));
  @Test void registerIssuesToken(){
    when(repo.save(any())).thenAnswer(i->{UserEntity u=i.getArgument(0);
      var f=UserEntity.class.getDeclaredField("id");f.setAccessible(true);f.set(u,1L);return u;});
    assertNotNull(svc.register("demo","d@e.com","password1").token());
  }
  @Test void duplicateUsername409(){ when(repo.existsByUsername("demo")).thenReturn(true);
    assertEquals(409,assertThrows(ResponseStatusException.class,()->svc.register("demo","d@e.com","password1")).getStatusCode().value()); }
  @Test void wrongPassword401(){
    UserEntity u=new UserEntity("demo","d@e.com",new BCryptPasswordEncoder().encode("password1"));
    when(repo.findByUsername("demo")).thenReturn(Optional.of(u));
    assertEquals(401,assertThrows(ResponseStatusException.class,()->svc.login("demo","wrong-pass")).getStatusCode().value());
  }
}
