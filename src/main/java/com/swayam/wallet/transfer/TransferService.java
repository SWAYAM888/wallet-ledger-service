package com.swayam.wallet.transfer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swayam.wallet.account.Account;
import com.swayam.wallet.account.AccountRepository;
import com.swayam.wallet.common.IdempotencyConflictException;
import com.swayam.wallet.common.InvalidRequestException;
import com.swayam.wallet.common.ResourceNotFoundException;
import com.swayam.wallet.idempotency.IdempotencyRecord;
import com.swayam.wallet.idempotency.IdempotencyRepository;
import com.swayam.wallet.ledger.LedgerEntry;
import com.swayam.wallet.ledger.LedgerRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves money between two accounts inside a single database transaction.
 *
 * <p>Correctness rests on three things: the idempotency key is claimed first with
 * {@code INSERT ... ON CONFLICT DO NOTHING}; both account rows are locked with {@code FOR UPDATE} in a
 * fixed (sorted) order so opposite transfers cannot deadlock; and the balance, ledger and idempotency
 * record are written atomically, so a failure leaves no partial state.
 */
@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final LedgerRepository ledgerRepository;
    private final TransferRepository transferRepository;
    private final IdempotencyRepository idempotencyRepository;
    private final ObjectMapper objectMapper;

    public TransferService(AccountRepository accountRepository, LedgerRepository ledgerRepository,
            TransferRepository transferRepository, IdempotencyRepository idempotencyRepository,
            ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.ledgerRepository = ledgerRepository;
        this.transferRepository = transferRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TransferResult execute(String idempotencyKey, TransferRequest request) {
        String requestHash = requestHash(request);
        if (idempotencyRepository.insertIfAbsent(idempotencyKey, requestHash) == 0) {
            return replay(idempotencyKey, requestHash);
        }
        TransferResponse response = performTransfer(request);
        idempotencyRepository.saveResponse(idempotencyKey, toJson(response));
        return new TransferResult(response, false);
    }

    /** SHA-256 of the business fields, used to detect a reused key with a different payload. */
    public static String requestHash(TransferRequest request) {
        String canonical = request.fromAccountId() + "|" + request.toAccountId() + "|" + request.amount();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private TransferResult replay(String idempotencyKey, String requestHash) {
        IdempotencyRecord record = idempotencyRepository.findById(idempotencyKey)
                .orElseThrow(() -> new IllegalStateException("Idempotency record vanished: " + idempotencyKey));
        if (!record.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException(idempotencyKey);
        }
        if (record.getResponseBody() == null) {
            throw new IllegalStateException("Idempotency record has no stored response: " + idempotencyKey);
        }
        return new TransferResult(fromJson(record.getResponseBody()), true);
    }

    private TransferResponse performTransfer(TransferRequest request) {
        UUID fromId = request.fromAccountId();
        UUID toId = request.toAccountId();
        long amount = request.amount();
        if (fromId.equals(toId)) {
            throw new InvalidRequestException("Source and destination accounts must be different");
        }

        Map<UUID, Account> locked = lockInOrder(fromId, toId);
        Account source = locked.get(fromId);
        Account destination = locked.get(toId);

        source.debit(amount);
        destination.credit(amount);

        Transfer transfer = transferRepository.save(new Transfer(fromId, toId, amount));
        ledgerRepository.save(LedgerEntry.debit(fromId, transfer.getId(), amount, source.getBalance(),
                "Transfer to " + toId));
        ledgerRepository.save(LedgerEntry.credit(toId, transfer.getId(), amount, destination.getBalance(),
                "Transfer from " + fromId));

        return new TransferResponse(transfer.getId(), fromId, toId, amount, source.getBalance(),
                destination.getBalance(), transfer.getCreatedAt());
    }

    /** Locks both accounts in ascending id order; every transfer uses the same order, so no deadlocks. */
    private Map<UUID, Account> lockInOrder(UUID firstId, UUID secondId) {
        List<UUID> ordered = List.of(firstId, secondId).stream().sorted().toList();
        Map<UUID, Account> locked = new HashMap<>();
        for (UUID id : ordered) {
            Account account = accountRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Account " + id + " not found"));
            locked.put(id, account);
        }
        return locked;
    }

    private String toJson(TransferResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise transfer response", e);
        }
    }

    private TransferResponse fromJson(String json) {
        try {
            return objectMapper.readValue(json, TransferResponse.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read stored transfer response", e);
        }
    }
}
