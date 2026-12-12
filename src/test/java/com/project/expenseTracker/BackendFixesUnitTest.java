package com.project.expenseTracker;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.ChangeEmailRequest;
import com.project.expenseTracker.dto.EventDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.ExpenseSearchResponseDto;
import com.project.expenseTracker.dto.UpdatePasswordRequest;
import com.project.expenseTracker.dto.UpdateProfileRequest;
import com.project.expenseTracker.dto.UserDto;
import com.project.expenseTracker.dto.UserProfileDto;
import com.project.expenseTracker.dto.VerifyEmailOtpRequest;
import com.project.expenseTracker.dto.VerifyEmailResponse;
import com.project.expenseTracker.entity.*;
import com.project.expenseTracker.enums.OtpPurpose;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.GlobalExceptionHandler;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.repository.*;
import com.project.expenseTracker.security.JwtService;
import com.project.expenseTracker.security.SecurityUtils;
import com.project.expenseTracker.security.UserInfoDetails;
import com.project.expenseTracker.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BackendFixesUnitTest {

    @Mock private ExpenseRepository expenseRepository;
    @Mock private MonthRepository monthRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private UserRepository userRepository;
    @Mock private EventRepository eventRepository;
    @Mock private SavingRepository savingRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private OtpTokenRepository otpTokenRepository;
    @Mock private EmailService emailService;
    @Mock private OtpService otpService;
    @Mock private JwtService jwtService;
    @Mock private MonthService monthService;
    @Mock private CategoryService categoryService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void securityUtils_enforcesOwnership() {
        SecurityUtils utils = new SecurityUtils();
        UserInfoDetails principal = new UserInfoDetails(42L, "user@example.com", "pw");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        assertDoesNotThrow(() -> utils.verifyUserAccess(42L));
        assertThrows(AccessDeniedException.class, () -> utils.verifyUserAccess(99L));
    }

    @Test
    void globalExceptionHandler_mapsSecurityAndConstraintErrorsProperly() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ResponseEntity<Map<String, Object>> authRes =
                handler.handleAuthenticationException(new BadCredentialsException("Bad credentials"));
        assertEquals(HttpStatus.UNAUTHORIZED, authRes.getStatusCode());

        ResponseEntity<Map<String, Object>> deniedRes =
                handler.handleAccessDeniedException(new AccessDeniedException("Forbidden"));
        assertEquals(HttpStatus.FORBIDDEN, deniedRes.getStatusCode());

        ResponseEntity<Map<String, Object>> conflictRes =
                handler.handleDataIntegrityViolationException(new DataIntegrityViolationException("duplicate"));
        assertEquals(HttpStatus.CONFLICT, conflictRes.getStatusCode());
    }

    @Test
    void expenseService_searchExpenses_compositeCursorPreservesSameDateItems() {
        SecurityUtils utils = new SecurityUtils();
        ExpenseService service = new ExpenseService(
                expenseRepository, monthRepository, categoryRepository, userRepository,
                monthService, categoryService, eventRepository, utils
        );

        User user = User.builder().id(1L).name("Test").email("t@e.com").password("pw").build();
        Month month = Month.builder().id(10L).name("December").year(2026).yearNum(2026).monthNum(12).user(user).build();
        Expense e1 = Expense.builder().id(101L).description("Item 1").amount(100).date("2026-12-10").month(month).user(user).build();
        Expense e2 = Expense.builder().id(102L).description("Item 2").amount(200).date("2026-12-10").month(month).user(user).build();
        Expense e3 = Expense.builder().id(103L).description("Item 3").amount(300).date("2026-12-10").month(month).user(user).build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(monthService.getMonthByUserIdAndYearMonth(1L, YearMonth.of(2026, 12))).thenReturn(Optional.of(month));
        when(expenseRepository.findSearchWithFilters(1L, 10L, null, null, null, null))
                .thenReturn(List.of(e1, e2, e3));
        when(expenseRepository.countSearchResults(1L, 10L, null, null, null, null)).thenReturn(3L);

        ExpenseSearchResponseDto page1 = service.searchExpenses(
                1L, YearMonth.of(2026, 12), null, null, null, null, 2, null, "desc"
        );
        assertEquals(2, page1.getItems().size());
        assertEquals(103L, page1.getItems().get(0).getId());
        assertEquals(102L, page1.getItems().get(1).getId());
        assertTrue(page1.getHasMore());
        assertEquals("2026-12-10|102", page1.getNextCursor());

        ExpenseSearchResponseDto page2 = service.searchExpenses(
                1L, YearMonth.of(2026, 12), null, null, null, null, 2, page1.getNextCursor(), "desc"
        );
        assertEquals(1, page2.getItems().size());
        assertEquals(101L, page2.getItems().get(0).getId());
        assertFalse(page2.getHasMore());
    }

    @Test
    void expenseService_createExpense_scopesEventLookupByUser() {
        SecurityUtils utils = new SecurityUtils();
        ExpenseService service = new ExpenseService(
                expenseRepository, monthRepository, categoryRepository, userRepository,
                monthService, categoryService, eventRepository, utils
        );

        User user = User.builder().id(2L).name("U2").email("u2@e.com").password("pw").build();
        Month month = Month.builder().id(20L).name("February").year(2027).yearNum(2027).monthNum(2).user(user).build();
        Event userEvent = Event.builder().id(5L).name("Goa Trip").user(user).build();

        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(monthService.getMonthByUserIdAndYearMonth(2L, YearMonth.of(2027, 2))).thenReturn(Optional.of(month));
        when(eventRepository.findByNameIgnoreCaseAndUserId("Goa Trip", 2L)).thenReturn(Optional.of(userEvent));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> {
            Expense saved = inv.getArgument(0);
            saved.setId(500L);
            return saved;
        });

        long id = service.createExpense(ExpenseDto.builder()
                .description("Flight")
                .amount(5000)
                .date("2027-02-15")
                .eventName("Goa Trip")
                .userId(2L)
                .build());

        assertEquals(500L, id);
        verify(eventRepository).findByNameIgnoreCaseAndUserId("Goa Trip", 2L);
        verify(eventRepository, never()).findByNameIgnoreCase(any());
    }

    @Test
    void categoryAndEventServices_rejectDuplicatesAndUnlinkSavingsOnDelete() {
        SecurityUtils utils = new SecurityUtils();
        CategoryService catSvc = new CategoryService(
                categoryRepository, userRepository, monthService, expenseRepository, savingRepository, utils
        );
        EventService evtSvc = new EventService(
                eventRepository, userRepository, expenseRepository, savingRepository, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        Month month = Month.builder().id(10L).name("December").year(2026).yearNum(2026).monthNum(12).user(user).build();
        Category existingCat = Category.builder().id(7L).name("Food").month(month).user(user).build();
        Event existingEvt = Event.builder().id(8L).name("Trip").user(user).build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(monthService.getMonthByUserIdAndYearMonth(1L, YearMonth.of(2026, 12))).thenReturn(Optional.of(month));
        when(categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId("Food", 10L, 1L)).thenReturn(Optional.of(existingCat));
        assertThrows(DuplicateResourceException.class, () -> catSvc.createCategory(
                CategoryDto.builder().name("Food").userId(1L).yearMonth(YearMonth.of(2026, 12)).build()
        ));

        when(categoryRepository.findById(7L)).thenReturn(Optional.of(existingCat));
        catSvc.deleteCategoryById(7L);
        verify(expenseRepository).clearCategoryFromExpenses(7L);
        verify(savingRepository).clearCategoryFromSavings(7L);
        verify(categoryRepository).deleteById(7L);

        when(eventRepository.findByNameIgnoreCaseAndUserId("Trip", 1L)).thenReturn(Optional.of(existingEvt));
        assertThrows(DuplicateResourceException.class, () -> evtSvc.createEvent(
                EventDto.builder().name("Trip").userId(1L).build()
        ));

        when(eventRepository.findById(8L)).thenReturn(Optional.of(existingEvt));
        evtSvc.deleteEventById(8L);
        verify(expenseRepository).clearEventFromExpenses(8L);
        verify(savingRepository).clearEventFromSavings(8L);
        verify(eventRepository).deleteById(8L);
    }

    @Test
    void monthService_deleteMonthById_deletesChildrenBeforeCategoriesAndMonth() {
        SecurityUtils utils = new SecurityUtils();
        MonthService svc = new MonthService(
                monthRepository, userRepository, categoryRepository, expenseRepository, savingRepository, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        Month month = Month.builder().id(15L).name("December").year(2026).user(user).build();
        when(monthRepository.findById(15L)).thenReturn(Optional.of(month));

        svc.deleteMonthById(15L);

        InOrder order = inOrder(expenseRepository, savingRepository, categoryRepository, monthRepository);
        order.verify(expenseRepository).deleteByMonthId(15L);
        order.verify(savingRepository).deleteByMonthId(15L);
        order.verify(categoryRepository).deleteByMonthId(15L);
        order.verify(monthRepository).deleteById(15L);
    }

    @Test
    void userService_profileAndPasswordUpdate_validatesAndUpdates() {
        UserService userService = new UserService();
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        SecurityUtils utils = new SecurityUtils();

        ReflectionTestUtils.setField(userService, "repository", userRepository);
        ReflectionTestUtils.setField(userService, "securityUtils", utils);
        ReflectionTestUtils.setField(userService, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(userService, "monthRepository", monthRepository);
        ReflectionTestUtils.setField(userService, "expenseRepository", expenseRepository);
        ReflectionTestUtils.setField(userService, "subscriptionRepository", subscriptionRepository);

        User user = User.builder()
                .id(1L)
                .name("Old Name")
                .email("rakesh@example.com")
                .password(encoder.encode("secret123"))
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(monthRepository.countByUserId(1L)).thenReturn(6L);
        when(expenseRepository.countByUserId(1L)).thenReturn(42L);
        when(subscriptionRepository.countByUserId(1L)).thenReturn(3L);

        UserProfileDto updated = userService.updateProfile(1L, new UpdateProfileRequest("  Rakesh Pawar  "));
        assertEquals("Rakesh Pawar", updated.getName());
        assertEquals("rakesh@example.com", updated.getEmail());
        assertEquals(6L, updated.getTotalMonths());
        assertEquals(42L, updated.getTotalExpenses());
        assertEquals(3L, updated.getTotalSubscriptions());

        assertThrows(InvalidRequestException.class, () ->
                userService.updatePassword(1L, new UpdatePasswordRequest("wrongpass", "newpass123"))
        );

        assertThrows(InvalidRequestException.class, () ->
                userService.updatePassword(1L, new UpdatePasswordRequest("secret123", "secret123"))
        );

        userService.updatePassword(1L, new UpdatePasswordRequest("secret123", "newpass123"));
        assertTrue(encoder.matches("newpass123", user.getPassword()));
    }

    @Test
    void otpService_sendAndVerifyLifecycle_enforcesCooldownExpiryMaxAttemptsAndSuccess() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        OtpService svc = new OtpService(otpTokenRepository, encoder, emailService);
        User user = User.builder().id(1L).name("Rakesh").email("rakesh@example.com").password("pw").build();

        when(otpTokenRepository.findTopByEmailIgnoreCaseAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                "rakesh@example.com", OtpPurpose.REGISTER_VERIFY))
                .thenReturn(Optional.empty());
        when(otpTokenRepository.save(any(OtpToken.class))).thenAnswer(inv -> inv.getArgument(0));

        svc.sendOtp("Rakesh@Example.com", "Rakesh", user, OtpPurpose.REGISTER_VERIFY);

        ArgumentCaptor<OtpToken> savedCaptor = ArgumentCaptor.forClass(OtpToken.class);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(otpTokenRepository).invalidateActiveTokens("rakesh@example.com", OtpPurpose.REGISTER_VERIFY);
        verify(otpTokenRepository).save(savedCaptor.capture());
        verify(emailService).sendOtpEmail(eq("rakesh@example.com"), eq("Rakesh"), otpCaptor.capture(), eq(OtpPurpose.REGISTER_VERIFY));

        OtpToken issued = savedCaptor.getValue();
        String plainOtp = otpCaptor.getValue();
        assertEquals(6, plainOtp.length());
        assertTrue(encoder.matches(plainOtp, issued.getOtpHash()));

        // Cooldown enforcement when active token was created just now
        when(otpTokenRepository.findTopByEmailIgnoreCaseAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                "rakesh@example.com", OtpPurpose.REGISTER_VERIFY))
                .thenReturn(Optional.of(issued));
        assertThrows(InvalidRequestException.class, () ->
                svc.sendOtp("rakesh@example.com", "Rakesh", user, OtpPurpose.REGISTER_VERIFY));

        // Wrong attempt increments attempts
        assertThrows(InvalidRequestException.class, () ->
                svc.verifyOtp("rakesh@example.com", "000000", OtpPurpose.REGISTER_VERIFY));
        assertEquals(1, issued.getAttempts());
        assertFalse(issued.isUsed());

        // Valid OTP marks token as used
        OtpToken verified = svc.verifyOtp("rakesh@example.com", plainOtp, OtpPurpose.REGISTER_VERIFY);
        assertTrue(verified.isUsed());

        // Expired token throws and marks used
        OtpToken expired = OtpToken.builder()
                .email("rakesh@example.com")
                .otpHash(encoder.encode("123456"))
                .purpose(OtpPurpose.PASSWORD_RESET)
                .expiresAt(LocalDateTime.now().minusMinutes(1))
                .attempts(0)
                .used(false)
                .createdAt(LocalDateTime.now().minusMinutes(11))
                .build();
        when(otpTokenRepository.findTopByEmailIgnoreCaseAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                "rakesh@example.com", OtpPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(expired));
        assertThrows(InvalidRequestException.class, () ->
                svc.verifyOtp("rakesh@example.com", "123456", OtpPurpose.PASSWORD_RESET));
        assertTrue(expired.isUsed());
    }

    @Test
    void userService_registrationOtpForgotResetAndProfileEmailFlow_works() {
        UserService userService = new UserService();
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        SecurityUtils utils = new SecurityUtils();

        ReflectionTestUtils.setField(userService, "repository", userRepository);
        ReflectionTestUtils.setField(userService, "securityUtils", utils);
        ReflectionTestUtils.setField(userService, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(userService, "monthRepository", monthRepository);
        ReflectionTestUtils.setField(userService, "expenseRepository", expenseRepository);
        ReflectionTestUtils.setField(userService, "subscriptionRepository", subscriptionRepository);
        ReflectionTestUtils.setField(userService, "otpService", otpService);
        ReflectionTestUtils.setField(userService, "jwtService", jwtService);

        when(userRepository.findByEmailIgnoreCase("newuser@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            if (u.getId() == null) u.setId(5L);
            return u;
        });

        UserDto dto = new UserDto("New User", "  NewUser@Example.com  ", encoder.encode("pass123"), null);
        userService.addUser(dto);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User pendingUser = userCaptor.getValue();
        assertFalse(pendingUser.isAccountEnabled());
        assertFalse(pendingUser.isEmailVerified());
        verify(otpService).sendOtp("newuser@example.com", "New User", pendingUser, OtpPurpose.REGISTER_VERIFY);

        // Verify registration OTP enables account
        when(userRepository.findByEmailIgnoreCase("newuser@example.com")).thenReturn(Optional.of(pendingUser));
        userService.verifyRegistrationOtp("newuser@example.com", "123456");
        verify(otpService).verifyOtp("newuser@example.com", "123456", OtpPurpose.REGISTER_VERIFY);
        assertTrue(pendingUser.isAccountEnabled());
        assertTrue(pendingUser.isEmailVerified());

        // Forgot password & reset password
        userService.forgotPassword("unknown@example.com"); // no-op without throwing
        userService.forgotPassword("newuser@example.com");
        verify(otpService).sendOtp("newuser@example.com", "New User", pendingUser, OtpPurpose.PASSWORD_RESET);

        userService.resetPassword("newuser@example.com", "654321", "brandNewPass123");
        verify(otpService).verifyOtp("newuser@example.com", "654321", OtpPurpose.PASSWORD_RESET);
        assertTrue(encoder.matches("brandNewPass123", pendingUser.getPassword()));

        // Authenticated user changes email & receives fresh JWT
        UserInfoDetails principal = new UserInfoDetails(5L, "newuser@example.com", pendingUser.getPassword(), true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        when(userRepository.findById(5L)).thenReturn(Optional.of(pendingUser));
        when(userRepository.findByEmailIgnoreCase("updated@example.com")).thenReturn(Optional.empty());
        userService.requestEmailChange(5L, new ChangeEmailRequest("updated@example.com", "brandNewPass123"));
        verify(otpService).sendOtp("updated@example.com", "New User", pendingUser, OtpPurpose.EMAIL_CHANGE);

        when(jwtService.generateToken("updated@example.com")).thenReturn("fresh-jwt-token");
        when(monthRepository.countByUserId(5L)).thenReturn(1L);
        when(expenseRepository.countByUserId(5L)).thenReturn(2L);
        when(subscriptionRepository.countByUserId(5L)).thenReturn(0L);

        VerifyEmailResponse verifyResp = userService.verifyProfileEmailOtp(
                5L, new VerifyEmailOtpRequest("updated@example.com", "777888"));
        verify(otpService).verifyOtp("updated@example.com", "777888", OtpPurpose.EMAIL_CHANGE);
        assertEquals("updated@example.com", verifyResp.getProfile().getEmail());
        assertTrue(verifyResp.getProfile().isEmailVerified());
        assertEquals("fresh-jwt-token", verifyResp.getToken());

        // GlobalExceptionHandler maps DisabledException -> 403
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        ResponseEntity<Map<String, Object>> disabledResp =
                handler.handleDisabledException(new DisabledException("User is disabled"));
        assertEquals(HttpStatus.FORBIDDEN, disabledResp.getStatusCode());
    }
}
