package com.swayam.wallet.transfer;

/** Outcome of a transfer call; {@code replayed} is true when a stored response was returned. */
public record TransferResult(TransferResponse response, boolean replayed) {
}
