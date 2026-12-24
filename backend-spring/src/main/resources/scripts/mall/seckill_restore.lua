-- 秒杀回补：取消/超时关单时原子恢复活动库存并扣减用户已购计数
-- KEYS[1] = mall:seckill:stock:{itemId}
-- KEYS[2] = mall:seckill:user:{itemId}
-- ARGV[1] = userId
-- ARGV[2] = quantity
-- 返回：1 已回补；0 库存 key 不存在（场次已结束/已过期，无需回补）
local stock = tonumber(redis.call('GET', KEYS[1]))
if not stock then
    return 0
end
redis.call('INCRBY', KEYS[1], tonumber(ARGV[2]))
local bought = tonumber(redis.call('HGET', KEYS[2], ARGV[1]) or '0')
local left = bought - tonumber(ARGV[2])
if left <= 0 then
    redis.call('HDEL', KEYS[2], ARGV[1])
else
    redis.call('HSET', KEYS[2], ARGV[1], left)
end
return 1
