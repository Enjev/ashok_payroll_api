package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthPasswordHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuthPasswordHistoryRepository extends JpaRepository<AuthPasswordHistory, Integer> {

    @Query("SELECT p FROM AuthPasswordHistory p WHERE p.user.userId = :userId ORDER BY p.changedAt DESC")
    List<AuthPasswordHistory> findByUserIdOrderByChangedAtDesc(@Param("userId") Integer userId);

    @Query("SELECT p FROM AuthPasswordHistory p WHERE p.user.userId = :userId ORDER BY p.changedAt DESC LIMIT :limit")
    List<AuthPasswordHistory> findTopNByUserId(@Param("userId") Integer userId, @Param("limit") int limit);
}

