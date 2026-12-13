package com.yensf.market.common;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
/** 全域例外處理：業務例外、驗證失敗、未知錯誤都轉成 ApiErrorResponse。 */
@RestControllerAdvice
public class GlobalExceptionHandler{
  private static final Logger log=LoggerFactory.getLogger(GlobalExceptionHandler.class);
  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<ApiErrorResponse> handle(ResponseStatusException ex,HttpServletRequest req){
    int status=ex.getStatusCode().value();
    String code=switch(status){
      case 400->"BAD_REQUEST"; case 401->"UNAUTHORIZED"; case 403->"FORBIDDEN";
      case 404->"NOT_FOUND"; case 409->"CONFLICT"; default->"ERROR";
    };
    String msg=ex.getReason()!=null?ex.getReason():ex.getStatusCode().toString();
    return ResponseEntity.status(status).body(ApiErrorResponse.of(status,code,msg,req.getRequestURI()));
  }
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex,HttpServletRequest req){
    List<String> details=ex.getBindingResult().getFieldErrors().stream()
      .map(e->e.getField()+": "+e.getDefaultMessage()).toList();
    return ResponseEntity.badRequest().body(
      ApiErrorResponse.of(400,"VALIDATION_FAILED","validation failed",req.getRequestURI(),details));
  }
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiErrorResponse> handleUnknown(Exception ex,HttpServletRequest req){
    log.error("unhandled error path={}",req.getRequestURI(),ex);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
      ApiErrorResponse.of(500,"INTERNAL_ERROR","internal server error",req.getRequestURI()));
  }
}
