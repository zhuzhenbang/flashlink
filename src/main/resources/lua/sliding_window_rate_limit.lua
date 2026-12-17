-- Redis ZSet 滑动窗口限流 Lua 脚本（在 Redis 单线程中原子执行，杜绝并发竞态）
local key = KEYS[1]
local now = tonumber(ARGV[1])
local windowStart = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])
local windowMs = tonumber(ARGV[4])
local member = ARGV[5]

-- 1. 移除当前滑动窗口之前已经过期的请求时间戳
redis.call('ZREMRANGEBYSCORE', key, 0, windowStart)

-- 2. 统计当前窗口内已有的请求次数
local currentCount = redis.call('ZCARD', key)
if currentCount >= limit then
    return 0
end

-- 3. 未超限：写入本次请求记录（member 带 UUID 后缀防止同一毫秒内覆盖）并刷新过期时间
redis.call('ZADD', key, now, member)
redis.call('PEXPIRE', key, windowMs)
return 1
