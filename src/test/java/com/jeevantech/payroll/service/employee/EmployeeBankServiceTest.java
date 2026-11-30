package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.BankDetailDTO;
import com.jeevantech.payroll.entity.employee.EmpBankDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EmployeeBankServiceTest {

    private final EmployeeBankService service = new EmployeeBankService(null, null);

    private static EmpMaster employee() {
        EmpMaster e = new EmpMaster();
        e.setBankDetails(new ArrayList<>());
        return e;
    }

    private static BankDetailDTO dto(String acNo, boolean primary, String status) {
        return BankDetailDTO.builder().acNo(acNo).nameInBank("NAME").ifscCode("DBSS0IN0811")
                .status(status).isPrimary(primary).accountType("SALARY").build();
    }

    private static long primaries(EmpMaster e) {
        return e.getBankDetails().stream().filter(b -> Boolean.TRUE.equals(b.getIsPrimary())).count();
    }

    @Test
    @DisplayName("Saving the same account again updates it instead of adding a row")
    void sameAccountTwiceIsOneRow() {
        EmpMaster e = employee();
        service.saveBankDetails(e, List.of(dto("8811010003418802", true, "Operative")));
        service.saveBankDetails(e, List.of(dto("8811010003418802", true, "Operative")));
        assertEquals(1, e.getBankDetails().size());
    }

    @Test
    @DisplayName("The same account number twice in one payload collapses to one row")
    void duplicateInsidePayload() {
        EmpMaster e = employee();
        service.saveBankDetails(e, List.of(dto("8811010003418802", true, "Operative"),
                dto(" 8811010003418802 ", false, "Operative")));
        assertEquals(1, e.getBankDetails().size());
        assertEquals(1, primaries(e));
    }

    @Test
    @DisplayName("Repeated draft saves with no account number never pile up rows (employee 13183)")
    void numberlessDraftDoesNotMultiply() {
        EmpMaster e = employee();
        BankDetailDTO draft = BankDetailDTO.builder().nameInBank("NAME").status("Operative").build(); // name, no number
        for (int i = 0; i < 4; i++) service.saveBankDetails(e, List.of(draft));
        assertEquals(1, e.getBankDetails().size());
        assertNull(e.getBankDetails().get(0).getAcNo());
    }

    @Test
    @DisplayName("A blank form row is ignored")
    void blankRowIgnored() {
        EmpMaster e = employee();
        service.saveBankDetails(e, List.of(dto("8811010003418802", true, "Operative"),
                BankDetailDTO.builder().build()));
        assertEquals(1, e.getBankDetails().size());
    }

    @Test
    @DisplayName("A row with only branch/IFSC filled in and no account number or name is not saved")
    void branchOnlyRowNotSaved() {
        EmpMaster e = employee();
        BankDetailDTO branchOnly = BankDetailDTO.builder().ifscCode("DBSS0IN0811").branchName("0IN0811")
                .status("Operative").isPrimary(true).build();
        service.saveBankDetails(e, List.of(dto("8811010003418802", true, "Operative"), branchOnly, branchOnly));
        assertEquals(1, e.getBankDetails().size());
    }

    @Test
    @DisplayName("Two accounts flagged primary end up with exactly one primary")
    void onlyOnePrimary() {
        EmpMaster e = employee();
        service.saveBankDetails(e, List.of(dto("111111111111", true, "Operative"),
                dto("222222222222", true, "Operative")));
        assertEquals(2, e.getBankDetails().size());
        assertEquals(1, primaries(e));
        assertEquals("111111111111", e.getBankDetails().stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsPrimary())).findFirst().get().getAcNo());
    }

    @Test
    @DisplayName("No primary flagged: the first operative account becomes primary")
    void noPrimaryGetsOne() {
        EmpMaster e = employee();
        service.saveBankDetails(e, List.of(dto("111111111111", false, "In-operative"),
                dto("222222222222", false, "Operative")));
        assertEquals(1, primaries(e));
        assertEquals("222222222222", e.getBankDetails().stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsPrimary())).findFirst().get().getAcNo());
    }

    @Test
    @DisplayName("An in-operative account cannot stay primary")
    void inoperativeNotPrimary() {
        EmpMaster e = employee();
        service.saveBankDetails(e, List.of(dto("111111111111", true, "In-operative"),
                dto("222222222222", false, "Operative")));
        assertEquals("222222222222", e.getBankDetails().stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsPrimary())).findFirst().get().getAcNo());
    }

    @Test
    @DisplayName("Existing duplicate rows collapse on the next save; removed accounts are dropped")
    void existingDuplicatesCleanedAndRemovedDropped() {
        EmpMaster e = employee();
        for (String ac : new String[]{"111111111111", "111111111111", "333333333333"}) {
            e.getBankDetails().add(EmpBankDetail.builder().employee(e).acNo(ac).isPrimary(true).status("Operative").build());
        }
        service.saveBankDetails(e, List.of(dto("111111111111", true, "Operative")));
        assertEquals(1, e.getBankDetails().size());
        assertEquals(1, primaries(e));
    }
}
