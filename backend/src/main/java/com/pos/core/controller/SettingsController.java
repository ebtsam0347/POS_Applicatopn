package com.pos.core.controller;

import com.pos.common.security.RequirePermission;
import com.pos.core.service.SettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Settings")
@RestController
@RequestMapping("/settings")
@RequiredArgsConstructor
public class SettingsController {

    private final SettingsService service;

    @Operation(summary = "All shop settings (any signed-in user; tills need the receipt and lock settings)")
    @GetMapping
    public Map<String, String> all() {
        return service.all();
    }

    @Operation(summary = "Change some settings; only the keys sent are changed")
    @PutMapping
    @RequirePermission("settings.write")
    public Map<String, String> update(@RequestBody Map<String, String> changes) {
        return service.update(changes);
    }
}
