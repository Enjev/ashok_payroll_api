package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserActivityService {

    private final AuthUserRepository userRepository;

    // We only update the DB at most once every 5 minutes per user to avoid hammering the database
    private static final int UPDATE_INTERVAL_MINUTES = 5;

    // Caffeine cache prevents memory leaks by automatically expiring entries after 24 hours.
    private final Cache<Integer, LocalDateTime> lastUpdateCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(24))
            .maximumSize(10000)
            .build();

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordActivity(Integer userId) {
        if (userId == null) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime lastUpdate = lastUpdateCache.getIfPresent(userId);

        if (lastUpdate == null || Duration.between(lastUpdate, now).toMinutes() >= UPDATE_INTERVAL_MINUTES) {
            try {
                int updated = userRepository.updateLastActiveAt(userId, now);
                if (updated > 0) {
                    lastUpdateCache.put(userId, now);
                }
            } catch (Exception e) {
                log.warn("Failed to update lastActiveAt for user {}", userId, e);
            }
        }
    }
}
