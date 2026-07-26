package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.ContactDetailDTO;
import com.jeevantech.payroll.dto.response.employee.ContactResponse;
import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.mapper.employee.ContactMapper;
import com.jeevantech.payroll.repository.master.MasterGeoTreeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service for managing employee contact details and addresses.
 * Handles PERMANENT and CURRENT address types with primary flag management.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeContactService {

    private final MasterGeoTreeRepository geoTreeRepository;
    private final ContactMapper contactMapper;

    /**
     * Save or update contact details for an employee.
     * Supports multiple addresses (PERMANENT, CURRENT) with primary flag.
     * Intelligently merges contacts: updates by address type, inserts new ones.
     */
    @Transactional
    public void saveContactDetails(EmpMaster employee, List<ContactDetailDTO> dtos) {
        if (dtos == null || dtos.isEmpty()) {
            return;
        }

        // Load existing contacts from database for merging
        List<EmpContactDetail> dbContacts = employee.getContactDetails() != null 
            ? new ArrayList<>(employee.getContactDetails()) 
            : new ArrayList<>();
        Map<String, EmpContactDetail> existingByType = new HashMap<>();
        for (EmpContactDetail contact : dbContacts) {
            if (contact.getAddressType() != null) {
                existingByType.put(contact.getAddressType(), contact);
            }
        }

        // Initialize list if null
        if (employee.getContactDetails() == null) {
            employee.setContactDetails(new ArrayList<>());
        }

        // Process incoming DTOs - merge intelligently by address type
        for (ContactDetailDTO dto : dtos) {
            // Check if any meaningful data is present (including residence fields)
            boolean isEmailPresent = (dto.getEmailId() != null && !dto.getEmailId().trim().isEmpty()) || 
                                     (dto.getResEmailId() != null && !dto.getResEmailId().trim().isEmpty());
            boolean isMobilePresent = (dto.getMobileNo() != null && !dto.getMobileNo().trim().isEmpty()) || 
                                      (dto.getResMobileNo() != null && !dto.getResMobileNo().trim().isEmpty());
            boolean isAddressPresent = dto.getAddressText() != null && !dto.getAddressText().trim().isEmpty();
            
            if (!isEmailPresent && !isMobilePresent && !isAddressPresent) {
                log.debug("Skipping empty contact DTO (no email, mobile, or address)");
                continue;
            }

            EmpContactDetail contact = null;
            String addressType = dto.getAddressType();

            // Try to find existing contact by address type
            if (addressType != null) {
                contact = existingByType.get(addressType);
                if (contact != null) {
                    // Remove from DB map so we don't delete it later
                    existingByType.remove(addressType);
                }
            }

            // If not found, check entity list
            if (contact == null && addressType != null) {
                contact = employee.getContactDetails().stream()
                        .filter(c -> addressType.equals(c.getAddressType()))
                        .findFirst()
                        .orElse(null);
            }

            // If still not found, create new
            if (contact == null) {
                contact = EmpContactDetail.builder().employee(employee).build();
                employee.getContactDetails().add(contact);
            }

            // Set address type and primary flag
            if (addressType != null) {
                contact.setAddressType(addressType);
            }
            contact.setIsPrimary(Boolean.TRUE.equals(dto.getIsPrimary()));

            // Map contact fields
            mapDtoToEntity(dto, contact);
        }

        // Remove orphaned contacts (those not in the incoming list)
        employee.getContactDetails().removeIf(c -> 
            c.getAddressType() != null && existingByType.containsKey(c.getAddressType())
        );

        // Ensure at least one contact is marked as primary
        ensurePrimaryContact(employee.getContactDetails());
    }

    /**
     * Map a single ContactDetailDTO to an EmpContactDetail entity.
     */
    private void mapDtoToEntity(ContactDetailDTO dto, EmpContactDetail contact) {
        if (dto.getMobileNo() != null) {
            contact.setMobileNo(dto.getMobileNo());
        }
        if (dto.getResMobileNo() != null) {
            contact.setResMobileNo(dto.getResMobileNo());
        }
        if (dto.getEmailId() != null) {
            contact.setEmailId(dto.getEmailId());
        }
        if (dto.getResEmailId() != null) {
            contact.setResEmailId(dto.getResEmailId());
        }
        if (dto.getAddressText() != null) {
            contact.setAddressText(dto.getAddressText());
        }
        if (dto.getPincode() != null) {
            contact.setPincode(dto.getPincode());
        }

        // Handle current state (geo_id)
        if (dto.getGeoId() != null) {
            contact.setCurrentStateGeo(geoTreeRepository.findById(dto.getGeoId())
                    .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "id", dto.getGeoId())));
        }

        // Handle country
        if (dto.getCountryGeoId() != null) {
            contact.setCountryGeo(geoTreeRepository.findById(dto.getCountryGeoId())
                    .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "id", dto.getCountryGeoId())));
        }

        // Handle district
        if (dto.getDistrictGeoId() != null) {
            contact.setDistrictGeo(geoTreeRepository.findById(dto.getDistrictGeoId())
                    .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "id", dto.getDistrictGeoId())));
        }
    }

    /**
     * Ensure at least one contact is marked as primary.
     */
    private void ensurePrimaryContact(List<EmpContactDetail> contacts) {
        if (contacts == null || contacts.isEmpty()) {
            return;
        }

        boolean hasPrimary = contacts.stream()
                .anyMatch(c -> Boolean.TRUE.equals(c.getIsPrimary()));

        if (!hasPrimary) {
            // Mark the first PERMANENT address as primary, or first contact if no PERMANENT
            EmpContactDetail primaryCandidate = contacts.stream()
                    .filter(c -> "PERMANENT".equals(c.getAddressType()))
                    .findFirst()
                    .orElse(contacts.get(0));
            primaryCandidate.setIsPrimary(true);
        }
    }

    /**
     * Build ContactResponse list from entity list using MapStruct.
     */
    public List<ContactResponse> buildContactResponses(List<EmpContactDetail> contacts) {
        if (contacts == null || contacts.isEmpty()) {
            return new ArrayList<>();
        }
        return contactMapper.toResponseList(contacts);
    }

    /**
     * Build a single ContactResponse from entity using MapStruct.
     */
    public ContactResponse buildContactResponse(EmpContactDetail contact) {
        if (contact == null) {
            return null;
        }
        return contactMapper.toResponse(contact);
    }
}
