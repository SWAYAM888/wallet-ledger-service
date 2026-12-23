package com.swayam.wallet.account;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record DepositRequest(
        @Positive(message = "amount must be greater than zero")
        @Max(value = 1_000_000_000_000L, message = "amount is too large")
        long amount,

        @Size(max = 200, message = "description must be at most 200 characters")
        String description) {
}
