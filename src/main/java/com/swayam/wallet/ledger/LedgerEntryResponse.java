package com.swayam.wallet.ledger;

import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(UUID id, UUID transferId, Direction direction, long amount, long balanceAfter,
                                  String description, Instant createdAt) {

    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(entry.getId(), entry.getTransferId(), entry.getDirection(),
                entry.getAmount(), entry.getBalanceAfter(), entry.getDescription(), entry.getCreatedAt());
    }
}
