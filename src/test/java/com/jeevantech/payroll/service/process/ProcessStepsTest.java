package com.jeevantech.payroll.service.process;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Process steps - the order HR is held to")
class ProcessStepsTest {

    @Test
    @DisplayName("keys are unique and the order is the one agreed")
    void order() {
        List<String> keys = ProcessSteps.ALL.stream().map(ProcessSteps.Def::key).toList();
        assertThat(keys).doesNotHaveDuplicates().containsExactly(
                "READINESS", "ATTENDANCE_SYNC", "ATTENDANCE_FINALIZE", "OVERTIME", "INCENTIVES",
                "ALLOWANCE_DEDUCTION", "LOANS_EL", "PREVIEW", "RUN_PAYROLL", "APPROVE", "PUBLISH", "DISTRIBUTE");
    }

    @Test
    @DisplayName("only overtime, incentives and loans/EL may be skipped, and only because they are manual")
    void optionalSteps() {
        List<String> optional = ProcessSteps.ALL.stream().filter(d -> !d.mandatory()).map(ProcessSteps.Def::key).toList();
        assertThat(optional).containsExactlyInAnyOrder("OVERTIME", "INCENTIVES", "LOANS_EL");
        assertThat(ProcessSteps.ALL.stream().filter(d -> !d.mandatory()))
                .allMatch(d -> d.kind() == ProcessSteps.Kind.MANUAL);
    }

    @Test
    @DisplayName("system-derived steps cannot be ticked by hand")
    void autoSteps() {
        assertThat(ProcessSteps.def("ATTENDANCE_FINALIZE").kind()).isEqualTo(ProcessSteps.Kind.AUTO);
        assertThat(ProcessSteps.def("APPROVE").kind()).isEqualTo(ProcessSteps.Kind.AUTO);
        assertThat(ProcessSteps.def("PREVIEW").kind()).isEqualTo(ProcessSteps.Kind.MANUAL);
        assertThat(ProcessSteps.def("nope")).isNull();
    }
}
