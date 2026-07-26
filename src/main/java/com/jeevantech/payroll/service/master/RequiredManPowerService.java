package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.master.RequiredManPowerRequest;
import com.jeevantech.payroll.dto.master.RequiredManPowerResponse;
import org.springframework.data.domain.Pageable;

public interface RequiredManPowerService {
    RequiredManPowerResponse create(RequiredManPowerRequest request);
    RequiredManPowerResponse update(Integer id, RequiredManPowerRequest request);
    RequiredManPowerResponse getById(Integer id);
    PagedResponse<RequiredManPowerResponse> search(String search, Boolean isActive, Pageable pageable);
}
