package com.jeevantech.payroll.service.system.impl;

import com.jeevantech.payroll.dto.system.NotificationResponseDTO;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.system.Notification;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.system.NotificationRepository;
import com.jeevantech.payroll.service.system.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final AuthUserRepository authUserRepository;

    @Override
    @Transactional
    public void notifyAdmins(String title, String message, String actionUrl) {
        // Find all active admins. (Assuming "ADMIN" is the role code).
        List<AuthUser> admins = authUserRepository.findActiveUsersByRoleCode("ADMIN");
        if (admins.isEmpty()) {
            log.warn("No active admins found to notify. Title: {}", title);
            return;
        }

        List<Notification> notifications = admins.stream()
                .map(admin -> Notification.builder()
                        .user(admin)
                        .title(title)
                        .message(message)
                        .actionUrl(actionUrl)
                        .isRead(false)
                        .build())
                .collect(Collectors.toList());

        notificationRepository.saveAll(notifications);
        log.info("Notified {} admins. Title: {}", admins.size(), title);
    }

    @Override
    @Transactional
    public void notifyUser(Integer userId, String title, String message, String actionUrl) {
        authUserRepository.findById(userId).ifPresentOrElse(user -> {
            Notification notification = Notification.builder()
                    .user(user)
                    .title(title)
                    .message(message)
                    .actionUrl(actionUrl)
                    .isRead(false)
                    .build();
            notificationRepository.save(notification);
            log.info("Notified user {}. Title: {}", userId, title);
        }, () -> log.warn("User {} not found for notification. Title: {}", userId, title));
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponseDTO> getMyNotifications(Integer userId, boolean unreadOnly) {
        List<Notification> notifications = unreadOnly 
            ? notificationRepository.findByUser_UserIdAndIsReadFalseOrderByCreatedDateTimeDesc(userId)
            : notificationRepository.findByUser_UserIdOrderByCreatedDateTimeDesc(userId);

        return notifications.stream().map(this::mapToDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public long getMyUnreadCount(Integer userId) {
        return notificationRepository.countByUser_UserIdAndIsReadFalse(userId);
    }

    @Override
    @Transactional
    public void markAsRead(Integer userId, Integer notificationId) {
        notificationRepository.markAsRead(notificationId, userId);
    }

    @Override
    @Transactional
    public void markAllAsRead(Integer userId) {
        notificationRepository.markAllAsReadForUser(userId);
    }

    private NotificationResponseDTO mapToDTO(Notification entity) {
        return NotificationResponseDTO.builder()
                .notificationId(entity.getNotificationId())
                .title(entity.getTitle())
                .message(entity.getMessage())
                .isRead(entity.getIsRead())
                .actionUrl(entity.getActionUrl())
                .createdDateTime(entity.getCreatedDateTime())
                .build();
    }
}
