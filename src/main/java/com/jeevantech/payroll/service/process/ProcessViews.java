package com.jeevantech.payroll.service.process;

import java.time.LocalDateTime;
import java.util.List;

/** What the Payroll Process page is given. */
public final class ProcessViews {

    private ProcessViews() {}

    public static final String LOCKED = "LOCKED";
    public static final String TODO = "TODO";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String DONE = "DONE";
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";

    /**
     * @param status      LOCKED (an earlier step is not finished), TODO, IN_PROGRESS, DONE or NOT_APPLICABLE
     * @param done,total  how many of the batch's employees (or items) are through this step
     * @param lockedReason why it cannot be started yet, when LOCKED
     * @param canMarkNotApplicable only optional manual steps
     */
    public record StepView(int number, String key, String title, String description, boolean mandatory,
                           String kind, String status, int done, int total, String message, String lockedReason,
                           boolean canMarkNotApplicable, String openPath, String completedBy,
                           LocalDateTime completedAt, String remark) {}

    public record RunInfo(Long id, String status, String approvedBy, String triggeredBy) {}

    public record BatchView(long id, String payMonth, String name, String scopeType, String scopeDesc,
                            String status, int memberCount, int heldCount, boolean membershipFrozen,
                            RunInfo run, int currentStep, boolean enforced, List<StepView> steps,
                            String createdBy, LocalDateTime createdAt) {}

    public record MemberView(String empNo, String empName, String state, String holdReason, String heldBy,
                             LocalDateTime heldAt, String attendanceStatus, boolean attendanceStale) {}

    public record FinalizeResult(int finalized, int alreadyFinalized, List<Failure> failed) {}

    public record Failure(String empNo, String reason) {}

    public record CreateResult(long batchId, int added, List<String> alreadyInOtherBatch,
                               List<String> notActive, List<String> joinsAfterMonth) {}
}
