package com.printq.config;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Provides an embedded PostgreSQL instance for local development without Docker.
 * Production uses standard SPRING_DATASOURCE_URL configuration.
 */
@Configuration
@Profile("local")
public class EmbeddedPostgresConfig {

    private EmbeddedPostgres embeddedPostgres;

    @Bean
    @Primary
    public DataSource dataSource() throws IOException {
        Path dataDir = Path.of("..", ".printq-local-storage", "pgdata").toAbsolutePath().normalize();
        Files.createDirectories(dataDir);
        this.embeddedPostgres = EmbeddedPostgres.builder()
                .setDataDirectory(dataDir.toFile())
                .setCleanDataDirectory(false)
                .start();
        return this.embeddedPostgres.getPostgresDatabase();
    }

    @PreDestroy
    public void stopPostgres() throws IOException {
        if (this.embeddedPostgres != null) {
            this.embeddedPostgres.close();
        }
    }
}
