package com.project.expenseTracker.controller;

import com.project.expenseTracker.dto.AuthRequest;
import com.project.expenseTracker.dto.ChangeEmailRequest;
import com.project.expenseTracker.dto.EmailRequest;
import com.project.expenseTracker.dto.ResetPasswordRequest;
import com.project.expenseTracker.dto.UpdatePasswordRequest;
import com.project.expenseTracker.dto.UpdateProfileRequest;
import com.project.expenseTracker.dto.UserDomainDto;
import com.project.expenseTracker.dto.UserDto;
import com.project.expenseTracker.dto.UserProfileDto;
import com.project.expenseTracker.dto.UserResponseDto;
import com.project.expenseTracker.dto.VerifyEmailOtpRequest;
import com.project.expenseTracker.dto.VerifyEmailResponse;
import com.project.expenseTracker.security.JwtService;
import com.project.expenseTracker.service.UserService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api")
@AllArgsConstructor
public class UserController {

    private UserService userService;
    private JwtService jwtService;
    private AuthenticationManager authenticationManager;
    private PasswordEncoder encoder;

    @PostMapping("/auth/register")
    public ResponseEntity<Map<String, Object>> addNewUser(@Valid @RequestBody UserDto userDto) {
        userDto.setPassword(encoder.encode(userDto.getPassword()));
        String message = userService.addUser(userDto);
        return ResponseEntity.ok(Map.of(
                "message", message,
                "email", userDto.getEmail().trim().toLowerCase(),
                "requiresVerification", true
        ));
    }

    @PostMapping("/auth/verify-email")
    public ResponseEntity<Map<String, String>> verifyRegistrationEmail(@Valid @RequestBody VerifyEmailOtpRequest request) {
        userService.verifyRegistrationOtp(request.getEmail(), request.getOtp());
        return ResponseEntity.ok(Map.of("message", "Email verified successfully. You can now sign in."));
    }

    @PostMapping("/auth/resend-verification")
    public ResponseEntity<Map<String, String>> resendVerification(@Valid @RequestBody EmailRequest request) {
        userService.resendRegistrationOtp(request.getEmail());
        return ResponseEntity.ok(Map.of("message", "Verification OTP sent to your email."));
    }

    @PostMapping("/auth/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody EmailRequest request) {
        userService.forgotPassword(request.getEmail());
        return ResponseEntity.ok(Map.of(
                "message", "If an account exists for that email, a 6-digit password reset OTP has been sent."
        ));
    }

    @PostMapping("/auth/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(request.getEmail(), request.getOtp(), request.getNewPassword());
        return ResponseEntity.ok(Map.of("message", "Password reset successfully. You can now sign in."));
    }

    @PostMapping("/auth/login")
    public UserResponseDto authenticateAndGetToken(@Valid @RequestBody AuthRequest authRequest) {
        String normalizedUserName = authRequest.getUserName().trim();
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedUserName, authRequest.getPassword())
        );
        if (!authentication.isAuthenticated()) {
            throw new UsernameNotFoundException("Invalid user request!");
        }
        String token = jwtService.generateToken(normalizedUserName);
        return userService.getUserResponse(authRequest, token);
    }

    @GetMapping("/users/{userId}")
    public UserDomainDto getUserInfo(@PathVariable("userId") Long userId){
        return  userService.getUserInfo(userId);
    }

    @GetMapping("/users/{userId}/profile")
    public ResponseEntity<UserProfileDto> getUserProfile(@PathVariable("userId") Long userId) {
        return ResponseEntity.ok(userService.getUserProfile(userId));
    }

    @PutMapping("/users/{userId}/profile")
    public ResponseEntity<UserProfileDto> updateProfile(
            @PathVariable("userId") Long userId,
            @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(userService.updateProfile(userId, request));
    }

    @PutMapping("/users/{userId}/password")
    public ResponseEntity<Map<String, String>> updatePassword(
            @PathVariable("userId") Long userId,
            @Valid @RequestBody UpdatePasswordRequest request) {
        userService.updatePassword(userId, request);
        return ResponseEntity.ok(Map.of("message", "Password updated successfully"));
    }

    @PostMapping("/users/{userId}/email/send-verification")
    public ResponseEntity<Map<String, String>> sendEmailVerification(@PathVariable("userId") Long userId) {
        userService.sendProfileEmailVerification(userId);
        return ResponseEntity.ok(Map.of("message", "Verification OTP sent to your email."));
    }

    @PostMapping("/users/{userId}/email/change-request")
    public ResponseEntity<Map<String, String>> requestEmailChange(
            @PathVariable("userId") Long userId,
            @Valid @RequestBody ChangeEmailRequest request) {
        userService.requestEmailChange(userId, request);
        return ResponseEntity.ok(Map.of("message", "Verification OTP sent to your new email."));
    }

    @PostMapping("/users/{userId}/email/verify")
    public ResponseEntity<VerifyEmailResponse> verifyProfileEmail(
            @PathVariable("userId") Long userId,
            @Valid @RequestBody VerifyEmailOtpRequest request) {
        return ResponseEntity.ok(userService.verifyProfileEmailOtp(userId, request));
    }

    @GetMapping("/auth/isActive")
    public boolean isUserActive(){
        log.info("getting ping.....");
        return true;
    }
}
