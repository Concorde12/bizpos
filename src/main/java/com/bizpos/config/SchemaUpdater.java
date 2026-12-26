package com.bizpos.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Adds tables that were introduced after the first schema.sql release.
 * Safe to run on every start: every statement uses IF NOT EXISTS.
 */
@Component
public class SchemaUpdater implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SchemaUpdater.class);

    private final JdbcTemplate jdbc;

    public SchemaUpdater(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS shifts (
                      id            BIGSERIAL PRIMARY KEY,
                      user_id       INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                      business_date DATE NOT NULL,
                      opening_cash  NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (opening_cash >= 0),
                      opened_note   VARCHAR(255),
                      opened_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                      expected_cash NUMERIC(14,2),
                      counted_cash  NUMERIC(14,2),
                      difference    NUMERIC(14,2),
                      closed_note   VARCHAR(255),
                      closed_at     TIMESTAMPTZ,
                      status        VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
                      CONSTRAINT shifts_user_date_unique UNIQUE (user_id, business_date)
                    )
                    """);
        } catch (Exception ex) {
            log.warn("Could not make sure the shifts table exists: {}", ex.getMessage());
        }
    }
}
