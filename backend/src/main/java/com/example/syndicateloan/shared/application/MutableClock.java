package com.example.syndicateloan.shared.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 「今日」を動かせる時計。業務日の 9:00(日本時間)に合わせる。テストと、開発用の起動(dev プロファイルの
 * {@link DevClockConfiguration})で使う。本番は実際の時計を使う。
 */
public final class MutableClock extends Clock {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");

    private final AtomicReference<Instant> now;

    public MutableClock(LocalDate today) {
        this.now = new AtomicReference<>(nineOClock(today));
    }

    public void setToday(LocalDate today) {
        now.set(nineOClock(today));
    }

    public LocalDate today() {
        return LocalDate.ofInstant(now.get(), TOKYO);
    }

    @Override
    public ZoneId getZone() {
        return TOKYO;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(now.get(), zone);
    }

    @Override
    public Instant instant() {
        return now.get();
    }

    private static Instant nineOClock(LocalDate day) {
        return day.atTime(LocalTime.of(9, 0)).atZone(TOKYO).toInstant();
    }
}
