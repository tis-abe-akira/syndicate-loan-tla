package com.example.syndicateloan.lending.domain;

import java.time.LocalDate;
import java.util.Optional;

/** 返済予定表の行(repayment_schedule_item、Repayment.tla の rows)。入金済み ⇔ 入金(repayment)がある。 */
public record ScheduleItem(
        long id, int installmentNo, LocalDate dueDate, long principal, long interest, Optional<Repayment> repayment) {

    public boolean isPaid() {
        return repayment.isPresent();
    }

    /** 返済日を過ぎても入金がない(Repayment.tla の Overdue: due < today)。 */
    public boolean isOverdue(LocalDate today) {
        return !isPaid() && dueDate.isBefore(today);
    }
}
