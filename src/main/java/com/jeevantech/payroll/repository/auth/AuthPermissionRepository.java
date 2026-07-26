package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthPermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthPermissionRepository extends JpaRepository<AuthPermission, Integer> {

    Optional<AuthPermission> findByPermCode(String permCode);

    List<AuthPermission> findByPermGroup(String permGroup);

    List<AuthPermission> findByPermIdIn(List<Integer> permIds);
}

