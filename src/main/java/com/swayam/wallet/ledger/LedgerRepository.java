package com.swayam.wallet.ledger;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerRepository extends JpaRepository<LedgerEntry, UUID> {

    Page<LedgerEntry> findByAccountId(UUID accountId, Pageable pageable);

    Page<LedgerEntry> findByAccountIdAndDirection(UUID accountId, Direction direction, Pageable pageable);

    /** Total amount for one account and direction; used to reconcile balances against the ledger. */
    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e "
            + "where e.accountId = :accountId and e.direction = :direction")
    long sumAmount(@Param("accountId") UUID accountId, @Param("direction") Direction direction);
}
