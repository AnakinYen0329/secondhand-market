package com.yensf.market.common;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;
public class JwtAuthFilter extends OncePerRequestFilter {
  private final JwtUtil jwt;
  public JwtAuthFilter(JwtUtil jwt){this.jwt=jwt;}
  @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException{
    String h=req.getHeader("Authorization");
    if(h!=null&&h.startsWith("Bearer ")){
      try{ AuthUser u=jwt.parse(h.substring(7));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u,null,List.of()));
      }catch(Exception ignored){ SecurityContextHolder.clearContext(); }
    }
    chain.doFilter(req,res);
  }
  public static AuthUser current(){
    Object p=SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    if(p instanceof AuthUser u) return u;
    throw new IllegalStateException("unauthenticated");
  }
}
