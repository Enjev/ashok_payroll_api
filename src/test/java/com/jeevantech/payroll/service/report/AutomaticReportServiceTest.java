package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.AutomaticReportResponse;
import com.jeevantech.payroll.dto.response.report.ReportDeviceOption;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.AutomaticReportRepository;
import com.jeevantech.payroll.repository.tams.projection.AutomaticReportRowProjection;
import com.jeevantech.payroll.service.report.impl.AutomaticReportServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutomaticReportServiceTest {

    @Mock
    private AutomaticReportRepository automaticReportRepository;

    @Mock
    private AttendanceDeviceRepository attendanceDeviceRepository;

    @InjectMocks
    private AutomaticReportServiceImpl automaticReportService;

    private AutomaticReportRowProjection mockProjection;

    @BeforeEach
    void setUp() {
        mockProjection = mock(AutomaticReportRowProjection.class);
        lenient().when(mockProjection.getPunchId()).thenReturn(101L);
        lenient().when(mockProjection.getEmpNo()).thenReturn("EMP001");
        lenient().when(mockProjection.getEmpName()).thenReturn("John Doe");
        lenient().when(mockProjection.getSalaryCategory()).thenReturn("Staff");
        lenient().when(mockProjection.getDivision()).thenReturn("Operations");
        lenient().when(mockProjection.getDepartment()).thenReturn("Spinning");
        lenient().when(mockProjection.getDesignation()).thenReturn("Supervisor");
        lenient().when(mockProjection.getBranchId()).thenReturn(1);
        lenient().when(mockProjection.getBranchName()).thenReturn("Main Branch");
        lenient().when(mockProjection.getShiftId()).thenReturn(2);
        lenient().when(mockProjection.getShiftName()).thenReturn("General Shift");
        lenient().when(mockProjection.getPunchTime()).thenReturn(LocalDateTime.of(2026, 9, 15, 9, 0));
        lenient().when(mockProjection.getPunchDirection()).thenReturn("IN");
        lenient().when(mockProjection.getDeviceId()).thenReturn("DEV-01");
        lenient().when(mockProjection.getDeviceName()).thenReturn("Main Gate Device");
        lenient().when(mockProjection.getPunchLocation()).thenReturn("Gate 1");
        lenient().when(mockProjection.getPunchSource()).thenReturn("BIOMETRIC");
    }

    @Test
    @DisplayName("getAutomaticReport should return mapped responses when repository returns projections")
    void testGetAutomaticReport_Success() {
        LocalDate start = LocalDate.of(2026, 9, 1);
        LocalDate end = LocalDate.of(2026, 9, 15);

        when(automaticReportRepository.findRawPunchesForReport(
                eq(start), eq(end), eq(1), eq(2), eq(3), eq(4), eq(5), eq(6), eq("IN"), eq("John"),
                eq(false), eq(List.of(""))))
                .thenReturn(List.of(mockProjection));

        List<AutomaticReportResponse> result = automaticReportService.getAutomaticReport(
                start, end, 1, 2, 3, 4, 5, 6, "IN", "John", null);

        assertNotNull(result);
        assertEquals(1, result.size());

        AutomaticReportResponse row = result.get(0);
        assertEquals(101L, row.getPunchId());
        assertEquals("EMP001", row.getEmpNo());
        assertEquals("John Doe", row.getEmpName());
        assertEquals("Staff", row.getSalaryCategory());
        assertEquals("Operations", row.getDivision());
        assertEquals("Spinning", row.getDepartment());
        assertEquals("Supervisor", row.getDesignation());
        assertEquals(1, row.getBranchId());
        assertEquals("Main Branch", row.getBranchName());
        assertEquals(2, row.getShiftId());
        assertEquals("General Shift", row.getShiftName());
        assertEquals(LocalDateTime.of(2026, 9, 15, 9, 0), row.getPunchTime());
        assertEquals("IN", row.getPunchDirection());
        assertEquals("DEV-01", row.getDeviceId());
        assertEquals("Main Gate Device", row.getDeviceName());
        assertEquals("Gate 1", row.getPunchLocation());
        assertEquals("BIOMETRIC", row.getPunchSource());
    }

    @Test
    @DisplayName("getAutomaticReport should swap startDate and endDate when startDate is after endDate")
    void testGetAutomaticReport_DateSwapping() {
        LocalDate laterDate = LocalDate.of(2026, 9, 20);
        LocalDate earlierDate = LocalDate.of(2026, 9, 10);

        when(automaticReportRepository.findRawPunchesForReport(
                eq(earlierDate), eq(laterDate), any(), any(), any(), any(), any(), any(), any(), any(),
                anyBoolean(), anyList()))
                .thenReturn(Collections.emptyList());

        List<AutomaticReportResponse> result = automaticReportService.getAutomaticReport(
                laterDate, earlierDate, null, null, null, null, null, null, null, null, null);

        assertNotNull(result);
        assertTrue(result.isEmpty());

        verify(automaticReportRepository).findRawPunchesForReport(
                eq(earlierDate), eq(laterDate), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(false), anyList());
    }

    @Test
    @DisplayName("getAutomaticReport should default null dates to today")
    void testGetAutomaticReport_NullDatesDefaultToToday() {
        when(automaticReportRepository.findRawPunchesForReport(
                eq(LocalDate.now()), eq(LocalDate.now()), any(), any(), any(), any(), any(), any(), any(), any(),
                anyBoolean(), anyList()))
                .thenReturn(Collections.emptyList());

        List<AutomaticReportResponse> result = automaticReportService.getAutomaticReport(
                null, null, null, null, null, null, null, null, null, null, null);

        assertNotNull(result);
        assertTrue(result.isEmpty());

        verify(automaticReportRepository).findRawPunchesForReport(
                eq(LocalDate.now()), eq(LocalDate.now()), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(false), anyList());
    }

    @Test
    @DisplayName("getAutomaticReport should handle punchDirection ALL or whitespace as null")
    void testGetAutomaticReport_PunchDirectionAllOrBlank() {
        LocalDate date = LocalDate.of(2026, 9, 15);

        when(automaticReportRepository.findRawPunchesForReport(
                eq(date), eq(date), any(), any(), any(), any(), any(), any(), isNull(), any(),
                anyBoolean(), anyList()))
                .thenReturn(Collections.emptyList());

        automaticReportService.getAutomaticReport(
                date, date, null, null, null, null, null, null, "ALL", "  ", null);

        verify(automaticReportRepository).findRawPunchesForReport(
                eq(date), eq(date), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(false), anyList());
    }

    @Test
    @DisplayName("A machine filter matches the ids its punches are stored under, by serial and by number")
    @SuppressWarnings("unchecked")
    void machineFilterUsesSerialAndNumber() {
        LocalDate date = LocalDate.of(2026, 12, 26);
        AttendanceDevice md = AttendanceDevice.builder()
                .deviceId(20L).deviceName("MD HOUSE").esslSerial("BRM9183960114").deviceNo(20)
                .deviceUsername("essl_dev_20").build();
        when(attendanceDeviceRepository.findById(20L)).thenReturn(Optional.of(md));
        when(automaticReportRepository.findRawPunchesForReport(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean(), anyList()))
                .thenReturn(Collections.emptyList());

        automaticReportService.getAutomaticReport(date, date, null, null, null, null, null, null, null, null, 20L);

        ArgumentCaptor<List<String>> keys = ArgumentCaptor.forClass(List.class);
        verify(automaticReportRepository).findRawPunchesForReport(
                eq(date), eq(date), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(true), keys.capture());
        assertEquals(List.of("eSSL-BRM9183960114", "BRM9183960114", "eSSL-20", "essl_dev_20"), keys.getValue());
        // A bare number could be another machine's: never matched.
        assertFalse(keys.getValue().contains("20"));
    }

    @Test
    @DisplayName("An unknown machine is refused, not silently ignored")
    void unknownMachineIsRefused() {
        LocalDate date = LocalDate.of(2026, 12, 26);
        when(attendanceDeviceRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> automaticReportService.getAutomaticReport(
                date, date, null, null, null, null, null, null, null, null, 99L));
        verifyNoInteractions(automaticReportRepository);
    }

    @Test
    @DisplayName("Machine list leaves out machines never approved and puts archived ones last")
    void deviceOptions() {
        when(attendanceDeviceRepository.findAll()).thenReturn(List.of(
                device(1L, "Out-Weaving", AttendanceDevice.Status.APPROVED),
                device(2L, "Old Gate", AttendanceDevice.Status.ARCHIVED),
                device(3L, "New machine X", AttendanceDevice.Status.DISCOVERED),
                device(4L, "Bad", AttendanceDevice.Status.REJECTED),
                device(5L, "md house", AttendanceDevice.Status.SUSPENDED)));

        List<ReportDeviceOption> options = automaticReportService.deviceOptions();

        assertEquals(List.of("md house", "Out-Weaving", "Old Gate"),
                options.stream().map(ReportDeviceOption::getDeviceName).toList());
    }

    private static AttendanceDevice device(Long id, String name, String status) {
        AttendanceDevice d = AttendanceDevice.builder().deviceId(id).deviceName(name).build();
        d.setStatus(status);
        return d;
    }
}
