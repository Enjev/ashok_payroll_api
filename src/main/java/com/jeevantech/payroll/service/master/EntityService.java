package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.auth.EntityOperationRequest;
import com.jeevantech.payroll.dto.request.auth.EntityRequest;
import com.jeevantech.payroll.dto.request.auth.OperationRequest;
import com.jeevantech.payroll.dto.response.auth.EntityOperationResponse;
import com.jeevantech.payroll.dto.response.auth.EntityResponse;
import com.jeevantech.payroll.dto.response.auth.OperationResponse;
import com.jeevantech.payroll.entity.auth.AuthEntity;
import com.jeevantech.payroll.entity.auth.AuthEntityOperation;
import com.jeevantech.payroll.entity.auth.AuthOperation;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.EntityOperationRepository;
import com.jeevantech.payroll.repository.auth.EntityRepository;
import com.jeevantech.payroll.repository.auth.OperationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EntityService {

    private final com.jeevantech.payroll.security.CachedUserPrincipalLoader principalLoader;
    private final EntityRepository entityRepository;
    private final EntityOperationRepository entityOperationRepository;
    private final OperationRepository operationRepository;

    // ===== Entity Management =====

    @Transactional
    public EntityResponse createOrUpdateEntity(EntityRequest request) {
        AuthEntity entity;

        String code = request.getEntityCode() != null ? request.getEntityCode().trim() : "";
        String name = request.getEntityName() != null ? request.getEntityName().trim() : "";

        if (request.getEntityId() != null) {
            entity = entityRepository.findById(request.getEntityId())
                    .orElseThrow(() -> new ResourceNotFoundException("Entity", "id", request.getEntityId()));
            log.info("Updating entity: {}", request.getEntityId());

            if (entityRepository.existsByEntityCodeIgnoreCaseAndEntityIdNot(code, request.getEntityId())) {
                throw new DuplicateResourceException("Entity", "code", code);
            }
            if (entityRepository.existsByEntityNameIgnoreCaseAndEntityIdNot(name, request.getEntityId())) {
                throw new DuplicateResourceException("Entity", "name", name);
            }
        } else {
            if (entityRepository.existsByEntityCodeIgnoreCase(code)) {
                throw new DuplicateResourceException("Entity", "code", code);
            }
            if (entityRepository.existsByEntityNameIgnoreCase(name)) {
                throw new DuplicateResourceException("Entity", "name", name);
            }
            entity = new AuthEntity();
            log.info("Creating new entity");
        }

        entity.setEntityCode(code);
        entity.setEntityName(name);
        entity.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        entity = entityRepository.save(entity);
        principalLoader.evictAll(); // changes the authority strings of role holders
        return mapToEntityResponse(entity);
    }

    @Transactional(readOnly = true)
    public List<EntityResponse> getAllEntities() {
        return entityRepository.findAll().stream()
                .map(this::mapToEntityResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<EntityResponse> searchEntities(String searchTerm, Pageable pageable) {
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        log.info("Searching entities with term: {}", normalizedSearchTerm);

        Page<AuthEntity> entities = entityRepository.searchEntities(normalizedSearchTerm, pageable);
        return entities.map(this::mapToEntityResponse);
    }

    @Transactional(readOnly = true)
    public EntityResponse getEntityById(Integer entityId) {
        AuthEntity entity = entityRepository.findById(entityId)
                .orElseThrow(() -> new ResourceNotFoundException("Entity", "id", entityId));
        return mapToEntityResponse(entity);
    }

    @Transactional
    public void deleteEntity(Integer entityId) {
        if (!entityRepository.existsById(entityId)) {
            throw new ResourceNotFoundException("Entity", "id", entityId);
        }
        entityRepository.deleteById(entityId);
        principalLoader.evictAll(); // changes the authority strings of role holders
        log.info("Entity deleted: {}", entityId);
    }

    // ===== Operation Management =====

    @Transactional
    public OperationResponse createOrUpdateOperation(OperationRequest request) {
        AuthOperation operation;

        String name = request.getOperationName() != null ? request.getOperationName().trim() : "";

        if (request.getOperationId() != null) {
            operation = operationRepository.findById(request.getOperationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Operation", "id", request.getOperationId()));
            log.info("Updating operation: {}", request.getOperationId());

            if (operationRepository.existsByOperationNameIgnoreCaseAndOperationIdNot(name, request.getOperationId())) {
                throw new DuplicateResourceException("Operation", "name", name);
            }
        } else {
            if (operationRepository.existsByOperationNameIgnoreCase(name)) {
                throw new DuplicateResourceException("Operation", "name", name);
            }
            operation = new AuthOperation();
            log.info("Creating new operation");
        }

        operation.setOperationName(name);
        operation.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        operation = operationRepository.save(operation);
        principalLoader.evictAll();
        return mapToOperationResponse(operation);
    }

    @Transactional(readOnly = true)
    public List<OperationResponse> getAllOperations() {
        return operationRepository.findAll().stream()
                .map(this::mapToOperationResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<OperationResponse> searchOperations(String searchTerm, Pageable pageable) {
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        log.info("Searching operations with term: {}", normalizedSearchTerm);

        Page<AuthOperation> operations = operationRepository.searchOperations(normalizedSearchTerm, pageable);
        return operations.map(this::mapToOperationResponse);
    }

    @Transactional(readOnly = true)
    public OperationResponse getOperationById(Integer operationId) {
        AuthOperation operation = operationRepository.findById(operationId)
                .orElseThrow(() -> new ResourceNotFoundException("Operation", "id", operationId));
        return mapToOperationResponse(operation);
    }

    @Transactional
    public void deleteOperation(Integer operationId) {
        if (!operationRepository.existsById(operationId)) {
            throw new ResourceNotFoundException("Operation", "id", operationId);
        }
        operationRepository.deleteById(operationId);
        principalLoader.evictAll(); // changes the authority strings of role holders
        log.info("Operation deleted: {}", operationId);
    }

    // ===== Entity Operation Management =====

    @Transactional
    public EntityOperationResponse createOrUpdateEntityOperation(EntityOperationRequest request) {
        AuthEntityOperation entityOperation;

        AuthEntity entity = entityRepository.findById(request.getEntityId())
                .orElseThrow(() -> new ResourceNotFoundException("Entity", "id", request.getEntityId()));

        AuthOperation operation = operationRepository.findById(request.getOperationId())
                .orElseThrow(() -> new ResourceNotFoundException("Operation", "id", request.getOperationId()));

        if (request.getEntityOperationId() != null) {
            entityOperation = entityOperationRepository.findById(request.getEntityOperationId())
                    .orElseThrow(() -> new ResourceNotFoundException("EntityOperation", "id",
                            request.getEntityOperationId()));
            log.info("Updating entity-operation: {}", request.getEntityOperationId());

            if (entityOperationRepository.existsByEntityIdAndOperationIdAndNotId(
                    request.getEntityId(), request.getOperationId(), request.getEntityOperationId())) {
                throw new DuplicateResourceException("This entity and operation mapping already exists");
            }
        } else {
            if (entityOperationRepository.existsByEntityIdAndOperationId(
                    request.getEntityId(), request.getOperationId())) {
                throw new DuplicateResourceException("This entity and operation mapping already exists");
            }
            entityOperation = new AuthEntityOperation();
            log.info("Creating new entity-operation");
        }

        entityOperation.setEntity(entity);
        entityOperation.setOperation(operation);
        entityOperation.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        entityOperation = entityOperationRepository.save(entityOperation);
        principalLoader.evictAll(); // changes the authority strings of role holders
        return mapToEntityOperationResponse(entityOperation);
    }

    @Transactional(readOnly = true)
    public List<EntityOperationResponse> getAllEntityOperations() {
        return entityOperationRepository.findAll().stream()
                .map(this::mapToEntityOperationResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<EntityOperationResponse> searchEntityOperations(String searchTerm, Pageable pageable) {
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        log.info("Searching entity-operations with term: {}", normalizedSearchTerm);

        Page<AuthEntityOperation> entityOperations = entityOperationRepository
                .searchEntityOperations(normalizedSearchTerm, pageable);
        return entityOperations.map(this::mapToEntityOperationResponse);
    }

    @Transactional(readOnly = true)
    public EntityOperationResponse getEntityOperationById(Integer id) {
        AuthEntityOperation entityOperation = entityOperationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("EntityOperation", "id", id));
        return mapToEntityOperationResponse(entityOperation);
    }

    @Transactional
    public void deleteEntityOperation(Integer id) {
        if (!entityOperationRepository.existsById(id)) {
            throw new ResourceNotFoundException("EntityOperation", "id", id);
        }
        entityOperationRepository.deleteById(id);
        principalLoader.evictAll(); // changes the authority strings of role holders
        log.info("Entity-Operation deleted: {}", id);
    }

    // ===== Mapping Methods =====

    private EntityResponse mapToEntityResponse(AuthEntity entity) {
        return EntityResponse.builder()
                .entityId(entity.getEntityId())
                .entityCode(entity.getEntityCode())
                .entityName(entity.getEntityName())
                .isActive(entity.getIsActive())
                .build();
    }

    private OperationResponse mapToOperationResponse(AuthOperation operation) {
        return OperationResponse.builder()
                .operationId(operation.getOperationId())
                .operationName(operation.getOperationName())
                .isActive(operation.getIsActive())
                .build();
    }

    private EntityOperationResponse mapToEntityOperationResponse(AuthEntityOperation entityOperation) {
        return EntityOperationResponse.builder()
                .entityOperationId(entityOperation.getEntityOperationId())
                .entityId(entityOperation.getEntity().getEntityId())
                .entityName(entityOperation.getEntity().getEntityName())
                .operationId(entityOperation.getOperation().getOperationId())
                .operationName(entityOperation.getOperation().getOperationName())
                .isActive(entityOperation.getIsActive())
                .build();
    }
}
