-- 秒杀预扣：原子完成「库存校验 + 限购校验 + 扣库存 + 累计用户已购」
-- KEYS[1] = mall:seckill:stock:{itemId}
-- KEYS[2] = mall:seckill:user:{itemId}（Hash: userId -> 已购件数）
-- ARGV[1] = userId
-- ARGV[2] = quantity
-- ARGV[3] = limitPerUser
-- 返回：0 成功；-1 未预热/活动不存在；1 库存不足；2 超出限购
local stock = tonumber(redis.call('GET', KEYS[1]))
if not stock then
    return -1
end
local qty = tonumber(ARGV[2])
if stock < qty then
    return 1
end
local bought = tonumber(redis.call('HGET', KEYS[2], ARGV[1]) or '0')
if bought + qty > tonumber(ARGV[3]) then
    return 2
end
redis.call('DECRBY', KEYS[1], qty)
redis.call('HINCRBY', KEYS[2], ARGV[1], qty)
return 0
