local key = KEYS[1]
local window = tonumber(ARGV[1])
local limit = tonumber(ARGV[2])
local now = tonumber(ARGV[3])
local requestId = ARGV[4]

if not key or key == '' or not window or not limit or not now or not requestId or requestId == '' then
    return redis.error_reply('Invalid sliding-window arguments')
end

window = window*1000;
-- A sorted set stores one member per request, scored by its timestamp.
redis.call('ZREMRANGEBYSCORE', key, 0, now-window)

local current = redis.call('ZCARD', key)

if current<limit then
    redis.call('ZADD', key, now, requestId)
    -- Expire inactive windows so rate-limit keys do not accumulate indefinitely.
    redis.call('EXPIRE', key, window/1000)
    return current+1
else
    return 0
end
