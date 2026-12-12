package com.tripsync.invitation.controller;

import com.tripsync.invitation.dto.InvitationResponse;
import com.tripsync.invitation.dto.InviteMemberRequest;
import com.tripsync.invitation.service.TripInvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Trip-scoped invitation endpoints (owner actions, plus the original token routes). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/trips/{tripId}/invitations")
public class TripInvitationController {
    private final TripInvitationService tripInvitationService;

    //create invitation and send email
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse inviteMember(@PathVariable Long tripId,
                                           @Valid @RequestBody InviteMemberRequest request, Authentication authentication){
        return tripInvitationService.inviteMember(tripId,request,getAuthenticationEmail(authentication));
    }

    @GetMapping
    public List<InvitationResponse> listTripInvitations(@PathVariable Long tripId, Authentication authentication){
        return tripInvitationService.getTripInvitations(tripId, getAuthenticationEmail(authentication));
    }

    @DeleteMapping("/{invitationId}")
    public InvitationResponse cancelInvitation(@PathVariable Long tripId, @PathVariable Long invitationId,
                                               Authentication authentication){
        return tripInvitationService.cancelInvitation(tripId, invitationId, getAuthenticationEmail(authentication));
    }

    //Accept invitation
    @PostMapping("/accept")
    public InvitationResponse acceptInvitation(@PathVariable Long tripId, @RequestParam String token,Authentication authentication){
        return tripInvitationService.acceptInvitation(token,getAuthenticationEmail(authentication), tripId);
    }

    //reject invitation
    @PostMapping("/reject")
    public InvitationResponse rejectInvitation(@PathVariable Long tripId,@RequestParam String token,Authentication authentication){
        return tripInvitationService.rejectInvitation(token,getAuthenticationEmail(authentication), tripId);
    }

    static String getAuthenticationEmail(Authentication authentication){
        if (authentication==null||!authentication.isAuthenticated()){
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Authentication is required");
        }
        return authentication.getName();
    }
}
