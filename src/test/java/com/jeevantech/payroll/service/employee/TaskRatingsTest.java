package com.jeevantech.payroll.service.employee;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Task ratings read like machine results")
class TaskRatingsTest {

    @Test
    @DisplayName("efficiency is the rating times ten")
    void efficiency() {
        assertThat(TaskRatings.efficiencyPercent(new BigDecimal("7.5"))).hasToString("75.0");
        assertThat(TaskRatings.efficiencyPercent(null)).isNull();
    }

    @Test
    @DisplayName("under 50% is Bad, 50 to under 80 Good, 80 and over Better")
    void bands() {
        assertThat(TaskRatings.band(new BigDecimal("49.9"))).isEqualTo("Bad");
        assertThat(TaskRatings.band(new BigDecimal("50"))).isEqualTo("Good");
        assertThat(TaskRatings.band(new BigDecimal("79.9"))).isEqualTo("Good");
        assertThat(TaskRatings.band(new BigDecimal("80"))).isEqualTo("Better");
        assertThat(TaskRatings.band(null)).isNull();
    }

    @Test
    @DisplayName("time over the estimate scales efficiency down; on time or early leaves it at the rating")
    void overrunScalesEfficiency() {
        BigDecimal rating = new BigDecimal("8");
        BigDecimal est = new BigDecimal("4");
        assertThat(TaskRatings.efficiencyPercent(rating, est, new BigDecimal("6"))).hasToString("53.3");
        assertThat(TaskRatings.efficiencyPercent(rating, est, new BigDecimal("4"))).hasToString("80.0");
        assertThat(TaskRatings.efficiencyPercent(rating, est, new BigDecimal("2"))).hasToString("80.0");
        assertThat(TaskRatings.efficiencyPercent(rating, null, new BigDecimal("6"))).hasToString("80.0");
        assertThat(TaskRatings.band(TaskRatings.efficiencyPercent(rating, est, new BigDecimal("6")))).isEqualTo("Good");
        assertThat(TaskRatings.overrunHours(est, new BigDecimal("6.5"))).hasToString("2.50");
        assertThat(TaskRatings.overrunHours(est, new BigDecimal("3"))).hasToString("0");
    }

    @Test
    @DisplayName("team size against the persons the tasks need")
    void headcount() {
        assertThat(TaskRatings.headcountBand(2, 3, 7)).isEqualTo("Low");
        assertThat(TaskRatings.headcountBand(3, 3, 7)).isEqualTo("Equal");
        assertThat(TaskRatings.headcountBand(7, 3, 7)).isEqualTo("Equal");
        assertThat(TaskRatings.headcountBand(8, 3, 7)).isEqualTo("High");
    }
}
