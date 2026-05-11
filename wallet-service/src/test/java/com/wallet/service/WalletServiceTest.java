package com.wallet.service;

import com.wallet.config.RetryConfig;
import com.wallet.dto.OperationType;
import com.wallet.dto.WalletOperationRequest;
import com.wallet.dto.WalletResponse;
import com.wallet.entity.Wallet;
import com.wallet.exception.InsufficientFundsException;
import com.wallet.exception.WalletNotFoundException;
import com.wallet.repository.WalletRepository;
import com.wallet.repository.WalletTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("WalletService Unit Tests")
class WalletServiceTest {

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private WalletTransactionRepository transactionRepository;

    private WalletService walletService;

    private UUID walletId;
    private Wallet wallet;

    @BeforeEach
    void setUp() {
        RetryConfig retryConfig = new RetryConfig();
        retryConfig.setMaxAttempts(3);
        retryConfig.setInitialDelayMs(1);
        retryConfig.setMaxDelayMs(5);

        walletService = new WalletService(walletRepository, transactionRepository, retryConfig);

        walletId = UUID.randomUUID();
        wallet = Wallet.builder()
                .id(walletId)
                .balance(new BigDecimal("500.00"))
                .version(0L)
                .build();
    }

    @Test
    @DisplayName("getBalance returns wallet response for existing wallet")
    void getBalance_existingWallet_returnsResponse() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));

        WalletResponse response = walletService.getBalance(walletId);

        assertThat(response.getId()).isEqualTo(walletId);
        assertThat(response.getBalance()).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    @DisplayName("getBalance throws WalletNotFoundException for unknown wallet")
    void getBalance_unknownWallet_throwsNotFound() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> walletService.getBalance(walletId))
                .isInstanceOf(WalletNotFoundException.class)
                .hasMessageContaining(walletId.toString());
    }

    @Test
    @DisplayName("executeOperation DEPOSIT adds amount to balance")
    void executeOperation_deposit_addsAmount() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));
        when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.DEPOSIT, new BigDecimal("200.00"));

        WalletResponse response = walletService.executeOperation(request);

        assertThat(response.getBalance()).isEqualByComparingTo(new BigDecimal("700.00"));
        verify(transactionRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("executeOperation WITHDRAW subtracts amount from balance")
    void executeOperation_withdraw_subtractsAmount() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));
        when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.WITHDRAW, new BigDecimal("100.00"));

        WalletResponse response = walletService.executeOperation(request);

        assertThat(response.getBalance()).isEqualByComparingTo(new BigDecimal("400.00"));
    }

    @Test
    @DisplayName("executeOperation throws InsufficientFundsException when balance is too low")
    void executeOperation_insufficientFunds_throws() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));

        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.WITHDRAW, new BigDecimal("9999.00"));

        assertThatThrownBy(() -> walletService.executeOperation(request))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessageContaining("Insufficient funds");
    }

    @Test
    @DisplayName("processOperation retries on optimistic lock conflict then falls back to pessimistic lock")
    void processOperation_optimisticConflict_retriesThenFallsBack() {
        // Simulate optimistic lock failure on every attempt
        when(walletRepository.findById(walletId))
                .thenThrow(new ObjectOptimisticLockingFailureException(Wallet.class, walletId));

        // On pessimistic fallback, return the wallet normally
        when(walletRepository.findByIdWithLock(walletId)).thenReturn(Optional.of(wallet));
        when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.DEPOSIT, new BigDecimal("50.00"));

        WalletResponse response = walletService.processOperation(request);

        // Should eventually succeed via pessimistic lock
        assertThat(response.getBalance()).isEqualByComparingTo(new BigDecimal("550.00"));
        verify(walletRepository).findByIdWithLock(walletId);
    }
}
