-- Run after MySQL has committed. Keep the duplicate-purchase marker and reserved stock.
if redis.call('GET', KEYS[3]) == ARGV[2] .. ':Pending' then
    redis.call('SET', KEYS[3], ARGV[2] .. ':Confirmed', 'EX', 86400)
end
return redis.call('ZREM', KEYS[4], ARGV[3])
