package com.swayam.wallet.account;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(UUID id, String ownerName, long balance, Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getOwnerName(), account.getBalance(),
                account.getCreatedAt());
    }
}
