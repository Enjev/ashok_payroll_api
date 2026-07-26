package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    /**
     * Find a valid token by token string
     */
    Optional<PasswordResetToken> findByToken(String token);

    /**
     * Find all tokens for a user
     */
    @Query("SELECT t FROM PasswordResetToken t WHERE t.user.userId = :userId ORDER BY t.createdAt DESC")
    java.util.List<PasswordResetToken> findByUserId(Integer userId);

    /**
     * Delete expired tokens (cleanup task)
     */
    @Modifying
    @Query("DELETE FROM PasswordResetToken t WHERE t.expiresAt < :now")
    void deleteExpiredTokens(LocalDateTime now);

    /**
     * Mark all previous tokens for a user as used (invalidate old tokens)
     */
    @Modifying
    @Query("UPDATE PasswordResetToken t SET t.used = true WHERE t.user.userId = :userId AND t.used = false")
    void invalidateAllUserTokens(Integer userId);
}
