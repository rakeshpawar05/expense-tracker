package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.AuthRequest;
import com.project.expenseTracker.dto.ChangeEmailRequest;
import com.project.expenseTracker.dto.UpdatePasswordRequest;
import com.project.expenseTracker.dto.UpdateProfileRequest;
import com.project.expenseTracker.dto.UserDomainDto;
import com.project.expenseTracker.dto.UserDto;
import com.project.expenseTracker.dto.UserProfileDto;
import com.project.expenseTracker.dto.UserResponseDto;
import com.project.expenseTracker.dto.VerifyEmailOtpRequest;
import com.project.expenseTracker.dto.VerifyEmailResponse;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.enums.OtpPurpose;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.MonthRepository;
import com.project.expenseTracker.repository.SubscriptionRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.JwtService;
import com.project.expenseTracker.security.SecurityUtils;
import com.project.expenseTracker.security.UserInfoDetails;
import jakarta.transaction.Transactional;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Optional;

@Service
public class UserService implements UserDetailsService {

    @Autowired
    private UserRepository repository;

    @Autowired
    private ModelMapper modelMapper;

    @Autowired
    @Lazy
    private SecurityUtils securityUtils;

    @Autowired
    @Lazy
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MonthRepository monthRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    @Lazy
    private OtpService otpService;

