package com.yensf.market.common;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class JwtUtilTest{
  JwtUtil jwt=new JwtUtil("test-secret-at-least-32-bytes-long!!",60000);
  @Test void issueAndParse(){ AuthUser u=jwt.parse(jwt.issue(7,"demo")); assertEquals(7,u.id()); assertEquals("demo",u.username()); }
  @Test void shortSecretRejected(){ assertThrows(IllegalStateException.class,()->new JwtUtil("short",1000)); }
  @Test void tamperedRejected(){ String t=jwt.issue(1,"a"); assertThrows(Exception.class,()->jwt.parse(t+"x")); }
}
