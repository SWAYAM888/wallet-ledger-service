package com.swayam.wallet.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @NotBlank(message = "ownerName is required")
        @Size(max = 100, message = "ownerName must be at most 100 characters")
        String ownerName) {
}
