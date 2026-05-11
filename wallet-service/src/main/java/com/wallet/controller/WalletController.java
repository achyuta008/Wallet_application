package com.wallet.controller;

import com.wallet.dto.WalletOperationRequest;
import com.wallet.dto.WalletResponse;
import com.wallet.service.WalletService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class WalletController {

    private final WalletService  walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    //handles both  DEPOSIT and WITHDRAW operations
    @PostMapping("/wallet")
    public ResponseEntity<WalletResponse> processOperation(
            @Valid @RequestBody WalletOperationRequest request) {
        WalletResponse response = walletService.processOperation(request);
        return ResponseEntity.ok(response);
    }

    // GET for fetching balance
    @GetMapping("/wallets/{walletId}")
    public ResponseEntity<WalletResponse> getBalance(@PathVariable UUID walletId) {
        WalletResponse response = walletService.getBalance(walletId);
        return ResponseEntity.ok(response);
    }
}
