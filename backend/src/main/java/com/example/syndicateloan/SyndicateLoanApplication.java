package com.example.syndicateloan;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SyndicateLoanApplication {

    public static void main(String[] args) {
        SpringApplication.run(SyndicateLoanApplication.class, args);
    }

    /**
     * 業務の「今日」と記録の日時はこの時計から取る。dev プロファイルでは、画面から動かせる時計(DevClockConfiguration)
     * に替わる。テストは固定・可変の時計に差し替える。
     */
    @Bean
    @Profile("!dev")
    Clock clock() {
        return Clock.system(ZoneId.of("Asia/Tokyo"));
    }
}
