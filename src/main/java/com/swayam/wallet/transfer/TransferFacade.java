package com.swayam.wallet.transfer;

import com.swayam.wallet.common.InvalidRequestException;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Entry point for transfers: validates the key, tries Redis first, then runs the database transaction. */
@Service
public class TransferFacade {

    private static final Logger log = LoggerFactory.getLogger(TransferFacade.class);
    private static final Pattern VALID_KEY = Pattern.compile("[A-Za-z0-9_.:-]{1,100}");

    private final TransferService transferService;
    private final IdempotencyCache cache;
    private final MeterRegistry meterRegistry;

    public TransferFacade(TransferService transferService, IdempotencyCache cache, MeterRegistry meterRegistry) {
        this.transferService = transferService;
        this.cache = cache;
        this.meterRegistry = meterRegistry;
    }

    public TransferResult transfer(String idempotencyKey, TransferRequest request) {
        if (idempotencyKey == null || !VALID_KEY.matcher(idempotencyKey).matches()) {
            throw new InvalidRequestException(
                    "Idempotency-Key must be 1-100 characters from A-Z, a-z, 0-9, '_', '.', ':' or '-'");
        }
        String requestHash = TransferService.requestHash(request);

        Optional<TransferResponse> cached = cache.find(idempotencyKey, requestHash);
        if (cached.isPresent()) {
            count("replayed");
            return new TransferResult(cached.get(), true);
        }

        try {
            TransferResult result = transferService.execute(idempotencyKey, request);
            cache.store(idempotencyKey, requestHash, result.response());
            count(result.replayed() ? "replayed" : "completed");
            if (!result.replayed()) {
                log.info("Transfer {} completed: {} -> {} amount={}", result.response().transferId(),
                        request.fromAccountId(), request.toAccountId(), request.amount());
            }
            return result;
        } catch (RuntimeException ex) {
            count("rejected");
            throw ex;
        }
    }

    private void count(String outcome) {
        meterRegistry.counter("wallet.transfers", "outcome", outcome).increment();
    }
}
