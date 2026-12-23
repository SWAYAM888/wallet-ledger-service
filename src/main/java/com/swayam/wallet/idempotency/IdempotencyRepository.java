package com.swayam.wallet.idempotency;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, String> {

    /**
     * Claims a key. Returns 1 when this transaction inserted it and 0 when another transaction already
     * did. If a concurrent transaction is still inserting the same key, PostgreSQL makes this statement
     * wait until that transaction commits or rolls back, which serialises duplicate requests.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO idempotency_keys (idempotency_key, request_hash, created_at) "
            + "VALUES (:key, :hash, now()) ON CONFLICT (idempotency_key) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("key") String key, @Param("hash") String hash);

    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE idempotency_keys SET response_body = :body WHERE idempotency_key = :key",
            nativeQuery = true)
    int saveResponse(@Param("key") String key, @Param("body") String body);
}
