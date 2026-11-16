package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.BenefitDetailDTO;
import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Employee benefits - food/travel/residence are derived")
class EmployeeBenefitServiceTest {

    private EmpTravelDeductionAssignmentRepository travel;
    private MasterFoodDeductionRepository food;
    private EmpBenefitDetailRepository benefitRepo;
    private EmployeeBenefitService service;
    private EmpMaster employee;
    private final LocalDate today = LocalDate.of(2026, 10, 4);

    @BeforeEach
    void setUp() {
        travel = mock(EmpTravelDeductionAssignmentRepository.class);
        food = mock(MasterFoodDeductionRepository.class);
        benefitRepo = mock(EmpBenefitDetailRepository.class);
        service = new EmployeeBenefitService(null, benefitRepo, travel, food);
        employee = new EmpMaster();
        employee.setEmpNo("E1");
        EmpJobDetail job = new EmpJobDetail();
        MasterSalaryCategory cat = new MasterSalaryCategory();
        cat.setId(3);
        job.setSalaryCategory(cat);
        employee.setJobDetail(job);
    }

    @Test
    @DisplayName("no assignments, no rule, no accommodation: everything is not active")
    void nothingActive() {
        var f = service.deriveFlags(employee, today);
        assertThat(f.travel()).isFalse();
        assertThat(f.food()).isFalse();
        assertThat(f.residence()).isFalse();
    }

    @Test
    @DisplayName("travel follows the live assignment covering today")
    void travelFromAssignment() {
        when(travel.existsCoveringDate("E1", today)).thenReturn(true);
        assertThat(service.deriveFlags(employee, today).travel()).isTrue();
    }

    @Test
    @DisplayName("food needs a rule matching the accommodation, residence needs an accommodation")
    void foodAndResidence() {
        MasterCommonLookup hostel = new MasterCommonLookup();
        hostel.setLookupId(9);
        employee.getJobDetail().setAccommodation(hostel);
        MasterFoodDeduction rule = MasterFoodDeduction.builder().accommodationProvided(9).status(1).build();
        when(food.findBySalaryCategoryIdAndStatus(3, 1)).thenReturn(List.of(rule));
        var f = service.deriveFlags(employee, today);
        assertThat(f.food()).isTrue();
        assertThat(f.residence()).isTrue();

        MasterFoodDeduction other = MasterFoodDeduction.builder().accommodationProvided(12).status(1).build();
        when(food.findBySalaryCategoryIdAndStatus(3, 1)).thenReturn(List.of(other));
        assertThat(service.deriveFlags(employee, today).food()).isFalse();
    }

    @Test
    @DisplayName("incoming isTravel/isFood/isResidence are ignored on save")
    void incomingFlagsIgnored() {
        EmpBenefitDetail existing = EmpBenefitDetail.builder().employee(employee).isTravel(false).isFood(false).isResidence(false).build();
        when(benefitRepo.findByEmployee_EmpNo("E1")).thenReturn(java.util.Optional.of(existing));
        BenefitDetailDTO dto = new BenefitDetailDTO();
        dto.setIsTravel(true);
        dto.setIsFood(true);
        dto.setIsResidence(true);
        service.saveBenefitDetail(employee, dto);
        assertThat(existing.getIsTravel()).isFalse();
        assertThat(existing.getIsFood()).isFalse();
        assertThat(existing.getIsResidence()).isFalse();
        verify(benefitRepo).save(existing);
    }

    @Test
    @DisplayName("an employee with no benefit row gets one created and saved through the repository")
    void createsRowWhenMissing() {
        when(benefitRepo.findByEmployee_EmpNo("E1")).thenReturn(java.util.Optional.empty());
        BenefitDetailDTO dto = new BenefitDetailDTO();
        dto.setPfNo("PF123");
        service.saveBenefitDetail(employee, dto);
        var saved = org.mockito.ArgumentCaptor.forClass(EmpBenefitDetail.class);
        verify(benefitRepo).save(saved.capture());
        assertThat(saved.getValue().getEmployee()).isSameAs(employee);
        assertThat(saved.getValue().getPfNo()).isEqualTo("PF123");
    }
}
