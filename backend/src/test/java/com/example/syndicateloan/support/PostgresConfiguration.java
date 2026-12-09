package com.example.syndicateloan.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Testcontainers の PostgreSQL。開発用の起動(TestSyndicateLoanApplication)とテストで使う。 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17-alpine");
    }
}
