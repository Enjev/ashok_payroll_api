package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.master.ShiftMasterRequest;
import com.jeevantech.payroll.dto.response.master.ShiftMasterResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MasterShiftServiceTest {

    @Mock
    private MasterShiftRepository masterShiftRepository;

    @InjectMocks
    private MasterShiftService masterShiftService;

    @Test
    void testUpdateShift_SpansMidnightWithoutIsNextDay_AutoCorrects() {
        // Arrange
        Integer shiftId = 1;
        
        MasterShift existingShift = MasterShift.builder()
                .shiftId(shiftId)
                .shiftCode("NS")
                .shiftName("Night Shift")
                .startTime(LocalTime.of(18, 0))
                .endTime(LocalTime.of(2, 0))
                .isNextDay(false)
                .isActive(true)
                .build();
                
        ShiftMasterRequest request = ShiftMasterRequest.builder()
                .shiftCode("NS")
                .shiftName("Night Shift")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0)) // 22:00 to 06:00 is 8 hours (480 mins)
                .isNextDay(null) // Deliberately omit this to trigger the fallback auto-correction
                .breakDurationMins(60) // 1 hour break
                .build();

        when(masterShiftRepository.findById(shiftId)).thenReturn(Optional.of(existingShift));
        
        // Mock save to return the saved entity
        when(masterShiftRepository.save(any(MasterShift.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        masterShiftService.updateShift(shiftId, request);

        // Assert
        ArgumentCaptor<MasterShift> shiftCaptor = ArgumentCaptor.forClass(MasterShift.class);
        verify(masterShiftRepository).save(shiftCaptor.capture());
        
        MasterShift savedShift = shiftCaptor.getValue();
        
        // The service should have recognized the midnight span and forced isNextDay = true
        assertThat(savedShift.getIsNextDay()).isTrue();
        
        // Total duration: 8 hours (480 mins). Work duration: 480 - 60 (break) = 420 mins.
        assertThat(savedShift.getWorkDurationMins()).isEqualTo(420);
    }
}
