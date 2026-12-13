package com.yensf.market.common;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
public final class SecuritySupport {
  private SecuritySupport(){}
  public static SecurityFilterChain chain(HttpSecurity http,JwtUtil jwt,String... publicMatchers) throws Exception{
    http.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .authorizeHttpRequests(a->{
        a.requestMatchers("/actuator/health","/actuator/info","/error","/swagger-ui.html","/swagger-ui/**","/v3/api-docs/**").permitAll();
        for(String m:publicMatchers){
          String[] p=m.split(" ",2);
          if(p.length==2) a.requestMatchers(HttpMethod.valueOf(p[0]),p[1]).permitAll();
          else a.requestMatchers(p[0]).permitAll();
        }
        a.anyRequest().authenticated();
      })
      .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->{res.setStatus(401);res.setContentType("application/json");res.getWriter().write("{\"timestamp\":\""+java.time.Instant.now()+"\",\"status\":401,\"code\":\"UNAUTHORIZED\",\"message\":\"unauthorized\",\"path\":\""+req.getRequestURI()+"\",\"details\":[]}");}))
      .addFilterBefore(new JwtAuthFilter(jwt),UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }
}
