package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.leave.EarnedLeaveFilterRequest;
import com.jeevantech.payroll.dto.request.leave.ElGrantRequest;
import com.jeevantech.payroll.dto.request.leave.ElOpeningRequest;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.leave.ElLedgerRowResponse;
import com.jeevantech.payroll.dto.response.leave.ElOpeningImportResult;
import com.jeevantech.payroll.dto.response.leave.ElSummaryResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Earned Leave management: the list screen, the imported opening values, the month-by-month ledger
 * and the grants that land on payslips. The ledger itself is maintained by {@link ElLedgerService}
 * as attendance is finalized and reverted.
 */
public interface EarnedLeaveService {

    PagedResponse<ElSummaryResponse> getPagedEarnedLeaves(EarnedLeaveFilterRequest request);

    ElLedgerRowResponse.History getLedger(String empNo, Integer year);

    ElSummaryResponse saveOpening(String empNo, ElOpeningRequest request);

    ElOpeningImportResult importOpening(MultipartFile file);

    byte[] openingTemplate();

    /**
     * Posts EL ledger rows from attendance that was finalized before the ledger existed.
     * Repeatable; never touches attendance or payroll.
     *
     * @param fromMonth {@code YYYY-MM}
     * @param toMonth   {@code YYYY-MM}
     */
    ElLedgerService.BackfillResult backfill(String fromMonth, String toMonth);

    /** Grants EL to each employee; employees that cannot be granted come back in the result, not as an error. */
    ElGrantResult grant(ElGrantRequest request, String grantedBy);

    void cancelGrant(Long grantId);

    record ElGrantResult(int granted, List<String> errors) { }
}
