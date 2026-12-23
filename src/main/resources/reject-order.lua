-- Release only the reservation that still owns this order status.
if redis.call('GET', KEYS[3]) ~= ARGV[2] .. ':Pending' then
    return 0
end
local deadline = tonumber(redis.call('ZSCORE', KEYS[4], ARGV[3]))
if ARGV[4] ~= '' then
    if not deadline or deadline > tonumber(ARGV[4]) then
        return 0
    end
end
-- Keep the buyer marker if the stock counter cannot be incremented, so a retry can release it.
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 and redis.call('EXISTS', KEYS[1]) == 1 then
    redis.call('INCR', KEYS[1])
end
redis.call('SREM', KEYS[2], ARGV[1])
redis.call('SET', KEYS[3], ARGV[2] .. ':Rejected', 'EX', 86400)
redis.call('ZREM', KEYS[4], ARGV[3])
return 1
