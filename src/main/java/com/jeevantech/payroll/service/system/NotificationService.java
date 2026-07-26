package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.dto.system.NotificationResponseDTO;

import java.util.List;

public interface NotificationService {

    void notifyAdmins(String title, String message, String actionUrl);

    void notifyUser(Integer userId, String title, String message, String actionUrl);

    List<NotificationResponseDTO> getMyNotifications(Integer userId, boolean unreadOnly);

    long getMyUnreadCount(Integer userId);

    void markAsRead(Integer userId, Integer notificationId);

    void markAllAsRead(Integer userId);
}
