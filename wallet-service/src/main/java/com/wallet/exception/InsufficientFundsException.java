package com.wallet.exception;

import java.math.BigDecimal;
import java.util.UUID;

public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(UUID walletId, BigDecimal balance, BigDecimal requested) {
        super(String.format(
                "Insufficient funds in wallet %s: balance %.2f, requested %.2f",
                walletId, balance, requested));
    }
}
