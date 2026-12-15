package com.pos.auth.service;

import com.pos.auth.entity.Permission;
import com.pos.auth.entity.Role;
import com.pos.auth.entity.User;
import com.pos.common.security.CurrentUser;
import com.pos.core.entity.Branch;
import com.pos.core.repository.BranchRepository;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** What a user may do and where, worked out from their roles and branches. */
@Component
@RequiredArgsConstructor
public class UserAccess {

    private final BranchRepository branches;

    public List<String> roleCodes(User u) {
        return u.getRoles().stream().map(Role::getCode).sorted().toList();
    }

    public List<String> permissionCodes(User u) {
        return u.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(Permission::getCode)
                .distinct()
                .sorted()
                .toList();
    }

    public boolean seesAllBranches(User u) {
        return u.hasRole(CurrentUser.ADMIN_ROLE) || permissionCodes(u).contains("branches.all");
    }

    /** Active branches this user may work in. */
    public List<Branch> allowedBranches(User u) {
        List<Branch> active = branches.findByActiveTrueOrderByNameAsc();
        if (seesAllBranches(u)) {
            return active;
        }
        return active.stream().filter(b -> u.getBranchIds().contains(b.getId())).toList();
    }

    /** The requested branch if allowed, else the default, else the first allowed; null when none. */
    public Branch pickBranch(User u, Long requested) {
        List<Branch> allowed = allowedBranches(u);
        if (requested != null) {
            return allowed.stream().filter(b -> b.getId().equals(requested)).findFirst().orElse(null);
        }
        return allowed.stream()
                .filter(b -> Objects.equals(b.getId(), u.getDefaultBranchId()))
                .findFirst()
                .orElse(allowed.isEmpty() ? null : allowed.getFirst());
    }
}
