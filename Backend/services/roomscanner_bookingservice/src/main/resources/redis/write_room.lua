-- Writes one room's price and free rooms, all or nothing, unless Redis already has a newer version of the room.
-- KEYS: the price, then one per month.
-- ARGV: the version, the price as JSON, and for each month: when it expires, how many values follow, and those values
--       as night, free rooms, night, free rooms, ...
-- Returns 0 when it wrote them, or else the newer version that Redis has.
local readable, saved = pcall(cjson.decode, redis.call('GET', KEYS[1]) or '{}')
if readable and saved.version and saved.version > tonumber(ARGV[1]) then
    return saved.version
end
redis.call('SET', KEYS[1], ARGV[2])
local at = 3
for i = 2, #KEYS do
    local last = at + 1 + tonumber(ARGV[at + 1])
    redis.call('DEL', KEYS[i])
    redis.call('HSET', KEYS[i], 'version', ARGV[1], unpack(ARGV, at + 2, last))
    redis.call('EXPIREAT', KEYS[i], ARGV[at])
    at = last + 1
end
return 0
