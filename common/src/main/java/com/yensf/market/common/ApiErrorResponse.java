package com.yensf.market.common;
import java.time.Instant;
import java.util.List;
/** 統一 API 錯誤格式：所有服務回傳相同結構，前端只需處理一種。 */
public record ApiErrorResponse(Instant timestamp,int status,String code,String message,String path,List<String> details){
  public static ApiErrorResponse of(int status,String code,String message,String path){
    return new ApiErrorResponse(Instant.now(),status,code,message,path,List.of());
  }
  public static ApiErrorResponse of(int status,String code,String message,String path,List<String> details){
    return new ApiErrorResponse(Instant.now(),status,code,message,path,details);
  }
}
