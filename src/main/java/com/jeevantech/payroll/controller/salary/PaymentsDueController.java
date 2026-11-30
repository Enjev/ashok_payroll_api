package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.salary.PaymentsDueService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** What is owed but not yet paid, per payment track (salary, bonus, EL, settlement). */
@RestController
@RequestMapping("/api/v1/salary/payments-due")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payments Due", description = "Calculated or approved amounts with no payment recorded yet")
public class PaymentsDueController {

    private final PaymentsDueService service;

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('PAYMENT_DISTRIBUTION:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PaymentsDueService.TrackSummary>>> summary() {
        return ResponseEntity.ok(ApiResponse.success(service.summary(LocalDate.now())));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYMENT_DISTRIBUTION:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PaymentsDueService.DueItem>>> items(@RequestParam String track) {
        PaymentsDueService.Track t;
        try {
            t = PaymentsDueService.Track.valueOf(track.trim().toUpperCase());
        } catch (RuntimeException ex) {
            throw new ValidationException("Track must be SALARY, BONUS, EL or SETTLEMENT.");
        }
        return ResponseEntity.ok(ApiResponse.success(service.items(t, LocalDate.now())));
    }
}
