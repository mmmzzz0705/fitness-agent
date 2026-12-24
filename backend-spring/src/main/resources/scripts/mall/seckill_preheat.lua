-- 秒杀预热：重置活动库存并清空用户已购计数
-- KEYS[1] = mall:seckill:stock:{itemId}
-- KEYS[2] = mall:seckill:user:{itemId}
-- ARGV[1] = stock
-- ARGV[2] = ttlSeconds
redis.call('SET', KEYS[1], ARGV[1], 'EX', tonumber(ARGV[2]))
redis.call('DEL', KEYS[2])
return 1
