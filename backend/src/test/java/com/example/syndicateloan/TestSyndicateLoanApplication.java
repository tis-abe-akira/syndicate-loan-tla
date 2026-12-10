package com.example.syndicateloan;

import com.example.syndicateloan.support.PostgresConfiguration;
import org.springframework.boot.SpringApplication;

/**
 * 開発用の起動。Testcontainers の PostgreSQL を立て、本番の migration とサンプルの組織(db/dev-seed)を入れる。
 *
 * <p>{@code ./mvnw spring-boot:test-run}(または {@code mise run dev:backend})で起動する。
 * プロファイルは pom.xml の設定で {@code dev}。
 */
public class TestSyndicateLoanApplication {

    public static void main(String[] args) {
        SpringApplication.from(SyndicateLoanApplication::main)
                .with(PostgresConfiguration.class)
                .run(args);
    }
}
