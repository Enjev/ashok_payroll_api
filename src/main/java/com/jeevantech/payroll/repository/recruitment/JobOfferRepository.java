package com.jeevantech.payroll.repository.recruitment;

import com.jeevantech.payroll.entity.recruitment.JobOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface JobOfferRepository extends JpaRepository<JobOffer, Long> {
    Optional<JobOffer> findByJobApplicationId(Long applicationId);
}
