package com.pos.auth.service;

import com.pos.common.error.ApiException;
import com.pos.common.error.Violation;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** At least 8 characters, a letter and a digit, and not containing the username. */
@Component
public class PasswordPolicy {

    public void check(String password, String username, String field) {
        String reason = null;
        if (password == null || password.length() < 8) {
            reason = "Use at least 8 characters.";
        } else if (password.length() > 72) {
            reason = "Use at most 72 characters.";
        } else if (password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            reason = "Use both letters and numbers.";
        } else if (username != null && password.toLowerCase().contains(username.toLowerCase())) {
            reason = "Don't use the username inside the password.";
        }
        if (reason != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", reason,
                    List.of(new Violation(field, "weak", reason)));
        }
    }
}
