package com.jeevantech.payroll.dto.response.tams;

import java.util.List;

/**
 * One page of the approval history. The page is counted in employee-days, and {@code content} holds
 * every flag row of those days, so the screen can group a day's flags without a split across pages.
 */
public record AttendanceDecideHistoryPage(List<AttendanceDecideResponse> content, long totalElements,
                                          int page, int size) {}
