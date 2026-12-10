package com.example.syndicateloan.shared.application;

import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 開発用(dev プロファイル)の時計。実際の時計の代わりに、画面から「今日」を動かせる時計を置く。
 * 実行日や返済日を迎えるには日付を進めるしかないため。起動したときの今日(日本時間)から始める。
 */
@Configuration(proxyBeanMethods = false)
@Profile("dev")
public class DevClockConfiguration {

    @Bean
    MutableClock clock() {
        return new MutableClock(LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }
}
