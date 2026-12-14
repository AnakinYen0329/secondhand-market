package com.yensf.market.order;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@org.springframework.context.annotation.Import({com.yensf.market.common.GlobalExceptionHandler.class,com.yensf.market.common.OpenApiConfig.class}) public class OrderApplication{ @org.springframework.context.annotation.Bean com.yensf.market.common.RequestLoggingFilter requestLoggingFilter(){return new com.yensf.market.common.RequestLoggingFilter();}
  public static void main(String[] a){SpringApplication.run(OrderApplication.class,a);} }
