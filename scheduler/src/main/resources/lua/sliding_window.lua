-- 域名滑动窗口限流：清理过期 → 计数 → 判定 → 写入，全部在一个脚本内完成
-- KEYS[1] 限流键；ARGV[1] 当前毫秒；ARGV[2] 窗口毫秒；ARGV[3] 上限；ARGV[4] 唯一成员
-- 返回 {是否放行(1/0), 建议等待毫秒}

local key = KEYS[1]
local now = tonumber(ARGV[1])
local window = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])

redis.call('ZREMRANGEBYSCORE', key, 0, now - window)

if redis.call('ZCARD', key) >= limit then
    local earliest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local retryAfter = window
    if earliest[2] then
        retryAfter = earliest[2] + window - now
    end
    if retryAfter < 1 then
        retryAfter = 1
    end
    return {0, retryAfter}
end

redis.call('ZADD', key, now, ARGV[4])
redis.call('PEXPIRE', key, window * 2)
return {1, 0}