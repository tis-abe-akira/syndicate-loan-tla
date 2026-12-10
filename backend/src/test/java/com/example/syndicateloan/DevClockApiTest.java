package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.application.BusinessClock;
import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.PostgresConfiguration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * 開発用(dev プロファイル)の時計の API。画面から「今日」を動かすと、業務の時計(BusinessClock)がそれに従う。
 * テスト用の時計(TestcontainersConfiguration)は入れず、dev プロファイルが置く時計そのものを確かめる。
 */
@SpringBootTest(properties = "syndicate-loan.overdue-check-cron=-")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(PostgresConfiguration.class)
class DevClockApiTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    BusinessClock businessClock;

    @Test
    void the_screen_moves_today_and_the_business_clock_follows() {
        Api api = new Api(mvc);
        LocalDate realToday = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        // 起動したときの今日(日本時間)から始まる。起動からこのテストまでに日付が変わることだけは許す
        LocalDate initial = LocalDate.parse(api.get("/api/dev/clock").expect(200).read("$.today"));
        assertThat(initial).isBetween(realToday.minusDays(1), realToday);

        Api.Response moved = api.put("/api/dev/clock", Map.of("today", "2027-01-15")).expect(200);

        assertThat(moved.<String>read("$.today")).isEqualTo("2027-01-15");
        assertThat(api.get("/api/dev/clock").expect(200).<String>read("$.today")).isEqualTo("2027-01-15");
        assertThat(businessClock.today()).isEqualTo(LocalDate.of(2027, 1, 15));

        // 戻すこともできる
        api.put("/api/dev/clock", Map.of("today", "2026-12-01")).expect(200);
        assertThat(businessClock.today()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void a_missing_or_malformed_date_is_rejected() {
        Api api = new Api(mvc);
        LocalDate before = businessClock.today();
        api.put("/api/dev/clock", Map.of()).rejected(400, "VALIDATION_FAILED");
        api.put("/api/dev/clock", Map.of("today", "2027-13-01")).rejected(400, "MALFORMED_REQUEST");
        assertThat(businessClock.today()).isEqualTo(before);
    }
}
