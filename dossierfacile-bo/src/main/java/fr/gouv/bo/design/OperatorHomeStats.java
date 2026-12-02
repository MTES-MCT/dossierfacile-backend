package fr.gouv.bo.design;

import java.time.LocalDate;
import java.util.List;

/**
 * Personal activity figures shown on the redesigned home page. Only the operator's own numbers.
 */
public record OperatorHomeStats(
        String firstName,
        String greeting,
        String dateLabel,
        int today,
        int todayValidated,
        int todayDeclined,
        int todayDocuments,
        String averageTimeLabel,
        List<Day> week,
        int weekTotal,
        int lastWeekTotal,
        int bestDay
) {

    public record Day(LocalDate date, String label, String initial, int count, int percent, boolean today, boolean future) {
    }

    public int todayValidatedPercent() {
        return today == 0 ? 0 : Math.round(todayValidated * 100f / today);
    }
}
