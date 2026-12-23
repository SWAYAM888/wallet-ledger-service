package com.swayam.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swayam.wallet.AbstractIntegrationTest;
import com.swayam.wallet.account.AccountRepository;
import com.swayam.wallet.account.AccountService;
import com.swayam.wallet.common.IdempotencyConflictException;
import com.swayam.wallet.common.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.rate-limit.transfers-per-minute=100000")
class IdempotencyIT extends AbstractIntegrationTest {

    @Autowired
    private AccountService accountService;
    @Autowired
    private TransferFacade transferFacade;
    @Autowired
    private TransferRepository transferRepository;
    @Autowired
    private AccountRepository accountRepository;

    @Test
    void twentyParallelRequestsWithTheSameKeyMoveMoneyExactlyOnce() throws Exception {
        UUID source = fundedAccount(1_000);
        UUID destination = fundedAccount(0);
        String key = "parallel-" + UUID.randomUUID();
        TransferRequest request = new TransferRequest(source, destination, 100);

        int callers = 20;
        CountDownLatch startSignal = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        List<Future<TransferResult>> futures = new ArrayList<>();
        for (int i = 0; i < callers; i++) {
            futures.add(pool.submit(() -> {
                startSignal.await();
                return transferFacade.transfer(key, request);
            }));
        }
        startSignal.countDown();

        List<TransferResult> results = new ArrayList<>();
        for (Future<TransferResult> future : futures) {
            results.add(future.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(results).map(result -> result.response().transferId()).containsOnly(
                results.get(0).response().transferId());
        assertThat(results).filteredOn(result -> !result.replayed()).hasSize(1);
        assertThat(transferRepository.countByFromAccountId(source)).isEqualTo(1);
        assertThat(accountRepository.findById(source).orElseThrow().getBalance()).isEqualTo(900);
        assertThat(accountRepository.findById(destination).orElseThrow().getBalance()).isEqualTo(100);
    }

    @Test
    void reusingAKeyWithADifferentPayloadIsRejected() {
        UUID source = fundedAccount(1_000);
        UUID destination = fundedAccount(0);
        String key = "conflict-" + UUID.randomUUID();

        transferFacade.transfer(key, new TransferRequest(source, destination, 100));

        assertThatThrownBy(() -> transferFacade.transfer(key, new TransferRequest(source, destination, 200)))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThat(accountRepository.findById(source).orElseThrow().getBalance()).isEqualTo(900);
    }

    @Test
    void malformedKeysAreRejected() {
        TransferRequest request = new TransferRequest(UUID.randomUUID(), UUID.randomUUID(), 1);
        assertThatThrownBy(() -> transferFacade.transfer("has spaces", request))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> transferFacade.transfer("x".repeat(101), request))
                .isInstanceOf(InvalidRequestException.class);
    }

    private UUID fundedAccount(long balance) {
        UUID id = accountService.create("Idempotency test").id();
        if (balance > 0) {
            accountService.deposit(id, balance, "Initial funding");
        }
        return id;
    }
}
