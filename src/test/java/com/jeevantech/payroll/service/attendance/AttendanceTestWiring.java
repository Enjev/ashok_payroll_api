package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

/**
 * Points the resolver mocks that {@code @InjectMocks} hands {@link AttendanceService} at real
 * instances built over the test's mocked repositories.
 *
 * <p>Stubbing these two out with canned answers would hide exactly the behaviour most of these tests
 * exist to check — which day a punch lands on, and which direction it counts as. Mockito has already
 * injected its mock by the time {@code @BeforeEach} runs, so the mock cannot be swapped for the real
 * object; it is made to forward to one instead.
 */
final class AttendanceTestWiring {

    private AttendanceTestWiring() {}

    static void useRealResolvers(PunchDirectionResolver directionMock,
                                 AttendanceDayResolver dayMock,
                                 AttendanceDeviceRepository deviceRepository,
                                 EmpShiftRosterRepository rosterRepository,
                                 EmpAttendDailySummaryRepository dailySummaryRepository) {
        PunchDirectionResolver realDirection = new PunchDirectionResolver(deviceRepository);
        AttendanceDayResolver  realDay       = new AttendanceDayResolver(rosterRepository, dailySummaryRepository);

        lenient().when(deviceRepository.findAll()).thenReturn(List.of());

        lenient().when(directionMock.resolveDirection(any(), any()))
                .thenAnswer(i -> realDirection.resolveDirection(i.getArgument(0), i.getArgument(1)));
        lenient().when(directionMock.resolvePair(any()))
                .thenAnswer(i -> realDirection.resolvePair(i.getArgument(0)));
        lenient().when(directionMock.deviceTypeFor(any()))
                .thenAnswer(i -> realDirection.deviceTypeFor(i.getArgument(0)));
        lenient().when(directionMock.tapsOf(any()))
                .thenAnswer(i -> realDirection.tapsOf(i.getArgument(0)));

        lenient().when(dayMock.resolve(anyString(), any(), any()))
                .thenAnswer(i -> realDay.resolve(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
    }
}
