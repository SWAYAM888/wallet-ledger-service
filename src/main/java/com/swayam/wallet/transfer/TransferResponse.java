package com.swayam.wallet.transfer;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(UUID transferId, UUID fromAccountId, UUID toAccountId, long amount,
                               long fromBalanceAfter, long toBalanceAfter, Instant createdAt) {
}
