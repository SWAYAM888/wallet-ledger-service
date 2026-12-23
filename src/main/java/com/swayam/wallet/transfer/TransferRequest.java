package com.swayam.wallet.transfer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record TransferRequest(
        @NotNull(message = "fromAccountId is required")
        UUID fromAccountId,

        @NotNull(message = "toAccountId is required")
        UUID toAccountId,

        @Positive(message = "amount must be greater than zero")
        @Max(value = 1_000_000_000_000L, message = "amount is too large")
        long amount) {
}
