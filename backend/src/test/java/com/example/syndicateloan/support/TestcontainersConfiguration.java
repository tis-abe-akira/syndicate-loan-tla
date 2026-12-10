package com.example.syndicateloan.support;

import com.example.syndicateloan.shared.application.MutableClock;
import java.time.LocalDate;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * API・永続化のテストの土台。Testcontainers の PostgreSQL に本番の migration を当て、時計をテストが動かせるものにする。
 * 同じ設定のテストクラスは Spring のコンテキストとコンテナを共有するので、各テストは自分の組織・融資案件を作って使う。
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(PostgresConfiguration.class)
public class TestcontainersConfiguration {

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock(LocalDate.of(2026, 12, 1));
    }
}
