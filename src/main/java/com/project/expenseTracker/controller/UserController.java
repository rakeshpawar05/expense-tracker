package com.project.expenseTracker.controller;

import com.project.expenseTracker.dto.AuthRequest;
import com.project.expenseTracker.dto.UpdatePasswordRequest;
import com.project.expenseTracker.dto.UpdateProfileRequest;
import com.project.expenseTracker.dto.UserDomainDto;
import com.project.expenseTracker.dto.UserDto;
import com.project.expenseTracker.dto.UserProfileDto;
import com.project.expenseTracker.dto.UserResponseDto;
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
    public String addNewUser(@Valid @RequestBody UserDto userDto) {
        userDto.setPassword(encoder.encode(userDto.getPassword()));
        return userService.addUser(userDto);
    }

    @PostMapping("/auth/login")
    public UserResponseDto authenticateAndGetToken(@Valid @RequestBody AuthRequest authRequest) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(authRequest.getUserName(), authRequest.getPassword())
        );
        if (!authentication.isAuthenticated()) {
            throw new UsernameNotFoundException("Invalid user request!");
        }
        String token = jwtService.generateToken(authRequest.getUserName());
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

    @GetMapping("/auth/isActive")
    public boolean isUserActive(){
        log.info("getting ping.....");
        return true;
    }
}
