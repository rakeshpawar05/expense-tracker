package com.project.expenseTracker.controller;

import com.project.expenseTracker.dto.*;
import com.project.expenseTracker.service.CreditCardService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/credit-cards")
@RequiredArgsConstructor
public class CreditCardController {

    private final CreditCardService creditCardService;

    @GetMapping
    public CreditCardOverviewResponseDto getCardsOverview(@RequestParam("userId") Long userId) {
        return creditCardService.getCardsOverview(userId);
    }

    @PostMapping
    public CreditCardSummaryDto createCard(@Valid @RequestBody CreditCardDto cardDto) {
        return creditCardService.createCard(cardDto);
    }

    @PutMapping("/{cardId}")
    public CreditCardSummaryDto updateCard(
            @PathVariable("cardId") Long cardId,
            @Valid @RequestBody CreditCardDto cardDto) {
        return creditCardService.updateCard(cardId, cardDto);
    }

    @DeleteMapping("/{cardId}")
    public ResponseEntity<Map<String, String>> deleteCard(@PathVariable("cardId") Long cardId) {
        creditCardService.deleteCard(cardId);
        return ResponseEntity.ok(Map.of("message", "Credit card removed"));
    }

    @GetMapping("/payments")
    public List<CreditCardPaymentDto> getPayments(
            @RequestParam("userId") Long userId,
            @RequestParam(name = "cardId", required = false) Long cardId) {
        return creditCardService.getPayments(userId, cardId);
    }

    @PostMapping("/{cardId}/payments")
    public CreditCardPaymentDto recordPayment(
            @PathVariable("cardId") Long cardId,
            @RequestParam("userId") Long userId,
            @Valid @RequestBody RecordCardPaymentRequest request) {
        return creditCardService.recordPayment(userId, cardId, request);
    }

    @DeleteMapping("/payments/{paymentId}")
    public ResponseEntity<Map<String, String>> deletePayment(@PathVariable("paymentId") Long paymentId) {
        creditCardService.deletePayment(paymentId);
        return ResponseEntity.ok(Map.of("message", "Bill payment removed"));
    }
}
