package com.bizpos.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds the HikariCP connection pool from DATABASE_URL / PGUSER / PGPASSWORD / DB_SSL.
 *
 * DATABASE_URL accepts both forms:
 *   - JDBC:   jdbc:postgresql://host:5432/bizpos
 *   - libpq:  postgresql://user:pass@host:5432/bizpos?sslmode=require
 * The libpq form (used by Neon, Render, Supabase) is converted to a JDBC URL.
 * User and password in the URL are moved to Hikari. Unknown query parameters
 * such as channel_binding are ignored.
 */
@Configuration
public class DataSourceConfig {

    @Bean
    public DataSource dataSource(Environment env) {
        String raw = firstNonBlank(env.getProperty("DATABASE_URL"), env.getProperty("POSTGRES_URL"));
        if (raw == null) {
            raw = "jdbc:postgresql://localhost:5432/bizpos";
        }
        raw = raw.trim();

        String username = firstNonBlank(env.getProperty("PGUSER"), env.getProperty("POSTGRES_USER"));
        String password = firstNonBlank(env.getProperty("PGPASSWORD"), env.getProperty("POSTGRES_PASSWORD"));
        boolean ssl = Boolean.parseBoolean(env.getProperty("DB_SSL", "false").trim());

        String jdbcUrl;
        boolean urlHasSslMode = raw.toLowerCase(Locale.ROOT).contains("sslmode=");

        if (raw.startsWith("postgres://") || raw.startsWith("postgresql://")) {
            URI uri = URI.create(raw.startsWith("postgres://")
                    ? "postgresql://" + raw.substring("postgres://".length())
                    : raw);

            String rawInfo = uri.getRawUserInfo();
            if (rawInfo != null) {
                int sep = rawInfo.indexOf(':');
                String u = sep < 0 ? rawInfo : rawInfo.substring(0, sep);
                String p = sep < 0 ? "" : rawInfo.substring(sep + 1);
                if (username == null) username = URLDecoder.decode(u, StandardCharsets.UTF_8);
                if (password == null) password = URLDecoder.decode(p, StandardCharsets.UTF_8);
            }

            String host = uri.getHost() == null ? "localhost" : uri.getHost();
            int port = uri.getPort() == -1 ? 5432 : uri.getPort();
            String path = uri.getPath() == null ? "" : uri.getPath();

            List<String> params = new ArrayList<>();
            String query = uri.getRawQuery();
            if (query != null) {
                for (String pair : query.split("&")) {
                    if (pair.isBlank()) continue;
                    String key = pair.split("=", 2)[0].toLowerCase(Locale.ROOT);
                    // Only pass parameters the PostgreSQL JDBC driver understands.
                    if (key.equals("sslmode") || key.equals("ssl")) {
                        params.add(pair);
                        if (key.equals("sslmode")) urlHasSslMode = true;
                    }
                }
            }
            if (ssl && !urlHasSslMode) {
                params.add("sslmode=require");
            }
            jdbcUrl = "jdbc:postgresql://" + host + ":" + port + path
                    + (params.isEmpty() ? "" : "?" + String.join("&", params));
        } else {
            jdbcUrl = raw;
        }

        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName("bizpos-pool");
        cfg.setJdbcUrl(jdbcUrl);
        cfg.setUsername(username == null ? "postgres" : username);
        cfg.setPassword(password == null ? "postgres" : password);
        cfg.setMaximumPoolSize(Integer.parseInt(env.getProperty("DB_POOL_MAX", "10").trim()));
        cfg.setConnectionTimeout(10_000);
        cfg.setInitializationFailTimeout(-1); // app still starts if the database is down; /api/health reports it

        if (ssl && !urlHasSslMode) {
            cfg.addDataSourceProperty("sslmode", "require");
        }
        return new HikariDataSource(cfg);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }
}
