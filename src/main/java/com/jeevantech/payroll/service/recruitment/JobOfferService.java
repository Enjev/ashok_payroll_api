package com.jeevantech.payroll.service.recruitment;

import com.jeevantech.payroll.dto.recruitment.JobOfferRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobOfferResponseDTO;

public interface JobOfferService {
    JobOfferResponseDTO createOrUpdateOffer(Long applicationId, JobOfferRequestDTO requestDTO, String currentUsername);
    JobOfferResponseDTO getOfferByApplicationId(Long applicationId);
}
