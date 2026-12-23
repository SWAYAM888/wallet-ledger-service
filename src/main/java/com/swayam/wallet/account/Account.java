package com.swayam.wallet.account;

import com.swayam.wallet.common.InsufficientFundsException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A wallet. The balance is stored in minor units and can never go below zero. */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "owner_name", nullable = false, length = 100)
    private String ownerName;

    @Column(nullable = false)
    private long balance;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Account() {
        // required by JPA
    }

    public Account(String ownerName) {
        this.ownerName = ownerName;
        this.balance = 0L;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void credit(long amount) {
        requirePositive(amount);
        this.balance = Math.addExact(this.balance, amount);
        this.updatedAt = Instant.now();
    }

    public void debit(long amount) {
        requirePositive(amount);
        if (this.balance < amount) {
            throw new InsufficientFundsException(id, amount, balance);
        }
        this.balance -= amount;
        this.updatedAt = Instant.now();
    }

    private static void requirePositive(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
    }

    public UUID getId() {
        return id;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public long getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
