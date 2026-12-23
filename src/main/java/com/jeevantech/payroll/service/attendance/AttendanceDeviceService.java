package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.*;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceLoginResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceResponse;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.AttendanceDeviceLog;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.InvalidCredentialsException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceLogRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.security.JwtTokenProvider;
import com.jeevantech.payroll.service.system.DeviceAuthThrottle;
import com.jeevantech.payroll.service.system.RateLimitService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZonedDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceDeviceService {

    private final AttendanceDeviceRepository deviceRepository;
    private final AttendanceDeviceLogRepository deviceLogRepository;
    private final MasterBranchRepository branchRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AttendanceService attendanceService;
    private final RateLimitService rateLimitService;
    private final DeviceAuthThrottle deviceAuthThrottle;

    @org.springframework.beans.factory.annotation.Value("${biometric.push.offline-minutes:5}")
    private int offlineMinutes = 5;

    // ==================== Device CRUD ====================

    @Transactional
    public DeviceResponse registerDevice(DeviceRegistrationRequest request) {
        String username = request.getDeviceUsername();
        if (username == null || username.isBlank()) {
            if (request.getEsslSerial() != null && !request.getEsslSerial().isBlank()) {
                username = "essl_" + request.getEsslSerial().trim().toLowerCase();
            } else if (request.getDeviceNo() != null) {
                username = "essl_dev_" + request.getDeviceNo();
            } else {
                username = "dev_" + UUID.randomUUID().toString().substring(0, 8);
            }
        }

        if (deviceRepository.existsByDeviceUsername(username)) {
            throw new DuplicateResourceException(
                    "Device with username '" + username + "' already exists");
        }
        boolean isEssl = (request.getEsslSerial() != null && !request.getEsslSerial().isBlank())
                || request.getDeviceNo() != null;
        if (request.getEsslSerial() != null && !request.getEsslSerial().isBlank()
                && deviceRepository.findByEsslSerialIgnoreCase(request.getEsslSerial().trim()).stream()
                .anyMatch(o -> !AttendanceDevice.Status.ARCHIVED.equals(o.getStatus()))) {
            throw new DuplicateResourceException(
                    "A machine with serial '" + request.getEsslSerial().trim() + "' already exists");
        }

        MasterBranch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Branch not found with ID: " + request.getBranchId()));

        String rawPassword = (request.getPassword() != null && !request.getPassword().isBlank())
                ? request.getPassword()
                : "essl_auto_" + UUID.randomUUID().toString().substring(0, 8);

        String rawPin = (request.getPin() != null && !request.getPin().isBlank())
                ? request.getPin()
                : "000000";

        AttendanceDevice device = AttendanceDevice.builder()
                .deviceName(request.getDeviceName())
                .deviceNo(request.getDeviceNo())
                .deviceType(request.getDeviceType() != null ? request.getDeviceType().toUpperCase() : "IN_AND_OUT")
                .esslSerial(request.getEsslSerial())
                .locationId(request.getLocationId())
                .deviceUsername(username)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .pinHash(passwordEncoder.encode(rawPin))
                .branch(branch)
                .isActive(true)
                .deviceKind(isEssl ? AttendanceDevice.Kind.ESSL : AttendanceDevice.Kind.KIOSK)
                .status(AttendanceDevice.Status.APPROVED)
                .approvedBy(com.jeevantech.payroll.security.SecurityUtils.currentActorId().orElse(null))
                .approvedAt(ZonedDateTime.now())
                .build();

        device = deviceRepository.save(device);
        log.info("Device registered: username={}, branch={}", device.getDeviceUsername(), branch.getBranchName());

        logDeviceEvent(device, "REGISTERED", null);
        return mapToResponse(device);
    }

    public DeviceResponse getDevice(Long deviceId) {
        AttendanceDevice device = findDeviceById(deviceId);
        return mapToResponse(device);
    }

    public Page<DeviceResponse> listDevices(Pageable pageable) {
        return listDevices(null, pageable);
    }

    /** @param search optional text matched against name / machine no / serial / username / location / branch */
    public Page<DeviceResponse> listDevices(String search, Pageable pageable) {
        return deviceRepository.search(toSearchPattern(search), pageable).map(this::mapToResponse);
    }

    /** Lower-cased {@code %term%} LIKE pattern, or "" when there is nothing to search for. */
    public static String toSearchPattern(String search) {
        if (search == null || search.isBlank()) {
            return "";
        }
        return "%" + search.trim().toLowerCase(java.util.Locale.ROOT) + "%";
    }

    @Transactional
    public DeviceResponse updateDevice(Long deviceId, DeviceUpdateRequest request) {
        AttendanceDevice device = findDeviceById(deviceId);

        if (request.getDeviceName() != null) {
            device.setDeviceName(request.getDeviceName());
        }
        if (request.getDeviceNo() != null) {
            device.setDeviceNo(request.getDeviceNo());
        }
        if (request.getDeviceType() != null) {
            device.setDeviceType(request.getDeviceType().toUpperCase());
        }
        if (request.getEsslSerial() != null) {
            device.setEsslSerial(request.getEsslSerial());
        }
        if (request.getLocationId() != null) {
            device.setLocationId(request.getLocationId());
        }
        if (request.getPin() != null) {
            device.setPinHash(passwordEncoder.encode(request.getPin()));
        }
        if (request.getBranchId() != null) {
            MasterBranch branch = branchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Branch not found with ID: " + request.getBranchId()));
            device.setBranch(branch);
        }
        if (request.getDeviceTimezone() != null && !request.getDeviceTimezone().isBlank()) {
            try {
                device.setDeviceTimezone(java.time.ZoneId.of(request.getDeviceTimezone().strip()).getId());
            } catch (Exception e) {
                throw new com.jeevantech.payroll.exception.ValidationException(
                        "Unknown time zone: " + request.getDeviceTimezone());
            }
        }
        // A machine's state is changed with approve / suspend / resume / archive, which keep the
        // status and the flag together. Only a kiosk is switched on and off here.
        if (request.getIsActive() != null && AttendanceDevice.Kind.KIOSK.equals(device.getDeviceKind())
                && !AttendanceDevice.Status.ARCHIVED.equals(device.getStatus())) {
            device.setIsActive(request.getIsActive());
            device.setStatus(request.getIsActive() ? AttendanceDevice.Status.APPROVED
                    : AttendanceDevice.Status.SUSPENDED);
        }

        device = deviceRepository.save(device);
        log.info("Device updated: id={}, username={}", device.getDeviceId(), device.getDeviceUsername());

        logDeviceEvent(device, "UPDATED", null);
        return mapToResponse(device);
    }

    /**
     * "Delete" archives the device: it leaves service and keeps its history. Nothing is ever removed.
     */
    @Transactional
    public void deactivateDevice(Long deviceId) {
        AttendanceDevice device = findDeviceById(deviceId);
        device.setIsActive(false);
        device.setStatus(AttendanceDevice.Status.ARCHIVED);
        device.setPushProcessingEnabled(false);
        deviceRepository.save(device);
        log.info("Device archived: id={}, username={}", device.getDeviceId(), device.getDeviceUsername());
        logDeviceEvent(device, "ARCHIVED", null);
    }

    // ==================== Device Authentication ====================

    @Transactional
    public DeviceLoginResponse deviceLogin(DeviceLoginRequest request, String clientIp) {
        // Keyed by (device, IP) only when the device exists; unknown usernames share one per-IP key,
        // so an attacker cannot mint unlimited keys by inventing names.
        AttendanceDevice device = deviceRepository.findByDeviceUsername(request.getUsername()).orElse(null);
        String throttleKey = DeviceAuthThrottle.key(device != null ? device.getDeviceId() : null, clientIp);
        deviceAuthThrottle.checkNotLocked(throttleKey);
        if (device == null) {
            deviceAuthThrottle.recordFailure(throttleKey);
            throw new InvalidCredentialsException("Invalid device credentials");
        }

        if (!device.getIsActive()) {
            throw new InvalidCredentialsException("Device is deactivated. Contact administrator.");
        }

        // Biometric machines have no kiosk login; a missing hash must never be tried against a password.
        if (!AttendanceDevice.Kind.KIOSK.equals(device.getDeviceKind()) || device.getPasswordHash() == null) {
            deviceAuthThrottle.recordFailure(throttleKey);
            throw new InvalidCredentialsException("Invalid device credentials");
        }

        if (!passwordEncoder.matches(request.getPassword(), device.getPasswordHash())) {
            logDeviceEvent(device, "LOGIN_FAILED", "{\"reason\": \"invalid_password\"}");
            deviceAuthThrottle.recordFailure(throttleKey);
            throw new InvalidCredentialsException("Invalid device credentials");
        }

        // Android device ID binding
        boolean firstLogin = false;
        if (request.getAndroidDeviceId() != null && !request.getAndroidDeviceId().isEmpty()) {
            if (device.getAndroidDeviceId() == null) {
                // First login - bind the device ID
                device.setAndroidDeviceId(request.getAndroidDeviceId());
                firstLogin = true;
                log.info("Device ID bound: username={}, androidId={}",
                        device.getDeviceUsername(), request.getAndroidDeviceId());
            } else if (!device.getAndroidDeviceId().equals(request.getAndroidDeviceId())) {
                logDeviceEvent(device, "LOGIN_FAILED",
                        "{\"reason\": \"device_id_mismatch\", \"expected\": \"" + device.getAndroidDeviceId() + "\"}");
                deviceAuthThrottle.recordFailure(throttleKey);
                throw new InvalidCredentialsException(
                        "This account is bound to a different device. Contact administrator.");
            }
        }

        deviceAuthThrottle.recordSuccess(throttleKey);

        // Update last login
        device.setLastLoginAt(ZonedDateTime.now());
        deviceRepository.save(device);

        // Generate device-scoped JWT
        Integer branchId = device.getBranch() != null ? device.getBranch().getBranchId() : null;
        String token = jwtTokenProvider.generateDeviceToken(
                device.getDeviceUsername(), device.getDeviceId(), branchId);

        logDeviceEvent(device, "LOGIN", firstLogin ? "{\"first_login\": true}" : null);

        return DeviceLoginResponse.builder()
                .accessToken(token)
                .deviceId(device.getDeviceId())
                .deviceName(device.getDeviceName())
                .deviceUsername(device.getDeviceUsername())
                .locationId(device.getLocationId())
                .branchId(branchId)
                .branchName(device.getBranch() != null ? device.getBranch().getBranchName() : null)
                .firstLogin(firstLogin)
                .build();
    }

    public void resetDevicePassword(Long deviceId, String newPassword) {
        AttendanceDevice device = findDeviceById(deviceId);
        device.setPasswordHash(passwordEncoder.encode(newPassword));
        deviceRepository.save(device);
        logDeviceEvent(device, "PASSWORD_RESET", "{\"status\": \"success\"}");
        log.info("Reset password for device ID: {}", deviceId);
    }

    public void validatePin(PinValidationRequest request, String clientIp) {
        AttendanceDevice device = deviceRepository.findById(request.getDeviceId()).orElse(null);
        String throttleKey = DeviceAuthThrottle.key(device != null ? device.getDeviceId() : null, clientIp);
        deviceAuthThrottle.checkNotLocked(throttleKey);
        if (device == null) {
            deviceAuthThrottle.recordFailure(throttleKey);
            throw new ResourceNotFoundException("Device not found");
        }

        boolean valid = device.getPinHash() != null
                && passwordEncoder.matches(request.getPin(), device.getPinHash());

        logDeviceEvent(device, "PIN_ATTEMPT",
                valid ? "{\"result\": \"success\"}" : "{\"result\": \"failed\"}");

        if (!valid) {
            log.warn("Invalid PIN attempt for device: id={}", device.getDeviceId());
            deviceAuthThrottle.recordFailure(throttleKey);
            throw new InvalidCredentialsException("Incorrect PIN. Please try again.");
        }
        deviceAuthThrottle.recordSuccess(throttleKey);
    }

    // ==================== Face Punch (Server-to-Server) ====================

    public AttendanceSummaryResponse recordFacePunch(FacePunchRequest request) {
        // Validate device exists and is active
        AttendanceDevice device = deviceRepository.findByDeviceUsername(request.getDeviceUsername())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Device not found: " + request.getDeviceUsername()));

        if (!device.getIsActive()) {
            throw new InvalidCredentialsException("Device is deactivated");
        }

        // Build standard punch request with face metadata
        PunchRequest punchRequest = PunchRequest.builder()
                .empNo(request.getEmpNo())
                .branchId(device.getBranch() != null ? device.getBranch().getBranchId() : 1)
                .punchDirection(request.getPunchDirection())
                .deviceId(request.getDeviceUsername())
                .punchLocation(device.getDeviceName())
                .punchTime(request.getPunchTime())
                .build();

        // Record the punch through existing attendance service
        AttendanceSummaryResponse summary = attendanceService.recordPunch(punchRequest);

        logDeviceEvent(device, "PUNCH",
                "{\"emp_no\": \"" + request.getEmpNo() + "\", \"direction\": \"" +
                request.getPunchDirection() + "\", \"confidence\": " + request.getFaceMatchConfidence() + "}");

        log.info("Face punch recorded: empNo={}, direction={}, device={}, confidence={}",
                request.getEmpNo(), request.getPunchDirection(),
                request.getDeviceUsername(), request.getFaceMatchConfidence());

        return summary;
    }

    // ==================== Helpers ====================

    private AttendanceDevice findDeviceById(Long deviceId) {
        return deviceRepository.findById(deviceId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Device not found with ID: " + deviceId));
    }

    private void logDeviceEvent(AttendanceDevice device, String eventType, String eventData) {
        AttendanceDeviceLog logEntry = AttendanceDeviceLog.builder()
                .device(device)
                .eventType(eventType)
                .eventData(eventData)
                .build();
        deviceLogRepository.save(logEntry);
    }

    private DeviceResponse mapToResponse(AttendanceDevice device) {
        return com.jeevantech.payroll.service.attendance.push.MachineMapper.toResponse(device, offlineMinutes);
    }
}
