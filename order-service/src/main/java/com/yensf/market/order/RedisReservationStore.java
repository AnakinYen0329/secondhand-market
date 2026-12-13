package com.yensf.market.order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import java.util.List;
@Component public class RedisReservationStore implements ReservationStore{
  // Lua 原子操作：冪等鍵已存在回原訂單；商品已被預扣回 TAKEN；否則同時寫入兩鍵
  private static final String LUA="""
    local existing = redis.call('GET', KEYS[2])
    if existing then return {'REPLAY', existing} end
    if redis.call('EXISTS', KEYS[1]) == 1 then return {'TAKEN', ''} end
    redis.call('SET', KEYS[1], ARGV[1], 'EX', 86400)
    redis.call('SET', KEYS[2], ARGV[2], 'EX', 86400)
    return {'OK', ARGV[2]}
    """;
  private static final String RELEASE_LUA="""
    local v = redis.call('GET', KEYS[1])
    if v and string.sub(v, 1, string.len(ARGV[1])) == ARGV[1] then
      return redis.call('DEL', KEYS[1])
    end
    return 0
    """;
  private final StringRedisTemplate redis;
  public RedisReservationStore(StringRedisTemplate r){redis=r;}
  @Override public Outcome tryReserve(String productId,long buyerId,String orderId,String idemKey){
    @SuppressWarnings("unchecked")
    List<String> r=redis.execute(new DefaultRedisScript<>(LUA,List.class),
      List.of("product:"+productId+":reserved","idem:"+buyerId+":"+idemKey),
      orderId+":"+buyerId,orderId);
    return switch(r.get(0)){
      case "OK" -> new Outcome(Result.RESERVED,r.get(1));
      case "REPLAY" -> new Outcome(Result.IDEMPOTENT_REPLAY,r.get(1));
      default -> new Outcome(Result.ALREADY_TAKEN,null);
    };
  }
  @Override public void release(String productId,String orderId){
    redis.execute(new DefaultRedisScript<>(RELEASE_LUA,Long.class),
      List.of("product:"+productId+":reserved"),orderId);
  }
}
