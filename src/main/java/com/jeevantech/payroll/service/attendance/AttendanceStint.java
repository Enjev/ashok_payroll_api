package com.jeevantech.payroll.service.attendance;

import java.time.LocalDateTime;

/** One stint of a day as HR settled it. A stint that is not counted stays on record but is not worked time. */
public record AttendanceStint(LocalDateTime inTime, LocalDateTime outTime, boolean counted) {
}
