package com.example.syndicateloan.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * API のテスト: コントローラ → サービス → JdbcClient → Testcontainers の PostgreSQL。何もモックしない。
 * 各テストは自分の組織と融資案件を作り、ロールバックはしない(コミットの経路も通す)。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public @interface ApiTest {}
