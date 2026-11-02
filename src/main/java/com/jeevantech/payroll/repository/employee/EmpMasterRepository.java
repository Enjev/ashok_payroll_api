package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpMasterRepository extends JpaRepository<EmpMaster, String> {

        /**
         * Find employee with all related details in a single query.
         * Uses EntityGraph to avoid N+1 queries when fetching complete employee data.
         */
        @EntityGraph(attributePaths = {
                        "jobDetail",
                        "jobDetail.category",
                        "jobDetail.division",
                        "jobDetail.department",
                        "jobDetail.designation",
                        "jobDetail.branch",
                        "fitnessDetail",
                        "fitnessDetail.bloodGroup",
                        "fitnessDetail.handicapCategory",
                        "benefitDetail",
                        "nationality",
                        "motherTongue",
                        "religionLookup",
                        // These two are fetch-JOINED deliberately, even though they are marked LAZY
                        // on the entity. An inverse @OneToOne(mappedBy = ...) CANNOT be proxied:
                        // Hibernate has to run a query per row just to discover whether the row
                        // exists, so "lazy" still costs one SELECT per employee. Measured on a
                        // 5-employee page it was 7 queries each for these two alone. Joining them
                        // here costs nothing extra and removes 2N round trips.
                        "fitnessDetail",
                        "benefitDetail"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByIdWithAllDetails(@Param("empNo") String empNo);

        /**
         * Find employee with contact and bank details.
         * Separate query due to Hibernate limitations with multiple collections.
         */
        @EntityGraph(attributePaths = {
                        "contactDetails",
                        "contactDetails.currentStateGeo",
                        "contactDetails.districtGeo",
                        "contactDetails.countryGeo",
                        "bankDetails"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByIdWithContactsAndBanks(@Param("empNo") String empNo);

        /**
         * Find employee with education, experience, family, and KYC details.
         */
        @EntityGraph(attributePaths = {
                        "educationDetails",
                        "educationDetails.qualification",
                        "educationDetails.collegeDepartment",
                        "educationDetails.universityBoard",
                        "educationDetails.institute"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByIdWithEducation(@Param("empNo") String empNo);

        @EntityGraph(attributePaths = {
                        "experienceDetails",
                        "experienceDetails.designation",
                        "experienceDetails.company"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByIdWithExperience(@Param("empNo") String empNo);

        @EntityGraph(attributePaths = {
                        "familyDetails",
                        "familyDetails.relationType"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByIdWithFamily(@Param("empNo") String empNo);

        @EntityGraph(attributePaths = {
                        "kycDetails",
                        "kycDetails.kycType"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByIdWithKyc(@Param("empNo") String empNo);

        @Query("SELECT e FROM EmpMaster e LEFT JOIN FETCH e.jobDetail WHERE e.empNo = :empNo")
        Optional<EmpMaster> findByEmpNoWithJobDetail(@Param("empNo") String empNo);

        /**
         * Batch-load employees with the job-detail graph the assign-preview calculation needs
         * (salary category + accommodation, plus the display lookups).
         *
         * <p>Only to-one paths are in the graph — no collections — so this stays a single query
         * with no in-memory pagination (the HHH000104 trap described on
         * {@link #searchEmployees}).</p>
         */
        @EntityGraph(attributePaths = {
                        "jobDetail",
                        "jobDetail.salaryCategory",
                        "jobDetail.accommodation",
                        "jobDetail.department",
                        "jobDetail.designation",
                        "jobDetail.division",
                        "jobDetail.branch"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.empNo IN :empNos")
        List<EmpMaster> findAllByEmpNoInWithJobDetail(@Param("empNos") java.util.Collection<String> empNos);

        /**
         * Employee numbers to names, nothing else.
         *
         * Screens that only need to label an approver ("who signed this off") were otherwise
         * loading whole EmpMaster graphs, or one lookup per row. This keeps such a resolution to a
         * single projection query — which matters on a paged list where four approvers per row
         * would otherwise be four round trips per row.
         */
        @Query("SELECT e.empNo, e.empName FROM EmpMaster e WHERE e.empNo IN :empNos")
        List<Object[]> findEmpNamesByEmpNoIn(@Param("empNos") java.util.Collection<String> empNos);

        /**
         * Search employees with job detail for list views.
         * Uses EntityGraph for efficient fetching of summary data.
         * Uses LOWER() for case-insensitive search across name, empNo, department, and
         * designation.
         */
        /*
         * These are the TO-ONE associations buildEmployeeSummary() actually reads. Each one missing
         * from this graph was a separate SELECT per employee, and against the remote staging
         * database each round trip costs ~50 ms — so five missing paths turned a 100-row page into
         * a ~24 second request.
         *
         * Deliberately NO collections here (contactDetails, reportingManagers): a collection in an
         * @EntityGraph combined with pagination makes Hibernate fetch every row and paginate in
         * memory (HHH000104), which would be worse than the N+1 it fixes. Collections are handled
         * with @BatchSize instead.
         */
        @EntityGraph(attributePaths = {
                        "jobDetail",
                        "jobDetail.department",
                        "jobDetail.designation",
                        "jobDetail.branch",
                        "jobDetail.division",
                        "jobDetail.salaryCategory",
                        "jobDetail.accommodation",
                        // Inverse-side @OneToOne ignores FetchType.LAZY (no bytecode enhancement), so
                        // Hibernate ran one SELECT per employee for each of these two.
                        "fitnessDetail",
                        "benefitDetail",
                        "nationality",
                        "motherTongue"
        })
        @Query("SELECT DISTINCT e FROM EmpMaster e " +
                        "LEFT JOIN e.jobDetail j " +
                        "LEFT JOIN j.department dept " +
                        "LEFT JOIN j.designation desg " +
                        "LEFT JOIN j.branch br " +
                        "LEFT JOIN j.division div " +
                        "LEFT JOIN j.salaryCategory salCat " +
                        "LEFT JOIN j.accommodation accom " +
                        "LEFT JOIN e.contactDetails cd " +
                        "LEFT JOIN cd.countryGeo country " +
                        "LEFT JOIN cd.currentStateGeo state " +
                        "LEFT JOIN cd.districtGeo district " +
                        "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
                        "       LOWER(e.empName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(e.empNo) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(COALESCE(dept.lookupValue, '')) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(COALESCE(desg.lookupValue, '')) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
                        "AND (:departmentId IS NULL OR (dept IS NOT NULL AND dept.lookupId = :departmentId)) " +
                        "AND (:designationId IS NULL OR (desg IS NOT NULL AND desg.lookupId = :designationId)) " +
                        "AND (:branchId IS NULL OR (br IS NOT NULL AND br.branchId = :branchId)) " +
                        "AND (:divisionId IS NULL OR (div IS NOT NULL AND div.lookupId = :divisionId)) " +
                        "AND (:categoryId IS NULL OR (salCat IS NOT NULL AND salCat.id = :categoryId)) " +
                        "AND (:gender IS NULL OR :gender = '' OR LOWER(e.gender) = LOWER(:gender)) " +
                        "AND (:status IS NULL OR :status = '' OR (:status = 'ACTIVE' AND (e.status = 'ACTIVE' OR e.status IS NULL)) OR (:status = 'INACTIVE' AND (e.status = 'INACTIVE' OR e.status = 'RESIGNED' OR e.status = 'EXITED')) OR (:status NOT IN ('ACTIVE', 'INACTIVE') AND e.status = :status)) " +
                        "AND (:countryId IS NULL OR (country IS NOT NULL AND country.geoId = :countryId)) " +
                        "AND (:stateId IS NULL OR (state IS NOT NULL AND state.geoId = :stateId)) " +
                        "AND (:districtId IS NULL OR (district IS NOT NULL AND district.geoId = :districtId)) " +
                        "AND (:accommodationId IS NULL OR (accom IS NOT NULL AND accom.lookupId = :accommodationId)) " +
                        "AND (:shiftId IS NULL OR EXISTS (SELECT 1 FROM EmpShiftRoster sr WHERE sr.employee = e AND sr.shift.shiftId = :shiftId)) "
                        +
                        "AND (:unassignedShiftOnly IS NULL OR :unassignedShiftOnly = false OR NOT EXISTS (SELECT 1 FROM EmpShiftRoster sr WHERE sr.employee = e AND (sr.effectiveTo IS NULL OR sr.effectiveTo >= CURRENT_DATE))) "
                        +
                        "AND (:unassignedSalaryOnly IS NULL OR :unassignedSalaryOnly = false OR NOT EXISTS (SELECT 1 FROM EmpSalaryAssignment sa WHERE sa.employee = e AND sa.status IN ('ACTIVE', 'PENDING_APPROVAL') AND sa.effectiveTo IS NULL)) "
                        +
                        "AND (:unassignedGradeOnly IS NULL OR :unassignedGradeOnly = false OR e.empNo NOT IN (SELECT ga.employee.empNo FROM EmpWorkGradeAssignment ga WHERE ga.status IN ('ACTIVE', 'PENDING_APPROVAL'))) " +
                        "AND ((:unassignedTravelDeductionOnly IS NULL OR :unassignedTravelDeductionOnly = false) AND :unassignedTravelDeductionRuleId IS NULL OR NOT EXISTS (SELECT 1 FROM EmpTravelDeductionAssignment tda WHERE tda.employee = e AND tda.status = 'ACTIVE' AND tda.travelDeduction.status = 1)) " +
                        "AND (:excludeVariableId IS NULL OR :excludePayMonth IS NULL OR NOT EXISTS (SELECT 1 FROM EmpAllowanceDeduction ad WHERE ad.employee = e AND ad.variableId = :excludeVariableId AND ad.payMonth = :excludePayMonth AND ad.status = 'ACTIVE')) ")
        Page<EmpMaster> searchEmployees(
                        @Param("searchTerm") String searchTerm,
                        @Param("departmentId") Integer departmentId,
                        @Param("designationId") Integer designationId,
                        @Param("branchId") Integer branchId,
                        @Param("divisionId") Integer divisionId,
                        @Param("categoryId") Integer categoryId,
                        @Param("gender") String gender,
                        @Param("status") String status,
                        @Param("countryId") Integer countryId,
                        @Param("stateId") Integer stateId,
                        @Param("districtId") Integer districtId,
                        @Param("accommodationId") Integer accommodationId,
                        @Param("shiftId") Integer shiftId,
                        @Param("unassignedShiftOnly") Boolean unassignedShiftOnly,
                        @Param("unassignedSalaryOnly") Boolean unassignedSalaryOnly,
                        @Param("assignedSalaryOnly") Boolean assignedSalaryOnly,
                        @Param("unassignedGradeOnly") Boolean unassignedGradeOnly,
                        @Param("unassignedTravelDeductionRuleId") Integer unassignedTravelDeductionRuleId,
                        @Param("unassignedTravelDeductionOnly") Boolean unassignedTravelDeductionOnly,
                        @Param("excludeVariableId") Integer excludeVariableId,
                        @Param("excludePayMonth") String excludePayMonth,
                        Pageable pageable);

        @Query("SELECT DISTINCT e.empNo FROM EmpMaster e " +
                        "LEFT JOIN e.jobDetail j " +
                        "LEFT JOIN j.department dept " +
                        "LEFT JOIN j.designation desg " +
                        "LEFT JOIN j.branch br " +
                        "LEFT JOIN j.division div " +
                        "LEFT JOIN j.salaryCategory salCat " +
                        "LEFT JOIN j.accommodation accom " +
                        "LEFT JOIN e.contactDetails cd " +
                        "LEFT JOIN cd.countryGeo country " +
                        "LEFT JOIN cd.currentStateGeo state " +
                        "LEFT JOIN cd.districtGeo district " +
                        "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
                        "       LOWER(e.empName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(e.empNo) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(COALESCE(dept.lookupValue, '')) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(COALESCE(desg.lookupValue, '')) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
                        "AND (:departmentId IS NULL OR (dept IS NOT NULL AND dept.lookupId = :departmentId)) " +
                        "AND (:designationId IS NULL OR (desg IS NOT NULL AND desg.lookupId = :designationId)) " +
                        "AND (:branchId IS NULL OR (br IS NOT NULL AND br.branchId = :branchId)) " +
                        "AND (:divisionId IS NULL OR (div IS NOT NULL AND div.lookupId = :divisionId)) " +
                        "AND (:categoryId IS NULL OR (salCat IS NOT NULL AND salCat.id = :categoryId)) " +
                        "AND (:gender IS NULL OR :gender = '' OR LOWER(e.gender) = LOWER(:gender)) " +
                        "AND (:status IS NULL OR :status = '' OR (:status = 'ACTIVE' AND (e.status = 'ACTIVE' OR e.status IS NULL)) OR (:status = 'INACTIVE' AND (e.status = 'INACTIVE' OR e.status = 'RESIGNED' OR e.status = 'EXITED')) OR (:status NOT IN ('ACTIVE', 'INACTIVE') AND e.status = :status)) " +
                        "AND (:countryId IS NULL OR (country IS NOT NULL AND country.geoId = :countryId)) " +
                        "AND (:stateId IS NULL OR (state IS NOT NULL AND state.geoId = :stateId)) " +
                        "AND (:districtId IS NULL OR (district IS NOT NULL AND district.geoId = :districtId)) " +
                        "AND (:accommodationId IS NULL OR (accom IS NOT NULL AND accom.lookupId = :accommodationId)) " +
                        "AND (:shiftId IS NULL OR EXISTS (SELECT 1 FROM EmpShiftRoster sr WHERE sr.employee = e AND sr.shift.shiftId = :shiftId)) " +
                        "AND (:unassignedShiftOnly IS NULL OR :unassignedShiftOnly = false OR NOT EXISTS (SELECT 1 FROM EmpShiftRoster sr WHERE sr.employee = e AND (sr.effectiveTo IS NULL OR sr.effectiveTo >= CURRENT_DATE))) " +
                        "AND (:unassignedSalaryOnly IS NULL OR :unassignedSalaryOnly = false OR NOT EXISTS (SELECT 1 FROM EmpSalaryAssignment sa WHERE sa.employee = e AND sa.status IN ('ACTIVE', 'PENDING_APPROVAL') AND sa.effectiveTo IS NULL)) " +
                        "AND (:assignedSalaryOnly IS NULL OR :assignedSalaryOnly = false OR EXISTS (SELECT 1 FROM EmpSalaryAssignment sa WHERE sa.employee = e AND sa.status IN ('ACTIVE', 'PENDING_APPROVAL') AND sa.effectiveTo IS NULL)) " +
                        "AND (:unassignedGradeOnly IS NULL OR :unassignedGradeOnly = false OR e.empNo NOT IN (SELECT ga.employee.empNo FROM EmpWorkGradeAssignment ga WHERE ga.status IN ('ACTIVE', 'PENDING_APPROVAL'))) " +
                        "AND ((:unassignedTravelDeductionOnly IS NULL OR :unassignedTravelDeductionOnly = false) AND :unassignedTravelDeductionRuleId IS NULL OR NOT EXISTS (SELECT 1 FROM EmpTravelDeductionAssignment tda WHERE tda.employee = e AND tda.status = 'ACTIVE' AND tda.travelDeduction.status = 1)) " +
                        "AND (:excludeVariableId IS NULL OR :excludePayMonth IS NULL OR NOT EXISTS (SELECT 1 FROM EmpAllowanceDeduction ad WHERE ad.employee = e AND ad.variableId = :excludeVariableId AND ad.payMonth = :excludePayMonth AND ad.status = 'ACTIVE')) ")
        List<String> searchEmployeeIds(
                        @Param("searchTerm") String searchTerm,
                        @Param("departmentId") Integer departmentId,
                        @Param("designationId") Integer designationId,
                        @Param("branchId") Integer branchId,
                        @Param("divisionId") Integer divisionId,
                        @Param("categoryId") Integer categoryId,
                        @Param("gender") String gender,
                        @Param("status") String status,
                        @Param("countryId") Integer countryId,
                        @Param("stateId") Integer stateId,
                        @Param("districtId") Integer districtId,
                        @Param("accommodationId") Integer accommodationId,
                        @Param("shiftId") Integer shiftId,
                        @Param("unassignedShiftOnly") Boolean unassignedShiftOnly,
                        @Param("unassignedSalaryOnly") Boolean unassignedSalaryOnly,
                        @Param("assignedSalaryOnly") Boolean assignedSalaryOnly,
                        @Param("unassignedGradeOnly") Boolean unassignedGradeOnly,
                        @Param("unassignedTravelDeductionRuleId") Integer unassignedTravelDeductionRuleId,
                        @Param("unassignedTravelDeductionOnly") Boolean unassignedTravelDeductionOnly,
                        @Param("excludeVariableId") Integer excludeVariableId,
                        @Param("excludePayMonth") String excludePayMonth);

        @Query("SELECT new com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse(" +
                        "e.empNo, e.empName, dept.lookupValue, desg.lookupValue, br.branchName, salCat.categoryName) " +
                        "FROM EmpMaster e " +
                        "LEFT JOIN e.jobDetail j " +
                        "LEFT JOIN j.department dept " +
                        "LEFT JOIN j.designation desg " +
                        "LEFT JOIN j.branch br " +
                        "LEFT JOIN j.division div " +
                        "LEFT JOIN j.salaryCategory salCat " +
                        "WHERE (:query IS NULL OR :query = '' OR " +
                        "LOWER(e.empName) LIKE LOWER(CONCAT('%', :query, '%')) " +
                        "OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :query, '%'))) " +
                        "AND (:deptId IS NULL OR dept.lookupId = :deptId) " +
                        "AND (:desigId IS NULL OR desg.lookupId = :desigId) " +
                        "AND (:branchId IS NULL OR br.branchId = :branchId) " +
                        "AND (:divisionId IS NULL OR div.lookupId = :divisionId) " +
                        "AND (:categoryId IS NULL OR salCat.id = :categoryId) " +
                        "AND (:gender IS NULL OR :gender = '' OR LOWER(e.gender) = LOWER(:gender)) " +
                        "AND (e.status = 'ACTIVE' OR e.status IS NULL)")
        List<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse> searchQuick(
                        @Param("query") String query,
                        @Param("deptId") Integer deptId,
                        @Param("desigId") Integer desigId,
                        @Param("branchId") Integer branchId,
                        @Param("divisionId") Integer divisionId,
                        @Param("categoryId") Integer categoryId,
                        @Param("gender") String gender,
                        Limit limit);

        /**
         * Lightweight projection for the Bulk Manual Attendance employee picker.
         *
         * <p>Returns only empNo, empName, department, designation, branchName, branchId,
         * and salary-category — exactly what the picker table renders. No entity hydration,
         * no @EntityGraph, no lazy-collection access, no MinIO presigned-URL calls.
         *
         * <p>Supports the same filter dimensions as searchEmployees (branch, division,
         * department, designation, category, shift, searchTerm, status). Shift filtering
         * uses EXISTS exactly as the full query does.
         */
        @Query("SELECT new com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse(" +
                        "e.empNo, e.empName, dept.lookupValue, desg.lookupValue, br.branchName, salCat.categoryName, br.branchId) " +
                        "FROM EmpMaster e " +
                        "LEFT JOIN e.jobDetail j " +
                        "LEFT JOIN j.department dept " +
                        "LEFT JOIN j.designation desg " +
                        "LEFT JOIN j.branch br " +
                        "LEFT JOIN j.division div " +
                        "LEFT JOIN j.salaryCategory salCat " +
                        "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
                        "       LOWER(e.empName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
                        "       LOWER(e.empNo)   LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
                        "AND (:departmentId IS NULL OR (dept IS NOT NULL AND dept.lookupId = :departmentId)) " +
                        "AND (:designationId IS NULL OR (desg IS NOT NULL AND desg.lookupId = :designationId)) " +
                        "AND (:branchId IS NULL OR (br IS NOT NULL AND br.branchId = :branchId)) " +
                        "AND (:divisionId IS NULL OR (div IS NOT NULL AND div.lookupId = :divisionId)) " +
                        "AND (:categoryId IS NULL OR (salCat IS NOT NULL AND salCat.id = :categoryId)) " +
                        "AND (:shiftId IS NULL OR EXISTS (" +
                        "       SELECT 1 FROM EmpShiftRoster sr " +
                        "       WHERE sr.employee = e AND sr.shift.shiftId = :shiftId)) " +
                        "AND (:status IS NULL OR :status = '' OR " +
                        "     (:status = 'ACTIVE' AND (e.status = 'ACTIVE' OR e.status IS NULL)) OR " +
                        "     (:status = 'INACTIVE' AND (e.status = 'INACTIVE' OR e.status = 'RESIGNED' OR e.status = 'EXITED')) OR " +
                        "     (:status NOT IN ('ACTIVE', 'INACTIVE') AND e.status = :status)) " +
                        "ORDER BY e.empNo ASC")
        org.springframework.data.domain.Page<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse>
        searchForBulkSelect(
                        @Param("searchTerm") String searchTerm,
                        @Param("departmentId") Integer departmentId,
                        @Param("designationId") Integer designationId,
                        @Param("branchId") Integer branchId,
                        @Param("divisionId") Integer divisionId,
                        @Param("categoryId") Integer categoryId,
                        @Param("shiftId") Integer shiftId,
                        @Param("status") String status,
                        org.springframework.data.domain.Pageable pageable);


        @Query("SELECT COUNT(e) > 0 FROM EmpMaster e WHERE e.empNo = :empNo")
        boolean existsByEmpNo(@Param("empNo") String empNo);

        /**
         * Just the employee numbers with a given status — <b>no entity loading</b>.
         *
         * <p>Use this wherever only the identities are needed. {@code EmpMaster} declares three
         * {@code @OneToOne} associations with no explicit fetch type, and JPA defaults
         * {@code @OneToOne} to EAGER — so loading N employees as entities fires roughly 3N extra
         * selects. On 595 active employees that turned a should-be-instant eligibility check into a
         * 90-second request that starved the rest of the page.</p>
         */
        @Query("SELECT e.empNo FROM EmpMaster e WHERE e.status = :status")
        List<String> findEmpNosByStatus(@Param("status") String status);

        @Query("SELECT e.empNo FROM EmpMaster e WHERE e.empNo IN :empNos")
        java.util.Set<String> findExistingEmpNos(@Param("empNos") java.util.Set<String> empNos);

        /**
         * Check if an employee with the same first name, last name, middle name, and
         * date of birth already exists.
         * Middle name is treated as a distinct value — null only matches null, a
         * non-null only matches the same value.
         *
         * @param firstName    first name (case-insensitive)
         * @param middleName   middle name (nullable; null matches only null)
         * @param lastName     last name (case-insensitive)
         * @param dob          date of birth
         * @param excludeEmpNo optional employee number to exclude (for updates)
         * @return {@code true} if a matching employee exists
         */
        @Query("SELECT COUNT(e) > 0 FROM EmpMaster e WHERE " +
                        "LOWER(e.firstName) = LOWER(:firstName) " +
                        "AND LOWER(e.lastName) = LOWER(:lastName) " +
                        "AND e.dob = :dob " +
                        "AND (e.status = 'ACTIVE' OR e.status IS NULL) " +
                        "AND ((:middleName IS NULL AND e.middleName IS NULL) OR (:middleName IS NOT NULL AND e.middleName = :middleName)) "
                        +
                        "AND (:excludeEmpNo IS NULL OR e.empNo <> :excludeEmpNo)")
        boolean existsByNameAndDob(@Param("firstName") String firstName,
                        @Param("middleName") String middleName,
                        @Param("lastName") String lastName,
                        @Param("dob") java.time.LocalDate dob,
                        @Param("excludeEmpNo") String excludeEmpNo);

        @EntityGraph(attributePaths = { "jobDetail", "jobDetail.branch" })
        List<EmpMaster> findByStatus(String status);

        org.springframework.data.domain.Page<EmpMaster> findByStatus(String status,
                        org.springframework.data.domain.Pageable pageable);

        /**
         * Flat identity rows for report headers: empNo, first, middle, last, department, designation.
         *
         * <p>A projection rather than entities on purpose. A full-company attendance register needs
         * the name and department of ~600 employees, and loading EmpMaster for that pulls its EAGER
         * to-one associations with it — the exact N+1 that made the employee search take 23 seconds.
         * Here nothing but these six columns crosses the wire.</p>
         */
        @Query("""
                SELECT e.empNo, e.firstName, e.middleName, e.lastName,
                       jd.department.lookupValue, jd.designation.lookupValue
                FROM EmpMaster e LEFT JOIN e.jobDetail jd
                WHERE e.empNo IN :empNos
                """)
        List<Object[]> findIdentityRowsByEmpNos(@Param("empNos") List<String> empNos);

        /** Same projection for every employee in a status, for "export all" report runs. */
        @Query("""
                SELECT e.empNo, e.firstName, e.middleName, e.lastName,
                       jd.department.lookupValue, jd.designation.lookupValue
                FROM EmpMaster e LEFT JOIN e.jobDetail jd
                WHERE e.status = :status
                """)
        List<Object[]> findIdentityRowsByStatus(@Param("status") String status);


        @Query("SELECT e FROM EmpMaster e LEFT JOIN FETCH e.jobDetail j " +
               "LEFT JOIN FETCH j.department " +
               "LEFT JOIN FETCH j.branch " +
               "LEFT JOIN FETCH j.division " +
               "LEFT JOIN FETCH j.designation " +
               "LEFT JOIN FETCH j.salaryCategory " +
               "LEFT JOIN FETCH j.accommodation " +
               "WHERE e.dob IS NOT NULL AND e.dob > :cutoffDob AND e.dob <= :today " +
               "AND (e.status = 'ACTIVE' OR e.status IS NULL) " +
               "AND (:searchPattern IS NULL OR LOWER(e.empName) LIKE :searchPattern OR LOWER(e.empNo) LIKE :searchPattern) " +
               "AND (:departmentId IS NULL OR j.department.lookupId = :departmentId) " +
               "AND (:branchId IS NULL OR j.branch.branchId = :branchId) " +
               "AND (:divisionId IS NULL OR j.division.lookupId = :divisionId) " +
               "AND (:designationId IS NULL OR j.designation.lookupId = :designationId) " +
               "AND (:salaryCategoryId IS NULL OR j.salaryCategory.id = :salaryCategoryId) " +
                 "AND (:gender IS NULL OR :gender = '' OR LOWER(e.gender) = LOWER(:gender)) " +
                 "AND (:accommodationId IS NULL OR j.accommodation.lookupId = :accommodationId)")
        List<EmpMaster> findMinors(
                @Param("cutoffDob") java.time.LocalDate cutoffDob,
                @Param("today") java.time.LocalDate today,
                @Param("searchPattern") String searchPattern,
                @Param("departmentId") Integer departmentId,
                @Param("branchId") Integer branchId,
                @Param("divisionId") Integer divisionId,
                  @Param("designationId") Integer designationId,
                  @Param("salaryCategoryId") Integer salaryCategoryId,
                  @Param("gender") String gender,
                  @Param("accommodationId") Integer accommodationId);

        @EntityGraph(attributePaths = {
                "jobDetail",
                "jobDetail.category",
                "jobDetail.salaryCategory"
        })
        @Query("SELECT e FROM EmpMaster e WHERE e.status = 'ACTIVE' OR e.status IS NULL")
        List<EmpMaster> findAllActiveForEarnedLeave();

        @EntityGraph(attributePaths = {
                "jobDetail",
                "jobDetail.branch",
                "jobDetail.branch.company",
                "jobDetail.salaryCategory",
                "jobDetail.department",
                "jobDetail.designation"
        })
        @Query("SELECT e FROM EmpMaster e WHERE (e.status = 'ACTIVE' OR e.status IS NULL) AND e.jobDetail.branch.company.companyId = :companyId")
        List<EmpMaster> findActiveByCompanyIdForBonus(@Param("companyId") Integer companyId);

        @Query("SELECT COUNT(e) FROM EmpMaster e WHERE e.status = 'ACTIVE' OR e.status IS NULL")
        long countActive();

        @Query("SELECT COUNT(e) FROM EmpMaster e WHERE (e.status = 'ACTIVE' OR e.status IS NULL) AND LOWER(e.jobDetail.salaryCategory.categoryName) LIKE '%worker%'")
        long countActiveWorkers();
}






