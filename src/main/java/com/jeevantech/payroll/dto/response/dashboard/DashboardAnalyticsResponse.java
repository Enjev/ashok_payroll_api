package com.jeevantech.payroll.dto.response.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardAnalyticsResponse {

    private LocalDate referenceDate;
    private String dimension;
    private Map<String, CardAnalyticsData> cards;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CardAnalyticsData {
        private String cardKey;
        private String title;
        private long totalCount;
        private String dimension;
        private List<DistributionItem> items;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DistributionItem {
        private String label;
        private long count;
        private double percentage;
        private String color;
    }
}
