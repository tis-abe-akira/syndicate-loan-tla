package com.example.syndicateloan.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * 結合テスト: コントローラ → サービス → JdbcClient → Testcontainers の PostgreSQL。何もモックしない。
 * 全クラスが同じ Spring の文脈と PostgreSQL を使う。API のテストは自分の組織と融資案件を作り、ロールバックはしない
 * (コミットの経路も通す)。日次の遅延の判定は止め、
 * テストから直接呼ぶ(時計を動かすテストと、実時間の cron が干渉しないように)。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = "syndicate-loan.overdue-check-cron=-")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public @interface IntegrationTest {}
