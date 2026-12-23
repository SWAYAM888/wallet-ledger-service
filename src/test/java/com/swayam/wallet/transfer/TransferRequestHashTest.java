package com.swayam.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class TransferRequestHashTest {

    private final UUID from = UUID.randomUUID();
    private final UUID to = UUID.randomUUID();

    @Test
    void sameRequestProducesSameHash() {
        assertThat(TransferService.requestHash(new TransferRequest(from, to, 500)))
                .isEqualTo(TransferService.requestHash(new TransferRequest(from, to, 500)));
    }

    @Test
    void anyChangedFieldProducesADifferentHash() {
        String base = TransferService.requestHash(new TransferRequest(from, to, 500));
        assertThat(TransferService.requestHash(new TransferRequest(from, to, 501))).isNotEqualTo(base);
        assertThat(TransferService.requestHash(new TransferRequest(to, from, 500))).isNotEqualTo(base);
    }

    @Test
    void hashIsSha256Hex() {
        assertThat(TransferService.requestHash(new TransferRequest(from, to, 1))).hasSize(64).matches("[0-9a-f]+");
    }
}
