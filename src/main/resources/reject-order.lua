-- Release only the reservation that still owns this order status.
if redis.call('GET', KEYS[3]) ~= ARGV[2] .. ':Pending' then
    return 0
end
if redis.call('SREM', KEYS[2], ARGV[1]) == 1 and redis.call('EXISTS', KEYS[1]) == 1 then
    redis.call('INCR', KEYS[1])
end
redis.call('SET', KEYS[3], ARGV[2] .. ':Rejected', 'EX', 86400)
return 1
