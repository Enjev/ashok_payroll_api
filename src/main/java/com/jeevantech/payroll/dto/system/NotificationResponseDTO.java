package com.jeevantech.payroll.dto.system;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationResponseDTO {
    private Integer notificationId;
    private String title;
    private String message;
    private Boolean isRead;
    private String actionUrl;
    private LocalDateTime createdDateTime;
}