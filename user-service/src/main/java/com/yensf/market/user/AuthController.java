package com.yensf.market.user;
import com.yensf.market.common.*;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@io.swagger.v3.oas.annotations.tags.Tag(name="帳號",description="註冊、登入與個人資料")
@RestController @RequestMapping("/api") public class AuthController{
  private final AuthService svc; public AuthController(AuthService s){svc=s;}
  public record RegisterReq(@NotBlank @Size(min=3,max=30) String username,@Email @NotBlank String email,@Size(min=8,max=72) String password){}
  public record LoginReq(@NotBlank String username,@NotBlank String password){}
  @PostMapping("/auth/register") @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  public AuthService.AuthResult register(@jakarta.validation.Valid @RequestBody RegisterReq r){return svc.register(r.username(),r.email(),r.password());}
  @PostMapping("/auth/login") public AuthService.AuthResult login(@jakarta.validation.Valid @RequestBody LoginReq r){return svc.login(r.username(),r.password());}
  @GetMapping("/users/me") public Map<String,Object> me(){AuthUser u=JwtAuthFilter.current();return Map.of("id",u.id(),"username",u.username());}
}
