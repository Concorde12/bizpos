package com.bizpos;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

/** Temporary helper: starts a local PostgreSQL on port 5432 with schema.sql applied, for a demo run. */
public class DevDatabase {
    public static void main(String[] args) throws Exception {
        EmbeddedPostgres pg = EmbeddedPostgres.builder().setPort(5432).start();
        String url = pg.getJdbcUrl("postgres", "postgres");
        try (Connection con = DriverManager.getConnection(url, "postgres", "postgres");
             Statement st = con.createStatement()) {
            st.execute(Files.readString(Path.of("schema.sql")));
        }
        System.out.println("DEV_DB_READY " + url);
        System.out.flush();
        Thread.sleep(Long.MAX_VALUE);
    }
}
