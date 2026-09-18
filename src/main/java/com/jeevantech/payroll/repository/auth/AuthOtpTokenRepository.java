package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthOtpToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface AuthOtpTokenRepository extends JpaRepository<AuthOtpToken, Long> {

    Optional<AuthOtpToken> findTopByUserUserIdAndUsedFalseOrderByCreatedAtDesc(Integer userId);

    @Modifying
    @Query("UPDATE AuthOtpToken t SET t.used = true, t.usedAt = :now WHERE t.user.userId = :userId AND t.used = false")
    void invalidateAllUserTokens(@Param("userId") Integer userId, @Param("now") LocalDateTime now);
}
