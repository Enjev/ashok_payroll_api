package com.jeevantech.payroll.entity.master;

/**
 * The wage a benefit's above-ceiling rates are applied to.
 *
 * <ul>
 *   <li>{@link #CEILING} - the contributory base is capped at the ceiling limit (PF).</li>
 *   <li>{@link #ACTUAL}  - the contributory base is the actual earned wage, uncapped.</li>
 * </ul>
 */
public enum AboveCeilingBase {
    CEILING,
    ACTUAL
}
