package com.swayam.wallet.account;

import com.swayam.wallet.common.ResourceNotFoundException;
import com.swayam.wallet.common.SortValidator;
import com.swayam.wallet.ledger.Direction;
import com.swayam.wallet.ledger.LedgerEntry;
import com.swayam.wallet.ledger.LedgerEntryResponse;
import com.swayam.wallet.ledger.LedgerRepository;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final Set<String> ACCOUNT_SORT_FIELDS = Set.of("createdAt", "ownerName", "balance");
    private static final Set<String> LEDGER_SORT_FIELDS = Set.of("createdAt", "amount", "balanceAfter");

    private final AccountRepository accountRepository;
    private final LedgerRepository ledgerRepository;

    public AccountService(AccountRepository accountRepository, LedgerRepository ledgerRepository) {
        this.accountRepository = accountRepository;
        this.ledgerRepository = ledgerRepository;
    }

    @Transactional
    public AccountResponse create(String ownerName) {
        Account account = accountRepository.save(new Account(ownerName.trim()));
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public AccountResponse get(UUID id) {
        return AccountResponse.from(findOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<AccountResponse> list(String owner, Pageable pageable) {
        SortValidator.validate(pageable, ACCOUNT_SORT_FIELDS);
        return accountRepository.findAll(AccountSpecifications.ownerNameContains(owner), pageable)
                .map(AccountResponse::from);
    }

    @Transactional
    public AccountResponse deposit(UUID id, long amount, String description) {
        Account account = accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> notFound(id));
        account.credit(amount);
        String note = (description == null || description.isBlank()) ? "Deposit" : description.trim();
        ledgerRepository.save(LedgerEntry.credit(account.getId(), null, amount, account.getBalance(), note));
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntryResponse> ledger(UUID id, Direction direction, Pageable pageable) {
        SortValidator.validate(pageable, LEDGER_SORT_FIELDS);
        if (!accountRepository.existsById(id)) {
            throw notFound(id);
        }
        Page<LedgerEntry> entries = (direction == null)
                ? ledgerRepository.findByAccountId(id, pageable)
                : ledgerRepository.findByAccountIdAndDirection(id, direction, pageable);
        return entries.map(LedgerEntryResponse::from);
    }

    private Account findOrThrow(UUID id) {
        return accountRepository.findById(id).orElseThrow(() -> notFound(id));
    }

    private static ResourceNotFoundException notFound(UUID id) {
        return new ResourceNotFoundException("Account " + id + " not found");
    }
}
