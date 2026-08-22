package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import com.jeevantech.payroll.entity.employee.EmpEducationDetail;
import com.jeevantech.payroll.entity.employee.EmpFamilyDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Assembles a {@link PersonalFileReportData} from live employee records. Read-only and
 * transactional so EmpMaster's lazy collections (family, contact, education, job, fitness)
 * resolve without extra fetch-join queries, the same pattern EmployeeService.mapToViewResponse
 * relies on.
 */
@Service
@RequiredArgsConstructor
public class PersonalFileDataService {

    private static final String COMPANY_NAME = "ASHOK TEXTILE MILLS (P) LTD";

    private final EmpMasterRepository empMasterRepository;

    @Transactional(readOnly = true)
    public PersonalFileReportData assemble(String empNo) {
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + empNo));

        return new PersonalFileReportData(
                COMPANY_NAME,
                employee.getEmpNo(),
                employee.getEmpName(),
                designation(employee),
                employee.getJobDetail() != null ? employee.getJobDetail().getDateOfJoining() : null,
                employee.getDob(),
                fatherOrHusbandName(employee),
                employee.getGender(),
                employee.getReligionLookup() != null ? employee.getReligionLookup().getLookupValue() : null,
                highestQualification(employee),
                designation(employee),
                address(employee, "CURRENT"),
                address(employee, "PERMANENT"),
                mobileNumber(employee),
                employee.getFitnessDetail() != null && employee.getFitnessDetail().getBloodGroup() != null
                        ? employee.getFitnessDetail().getBloodGroup().getLookupValue() : null,
                employee.getPhoto()
        );
    }

    private String designation(EmpMaster employee) {
        return employee.getJobDetail() != null && employee.getJobDetail().getDesignation() != null
                ? employee.getJobDetail().getDesignation().getLookupValue() : null;
    }

    /**
     * "Father's / Husband's Name" is one printed field on the reference form; family
     * records don't distinguish which relation fills it, so Father wins when both a
     * Father and a Spouse record exist.
     */
    private String fatherOrHusbandName(EmpMaster employee) {
        List<EmpFamilyDetail> family = employee.getFamilyDetails();
        if (family == null || family.isEmpty()) {
            return null;
        }
        Optional<EmpFamilyDetail> father = family.stream()
                .filter(f -> f.getRelationType() != null && "Father".equalsIgnoreCase(f.getRelationType().getLookupValue()))
                .findFirst();
        if (father.isPresent()) {
            return father.get().getRelationName();
        }
        return family.stream()
                .filter(f -> f.getRelationType() != null && "Spouse".equalsIgnoreCase(f.getRelationType().getLookupValue()))
                .map(EmpFamilyDetail::getRelationName)
                .findFirst()
                .orElse(null);
    }

    private String highestQualification(EmpMaster employee) {
        List<EmpEducationDetail> education = employee.getEducationDetails();
        if (education == null || education.isEmpty()) {
            return null;
        }
        return education.stream()
                .max(Comparator.comparing(EmpEducationDetail::getYearPass, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(EmpEducationDetail::getQualification)
                .filter(q -> q != null)
                .map(q -> q.getLookupValue())
                .orElse(null);
    }

    private String address(EmpMaster employee, String addressType) {
        EmpContactDetail contact = employee.getContactByType(addressType);
        if (contact == null) {
            contact = employee.getPrimaryContact();
        }
        return contact != null ? contact.getAddress() : null;
    }

    /**
     * The reference form prints one mobile number regardless of address type;
     * current-address contact takes priority, falling back to whichever contact has one.
     */
    private String mobileNumber(EmpMaster employee) {
        List<EmpContactDetail> contacts = employee.getContactDetails();
        if (contacts == null || contacts.isEmpty()) {
            return null;
        }
        EmpContactDetail current = employee.getContactByType("CURRENT");
        if (current != null && current.getMobileNo() != null) {
            return current.getMobileNo();
        }
        return contacts.stream()
                .map(EmpContactDetail::getMobileNo)
                .filter(m -> m != null && !m.isBlank())
                .findFirst()
                .orElse(null);
    }
}
