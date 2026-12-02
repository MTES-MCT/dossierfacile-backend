package fr.gouv.bo.design;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OperatorHomeStatsService {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter DATE_LABEL = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH);
    private static final String DAILY_ACTIVITY = """
            SELECT CAST(creation_date AS date) AS day,
                   COUNT(*) AS total,
                   COUNT(*) FILTER (WHERE tenant_status = 'VALIDATED') AS validated,
                   COALESCE(SUM(processed_documents), 0) AS documents,
                   AVG(time_spent) AS average_time_seconds
            FROM operator_log
            WHERE operator_id = ?
              AND action_type = 'STOP_PROCESS'
              AND creation_date >= ?
            GROUP BY 1
            """;

    private final JdbcTemplate jdbcTemplate;

    public OperatorHomeStats forOperator(Long operatorId, String firstName) {
        LocalDate today = LocalDate.now(PARIS);
        LocalDate lastMonday = today.with(DayOfWeek.MONDAY).minusWeeks(1);

        Map<LocalDate, DayActivity> activity = new HashMap<>();
        jdbcTemplate.query(DAILY_ACTIVITY, rs -> {
            activity.put(rs.getDate("day").toLocalDate(), new DayActivity(
                    rs.getInt("total"),
                    rs.getInt("validated"),
                    rs.getInt("documents"),
                    rs.getObject("average_time_seconds") == null ? null : rs.getDouble("average_time_seconds")));
        }, operatorId, Timestamp.valueOf(lastMonday.atStartOfDay()));

        return build(firstName, today, LocalTime.now(PARIS), activity);
    }

    /**
     * Sample figures used to preview the designs with a realistic volume of activity.
     */
    public OperatorHomeStats sample(String firstName) {
        LocalDate today = LocalDate.now(PARIS);
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        int[] thisWeek = {52, 61, 48, 70, 44, 0, 0};
        int[] lastWeek = {57, 49, 66, 58, 63, 0, 0};
        Map<LocalDate, DayActivity> activity = new HashMap<>();
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            if (day.isBefore(today) && thisWeek[i] > 0) {
                activity.put(day, new DayActivity(thisWeek[i], Math.round(thisWeek[i] * 0.82f), thisWeek[i] * 6, 104d));
            }
            if (lastWeek[i] > 0) {
                activity.put(day.minusWeeks(1), new DayActivity(lastWeek[i], Math.round(lastWeek[i] * 0.8f), lastWeek[i] * 6, 110d));
            }
        }
        activity.put(today, new DayActivity(37, 31, 214, 102d));
        return build(firstName, today, LocalTime.now(PARIS), activity);
    }

    private OperatorHomeStats build(String firstName, LocalDate today, LocalTime now, Map<LocalDate, DayActivity> activity) {
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        DayActivity todayActivity = activity.getOrDefault(today, DayActivity.NONE);

        int bestDay = activity.values().stream().mapToInt(DayActivity::total).max().orElse(0);
        List<OperatorHomeStats.Day> week = new ArrayList<>();
        int weekTotal = 0;
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            int count = activity.getOrDefault(day, DayActivity.NONE).total();
            weekTotal += count;
            boolean weekend = i >= 5;
            if (weekend && count == 0 && !day.equals(today)) {
                continue;
            }
            String label = day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.FRENCH);
            week.add(new OperatorHomeStats.Day(
                    day,
                    label,
                    label.substring(0, 1).toUpperCase(Locale.FRENCH),
                    count,
                    bestDay == 0 ? 0 : Math.round(count * 100f / bestDay),
                    day.equals(today),
                    day.isAfter(today)));
        }
        int lastWeekTotal = activity.entrySet().stream()
                .filter(entry -> entry.getKey().isBefore(monday))
                .mapToInt(entry -> entry.getValue().total())
                .sum();

        return new OperatorHomeStats(
                firstName,
                greeting(now),
                DATE_LABEL.format(today),
                todayActivity.total(),
                todayActivity.validated(),
                todayActivity.total() - todayActivity.validated(),
                todayActivity.documents(),
                formatDuration(todayActivity.averageTimeSeconds()),
                week,
                weekTotal,
                lastWeekTotal,
                bestDay);
    }

    private static String greeting(LocalTime now) {
        return now.getHour() >= 18 ? "Bonsoir" : "Bonjour";
    }

    private static String formatDuration(Double averageSeconds) {
        if (averageSeconds == null || averageSeconds <= 0) {
            return null;
        }
        long seconds = Math.round(averageSeconds);
        if (seconds < 60) {
            return seconds + " s";
        }
        return String.format(Locale.FRENCH, "%d min %02d", seconds / 60, seconds % 60);
    }

    private record DayActivity(int total, int validated, int documents, Double averageTimeSeconds) {
        private static final DayActivity NONE = new DayActivity(0, 0, 0, null);
    }
}
