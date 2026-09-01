local key = KEYS[1]
local window = tonumber(ARGV[1])
local limit = tonumber(ARGV[2])
local now = tonumber(ARGV[3])

if not key or key == '' or not window or not limit or not now then
    return redis.error_reply("")
end

window = window*1000;
-- A sorted set stores one member per request, scored by its timestamp.
redis.call('ZREMRANGEBYSCORE', key, 0, now-window)

local current = redis.call('ZCARD', key)

if current<limit then
    math.randomseed(now)
    local random = math.random(1000000)
    redis.call('ZADD', key, now, now .. '-' .. random)
    -- Expire inactive windows so rate-limit keys do not accumulate indefinitely.
    redis.call('EXPIRE', key, window/1000)
    return current+1
else
    return 0
end
