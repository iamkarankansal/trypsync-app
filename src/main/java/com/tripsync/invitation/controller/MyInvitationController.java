package com.tripsync.invitation.controller;

import com.tripsync.invitation.dto.InvitationResponse;
import com.tripsync.invitation.service.TripInvitationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.tripsync.invitation.controller.TripInvitationController.getAuthenticationEmail;

/** Invitee-side endpoints that do not need the trip id (the email link only carries the token). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/invitations")
public class MyInvitationController {
    private final TripInvitationService tripInvitationService;

    @GetMapping("/me")
    public List<InvitationResponse> myPendingInvitations(Authentication authentication){
        return tripInvitationService.getMyPendingInvitations(getAuthenticationEmail(authentication));
    }

    @PostMapping("/accept")
    public InvitationResponse acceptByToken(@RequestParam String token, Authentication authentication){
        return tripInvitationService.acceptInvitation(token, getAuthenticationEmail(authentication), null);
    }

    @PostMapping("/reject")
    public InvitationResponse rejectByToken(@RequestParam String token, Authentication authentication){
        return tripInvitationService.rejectInvitation(token, getAuthenticationEmail(authentication), null);
    }

    @PostMapping("/{invitationId}/accept")
    public InvitationResponse acceptById(@PathVariable Long invitationId, Authentication authentication){
        return tripInvitationService.acceptInvitationById(invitationId, getAuthenticationEmail(authentication));
    }

    @PostMapping("/{invitationId}/reject")
    public InvitationResponse rejectById(@PathVariable Long invitationId, Authentication authentication){
        return tripInvitationService.rejectInvitationById(invitationId, getAuthenticationEmail(authentication));
    }
}
