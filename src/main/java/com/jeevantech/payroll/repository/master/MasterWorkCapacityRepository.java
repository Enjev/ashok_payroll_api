package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterWorkCapacity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MasterWorkCapacityRepository extends JpaRepository<MasterWorkCapacity, Integer> {

    @Query("SELECT m FROM MasterWorkCapacity m WHERE " +
            "(:search IS NULL OR LOWER(m.capacityName) LIKE LOWER(CONCAT('%', :search, '%')) " +
            "OR LOWER(m.description) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<MasterWorkCapacity> searchWorkCapacity(@Param("search") String search, Pageable pageable);

    Optional<MasterWorkCapacity> findByCapacityNameIgnoreCase(String capacityName);
}
