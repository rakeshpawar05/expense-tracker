package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.OtpToken;
import com.project.expenseTracker.enums.OtpPurpose;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OtpTokenRepository extends JpaRepository<OtpToken, Long> {

    Optional<OtpToken> findTopByEmailIgnoreCaseAndPurposeAndUsedFalseOrderByCreatedAtDesc(
            String email, OtpPurpose purpose);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update OtpToken t set t.used = true where lower(t.email) = lower(:email) and t.purpose = :purpose and t.used = false")
    int invalidateActiveTokens(String email, OtpPurpose purpose);
}
