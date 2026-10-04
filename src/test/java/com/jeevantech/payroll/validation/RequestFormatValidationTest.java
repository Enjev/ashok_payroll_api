package com.jeevantech.payroll.validation;

import com.jeevantech.payroll.dto.request.employee.BasicInfoDTO;
import com.jeevantech.payroll.dto.request.employee.ContactDetailDTO;
import com.jeevantech.payroll.dto.request.employee.CreateEmployeeRequest;
import com.jeevantech.payroll.dto.request.master.CompanyBankAccountRequest;
import com.jeevantech.payroll.dto.request.master.CompanyRequest;
import com.jeevantech.payroll.dto.request.master.WorkGradeRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Server-side mirrors of the client format rules (audit A52). No Spring context, no database. */
class RequestFormatValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private <T> Set<String> messages(T bean, Class<?>... groups) {
        return validator.validate(bean, groups).stream()
                .map(v -> v.getMessage()).collect(Collectors.toSet());
    }

    // ---------- Company ----------

    private CompanyRequest company(String phone) {
        return CompanyRequest.builder().companyCode("ABC1").companyName("Acme").phone(phone).build();
    }

    @Test
    void companyPhoneMustBeTenDigitsOrEmpty() {
        assertTrue(messages(company("9876543210")).isEmpty());
        assertTrue(messages(company(null)).isEmpty());
        assertTrue(messages(company("")).isEmpty());
        assertTrue(messages(company("+91-44-12345678")).contains("Phone number must be exactly 10 digits"));
        assertTrue(messages(company("12345")).contains("Phone number must be exactly 10 digits"));
        assertTrue(messages(company("98765432101")).contains("Phone number must be exactly 10 digits"));
    }

    // ---------- Company bank account ----------

    private CompanyBankAccountRequest bank(String ifsc, String acct) {
        return CompanyBankAccountRequest.builder().companyId(1).bankName("SBI").ifscCode(ifsc)
                .accountNumber(acct).accountType("Current Account").accountPurpose("Salary").city("Chennai").build();
    }

    @Test
    void bankAccountIfscAndNumberFormat() {
        assertTrue(messages(bank("SBIN0001234", "123456789012")).isEmpty());
        assertTrue(messages(bank("sbin0001234", "123456789012"))
                .contains("Enter valid 11-character IFSC code (e.g. SBIN0001234)"));
        assertFalse(messages(bank("SBIN1001234", "1")).isEmpty());
        assertFalse(messages(bank("SBIN000123", "1")).isEmpty());
        assertTrue(messages(bank("SBIN0001234", "12-34"))
                .contains("Account number should contain only letters and digits"));
        assertTrue(messages(bank("SBIN0001234", "1".repeat(51)))
                .contains("Account number must not exceed 50 characters"));
        assertTrue(messages(bank("SBIN0001234", "1".repeat(50))).isEmpty());
    }

    // ---------- Work grade ----------

    private WorkGradeRequest grade() {
        WorkGradeRequest r = new WorkGradeRequest();
        r.setGrade("A");
        r.setDivisionId(1L);
        r.setDepartmentId(1L);
        r.setWorkCapacityId(List.of(1L));
        r.setJobDetailId(List.of(1L));
        r.setEfficiency(new BigDecimal("100"));
        r.setSalary(BigDecimal.ZERO);
        return r;
    }

    @Test
    void workGradeValidPasses() {
        assertTrue(messages(grade()).isEmpty());
    }

    @Test
    void workGradeRequiredFields() {
        WorkGradeRequest r = grade();
        r.setDivisionId(null);
        r.setDepartmentId(null);
        r.setWorkCapacityId(List.of());
        r.setJobDetailId(null);
        Set<String> m = messages(r);
        assertTrue(m.contains("Division is required"));
        assertTrue(m.contains("Department is required"));
        assertTrue(m.contains("At least one work capacity is required"));
        assertTrue(m.contains("At least one job detail is required"));
    }

    @Test
    void workGradeRanges() {
        WorkGradeRequest r = grade();
        r.setEfficiency(new BigDecimal("100.01"));
        r.setSalary(new BigDecimal("-1"));
        Set<String> m = messages(r);
        assertTrue(m.contains("Efficiency must be between 0 and 100"));
        assertTrue(m.contains("Salary must not be negative"));
        r.setEfficiency(new BigDecimal("-0.5"));
        assertTrue(messages(r).contains("Efficiency must be between 0 and 100"));
        r.setEfficiency(null);
        r.setSalary(null);
        assertTrue(messages(r).isEmpty());
    }

    // ---------- Employee ----------

    @Test
    void contactFormatAppliesToDraftAndFullSave() {
        ContactDetailDTO c = ContactDetailDTO.builder().mobileNo("1234567890").emailId("nope").pincode(1234).build();
        for (Class<?> g : new Class<?>[] {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class}) {
            Set<String> m = messages(c, g);
            assertTrue(m.contains("Mobile number must be 10 digits starting with 6-9"));
            assertTrue(m.contains("Email should be valid"));
            assertTrue(m.contains("Pincode must be 6 digits"));
        }
        ContactDetailDTO ok = ContactDetailDTO.builder().mobileNo("9876543210").emailId("a@b.com").pincode(600001).build();
        assertTrue(messages(ok, ValidationGroups.FullSave.class).isEmpty());
        // Draft: empty contact is allowed
        assertTrue(messages(new ContactDetailDTO(), ValidationGroups.DraftSave.class).isEmpty());
    }

    @Test
    void employeeNoAndDobRules() {
        CreateEmployeeRequest r = CreateEmployeeRequest.builder().empNo("12").dob(LocalDate.now().plusDays(1)).build();
        Set<String> m = messages(r, ValidationGroups.DraftSave.class);
        assertTrue(m.contains("Employee number must be 4 to 10 digits"));
        assertTrue(m.contains("Date of birth must be in the past"));
        // Draft save does not demand a dob
        assertTrue(messages(CreateEmployeeRequest.builder().build(), ValidationGroups.DraftSave.class).isEmpty());
        // Full save does
        assertTrue(messages(CreateEmployeeRequest.builder().build(), ValidationGroups.FullSave.class)
                .contains("Date of birth is required"));
    }

    @Test
    void basicInfoDobMustBePast() {
        BasicInfoDTO b = BasicInfoDTO.builder().dob(LocalDate.now().plusDays(1)).build();
        assertTrue(messages(b, ValidationGroups.FullSave.class).contains("Date of birth must be in the past"));
    }
}
