-- KEYS holds stock, buyers, order status and the reservation deadline index.
local stock = tonumber(redis.call('GET', KEYS[1]) or '0')
if stock <= 0 then
    return 1
end
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return 2
end
local deadline = tonumber(ARGV[4])
if not deadline or deadline <= 0 or deadline == math.huge then
    return redis.error_reply('Invalid reservation deadline')
end
-- Redis script errors leave earlier writes in place. Validate the index before decrementing stock.
redis.call('ZSCORE', KEYS[4], ARGV[3])
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
redis.call('SET', KEYS[3], ARGV[2] .. ':Pending')
redis.call('ZADD', KEYS[4], deadline, ARGV[3])
return 0
