package com.swayam.wallet.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swayam.wallet.common.InsufficientFundsException;
import org.junit.jupiter.api.Test;

class AccountTest {

    @Test
    void newAccountStartsWithZeroBalance() {
        assertThat(new Account("Alice").getBalance()).isZero();
    }

    @Test
    void creditAndDebitUpdateTheBalance() {
        Account account = new Account("Alice");
        account.credit(1_000);
        account.debit(400);
        assertThat(account.getBalance()).isEqualTo(600);
    }

    @Test
    void debitBeyondBalanceIsRejectedAndLeavesBalanceUntouched() {
        Account account = new Account("Alice");
        account.credit(100);
        assertThatThrownBy(() -> account.debit(101)).isInstanceOf(InsufficientFundsException.class);
        assertThat(account.getBalance()).isEqualTo(100);
    }

    @Test
    void nonPositiveAmountsAreRejected() {
        Account account = new Account("Alice");
        assertThatThrownBy(() -> account.credit(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.debit(-5)).isInstanceOf(IllegalArgumentException.class);
    }
}
