package com.wallet.service;

import com.wallet.config.RetryConfig;
import com.wallet.dto.OperationType;
import com.wallet.dto.WalletOperationRequest;
import com.wallet.dto.WalletResponse;
import com.wallet.entity.Wallet;
import com.wallet.entity.WalletTransaction;
import com.wallet.exception.InsufficientFundsException;
import com.wallet.exception.WalletNotFoundException;
import com.wallet.repository.WalletRepository;
import com.wallet.repository.WalletTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class WalletService {

    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final RetryConfig retryConfig;

    public WalletService(WalletRepository walletRepository,
                         WalletTransactionRepository transactionRepository,
                         RetryConfig retryConfig) {
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.retryConfig = retryConfig;
    }


    public WalletResponse processOperation(WalletOperationRequest request) {
        int attempt = 0;
        long delay = retryConfig.getInitialDelayMs();

        while (true) {
            try {
                return executeOperation(request);
            } catch (ObjectOptimisticLockingFailureException ex) {
                attempt++;
                if (attempt >= retryConfig.getMaxAttempts()) {
                    log.error("Optimistic lock exhausted after {} attempts for wallet {}",
                            attempt, request.getWalletId());
                    // As a last resort, fall back to pessimistic locking to guarantee processing
                    return executeOperationWithPessimisticLock(request);
                }
                log.debug("Optimistic lock conflict on wallet {}, retry {}/{}",
                        request.getWalletId(), attempt, retryConfig.getMaxAttempts());
                sleep(delay);
                // Exponential backoff with jitter, capped at maxDelayMs
                delay = Math.min((long) (delay * 1.5 + Math.random() * delay), retryConfig.getMaxDelayMs());
            }
        }
    }

    @Transactional
    public WalletResponse getBalance(UUID walletId) {
        Wallet wallet = walletRepository.findById(walletId)
                .orElseThrow(() -> new WalletNotFoundException(walletId));
        return toResponse(wallet);
    }

    //helpers


    @Transactional
    protected WalletResponse executeOperation(WalletOperationRequest request) {
        Wallet wallet = walletRepository.findById(request.getWalletId())
                .orElseThrow(() -> new WalletNotFoundException(request.getWalletId()));

        return applyOperation(wallet, request);
    }


    @Transactional
    protected WalletResponse executeOperationWithPessimisticLock(WalletOperationRequest request) {
        Wallet wallet = walletRepository.findByIdWithLock(request.getWalletId())
                .orElseThrow(() -> new WalletNotFoundException(request.getWalletId()));

        return applyOperation(wallet, request);
    }

    private WalletResponse applyOperation(Wallet wallet, WalletOperationRequest request) {
        BigDecimal balanceBefore = wallet.getBalance();
        BigDecimal newBalance;

        if (request.getOperationType() == OperationType.DEPOSIT) {
            newBalance = balanceBefore.add(request.getAmount());
        } else {
            if (balanceBefore.compareTo(request.getAmount()) < 0) {
                throw new InsufficientFundsException(wallet.getId(), balanceBefore, request.getAmount());
            }
            newBalance = balanceBefore.subtract(request.getAmount());
        }

        wallet.setBalance(newBalance);
        Wallet saved = walletRepository.save(wallet);

        // Audit trail
        WalletTransaction tx = WalletTransaction.builder()
                .id(UUID.randomUUID())
                .wallet(saved)
                .operationType(request.getOperationType())
                .amount(request.getAmount())
                .balanceBefore(balanceBefore)
                .balanceAfter(newBalance)
                .build();
        transactionRepository.save(tx);

        return toResponse(saved);
    }

    private WalletResponse toResponse(Wallet wallet) {
        return WalletResponse.builder()
                .id(wallet.getId())
                .balance(wallet.getBalance())
                .updatedAt(wallet.getUpdatedAt())
                .build();
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
