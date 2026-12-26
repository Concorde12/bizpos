package com.bizpos.controller;

import com.bizpos.service.SettingsService;
import com.bizpos.util.Maps;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MetaController {

    private final SettingsService settings;
    private final JdbcTemplate jdbc;

    public MetaController(SettingsService settings, JdbcTemplate jdbc) {
        this.settings = settings;
        this.jdbc = jdbc;
    }

    /** Public settings the frontend needs before sign in. */
    @GetMapping("/config")
    public Map<String, Object> config() {
        return settings.publicConfig();
    }

    /** Health check for hosting platforms. */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok(Maps.of(
                    "status", "ok", "database", "up", "time", Instant.now().toString()));
        } catch (Exception ex) {
            return ResponseEntity.status(503).body(Maps.of(
                    "status", "degraded", "database", "down", "time", Instant.now().toString()));
        }
    }
}
