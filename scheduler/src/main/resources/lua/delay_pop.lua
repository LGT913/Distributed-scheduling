-- 原子弹出到期任务：ZRANGEBYSCORE + ZREM，避免多实例重复取到同一 taskId
local due = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1], 'LIMIT', 0, tonumber(ARGV[2]))
local popped = {}
for i = 1, #due do
    if redis.call('ZREM', KEYS[1], due[i]) == 1 then
        popped[#popped + 1] = due[i]
    end
end
return popped