package com.swayam.wallet.transfer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swayam.wallet.common.IdempotencyConflictException;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis fast path for replayed transfers. PostgreSQL stays the source of truth; if Redis is
 * unavailable every method degrades to a cache miss so requests still succeed.
 */
@Component
public class IdempotencyCache {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCache.class);
    private static final String KEY_PREFIX = "idempotency:";
    private static final Duration TTL = Duration.ofHours(24);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public IdempotencyCache(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public Optional<TransferResponse> find(String idempotencyKey, String requestHash) {
        try {
            String raw = redis.opsForValue().get(KEY_PREFIX + idempotencyKey);
            if (raw == null) {
                return Optional.empty();
            }
            CachedResponse cached = objectMapper.readValue(raw, CachedResponse.class);
            if (!cached.requestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(idempotencyKey);
            }
            return Optional.of(cached.response());
        } catch (IdempotencyConflictException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Idempotency cache read failed, falling back to the database: {}", e.toString());
            return Optional.empty();
        }
    }

    public void store(String idempotencyKey, String requestHash, TransferResponse response) {
        try {
            String raw = objectMapper.writeValueAsString(new CachedResponse(requestHash, response));
            redis.opsForValue().set(KEY_PREFIX + idempotencyKey, raw, TTL);
        } catch (Exception e) {
            log.warn("Idempotency cache write failed: {}", e.toString());
        }
    }

    public record CachedResponse(String requestHash, TransferResponse response) {
    }
}
