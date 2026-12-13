package com.yensf.market.user;
import com.yensf.market.common.JwtUtil;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
@Service public class AuthService{
  private final UserRepository repo; private final PasswordEncoder enc; private final JwtUtil jwt;
  public AuthService(UserRepository r,PasswordEncoder e,JwtUtil j){repo=r;enc=e;jwt=j;}
  public record AuthResult(long id,String username,String token){}
  public AuthResult register(String username,String email,String password){
    if(repo.existsByUsername(username)) throw new ResponseStatusException(HttpStatus.CONFLICT,"username taken");
    if(repo.existsByEmail(email)) throw new ResponseStatusException(HttpStatus.CONFLICT,"email taken");
    UserEntity u=repo.save(new UserEntity(username,email,enc.encode(password)));
    return new AuthResult(u.getId(),u.getUsername(),jwt.issue(u.getId(),u.getUsername()));
  }
  public AuthResult login(String username,String password){
    UserEntity u=repo.findByUsername(username).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"invalid credentials"));
    if(!enc.matches(password,u.getPasswordHash())) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"invalid credentials");
    return new AuthResult(u.getId(),u.getUsername(),jwt.issue(u.getId(),u.getUsername()));
  }
}
