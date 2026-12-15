package com.pos.auth.repository;

import com.pos.auth.entity.User;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select u from User u where lower(u.username) = lower(:username)")
    Optional<User> findByUsernameIgnoreCase(@Param("username") String username);

    @Query("""
            select u from User u
            where (:q = '' or lower(u.username) like lower(concat('%', :q, '%'))
                   or lower(u.fullName) like lower(concat('%', :q, '%')))
            """)
    Page<User> search(@Param("q") String q, Pageable pageable);

    @Query("select count(distinct u) from User u join u.roles r where r.code = 'ADMIN' and u.enabled = true")
    long countEnabledAdmins();

    @Query("select case when count(u) > 0 then true else false end from User u join u.roles r where r.id = :roleId")
    boolean anyUserHasRole(@Param("roleId") long roleId);
}
