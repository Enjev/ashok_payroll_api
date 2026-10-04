package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.salary.EmpItDeclaration;
import com.jeevantech.payroll.entity.salary.EmpPoi;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.salary.EmpItDeclarationRepository;
import com.jeevantech.payroll.repository.salary.EmpPoiRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service managing Proof of Investment (POI) documents.
 *
 * NOTE ON CLIENT REQUIREMENTS:
 * POI submissions and verifications are managed independently for record keeping and audit,
 * and are NOT wired to the monthly salary calculation engine (SalaryCalculationService / PayrollRunService).
 * Tax exemptions/rebates are not automatically computed in payroll runs as per client requirements.
 */
@Service
@RequiredArgsConstructor
public class SalaryPoiService {

    private final FileStorageService fileStorageService;
    private final EmpPoiRepository poiRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpItDeclarationRepository declarationRepository;
    private final MasterCommonLookupRepository lookupRepository;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(String empNo, String fy) {
        return poiRepository.findByEmployee_EmpNoAndFinancialYearOrderByCreatedDateTimeDesc(empNo, fy).stream()
                .map(this::toMap)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAll(String fy) {
        return poiRepository.findByFinancialYearOrderByCreatedDateTimeDesc(fy).stream()
                .map(this::toMap)
                .collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> upload(String empNo, String fy, String section, Integer docTypeLookupId,
                                       Long declarationId, BigDecimal amountClaimed, String remarks,
                                       MultipartFile file) throws IOException {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        MasterCommonLookup docType = null;
        if (docTypeLookupId != null) {
            docType = lookupRepository.findById(docTypeLookupId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", docTypeLookupId));
            if (!"POI_DOC_TYPE".equals(docType.getCategoryCode())) {
                throw new ValidationException("lookup must be category POI_DOC_TYPE");
            }
        }
        EmpItDeclaration decl = null;
        if (declarationId != null) {
            decl = declarationRepository.findById(declarationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Declaration", "id", declarationId));
        }

        String objectKey = fileStorageService.uploadFile(file, "poi");

        EmpPoi poi = EmpPoi.builder()
                .employee(emp)
                .financialYear(fy)
                .declaration(decl)
                .section(section)
                .docType(docType)
                .amountClaimed(amountClaimed)
                .fileUrl(objectKey)
                .remarks(remarks)
                .status("PENDING")
                .build();
        return toMap(poiRepository.save(poi));
    }

    @Transactional
    public Map<String, Object> verify(Long id) {
        EmpPoi poi = poiRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("POI", "id", id));
        poi.setStatus("VERIFIED");
        SecurityUtils.currentEmpNo().map(empMasterRepository::getReferenceById).ifPresent(poi::setVerifiedBy);
        poi.setVerifiedAt(LocalDateTime.now());
        return toMap(poiRepository.save(poi));
    }

    @Transactional
    public Map<String, Object> reject(Long id, String remarks) {
        EmpPoi poi = poiRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("POI", "id", id));
        poi.setStatus("REJECTED");
        poi.setRejectionRemarks(remarks);
        return toMap(poiRepository.save(poi));
    }

    private Map<String, Object> toMap(EmpPoi p) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.getId());
        m.put("empNo", p.getEmployee().getEmpNo());
        String firstName = p.getEmployee().getFirstName() != null ? p.getEmployee().getFirstName() : "";
        String lastName = p.getEmployee().getLastName() != null ? p.getEmployee().getLastName() : "";
        m.put("empName", (firstName + " " + lastName).trim());
        m.put("financialYear", p.getFinancialYear());
        m.put("section", p.getSection());
        m.put("amountClaimed", p.getAmountClaimed());
        m.put("fileUrl", fileStorageService.toPresignedUrl(p.getFileUrl()));
        m.put("status", p.getStatus());
        m.put("remarks", p.getRemarks());
        m.put("rejectionRemarks", p.getRejectionRemarks());
        return m;
    }
}
