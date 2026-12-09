package com.example.syndicateloan.lending.application;

import com.example.syndicateloan.shared.domain.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 返済日を過ぎた未入金のあるローンを、毎日遅延にする(FR-017、Repayment.tla の WF_vars(MarkOverdue))。
 * ファシリティごとに別のトランザクションで動かし、別の操作と衝突したものは翌日に回す。
 */
@Component
public class OverdueCheckJob {

    private static final Logger log = LoggerFactory.getLogger(OverdueCheckJob.class);

    private final FacilityLendingService lending;

    public OverdueCheckJob(FacilityLendingService lending) {
        this.lending = lending;
    }

    @Scheduled(cron = "${syndicate-loan.overdue-check-cron}", zone = "Asia/Tokyo")
    public void run() {
        for (long facilityId : lending.facilityIdsWithLoan()) {
            try {
                lending.markOverdue(facilityId);
            } catch (DomainException e) {
                log.warn("ファシリティ {} の遅延の判定を翌日に回す: {}", facilityId, e.getMessage());
            }
        }
    }
}
