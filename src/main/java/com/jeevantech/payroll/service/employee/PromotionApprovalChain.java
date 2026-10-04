package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.exception.ValidationException;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Pure rules of the employee promotion approval chain (no database, no Spring).
 *
 * <p>Level 1 is the creation by the Supervisor. The approvals then run strictly in order
 * HOD(1) -> GM(2) -> MD(3). Authority is hierarchical: a caller can act on the current stage iff their
 * level (highest stage permission held) is at or above it. The creator can never act, stages cannot be
 * skipped, and one person may sign consecutive stages they are entitled to.
 */
public final class PromotionApprovalChain {

    public static final String HOD = "HOD";
    public static final String GM = "GM";
    public static final String MD = "MD";
    /** Stage name used in the trail for the creation (Level 1). */
    public static final String SUPERVISOR = "SUPERVISOR";

    /** Approval stages in the order they must be signed. */
    public static final List<String> STAGES = List.of(HOD, GM, MD);

    private PromotionApprovalChain() {
    }

    /** Authority (permission string) that owns a stage. */
    public static String authorityFor(String stage) {
        return switch (stage) {
            case HOD -> "PROMOTION_APPROVAL:APPROVE_HOD";
            case GM -> "PROMOTION_APPROVAL:APPROVE_GM";
            case MD -> "PROMOTION_APPROVAL:APPROVE_MD";
            default -> throw new IllegalArgumentException("Unknown promotion approval stage: " + stage);
        };
    }

    public static String label(String stage) {
        return switch (stage) {
            case HOD -> "Head of Department (HOD)";
            case GM -> "General Manager (GM)";
            case MD -> "Managing Director (MD)";
            case SUPERVISOR -> "Supervisor (creation)";
            default -> stage;
        };
    }

    /** The stage after the given one, or null when the given stage is the last (MD). */
    public static String nextStage(String stage) {
        int i = STAGES.indexOf(stage);
        return i < 0 || i + 1 >= STAGES.size() ? null : STAGES.get(i + 1);
    }

    /** Level of a stage: HOD=1, GM=2, MD=3 (0 for anything else). */
    public static int level(String stage) {
        return STAGES.indexOf(stage) + 1;
    }

    /** Highest stage permission held among APPROVE_HOD / APPROVE_GM / APPROVE_MD (0 = none). Admin holds all, so is MD-level. */
    public static int callerLevel(Collection<String> authorities) {
        if (authorities == null) return 0;
        int best = 0;
        for (String s : STAGES) {
            if (authorities.contains(authorityFor(s))) best = Math.max(best, level(s));
        }
        return best;
    }

    /** Stages the caller may sign: every stage at or below the caller's level. */
    public static List<String> stagesHeldBy(Collection<String> authorities) {
        int lvl = callerLevel(authorities);
        return STAGES.stream().filter(s -> level(s) <= lvl).toList();
    }

    private static String levelName(int level) {
        return switch (level) {
            case 1 -> "HOD";
            case 2 -> "GM";
            case 3 -> "MD";
            default -> "";
        };
    }

    /**
     * Trail prefix when a higher-level approver signs a lower stage (for example
     * "Approved on behalf of HOD by an MD-level approver"), or null when signing at the caller's own level.
     */
    public static String onBehalfNote(String verb, String stage, Collection<String> authorities) {
        int lvl = callerLevel(authorities);
        if (lvl <= level(stage)) return null;
        String article = lvl == 3 ? "an" : "a";
        return verb + " on behalf of " + stage + " by " + article + " " + levelName(lvl) + "-level approver";
    }

    /** Combines the on-behalf note with the user's remarks (note alone when remarks are blank). */
    public static String withOnBehalfNote(String note, String remarks) {
        if (note == null) return remarks;
        return remarks == null || remarks.isBlank() ? note : note + ". " + remarks;
    }

    /**
     * Why the caller may not act on a promotion standing at {@code currentStage}, or null when they may.
     * A caller may act iff their level is at or above the stage's level; the creator can never act.
     * Stages are sequential, so a stage can never be signed twice; one person may sign consecutive stages.
     *
     * @param requestedStage stage the screen believed it was acting on (null = not stated)
     * @param creator        emp_no of the person who created the promotion
     */
    public static String refusalReason(String currentStage, String requestedStage, String actor, String creator,
                                       Set<String> authorities) {
        if (currentStage == null || !STAGES.contains(currentStage)) {
            return "This promotion is not waiting for an approval.";
        }
        if (actor == null || actor.isBlank()) {
            return "Your login is not linked to an employee, so you cannot approve promotions.";
        }
        if (requestedStage != null && !requestedStage.isBlank() && !currentStage.equals(requestedStage)) {
            return "This promotion is now waiting for " + label(currentStage)
                    + ". Approval stages cannot be skipped or taken out of order. Reload the list.";
        }
        if (actor.equals(creator)) {
            return "You created this promotion, so you cannot approve or reject it.";
        }
        int lvl = callerLevel(authorities);
        if (lvl == 0) {
            return "You do not hold a promotion approval permission.";
        }
        if (lvl < level(currentStage)) {
            String needed = switch (currentStage) {
                case GM -> "a General Manager or Managing Director";
                default -> "a Managing Director";
            };
            String can = lvl == 1 ? "the HOD stage" : "the HOD and GM stages";
            return "This stage needs " + needed + "; you can only approve " + can + ".";
        }
        return null;
    }

    /** Throws {@link ValidationException} with a user-safe message when the caller may not act. */
    public static void assertCanAct(String currentStage, String requestedStage, String actor, String creator,
                                    Set<String> authorities) {
        String reason = refusalReason(currentStage, requestedStage, actor, creator, authorities);
        if (reason != null) throw new ValidationException(reason);
    }
}
