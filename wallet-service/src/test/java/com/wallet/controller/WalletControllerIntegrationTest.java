package com.wallet.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.dto.OperationType;
import com.wallet.dto.WalletOperationRequest;
import com.wallet.entity.Wallet;
import com.wallet.integration.BaseIntegrationTest;
import com.wallet.repository.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("WalletController Integration Tests")
class WalletControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private UUID walletId;

    @BeforeEach
    void setUp() {
        walletRepository.deleteAll();
        walletId = UUID.randomUUID();
        Wallet wallet = Wallet.builder()
                .id(walletId)
                .balance(new BigDecimal("1000.00"))
                .build();
        walletRepository.save(wallet);
    }

    // ── GET balance ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("GET /api/v1/wallets/{id} - returns 200 with balance")
    void getBalance_existingWallet_returns200() {
        ResponseEntity<Map> response = restTemplate.getForEntity(
                "/api/v1/wallets/" + walletId, Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKey("id");
        assertThat(response.getBody()).containsKey("balance");
        assertThat(response.getBody().get("id").toString()).isEqualTo(walletId.toString());
    }

    @Test
    @DisplayName("GET /api/v1/wallets/{id} - returns 404 for unknown wallet")
    void getBalance_unknownWallet_returns404() {
        ResponseEntity<Map> response = restTemplate.getForEntity(
                "/api/v1/wallets/" + UUID.randomUUID(), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsKey("message");
        assertThat(response.getBody().get("status")).isEqualTo(404);
    }

    // ── POST deposit ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/v1/wallet - DEPOSIT increases balance")
    void deposit_validRequest_increasesBalance() {
        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.DEPOSIT, new BigDecimal("500.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Balance 1000 + 500 = 1500
        assertThat(response.getBody().get("balance").toString()).isEqualTo("1500.00");
    }

    // ── POST withdraw ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/v1/wallet - WITHDRAW decreases balance")
    void withdraw_sufficientFunds_decreasesBalance() {
        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.WITHDRAW, new BigDecimal("300.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("balance").toString()).isEqualTo("700.00");
    }

    @Test
    @DisplayName("POST /api/v1/wallet - WITHDRAW returns 422 on insufficient funds")
    void withdraw_insufficientFunds_returns422() {
        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.WITHDRAW, new BigDecimal("9999.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody().get("status")).isEqualTo(422);
        assertThat(response.getBody().get("message").toString()).contains("Insufficient funds");
    }

    @Test
    @DisplayName("POST /api/v1/wallet - returns 404 when wallet does not exist")
    void operation_unknownWallet_returns404() {
        WalletOperationRequest request = new WalletOperationRequest(
                UUID.randomUUID(), OperationType.DEPOSIT, new BigDecimal("100.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().get("status")).isEqualTo(404);
    }

    // ── Validation ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/v1/wallet - returns 400 when walletId is null")
    void operation_nullWalletId_returns400() {
        WalletOperationRequest request = new WalletOperationRequest(
                null, OperationType.DEPOSIT, new BigDecimal("100.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("status")).isEqualTo(400);
    }

    @Test
    @DisplayName("POST /api/v1/wallet - returns 400 when amount is zero")
    void operation_zeroAmount_returns400() {
        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.DEPOSIT, BigDecimal.ZERO);

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("status")).isEqualTo(400);
    }

    @Test
    @DisplayName("POST /api/v1/wallet - returns 400 when amount is negative")
    void operation_negativeAmount_returns400() {
        WalletOperationRequest request = new WalletOperationRequest(
                walletId, OperationType.DEPOSIT, new BigDecimal("-50.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("POST /api/v1/wallet - returns 400 for malformed JSON")
    void operation_malformedJson_returns400() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> entity = new HttpEntity<>("{invalid-json}", headers);

        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/wallet", HttpMethod.POST, entity, Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("status")).isEqualTo(400);
    }

    @Test
    @DisplayName("POST /api/v1/wallet - returns 400 for invalid operationType")
    void operation_invalidOperationType_returns400() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = String.format(
                "{\"walletId\":\"%s\",\"operationType\":\"INVALID\",\"amount\":100}", walletId);
        HttpEntity<String> entity = new HttpEntity<>(body, headers);

        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/wallet", HttpMethod.POST, entity, Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("POST /api/v1/wallet - returns 400 when operationType is missing")
    void operation_missingOperationType_returns400() {
        WalletOperationRequest request = new WalletOperationRequest(
                walletId, null, new BigDecimal("100.00"));

        ResponseEntity<Map> response = post("/api/v1/wallet", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ── Concurrency ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Concurrent deposits are all applied correctly")
    void concurrentDeposits_allApplied() throws InterruptedException {
        int threads = 20;
        BigDecimal depositAmount = new BigDecimal("10.00");

        Thread[] workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            workers[i] = new Thread(() -> {
                WalletOperationRequest req = new WalletOperationRequest(
                        walletId, OperationType.DEPOSIT, depositAmount);
                post("/api/v1/wallet", req);
            });
        }
        for (Thread t : workers) t.start();
        for (Thread t : workers) t.join();

        Wallet wallet = walletRepository.findById(walletId).orElseThrow();
        // 1000 + 20 * 10 = 1200
        assertThat(wallet.getBalance()).isEqualByComparingTo(new BigDecimal("1200.00"));
    }

    @Test
    @DisplayName("Concurrent withdrawals stop at zero — no negative balance")
    void concurrentWithdrawals_neverNegative() throws InterruptedException {
        int threads = 20;
        BigDecimal withdrawAmount = new BigDecimal("100.00"); // 20 * 100 = 2000 > 1000

        Thread[] workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            workers[i] = new Thread(() -> {
                WalletOperationRequest req = new WalletOperationRequest(
                        walletId, OperationType.WITHDRAW, withdrawAmount);
                post("/api/v1/wallet", req);
            });
        }
        for (Thread t : workers) t.start();
        for (Thread t : workers) t.join();

        Wallet wallet = walletRepository.findById(walletId).orElseThrow();
        assertThat(wallet.getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
    }



    private ResponseEntity<Map> post(String url, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        return restTemplate.exchange(url, HttpMethod.POST, entity, Map.class);
    }
}
