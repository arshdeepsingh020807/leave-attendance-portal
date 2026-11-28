package com.leavedesk.leave.balance;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.leave.balance.BalanceDtos.AdjustmentRequest;
import com.leavedesk.leave.balance.BalanceDtos.BalanceResponse;
import com.leavedesk.leave.balance.BalanceDtos.LedgerEntry;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/leave-balances")
class BalanceController {

    private final BalanceService service;

    BalanceController(BalanceService service) {
        this.service = service;
    }

    @GetMapping("/me")
    List<BalanceResponse> mine(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) Integer year) {
        return service.balances(user, user.employeeId(), year);
    }

    @GetMapping
    List<BalanceResponse> ofEmployee(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam long employeeId,
            @RequestParam(required = false) Integer year) {
        return service.balances(user, employeeId, year);
    }

    @GetMapping("/{balanceId}/ledger")
    List<LedgerEntry> ledger(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long balanceId) {
        return service.ledger(user, balanceId);
    }

    @PostMapping("/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BALANCE_ADJUST')")
    BalanceResponse adjust(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody AdjustmentRequest body) {
        return service.adjust(user, body);
    }
}
