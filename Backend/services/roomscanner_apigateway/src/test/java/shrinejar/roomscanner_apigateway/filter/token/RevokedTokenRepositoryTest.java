package shrinejar.roomscanner_apigateway.filter.token;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RevokedTokenRepositoryTest {

    @Test
    @SuppressWarnings("unchecked")
    void listsTheTokenIdWithALifetime() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);

        new RevokedTokenRepository(redis).saveRevokedToken("token-1", "account-1", Duration.ofMinutes(3));

        verify(values).set("revoked:token-1", "account-1", Duration.ofMinutes(3));
    }

    @Test
    void findsOnlyAListedTokenId() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey("revoked:token-1")).thenReturn(true);

        assertTrue(new RevokedTokenRepository(redis).existsRevokedToken("token-1"));
        assertFalse(new RevokedTokenRepository(redis).existsRevokedToken("token-2"));
    }
}
