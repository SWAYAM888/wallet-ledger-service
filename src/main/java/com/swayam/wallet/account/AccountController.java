package com.swayam.wallet.account;

import com.swayam.wallet.common.PageResponse;
import com.swayam.wallet.ledger.Direction;
import com.swayam.wallet.ledger.LedgerEntryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Create wallets, deposit funds and read the ledger")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @Operation(summary = "Create an account with a zero balance")
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse created = accountService.create(request.ownerName());
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + created.id())).body(created);
    }

    @GetMapping
    @Operation(summary = "List accounts with pagination, sorting and an optional owner-name filter")
    public PageResponse<AccountResponse> list(
            @RequestParam(required = false) String owner,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return PageResponse.from(accountService.list(owner, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one account")
    public AccountResponse get(@PathVariable UUID id) {
        return accountService.get(id);
    }

    @PostMapping("/{id}/deposit")
    @Operation(summary = "Deposit funds (amount in minor units)")
    public AccountResponse deposit(@PathVariable UUID id, @Valid @RequestBody DepositRequest request) {
        return accountService.deposit(id, request.amount(), request.description());
    }

    @GetMapping("/{id}/ledger")
    @Operation(summary = "Read the account ledger, newest first, optionally filtered by direction")
    public PageResponse<LedgerEntryResponse> ledger(
            @PathVariable UUID id,
            @RequestParam(required = false) Direction direction,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return PageResponse.from(accountService.ledger(id, direction, pageable));
    }
}
