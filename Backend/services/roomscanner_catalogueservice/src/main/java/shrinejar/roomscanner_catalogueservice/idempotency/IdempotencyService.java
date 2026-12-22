package shrinejar.roomscanner_catalogueservice.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyException;
import tools.jackson.databind.json.JsonMapper;

@Service
class IdempotencyService implements IdempotencyExternalApi {

    static final int KEY_MAX = 128;
    static final Duration LIFETIME = Duration.ofHours(24);   // Agreed (team)

    private final IdempotencyRepository idempotencyRepository;
    private final JsonMapper jsonMapper;

    IdempotencyService(IdempotencyRepository idempotencyRepository, JsonMapper jsonMapper) {
        this.idempotencyRepository = idempotencyRepository;
        this.jsonMapper = jsonMapper;
    }

    // One transaction for the key and the create: either both are saved or neither is
    @Override
    @Transactional
    public <T> T once(CreateRequest request, Class<T> resultType, Predicate<T> succeeded, Supplier<T> create) {
        String key = request.key();
        if (key == null) {
            return create.get();
        }
        if (key.isBlank() || key.length() > KEY_MAX) {
            throw IdempotencyKeyException.invalid(KEY_MAX);
        }

        UUID providerId = request.providerId();
        String requestHash = hash(request.operation(), request.body());
        OffsetDateTime now = OffsetDateTime.now();
        if (!idempotencyRepository.claim(providerId, key, requestHash, now, now.plus(LIFETIME))) {
            StoredRequest first = idempotencyRepository.find(providerId, key);
            if (!first.requestHash().equals(requestHash)) {
                throw IdempotencyKeyException.reused();
            }
            return jsonMapper.readValue(first.response(), resultType);
        }

        T result = create.get();
        if (succeeded.test(result)) {
            idempotencyRepository.saveResponse(providerId, key, jsonMapper.writeValueAsString(result));
        } else {
            idempotencyRepository.release(providerId, key);
        }
        return result;
    }

    private String hash(String operation, Object body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(operation.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
            digest.update(body instanceof byte[] bytes ? bytes : jsonMapper.writeValueAsBytes(body));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java runtime has SHA-256", ex);
        }
    }
}
