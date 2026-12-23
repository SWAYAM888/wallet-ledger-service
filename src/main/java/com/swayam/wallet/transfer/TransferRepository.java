package com.swayam.wallet.transfer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    long countByFromAccountId(UUID fromAccountId);
}
