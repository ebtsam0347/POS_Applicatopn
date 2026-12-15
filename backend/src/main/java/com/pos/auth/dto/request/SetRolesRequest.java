package com.pos.auth.dto.request;

import jakarta.validation.constraints.NotEmpty;
import java.util.Set;

public record SetRolesRequest(@NotEmpty Set<Long> roleIds) {}
