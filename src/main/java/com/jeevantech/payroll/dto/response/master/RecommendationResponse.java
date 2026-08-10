package com.jeevantech.payroll.dto.response.master;

import com.jeevantech.payroll.entity.master.MasterRecommendation;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RecommendationResponse {

    private Integer recommendationId;
    private String name;
    private String phoneNumber;
    private Boolean isActive;

    public static RecommendationResponse fromEntity(MasterRecommendation entity) {
        if (entity == null) {
            return null;
        }
        return RecommendationResponse.builder()
                .recommendationId(entity.getRecommendationId())
                .name(entity.getName())
                .phoneNumber(entity.getPhoneNumber())
                .isActive(entity.getIsActive() != null && entity.getIsActive() == 1)
                .build();
    }
}
