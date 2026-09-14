package com.jeevantech.payroll.service.salary;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class OvertimeCalculationLogicTest {

    @Test
    void testWorkerOvertimeCalculation_1X() {
        BigDecimal dailySalary = new BigDecimal("500.00");
        BigDecimal workingHours = new BigDecimal("8.00");
        BigDecimal hourlySalary = dailySalary.divide(workingHours, 2, RoundingMode.HALF_UP);
        BigDecimal otHours = new BigDecimal("4.00");
        BigDecimal multiplier = BigDecimal.ONE;

        BigDecimal otAmount = hourlySalary.multiply(otHours).multiply(multiplier).setScale(2, RoundingMode.HALF_UP);

        assertEquals(new BigDecimal("62.50"), hourlySalary);
        assertEquals(new BigDecimal("250.00"), otAmount);
    }

    @Test
    void testWorkerOvertimeCalculation_2X() {
        BigDecimal dailySalary = new BigDecimal("500.00");
        BigDecimal workingHours = new BigDecimal("8.00");
        BigDecimal hourlySalary = dailySalary.divide(workingHours, 2, RoundingMode.HALF_UP);
        BigDecimal otHours = new BigDecimal("4.00");
        BigDecimal multiplier = new BigDecimal("2.0");

        BigDecimal otAmount = hourlySalary.multiply(otHours).multiply(multiplier).setScale(2, RoundingMode.HALF_UP);

        assertEquals(new BigDecimal("62.50"), hourlySalary);
        assertEquals(new BigDecimal("500.00"), otAmount);
    }

    @Test
    void testStaffOvertimeCalculation_1X() {
        BigDecimal monthlySalary = new BigDecimal("30000.00");
        BigDecimal dailySalary = monthlySalary.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        BigDecimal workingHours = new BigDecimal("8.00");
        BigDecimal hourlySalary = dailySalary.divide(workingHours, 2, RoundingMode.HALF_UP);
        BigDecimal otHours = new BigDecimal("3.00");
        BigDecimal multiplier = BigDecimal.ONE;

        BigDecimal otAmount = hourlySalary.multiply(otHours).multiply(multiplier).setScale(2, RoundingMode.HALF_UP);

        assertEquals(new BigDecimal("1000.00"), dailySalary);
        assertEquals(new BigDecimal("125.00"), hourlySalary);
        assertEquals(new BigDecimal("375.00"), otAmount);
    }

    @Test
    void testStaffOvertimeCalculation_2X() {
        BigDecimal monthlySalary = new BigDecimal("30000.00");
        BigDecimal dailySalary = monthlySalary.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        BigDecimal workingHours = new BigDecimal("8.00");
        BigDecimal hourlySalary = dailySalary.divide(workingHours, 2, RoundingMode.HALF_UP);
        BigDecimal otHours = new BigDecimal("3.00");
        BigDecimal multiplier = new BigDecimal("2.0");

        BigDecimal otAmount = hourlySalary.multiply(otHours).multiply(multiplier).setScale(2, RoundingMode.HALF_UP);

        assertEquals(new BigDecimal("1000.00"), dailySalary);
        assertEquals(new BigDecimal("125.00"), hourlySalary);
        assertEquals(new BigDecimal("750.00"), otAmount);
    }
}