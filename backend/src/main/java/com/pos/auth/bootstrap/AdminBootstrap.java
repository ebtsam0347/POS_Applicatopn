package com.pos.auth.bootstrap;

import com.pos.auth.config.AuthProperties;
import com.pos.auth.entity.User;
import com.pos.auth.repository.RoleRepository;
import com.pos.auth.repository.UserRepository;
import com.pos.auth.service.Tokens;
import com.pos.core.repository.BranchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * On the very first start (no users yet) creates the owner's Admin account.
 * Password: POS_BOOTSTRAP_ADMIN_PASSWORD, or a random one printed once in the
 * log. Either way it must be changed at first sign-in.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository users;
    private final RoleRepository roles;
    private final BranchRepository branches;
    private final PasswordEncoder encoder;
    private final AuthProperties props;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        AuthProperties.BootstrapAdmin cfg = props.bootstrapAdmin();
        String password = cfg.password();
        boolean generated = password == null || password.isBlank();
        if (generated) {
            password = Tokens.newToken().substring(0, 16) + "7";
        }
        User u = new User();
        u.setUsername(cfg.username());
        u.setFullName(cfg.fullName());
        u.setPasswordHash(encoder.encode(password));
        u.setMustChangePassword(true);
        u.getRoles().add(roles.findByCode("ADMIN").orElseThrow());
        branches.findByCode("MAIN").ifPresent(b -> {
            u.getBranchIds().add(b.getId());
            u.setDefaultBranchId(b.getId());
        });
        users.save(u);
        if (generated) {
            log.warn("First start: created user '{}' with temporary password: {}  (change it at first sign-in)",
                    cfg.username(), password);
        } else {
            log.info("First start: created user '{}' from POS_BOOTSTRAP_ADMIN_PASSWORD", cfg.username());
        }
    }
}
