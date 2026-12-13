package com.yensf.market.common;
import java.util.List;
/** 統一分頁回應，避免各服務回傳不同格式。 */
public record PageResponse<T>(List<T> content,int page,int size,long totalElements,int totalPages){
  public static <T> PageResponse<T> of(List<T> content,int page,int size,long total){
    int pages=size<=0?0:(int)Math.ceil((double)total/size);
    return new PageResponse<>(content,page,size,total,pages);
  }
  public static int clampPage(int page){ return Math.max(0,page); }
  public static int clampSize(int size){ return Math.min(100,Math.max(1,size)); }
}
