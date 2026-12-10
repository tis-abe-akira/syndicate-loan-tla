package com.example.syndicateloan.shared.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** 業務の「今日」と記録の日時。注入した時計から取るので、テストは時間を動かせる。 */
@Component
public class BusinessClock {

    private final Clock clock;

    public BusinessClock(Clock clock) {
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** 記録の日時。PostgreSQL の TIMESTAMP の精度(マイクロ秒)にそろえる。 */
    public LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
