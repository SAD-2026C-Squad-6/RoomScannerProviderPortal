package shrinejar.roomscanner_apigateway.filter.token;

import java.time.Duration;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** The deny list in the gateway's Redis: revoked:{token id} = account id. */
@Repository
public class RevokedTokenRepository {

    private static final String PREFIX = "revoked:";

    private final StringRedisTemplate redis;

    RevokedTokenRepository(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void saveRevokedToken(String tokenId, String accountId, Duration lifetime) {
        redis.opsForValue().set(PREFIX + tokenId, accountId, lifetime);
    }

    public boolean existsRevokedToken(String tokenId) {
        return Boolean.TRUE.equals(redis.hasKey(PREFIX + tokenId));
    }
}
