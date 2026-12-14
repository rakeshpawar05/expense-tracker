package com.project.expenseTracker;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.ChangeEmailRequest;
import com.project.expenseTracker.dto.CreditCardOverviewResponseDto;
import com.project.expenseTracker.dto.CreditCardPaymentDto;
import com.project.expenseTracker.dto.CreditCardSummaryDto;
import com.project.expenseTracker.dto.DashboardDto;
import com.project.expenseTracker.dto.EventDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.ExpenseSearchResponseDto;
import com.project.expenseTracker.dto.MonthlyTrendDto;
import com.project.expenseTracker.dto.RecordCardPaymentRequest;
import com.project.expenseTracker.dto.SavingGoalDto;
import com.project.expenseTracker.dto.UpdatePasswordRequest;
import com.project.expenseTracker.dto.UpdateProfileRequest;
import com.project.expenseTracker.dto.UserDto;
import com.project.expenseTracker.dto.UserProfileDto;
import com.project.expenseTracker.dto.VerifyEmailOtpRequest;
import com.project.expenseTracker.dto.VerifyEmailResponse;
import com.project.expenseTracker.entity.*;
import com.project.expenseTracker.enums.BillAdjustmentType;
import com.project.expenseTracker.enums.OtpPurpose;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.GlobalExceptionHandler;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.repository.*;
import com.project.expenseTracker.security.AuthRateLimitFilter;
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

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BackendFixesUnitTest {

    @Mock private ExpenseRepository expenseRepository;
    @Mock private MonthRepository monthRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private UserRepository userRepository;
    @Mock private EventRepository eventRepository;
    @Mock private SavingRepository savingRepository;
    @Mock private SavingGoalRepository savingGoalRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private CreditCardRepository creditCardRepository;
    @Mock private CreditCardPaymentRepository creditCardPaymentRepository;
    @Mock private OtpTokenRepository otpTokenRepository;
    @Mock private EmailService emailService;
    @Mock private OtpService otpService;
    @Mock private JwtService jwtService;
    @Mock private MonthService monthService;
    @Mock private CategoryService categoryService;
    @Mock private ExpenseService expenseService;
    @Mock private CreditCardService creditCardService;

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
                monthService, categoryService, eventRepository, creditCardRepository, utils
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
                monthService, categoryService, eventRepository, creditCardRepository, utils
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
                categoryRepository, userRepository, monthService, expenseRepository, savingRepository, emailService, utils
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
                monthRepository, userRepository, categoryRepository, expenseRepository, savingRepository,
                creditCardPaymentRepository, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        Month month = Month.builder().id(15L).name("December").year(2026).user(user).build();
        when(monthRepository.findById(15L)).thenReturn(Optional.of(month));

        svc.deleteMonthById(15L);

        InOrder order = inOrder(creditCardPaymentRepository, expenseRepository, savingRepository, categoryRepository, monthRepository);
        order.verify(creditCardPaymentRepository).deleteByMonthId(15L);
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

    @Test
    void creditCardService_cycleMathAndAdjustments_handlePartialEmiAndCashback() {
        SecurityUtils utils = new SecurityUtils();
        CreditCardService svc = new CreditCardService(
                creditCardRepository, creditCardPaymentRepository, expenseRepository,
                categoryRepository, userRepository, monthService, utils
        );

        User user = User.builder().id(1L).name("Rakesh").email("r@e.com").password("pw").build();
        UserInfoDetails principal = new UserInfoDetails(1L, "r@e.com", "pw", true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        CreditCard card = CreditCard.builder()
                .id(10L)
                .name("HDFC Millennia")
                .creditLimit(100000)
                .billingCycleDay(15)
                .dueDay(5)
                .user(user)
                .build();

        Expense e1 = Expense.builder().id(1L).amount(12000).date("2026-12-10").paymentMode(PaymentMode.CREDIT_CARD).creditCard(card).user(user).build();
        Expense e2 = Expense.builder().id(2L).amount(8000).date("2026-12-14").paymentMode(PaymentMode.CREDIT_CARD).creditCard(card).user(user).build();
        Expense e3 = Expense.builder().id(3L).amount(5000).date("2026-12-20").paymentMode(PaymentMode.CREDIT_CARD).creditCard(card).user(user).build();

        CreditCardSummaryDto summaryBeforePay = svc.computeSummaryForDate(
                card, List.of(e1, e2, e3), Collections.emptyList(), LocalDate.of(2026, 12, 25));

        assertEquals(20000, summaryBeforePay.getStatementDue());
        assertEquals(5000, summaryBeforePay.getUnbilledAmount());
        assertEquals(25000, summaryBeforePay.getTotalUnpaid());
        assertEquals("2026-12", summaryBeforePay.getCycleKey());
        assertEquals("2027-01-05", summaryBeforePay.getNextDueDate());

        // Record Jan payment of 22500 with +2500 EMI adjustment
        Month janMonth = Month.builder().id(202L).name("January").year(2027).yearNum(2027).monthNum(1).user(user).build();
        Category emiCat = Category.builder().id(55L).name("EMI").month(janMonth).user(user).build();

        when(creditCardRepository.findById(10L)).thenReturn(Optional.of(card));
        when(monthService.getOrCreateMonthEntity(user, YearMonth.of(2027, 1))).thenReturn(janMonth);
        when(categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId("EMI", 202L, 1L)).thenReturn(Optional.of(emiCat));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> {
            Expense ex = inv.getArgument(0);
            ex.setId(99L);
            return ex;
        });
        when(creditCardPaymentRepository.save(any(CreditCardPayment.class))).thenAnswer(inv -> {
            CreditCardPayment p = inv.getArgument(0);
            p.setId(301L);
            return p;
        });

        CreditCardPaymentDto paymentDto = svc.recordPayment(1L, 10L, RecordCardPaymentRequest.builder()
                .amountPaid(22500)
                .paymentDate("2027-01-05")
                .adjustmentAmount(2500)
                .adjustmentType(BillAdjustmentType.EMI)
                .adjustmentCategoryName("EMI")
                .build());

        assertEquals(99L, paymentDto.getAdjustmentExpenseId());
        assertEquals(22500, paymentDto.getAmountPaid());
        assertEquals(0, paymentDto.getStatementCreditAmount());

        // Cashback credit (-500) with partial cash 4500 clears remaining 5000 charge
        CreditCardPayment cashbackPay = CreditCardPayment.builder()
                .id(302L).amountPaid(4500).statementCreditAmount(500)
                .paymentDate("2027-02-05").creditCard(card).month(janMonth).user(user).build();
        CreditCardPayment emiPay = CreditCardPayment.builder()
                .id(301L).amountPaid(22500).statementCreditAmount(0)
                .paymentDate("2027-01-05").creditCard(card).month(janMonth).user(user).build();
        Expense emiExpense = Expense.builder().id(99L).amount(2500).date("2027-01-05").paymentMode(PaymentMode.CREDIT_CARD).creditCard(card).user(user).build();

        CreditCardSummaryDto afterAll = svc.computeSummaryForDate(
                card, List.of(e1, e2, e3, emiExpense), List.of(emiPay, cashbackPay), LocalDate.of(2027, 2, 6));
        assertEquals(0, afterAll.getTotalUnpaid());
        assertEquals(0, afterAll.getStatementDue());
    }

    @Test
    void creditCardService_autopayScheduler_recordsDueStatementOnceIdempotently() {
        SecurityUtils utils = new SecurityUtils();
        CreditCardService svc = new CreditCardService(
                creditCardRepository, creditCardPaymentRepository, expenseRepository,
                categoryRepository, userRepository, monthService, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        CreditCard card = CreditCard.builder()
                .id(11L).name("ICICI Coral").billingCycleDay(31).dueDay(15)
                .autoSettle(true).archived(false).user(user).build();
        Month jan = Month.builder().id(5L).name("January").year(2027).yearNum(2027).monthNum(1).user(user).build();
        Expense decSpend = Expense.builder().id(77L).amount(10000).date("2026-12-20")
                .paymentMode(PaymentMode.CREDIT_CARD).creditCard(card).user(user).build();

        when(creditCardRepository.findByAutoSettleTrueAndArchivedFalse()).thenReturn(List.of(card));
        when(expenseRepository.findAllByCreditCardId(11L)).thenReturn(List.of(decSpend));
        when(creditCardPaymentRepository.findAllByCreditCardIdWithDetails(11L)).thenReturn(Collections.emptyList());
        when(creditCardPaymentRepository.existsByCreditCardIdAndStatementCycleKey(11L, "2026-12"))
                .thenReturn(false)
                .thenReturn(true);
        when(monthService.getOrCreateMonthEntity(user, YearMonth.of(2027, 1))).thenReturn(jan);
        when(creditCardPaymentRepository.save(any(CreditCardPayment.class))).thenAnswer(inv -> {
            CreditCardPayment p = inv.getArgument(0);
            p.setId(88L);
            return p;
        });

        LocalDate dueDate = LocalDate.of(2027, 1, 15);
        svc.processDueAutopayments(dueDate);
        svc.processDueAutopayments(dueDate);

        verify(creditCardPaymentRepository, times(1)).save(argThat(p ->
                p.isAutoSettled() && p.getAmountPaid() == 10000 && "2026-12".equals(p.getStatementCycleKey())));
    }

    @Test
    void dashboardService_separatesAccrualAndCashFlowWithoutDoubleCounting() {
        SecurityUtils utils = new SecurityUtils();
        DashboardService svc = new DashboardService(
                userRepository, monthService, expenseService, expenseRepository,
                monthRepository, savingRepository, creditCardPaymentRepository, creditCardService, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        UserInfoDetails principal = new UserInfoDetails(1L, "u@e.com", "pw", true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        Month jan = Month.builder().id(20L).name("January").year(2027).yearNum(2027).monthNum(1).earning(90000.0).user(user).build();
        CreditCard card = CreditCard.builder().id(10L).name("HDFC").user(user).build();

        Expense upiExpense = Expense.builder().id(1L).description("Rent").amount(30000).date("2027-01-02")
                .month(jan).user(user).paymentMode(PaymentMode.BANK).build();
        Expense ccExpense = Expense.builder().id(2L).description("Flight").amount(10000).date("2027-01-08")
                .month(jan).user(user).paymentMode(PaymentMode.CREDIT_CARD).creditCard(card).build();
        CreditCardPayment decBillPaidInJan = CreditCardPayment.builder()
                .id(50L).amountPaid(20000).statementCreditAmount(0).paymentDate("2027-01-05")
                .creditCard(card).month(jan).user(user).build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(creditCardService.getCardsOverview(1L)).thenReturn(CreditCardOverviewResponseDto.builder()
                .cards(List.of(CreditCardSummaryDto.builder().id(10L).name("HDFC").totalUnpaid(10000).build()))
                .totalUnpaidDue(10000)
                .nearestDueDate("2027-02-15")
                .build());
        when(monthService.getMonthByUserIdAndYearMonth(1L, YearMonth.of(2027, 1))).thenReturn(Optional.of(jan));
        when(expenseRepository.findAllByMonthIdInWithDetails(List.of(20L))).thenReturn(List.of(upiExpense, ccExpense));
        when(creditCardPaymentRepository.findByUserIdAndMonthId(1L, 20L)).thenReturn(List.of(decBillPaidInJan));

        DashboardDto dto = svc.getDashboardData(1L, YearMonth.of(2027, 1));

        assertEquals(90000.0, dto.getTotalEarning());
        assertEquals(40000.0, dto.getTotalExpense()); // 30k UPI + 10k Jan CC (20k Dec bill NOT double-counted)
        assertEquals(50000.0, dto.getBalance());      // Accrual surplus
        assertEquals(30000.0, dto.getBankExpenseTotal());
        assertEquals(10000.0, dto.getCreditCardExpenseTotal());
        assertEquals(20000.0, dto.getCardBillsPaidTotal());
        assertEquals(40000.0, dto.getCashFlowBalance()); // 90k - 30k UPI - 20k CC bill paid
        assertEquals(10000, dto.getTotalCardUnpaidDue());
        assertTrue(dto.isHasCreditCards());
    }

    @Test
    void authRateLimitFilter_enforcesSlidingWindowLimits() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter();
        Instant t0 = Instant.parse("2026-12-14T10:00:00Z");

        for (int i = 0; i < 5; i++) {
            assertTrue(filter.allowRequest("/api/auth/forgot-password:1.2.3.4", 5, 600, t0.plusSeconds(i)));
        }
        assertFalse(filter.allowRequest("/api/auth/forgot-password:1.2.3.4", 5, 600, t0.plusSeconds(10)));
        assertTrue(filter.allowRequest("/api/auth/forgot-password:9.9.9.9", 5, 600, t0.plusSeconds(10)));
        assertTrue(filter.allowRequest("/api/auth/forgot-password:1.2.3.4", 5, 600, t0.plusSeconds(601)));
    }

    @Test
    void monthService_copyPreviousMonthCategoriesAndBudgets_skipsDuplicates() {
        SecurityUtils utils = new SecurityUtils();
        MonthService svc = new MonthService(
                monthRepository, userRepository, categoryRepository, expenseRepository, savingRepository,
                creditCardPaymentRepository, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        Month dec = Month.builder().id(10L).name("December").year(2026).yearNum(2026).monthNum(12).user(user).build();
        Month jan = Month.builder().id(11L).name("January").year(2027).yearNum(2027).monthNum(1).user(user).build();

        Category decFood = Category.builder().id(1L).name("Food").monthlyBudget(8000).alertSentPct(100).month(dec).user(user).build();
        Category decBills = Category.builder().id(2L).name("Bills").monthlyBudget(4000).alertSentPct(80).month(dec).user(user).build();
        Category janExistingFood = Category.builder().id(3L).name("food").month(jan).user(user).build();

        when(monthRepository.findByUserId(1L)).thenReturn(List.of(dec, jan));
        when(categoryRepository.findByMonthId(10L)).thenReturn(List.of(decFood, decBills));
        when(categoryRepository.findByMonthId(11L)).thenReturn(List.of(janExistingFood));

        int copied = svc.copyPreviousMonthCategoriesAndBudgets(user, jan);
        assertEquals(1, copied);
        verify(categoryRepository).saveAll(argThat(list -> {
            List<Category> items = (List<Category>) list;
            return items.size() == 1
                    && "Bills".equals(items.get(0).getName())
                    && Integer.valueOf(4000).equals(items.get(0).getMonthlyBudget())
                    && Integer.valueOf(0).equals(items.get(0).getAlertSentPct());
        }));
    }

    @Test
    void categoryService_evaluateBudgetAlert_sendsOnceAt80And100OnlyWhenOptedIn() {
        SecurityUtils utils = new SecurityUtils();
        CategoryService catSvc = new CategoryService(
                categoryRepository, userRepository, monthService, expenseRepository, savingRepository, emailService, utils
        );

        User user = User.builder().id(1L).name("Rakesh").email("r@e.com").password("pw")
                .emailVerified(true).budgetAlertsEnabled(true).build();
        Month dec = Month.builder().id(10L).name("December").year(2026).yearNum(2026).monthNum(12).user(user).build();
        Category food = Category.builder().id(7L).name("Food").monthlyBudget(10000).alertSentPct(0).month(dec).user(user).build();

        Expense splitExpense = Expense.builder().id(1L).amount(10000).reimbursableAmount(1500).build(); // net = 8500 (85%)
        when(expenseRepository.findByCategoryId(7L)).thenReturn(List.of(splitExpense));
        when(emailService.sendBudgetAlertEmail("r@e.com", "Rakesh", "Food", "December,2026", 8500, 10000, 80))
                .thenReturn(true);

        catSvc.evaluateBudgetAlert(food);
        assertEquals(80, food.getAlertSentPct());
        verify(emailService, times(1)).sendBudgetAlertEmail(any(), any(), any(), any(), eq(8500), eq(10000), eq(80));

        // Repeat at 85% does not re-send
        catSvc.evaluateBudgetAlert(food);
        verify(emailService, times(1)).sendBudgetAlertEmail(any(), any(), any(), any(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void expenseService_splitsBulkAndReimbursementToggle_workCorrectly() {
        SecurityUtils utils = new SecurityUtils();
        ExpenseService svc = new ExpenseService(
                expenseRepository, monthRepository, categoryRepository, userRepository,
                monthService, categoryService, eventRepository, creditCardRepository, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        UserInfoDetails principal = new UserInfoDetails(1L, "u@e.com", "pw", true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        Month dec = Month.builder().id(10L).name("December").year(2026).yearNum(2026).monthNum(12).user(user).build();
        Expense dinner = Expense.builder().id(30L).description("Group Dinner").amount(3000)
                .reimbursableAmount(2000).reimbursed(false).date("2026-12-10").month(dec).user(user)
                .paymentMode(PaymentMode.CREDIT_CARD).build();

        assertEquals(1000, dinner.getNetAmount());

        when(expenseRepository.findById(30L)).thenReturn(Optional.of(dinner));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseDto toggled = svc.toggleReimbursementSettled(30L);
        assertTrue(toggled.getReimbursed());
        assertNotNull(toggled.getReimbursedDate());
        assertEquals(1000, toggled.getNetAmount());

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(monthService.getMonthByUserIdAndYearMonth(1L, YearMonth.of(2026, 12))).thenReturn(Optional.of(dec));
        assertThrows(InvalidRequestException.class, () -> svc.createExpense(ExpenseDto.builder()
                .description("Invalid split").amount(500).reimbursableAmount(600)
                .date("2026-12-11").userId(1L).build()));
    }

    @Test
    void savingGoalService_computesProgressAndClearsLinkOnDelete() {
        SecurityUtils utils = new SecurityUtils();
        SavingGoalService svc = new SavingGoalService(savingGoalRepository, savingRepository, userRepository, utils);

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        UserInfoDetails principal = new UserInfoDetails(1L, "u@e.com", "pw", true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        SavingGoal goal = SavingGoal.builder().id(3L).name("Emergency Fund").targetAmount(150000).user(user).build();
        Saving s1 = Saving.builder().id(1L).amount(25000).savingGoal(goal).user(user).build();
        Saving s2 = Saving.builder().id(2L).amount(35000).savingGoal(goal).user(user).build();

        when(savingGoalRepository.findByUserIdOrderByIdAsc(1L)).thenReturn(List.of(goal));
        when(savingRepository.findAllByUserIdWithGoal(1L)).thenReturn(List.of(s1, s2));

        List<SavingGoalDto> goals = svc.getGoals(1L);
        assertEquals(1, goals.size());
        assertEquals(60000, goals.get(0).getSavedAmount());
        assertEquals(90000, goals.get(0).getRemainingAmount());
        assertEquals(40.0, goals.get(0).getProgressPercent());

        when(savingGoalRepository.findById(3L)).thenReturn(Optional.of(goal));
        svc.deleteGoal(3L);
        verify(savingRepository).clearSavingGoalFromSavings(3L);
        verify(savingGoalRepository).deleteById(3L);
    }

    @Test
    void subscriptionService_dailyAutomation_autoLogsCardAndSendsReminder() {
        SecurityUtils utils = new SecurityUtils();
        SubscriptionService svc = new SubscriptionService(
                subscriptionRepository, userRepository, creditCardRepository, expenseService, emailService, utils
        );

        User user = User.builder().id(1L).name("Rakesh").email("r@e.com").password("pw")
                .emailVerified(true).subscriptionRemindersEnabled(true).build();
        CreditCard card = CreditCard.builder().id(9L).name("HDFC").user(user).archived(false).build();

        Subscription dueAutoSub = Subscription.builder()
                .id(1L).name("Netflix").amount(649).billingCycle("MONTHLY").billingDay(14)
                .categoryName("Entertainment").status("ACTIVE").autoLog(true).creditCard(card).user(user).build();

        Subscription upcomingReminderSub = Subscription.builder()
                .id(2L).name("Internet").amount(999).billingCycle("MONTHLY").billingDay(16)
                .categoryName("Bills").paymentMethod("UPI AutoPay").status("ACTIVE")
                .autoLog(false).reminderEmailEnabled(true).user(user).build();

        when(subscriptionRepository.findAllActiveAutomatedWithUserAndCard()).thenReturn(List.of(dueAutoSub, upcomingReminderSub));
        when(expenseService.createExpenseForUser(eq(user), any(ExpenseDto.class))).thenReturn(901L);
        when(emailService.sendSubscriptionReminderEmail("r@e.com", "Rakesh", "Internet", 999, "2026-12-16", "UPI AutoPay"))
                .thenReturn(true);

        svc.processDailySubscriptions(LocalDate.of(2026, 12, 14));

        verify(expenseService).createExpenseForUser(eq(user), argThat(dto ->
                PaymentMode.CREDIT_CARD.equals(dto.getPaymentMode())
                        && Long.valueOf(9L).equals(dto.getCreditCardId())
                        && Integer.valueOf(649).equals(dto.getAmount())));
        assertEquals("2026-12-14", dueAutoSub.getLastBilledDate());
        assertEquals("2026-12-16", upcomingReminderSub.getLastReminderCycle());
    }

    @Test
    void dashboardService_splitsAnd12MonthTrends_computeCorrectTotals() {
        SecurityUtils utils = new SecurityUtils();
        DashboardService svc = new DashboardService(
                userRepository, monthService, expenseService, expenseRepository,
                monthRepository, savingRepository, creditCardPaymentRepository, creditCardService, utils
        );

        User user = User.builder().id(1L).name("U").email("u@e.com").password("pw").build();
        UserInfoDetails principal = new UserInfoDetails(1L, "u@e.com", "pw", true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        Month nov = Month.builder().id(19L).name("November").year(2026).yearNum(2026).monthNum(11).earning(80000.0).user(user).build();
        Month dec = Month.builder().id(20L).name("December").year(2026).yearNum(2026).monthNum(12).earning(90000.0).user(user).build();

        Expense splitBank = Expense.builder().id(1L).description("Dinner").amount(3000).reimbursableAmount(2000)
                .reimbursed(false).date("2026-12-05").month(dec).user(user).paymentMode(PaymentMode.BANK).build();
        Saving decSaving = Saving.builder().id(10L).amount(15000).month(dec).user(user).build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(creditCardService.getCardsOverview(1L)).thenReturn(CreditCardOverviewResponseDto.builder()
                .cards(Collections.emptyList()).totalUnpaidDue(0).build());
        when(monthService.getMonthByUserIdAndYearMonth(1L, YearMonth.of(2026, 12))).thenReturn(Optional.of(dec));
        when(expenseRepository.findAllByMonthIdInWithDetails(List.of(20L))).thenReturn(List.of(splitBank));
        when(creditCardPaymentRepository.findByUserIdAndMonthId(1L, 20L)).thenReturn(Collections.emptyList());

        DashboardDto dash = svc.getDashboardData(1L, YearMonth.of(2026, 12));
        assertEquals(1000.0, dash.getTotalExpense());           // Personal share only
        assertEquals(2000.0, dash.getPendingReimbursementTotal());
        assertEquals(87000.0, dash.getCashFlowBalance());       // 3000 left bank until settled

        when(monthRepository.findByUserId(1L)).thenReturn(List.of(dec, nov));
        when(expenseRepository.findAllByMonthIdInWithDetails(List.of(19L, 20L))).thenReturn(List.of(splitBank));
        when(savingRepository.findAllByMonthIdInWithDetails(List.of(19L, 20L))).thenReturn(List.of(decSaving));
        when(creditCardPaymentRepository.findByUserIdAndMonthIdIn(1L, List.of(19L, 20L))).thenReturn(Collections.emptyList());

        List<MonthlyTrendDto> trends = svc.getMonthlyTrends(1L, 12);
        assertEquals(2, trends.size());
        assertEquals(YearMonth.of(2026, 11), trends.get(0).getYearMonth());
        assertEquals(YearMonth.of(2026, 12), trends.get(1).getYearMonth());
        assertEquals(1000.0, trends.get(1).getExpenses());
        assertEquals(15000.0, trends.get(1).getSavings());
        assertEquals(89000.0, trends.get(1).getNetSurplus());
    }
}
