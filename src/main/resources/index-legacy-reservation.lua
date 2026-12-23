-- Adopt only unexpired Pending records written before the deadline index existed.
local state = redis.call('GET', KEYS[1])
if not state or not string.match(state, '^%d+:%d+:Pending$') then
    return 0
end
local remaining = redis.call('PTTL', KEYS[1])
if remaining < 0 then
    return 0
end
local createdAt = tonumber(ARGV[2]) + remaining - 86400000
redis.call('ZADD', KEYS[2], 'NX', createdAt + tonumber(ARGV[3]), ARGV[1])
return redis.call('PERSIST', KEYS[1])
