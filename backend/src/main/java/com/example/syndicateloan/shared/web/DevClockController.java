package com.example.syndicateloan.shared.web;

import com.example.syndicateloan.shared.application.MutableClock;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 開発用(dev プロファイル)に、業務の「今日」を読み書きする。実行日・返済日を画面から迎えるため。
 * 他のプロファイルでは、このコントローラ自体がない(404)。
 */
@RestController
@RequestMapping("/api/dev/clock")
@Profile("dev")
public class DevClockController {

    public record ClockView(LocalDate today) {}

    public record SetClockRequest(@NotNull LocalDate today) {}

    private final MutableClock clock;

    public DevClockController(MutableClock clock) {
        this.clock = clock;
    }

    @GetMapping
    public ClockView get() {
        return new ClockView(clock.today());
    }

    @PutMapping
    public ClockView set(@Valid @RequestBody SetClockRequest request) {
        clock.setToday(request.today());
        return get();
    }
}
