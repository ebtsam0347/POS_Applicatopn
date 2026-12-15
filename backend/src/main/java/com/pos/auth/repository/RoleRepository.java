package com.pos.auth.repository;

import com.pos.auth.entity.Role;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findByCode(String code);

    boolean existsByCode(String code);

    List<Role> findAllByOrderBySystemDescNameAsc();

    @Query(value = "select role_id, count(*) from auth.user_roles group by role_id", nativeQuery = true)
    List<Object[]> countUsersPerRole();
}
