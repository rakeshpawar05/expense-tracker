package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.AuthRequest;
import com.project.expenseTracker.dto.UpdatePasswordRequest;
import com.project.expenseTracker.dto.UpdateProfileRequest;
import com.project.expenseTracker.dto.UserDomainDto;
import com.project.expenseTracker.dto.UserDto;
import com.project.expenseTracker.dto.UserProfileDto;
import com.project.expenseTracker.dto.UserResponseDto;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.MonthRepository;
import com.project.expenseTracker.repository.SubscriptionRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import com.project.expenseTracker.security.UserInfoDetails;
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

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = repository.findByEmail(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
        return new UserInfoDetails(user.getId(), user.getEmail(), user.getPassword());
    }

    public String addUser(UserDto userDto) {
        // Encode password before saving the user
        User user = new User();
        user.setName(userDto.getName());
        user.setEmail(userDto.getEmail());
        user.setPassword(userDto.getPassword());
//        user.setEarning(userDto.getEarning());
        Optional<User> optionalUser = repository.findByEmail(user.getEmail());
        if(optionalUser.isPresent()){
            throw new DuplicateResourceException("User already registered");
        }
//                .(
//                () -> new DuplicateResourceException("User already register")
//        );
        repository.save(user);
        return "User Added Successfully";
    }

    public UserResponseDto getUserResponse(AuthRequest authRequest, String token){
        Optional<User> userDetail = repository.findByEmail(authRequest.getUserName()); // Assuming 'email' is used as username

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

    private UserProfileDto buildProfileDto(User user) {
        Long uid = user.getId();
        return UserProfileDto.builder()
                .userId(uid)
                .name(user.getName())
                .email(user.getEmail())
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
