package com.pos.accounting.repository;

import com.pos.accounting.entity.Account;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findAllByOrderByCodeAsc();

    Optional<Account> findByCode(String code);

    Optional<Account> findBySystemKey(String systemKey);

    boolean existsByParentId(long parentId);
}
