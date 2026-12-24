-- 滑动窗口限流：ZSET 记录窗口内请求
-- KEYS[1] = mall:ratelimit:{scope}:{id}
-- ARGV[1] = nowMs
-- ARGV[2] = windowMs
-- ARGV[3] = limit
-- ARGV[4] = member（唯一请求标识，防同毫秒冲突）
-- 返回：1 放行；0 限流
local now = tonumber(ARGV[1])
local window = tonumber(ARGV[2])
redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, now - window)
if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[3]) then
    return 0
end
redis.call('ZADD', KEYS[1], now, ARGV[4])
redis.call('PEXPIRE', KEYS[1], window)
return 1
