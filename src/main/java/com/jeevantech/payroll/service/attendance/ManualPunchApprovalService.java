package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.request.tams.ManualPunchActionDTO;
import com.jeevantech.payroll.dto.response.tams.ManualPunchRequestResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;

/**
 * Manual punch-in entries wait for approval before they become attendance.
 */
public interface ManualPunchApprovalService {

    /** Raise a request. Nothing is written to the attendance tables until it is approved. */
    ManualPunchRequestResponse createRequest(ManualAttendanceRequest request, String requesterEmpNo);

    /** Approve (applies the entry as attendance) or reject a pending request. */
    ManualPunchRequestResponse processAction(Long id, ManualPunchActionDTO action, String actorEmpNo);

    /** The requester withdraws a request that nobody has decided yet. */
    ManualPunchRequestResponse cancelRequest(Long id, String actorEmpNo);

    ManualPunchRequestResponse getById(Long id);

    List<ManualPunchRequestResponse> getForEmployeeAndDate(String empNo, LocalDate attendDate);

    Page<ManualPunchRequestResponse> search(String search, String status, String empNo, Integer branchId,
                                            Integer departmentId, LocalDate fromDate, LocalDate toDate,
                                            Pageable pageable);

    ManualPunchSummaryResponse getSummary();
}
