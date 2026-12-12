package com.tripsync.settlement.controller;

import com.tripsync.settlement.dto.CreateSettlementRequest;
import com.tripsync.settlement.dto.SettlementResponse;
import com.tripsync.settlement.service.SettlementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/trips/{tripId}/settlements")
public class SettlementController {
    private final SettlementService settlementService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementResponse createSettlement(@PathVariable Long tripId,
                                               @Valid @RequestBody CreateSettlementRequest request,
                                               Authentication authentication){
        return settlementService.createSettlement(tripId, authentication.getName(), request);
    }

    @GetMapping
    public List<SettlementResponse> listSettlements(@PathVariable Long tripId, Authentication authentication){
        return settlementService.listSettlements(tripId, authentication.getName());
    }

    @DeleteMapping("/{settlementId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSettlement(@PathVariable Long tripId, @PathVariable Long settlementId,
                                 Authentication authentication){
        settlementService.deleteSettlement(tripId, settlementId, authentication.getName());
    }
}