    @Autowired
    private JwtService jwtService;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String normalized = username != null ? username.trim() : "";
        User user = repository.findByEmailIgnoreCase(normalized)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
        return new UserInfoDetails(user.getId(), user.getEmail(), user.getPassword(), user.isAccountEnabled());
    }

    @Transactional
    public String addUser(UserDto userDto) {
        String normalizedEmail = userDto.getEmail().trim().toLowerCase();
        Optional<User> optionalUser = repository.findByEmailIgnoreCase(normalizedEmail);
        if (optionalUser.isPresent()) {
            User existing = optionalUser.get();
            if (existing.isAccountEnabled()) {
                throw new DuplicateResourceException("User already registered");
            }
            // Account was started earlier but never OTP-verified; refresh details and resend OTP
            existing.setName(userDto.getName().trim());
            existing.setEmail(normalizedEmail);
            existing.setPassword(userDto.getPassword());
            existing.setEmailVerified(false);
            existing.setAccountEnabled(false);
            User saved = repository.save(existing);
            otpService.sendOtp(normalizedEmail, saved.getName(), saved, OtpPurpose.REGISTER_VERIFY);
            return "Verification OTP sent to " + normalizedEmail;
        }

        User user = User.builder()
                .name(userDto.getName().trim())
                .email(normalizedEmail)
                .password(userDto.getPassword())
                .emailVerified(false)
                .accountEnabled(false)
                .build();
        User saved = repository.save(user);
        otpService.sendOtp(normalizedEmail, saved.getName(), saved, OtpPurpose.REGISTER_VERIFY);
        return "Verification OTP sent to " + normalizedEmail;
    }

    @Transactional
    public void verifyRegistrationOtp(String email, String otp) {
        String normalizedEmail = email.trim().toLowerCase();
        User user = repository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        otpService.verifyOtp(normalizedEmail, otp, OtpPurpose.REGISTER_VERIFY);
        user.setEmailVerified(true);
        user.setAccountEnabled(true);
        repository.save(user);
    }

    @Transactional
    public void resendRegistrationOtp(String email) {
        String normalizedEmail = email.trim().toLowerCase();
        User user = repository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ResourceNotFoundException("No account found for this email"));
        if (user.isAccountEnabled() && user.isEmailVerified()) {
            throw new InvalidRequestException("Email is already verified. Please sign in.");
        }
        otpService.sendOtp(normalizedEmail, user.getName(), user, OtpPurpose.REGISTER_VERIFY);
    }

    @Transactional
    public void forgotPassword(String email) {
        String normalizedEmail = email.trim().toLowerCase();
        Optional<User> userOpt = repository.findByEmailIgnoreCase(normalizedEmail);
        if (userOpt.isEmpty()) {
            return; // Avoid leaking whether email exists
        }
        User user = userOpt.get();
        otpService.sendOtp(user.getEmail(), user.getName(), user, OtpPurpose.PASSWORD_RESET);
    }

    @Transactional
    public void resetPassword(String email, String otp, String newPassword) {
        String normalizedEmail = email.trim().toLowerCase();
        User user = repository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new InvalidRequestException("Invalid reset request"));
        otpService.verifyOtp(normalizedEmail, otp, OtpPurpose.PASSWORD_RESET);
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setEmailVerified(true);
        user.setAccountEnabled(true);
        repository.save(user);
    }

    public UserResponseDto getUserResponse(AuthRequest authRequest, String token){
        Optional<User> userDetail = repository.findByEmailIgnoreCase(authRequest.getUserName().trim());

        // Converting UserInfo to UserDetails
        if(userDetail.isEmpty()){
            throw new UsernameNotFoundException("User not found: " + authRequest.getUserName());
        }

        return UserResponseDto.builder()
                .name(userDetail.get().getName())
                .email(userDetail.get().getEmail())
                .userId(userDetail.get().getId())
                .token(token)
                .build();
    }

    public UserProfileDto getUserProfile(Long userId) {
        securityUtils.verifyUserAccess(userId);
        User user = repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return buildProfileDto(user);
    }

    public UserProfileDto updateProfile(Long userId, UpdateProfileRequest request) {
        securityUtils.verifyUserAccess(userId);
        User user = repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setName(request.getName().trim());
        if (request.getBudgetAlertsEnabled() != null) {
            user.setBudgetAlertsEnabled(request.getBudgetAlertsEnabled());
        }
        if (request.getSubscriptionRemindersEnabled() != null) {
            user.setSubscriptionRemindersEnabled(request.getSubscriptionRemindersEnabled());
        }
        User saved = repository.save(user);
        return buildProfileDto(saved);
    }

    public void updatePassword(Long userId, UpdatePasswordRequest request) {
        securityUtils.verifyUserAccess(userId);
        User user = repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new InvalidRequestException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.getNewPassword(), user.getPassword())) {
            throw new InvalidRequestException("New password must be different from your current password");
        }
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        repository.save(user);
    }

    @Transactional
    public void sendProfileEmailVerification(Long userId) {
        securityUtils.verifyUserAccess(userId);
        User user = repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.isEmailVerified()) {
            throw new InvalidRequestException("Your email address is already verified.");
        }
        otpService.sendOtp(user.getEmail(), user.getName(), user, OtpPurpose.EMAIL_VERIFY);
    }

    @Transactional
    public void requestEmailChange(Long userId, ChangeEmailRequest request) {
        securityUtils.verifyUserAccess(userId);
        User user = repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new InvalidRequestException("Current password is incorrect");
        }
        String newEmail = request.getNewEmail().trim().toLowerCase();
        if (newEmail.equalsIgnoreCase(user.getEmail())) {
            throw new InvalidRequestException("New email must be different from your current email");
        }
        Optional<User> existing = repository.findByEmailIgnoreCase(newEmail);
        if (existing.isPresent() && !existing.get().getId().equals(userId) && existing.get().isAccountEnabled()) {
            throw new DuplicateResourceException("This email is already associated with another account");
        }
        otpService.sendOtp(newEmail, user.getName(), user, OtpPurpose.EMAIL_CHANGE);
    }

    @Transactional
    public VerifyEmailResponse verifyProfileEmailOtp(Long userId, VerifyEmailOtpRequest request) {
        securityUtils.verifyUserAccess(userId);
        User user = repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        String targetEmail = request.getEmail().trim().toLowerCase();
        boolean isCurrentEmail = targetEmail.equalsIgnoreCase(user.getEmail());
        OtpPurpose purpose = isCurrentEmail ? OtpPurpose.EMAIL_VERIFY : OtpPurpose.EMAIL_CHANGE;

        if (!isCurrentEmail) {
            Optional<User> existing = repository.findByEmailIgnoreCase(targetEmail);
            if (existing.isPresent() && !existing.get().getId().equals(userId) && existing.get().isAccountEnabled()) {
                throw new DuplicateResourceException("This email is already associated with another account");
            }
        }

        otpService.verifyOtp(targetEmail, request.getOtp(), purpose);
        user.setEmail(targetEmail);
        user.setEmailVerified(true);
        user.setAccountEnabled(true);
        User saved = repository.save(user);

        String freshToken = jwtService.generateToken(saved.getEmail());
        return VerifyEmailResponse.builder()
                .profile(buildProfileDto(saved))
                .token(freshToken)
                .message(isCurrentEmail ? "Email verified successfully" : "Email updated and verified successfully")
                .build();
    }

    private UserProfileDto buildProfileDto(User user) {
        Long uid = user.getId();
        return UserProfileDto.builder()
                .userId(uid)
                .name(user.getName())
                .email(user.getEmail())
                .emailVerified(user.isEmailVerified())
                .budgetAlertsEnabled(user.isBudgetAlertsEnabled())
                .subscriptionRemindersEnabled(user.isSubscriptionRemindersEnabled())
                .totalMonths(monthRepository.countByUserId(uid))
                .totalExpenses(expenseRepository.countByUserId(uid))
                .totalSubscriptions(subscriptionRepository.countByUserId(uid))
                .build();
    }

    public UserDomainDto getUserInfo(Long id){
        securityUtils.verifyUserAccess(id);
        User user = repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return mapEntityToDto(user);
    }

    public static UserDomainDto mapEntityToDto(User user){
        return UserDomainDto.builder()
                .id(user.getId())
                .name(user.getName())
                .months(user.getMonths() != null ? user.getMonths().stream().map(MonthService::mapEntityToDto).toList() : Collections.emptyList())
                .categories(user.getCategories() != null ? user.getCategories().stream().map(CategoryService::mapEntityToDto).toList() : Collections.emptyList())
                .expenses(user.getExpenses() != null ? user.getExpenses().stream().map(ExpenseService::mapEntityToDTo).toList() : Collections.emptyList())
                .savings(user.getSavings() != null ? user.getSavings().stream().map(SavingService::mapEntityToDTo).toList() : Collections.emptyList())
                .build();
    }
}
