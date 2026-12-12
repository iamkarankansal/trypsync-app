package com.tripsync.user.controller;

import com.tripsync.user.dto.UpdateProfileRequest;
import com.tripsync.user.dto.UserResponse;
import com.tripsync.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users/me")
public class CurrentUserController {
    private final UserService userService;

    @GetMapping
    public UserResponse me(Authentication authentication){
        return userService.getByEmail(authentication.getName());
    }

    @PatchMapping
    public UserResponse updateMe(@Valid @RequestBody UpdateProfileRequest request, Authentication authentication){
        return userService.updateProfile(authentication.getName(), request);
    }
}
