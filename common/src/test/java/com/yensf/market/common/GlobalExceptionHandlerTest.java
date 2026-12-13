package com.yensf.market.common;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class GlobalExceptionHandlerTest{
  @Test void conflictUsesUnifiedFormat(){
    HttpServletRequest req=mock(HttpServletRequest.class);
    when(req.getRequestURI()).thenReturn("/api/orders/p1");
    var res=new GlobalExceptionHandler().handle(
      new ResponseStatusException(HttpStatus.CONFLICT,"already purchased by someone else"),req);
    assertEquals(409,res.getStatusCode().value());
    assertEquals("CONFLICT",res.getBody().code());
    assertEquals("/api/orders/p1",res.getBody().path());
  }
  @Test void pageResponseClamps(){
    assertEquals(0,PageResponse.clampPage(-3));
    assertEquals(100,PageResponse.clampSize(500));
    assertEquals(3,PageResponse.of(java.util.List.of(1),0,10,25).totalPages());
  }
}
