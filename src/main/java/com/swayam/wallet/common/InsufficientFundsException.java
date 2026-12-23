package com.swayam.wallet.common;

import java.util.UUID;

public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(UUID accountId, long requested, long available) {
        super("Insufficient funds in account " + accountId + ": requested " + requested + ", available " + available);
    }
}
