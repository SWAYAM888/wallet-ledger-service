package com.swayam.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.swayam.wallet.AbstractIntegrationTest;
import com.swayam.wallet.account.Account;
import com.swayam.wallet.account.AccountRepository;
import com.swayam.wallet.account.AccountService;
import com.swayam.wallet.common.InsufficientFundsException;
import com.swayam.wallet.ledger.Direction;
import com.swayam.wallet.ledger.LedgerRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.rate-limit.transfers-per-minute=100000")
class TransferConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private AccountService accountService;
    @Autowired
    private TransferService transferService;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private LedgerRepository ledgerRepository;

    @Test
    void concurrentRandomTransfersNeverCreateOrLoseMoney() throws Exception {
        int accountCount = 5;
        long initialBalance = 10_000;
        int taskCount = 200;
        List<UUID> ids = createFundedAccounts(accountCount, initialBalance);

        AtomicInteger completed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < taskCount; i++) {
            futures.add(pool.submit(() -> {
                ThreadLocalRandom random = ThreadLocalRandom.current();
                int fromIndex = random.nextInt(accountCount);
                int toIndex = (fromIndex + 1 + random.nextInt(accountCount - 1)) % accountCount;
                long amount = 1 + random.nextLong(2_500);
                try {
                    transferService.execute(UUID.randomUUID().toString(),
                            new TransferRequest(ids.get(fromIndex), ids.get(toIndex), amount));
                    completed.incrementAndGet();
                } catch (InsufficientFundsException e) {
                    rejected.incrementAndGet();
                }
            }));
        }
        for (Future<?> future : futures) {
            future.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(completed.get() + rejected.get()).isEqualTo(taskCount);
        assertThat(completed.get()).isPositive();

        long totalBalance = 0;
        long totalCredits = 0;
        long totalDebits = 0;
        for (UUID id : ids) {
            Account account = accountRepository.findById(id).orElseThrow();
            long credits = ledgerRepository.sumAmount(id, Direction.CREDIT);
            long debits = ledgerRepository.sumAmount(id, Direction.DEBIT);
            assertThat(account.getBalance()).isGreaterThanOrEqualTo(0);
            assertThat(account.getBalance()).as("balance must equal ledger credits minus debits")
                    .isEqualTo(credits - debits);
            totalBalance += account.getBalance();
            totalCredits += credits;
            totalDebits += debits;
        }
        assertThat(totalBalance).isEqualTo(accountCount * initialBalance);
        assertThat(totalCredits - totalDebits).isEqualTo(accountCount * initialBalance);
    }

    @Test
    void oppositeTransfersRunningTogetherDoNotDeadlock() throws Exception {
        List<UUID> ids = createFundedAccounts(2, 1_000_000);
        UUID first = ids.get(0);
        UUID second = ids.get(1);
        int taskCount = 500;

        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < taskCount; i++) {
            boolean forward = i % 2 == 0;
            futures.add(pool.submit(() -> transferService.execute(UUID.randomUUID().toString(),
                    new TransferRequest(forward ? first : second, forward ? second : first, 1))));
        }
        for (Future<?> future : futures) {
            future.get(60, TimeUnit.SECONDS); // rethrows any deadlock or lock failure
        }
        pool.shutdown();

        assertThat(accountRepository.findById(first).orElseThrow().getBalance()).isEqualTo(1_000_000);
        assertThat(accountRepository.findById(second).orElseThrow().getBalance()).isEqualTo(1_000_000);
    }

    private List<UUID> createFundedAccounts(int count, long balance) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            UUID id = accountService.create("Owner " + i).id();
            accountService.deposit(id, balance, "Initial funding");
            ids.add(id);
        }
        return ids;
    }
}
