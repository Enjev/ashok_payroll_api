package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.RecommendationRequest;
import com.jeevantech.payroll.dto.response.master.RecommendationResponse;
import com.jeevantech.payroll.entity.master.MasterRecommendation;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterRecommendationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
// import org.springframework.cache.annotation.Cacheable;
// import org.springframework.cache.annotation.CacheEvict;
// import com.jeevantech.payroll.config.CacheConfig;

@Service
@RequiredArgsConstructor
public class MasterRecommendationService {

    private final MasterRecommendationRepository repository;

    @Transactional
    // @CacheEvict(value = CacheConfig.CACHE_RECOMMENDATIONS, allEntries = true)
    public RecommendationResponse createRecommendation(RecommendationRequest request) {
        if (repository.existsByNameIgnoreCase(request.getName())) {
            throw new com.jeevantech.payroll.exception.DuplicateResourceException("Recommendation with this name already exists");
        }

        MasterRecommendation recommendation = new MasterRecommendation();
        recommendation.setName(request.getName());
        recommendation.setPhoneNumber(request.getPhoneNumber());
        recommendation.setIsActive(request.getIsActive() == null || request.getIsActive() ? 1 : 0);
        recommendation.setAmtPerDay(request.getAmtPerDay());

        try {
            return RecommendationResponse.fromEntity(repository.save(recommendation));
        } catch (DataIntegrityViolationException e) {
            throw new com.jeevantech.payroll.exception.DuplicateResourceException("Recommendation with this name already exists");
        }
    }

    @Transactional
    // @CacheEvict(value = CacheConfig.CACHE_RECOMMENDATIONS, allEntries = true)
    public RecommendationResponse updateRecommendation(Integer id, RecommendationRequest request) {
        MasterRecommendation recommendation = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Recommendation not found"));

        if (!recommendation.getName().equalsIgnoreCase(request.getName()) &&
                repository.existsByNameIgnoreCase(request.getName())) {
            throw new com.jeevantech.payroll.exception.DuplicateResourceException("Recommendation with this name already exists");
        }

        recommendation.setName(request.getName());
        recommendation.setPhoneNumber(request.getPhoneNumber());
        recommendation.setIsActive(request.getIsActive() == null || request.getIsActive() ? 1 : 0);
        recommendation.setAmtPerDay(request.getAmtPerDay());

        try {
            return RecommendationResponse.fromEntity(repository.save(recommendation));
        } catch (DataIntegrityViolationException e) {
            throw new com.jeevantech.payroll.exception.DuplicateResourceException("Recommendation with this name already exists");
        }
    }

    @Transactional(readOnly = true)
    public RecommendationResponse getRecommendationById(Integer id) {
        return repository.findById(id)
                .map(RecommendationResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Recommendation not found"));
    }

    @Transactional(readOnly = true)
    public Page<RecommendationResponse> searchRecommendations(String search, Pageable pageable) {
        return repository.searchRecommendations(search, pageable)
                .map(RecommendationResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    // @Cacheable(value = CacheConfig.CACHE_RECOMMENDATIONS, key = "'active'")
    public List<RecommendationResponse> getActiveRecommendations() {
        return repository.findAllActive().stream()
                .map(RecommendationResponse::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional
    // @CacheEvict(value = CacheConfig.CACHE_RECOMMENDATIONS, allEntries = true)
    public void deleteRecommendation(Integer id) {
        MasterRecommendation recommendation = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Recommendation not found"));
        repository.delete(recommendation);
    }
}
