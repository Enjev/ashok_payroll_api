package com.jeevantech.payroll.service.attendance.push;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.AttendanceDeviceLog;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Writes the per-machine event trail (discovered, approved, went offline, punches recovered...). */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceEventLog {

    private final AttendanceDeviceLogRepository logRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public void record(AttendanceDevice device, String eventType, Map<String, ?> data) {
        String json = null;
        if (data != null && !data.isEmpty()) {
            try {
                json = objectMapper.writeValueAsString(data);
            } catch (JsonProcessingException e) {
                log.warn("Could not serialise device event data for {}: {}", eventType, e.getMessage());
            }
        }
        logRepository.save(AttendanceDeviceLog.builder()
                .device(device)
                .eventType(eventType)
                .eventData(json)
                .build());
    }

    public void record(AttendanceDevice device, String eventType) {
        record(device, eventType, null);
    }
}
