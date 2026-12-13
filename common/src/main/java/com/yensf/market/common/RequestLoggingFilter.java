package com.yensf.market.common;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
/** 請求 log：method、path、status、耗時，不記錄 body 與 token。 */
public class RequestLoggingFilter extends OncePerRequestFilter{
  private static final Logger log=LoggerFactory.getLogger(RequestLoggingFilter.class);
  @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
      throws ServletException,IOException{
    long start=System.nanoTime();
    try{ chain.doFilter(req,res); }
    finally{
      long ms=(System.nanoTime()-start)/1_000_000;
      log.info("{} {} -> {} ({} ms)",req.getMethod(),req.getRequestURI(),res.getStatus(),ms);
    }
  }
}
