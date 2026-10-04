package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The job lock says "already running" only when a run is.
 *
 * <p>On 28 September /attendance/process/daily/range refused to start September with "A job of type
 * 'ATTENDANCE_RANGE' is already running" when nothing was running: its label was longer than the
 * period column, and every insert failure was reported as a held lock.
 */
@DisplayName("Job lock — an honest refusal")
class JobRunLockTest {

    private JobRunRepository repository;
    private JobRunService service;

    @BeforeEach
    void setUp() {
        repository = mock(JobRunRepository.class);
        service = new JobRunService(repository, mock(AuthUserRepository.class), mock(NotificationService.class));
        when(repository.findByJobTypeAndPeriodAndStatus(any(), any(), any())).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("a failed insert with no running job is not reported as a held lock")
    void aFailedInsertIsNotALock() {
        when(repository.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("value too long for type character varying(20)"));

        assertThatThrownBy(() -> service.startJobRun("ATTENDANCE_RANGE", "2026-09-01_to_2026-09-27", "MANUAL", "SYSTEM"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("already running")
                .hasMessageNotContaining("character varying");
    }

    @Test
    @DisplayName("a running job still blocks a second one")
    void aRunningJobStillBlocks() {
        JobRun running = JobRun.builder().id(7L).jobType("ATTENDANCE_RANGE").period("2026-09-01_to_2026-09-27")
                .status("RUNNING").startedAt(LocalDateTime.now()).build();
        when(repository.findByJobTypeAndPeriodAndStatus("ATTENDANCE_RANGE", "2026-09-01_to_2026-09-27", "RUNNING"))
                .thenReturn(Optional.of(running));
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> service.startJobRun("ATTENDANCE_RANGE", "2026-09-01_to_2026-09-27", "MANUAL", "SYSTEM"))
                .hasMessageContaining("already running");
    }

    @Test
    @DisplayName("a range label fits the widened period column")
    void aRangeLabelFits() throws NoSuchFieldException {
        var column = JobRun.class.getDeclaredField("period").getAnnotation(jakarta.persistence.Column.class);
        assertThat("2026-09-01_to_2026-09-27".length()).isLessThanOrEqualTo(column.length());
        assertThat("2026-09-01..2026-09-30:ADMIN001".length()).isLessThanOrEqualTo(column.length());
    }
}
