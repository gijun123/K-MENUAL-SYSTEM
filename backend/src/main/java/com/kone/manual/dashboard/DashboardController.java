package com.kone.manual.dashboard;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** 대시보드에 표시할 상담 통계와 최근 상담·매뉴얼을 조회합니다. */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {
    private final NamedParameterJdbcTemplate jdbc;

    public DashboardController(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public DashboardData overview(Principal principal, HttpServletRequest request) {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        LocalDate today = now.toLocalDate();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate weekStart = today.minusDays(6);
        // 최근 7일이 이전 달에 걸쳐도 두 기간의 집계를 한 번에 조회합니다.
        LocalDate rangeStart = weekStart.isBefore(monthStart) ? weekStart : monthStart;
        var parameters = Map.of(
                "username", principal.getName(), "admin", request.isUserInRole("ADMIN"),
                "start", today.atStartOfDay(), "monthStart", monthStart.atStartOfDay(),
                "trendStart", rangeStart.atStartOfDay(), "now", now);
        String visibleConsultations = """
                FROM consultations c JOIN users u ON u.id = c.author_id
                WHERE (:admin OR u.username = :username)
                """;
        String allConsultations = "FROM consultations c JOIN users u ON u.id = c.author_id";

        var recentConsultations = jdbc.query("""
                SELECT c.id, c.school_name, c.inquiry_type, u.username, c.created_at
                """ + allConsultations + """
                ORDER BY c.created_at DESC, c.id DESC LIMIT 5
        """, parameters, (row, index) -> new RecentConsultation(row.getInt("id"),
                row.getString("school_name"), row.getString("inquiry_type"), row.getString("username"),
                row.getObject("created_at", LocalDateTime.class)));
        var recentManuals = jdbc.query("""
                SELECT m.id, m.title, v.version_number, v.created_at
                FROM manuals m
                JOIN manual_versions v ON v.manual_id = m.id
                    AND v.version_number = (
                        SELECT MAX(v2.version_number) FROM manual_versions v2
                        WHERE v2.manual_id = m.id AND v2.storage_key IS NOT NULL
                    )
                WHERE m.deleted_at IS NULL AND v.storage_key IS NOT NULL
                ORDER BY v.created_at DESC, v.id DESC LIMIT 3
                """, parameters, (row, index) -> new RecentManual(row.getInt("id"), row.getString("title"),
                row.getInt("version_number"), row.getObject("created_at", LocalDateTime.class)));
        String todayFilter = " AND c.created_at >= :start AND c.created_at <= :now ";
        var recordedHours = jdbc.query("SELECT HOUR(c.created_at) AS hour_of_day, COUNT(*) AS total "
                + visibleConsultations + todayFilter + " GROUP BY HOUR(c.created_at)", parameters,
                (row, index) -> new HourlyCount(row.getInt("hour_of_day"), row.getLong("total")));
        var countsByHour = recordedHours.stream().collect(Collectors.toMap(HourlyCount::hour, HourlyCount::count));
        long todayCount = recordedHours.stream().mapToLong(HourlyCount::count).sum();
        long monthCount = Objects.requireNonNullElse(jdbc.queryForObject("SELECT COUNT(*) " + visibleConsultations
                + " AND c.created_at >= :monthStart AND c.created_at <= :now", parameters, Long.class), 0L);
        // 그래프에만 08~18시 범위를 적용하고 아직 지나지 않은 시간대는 비워 둡니다.
        int currentHour = now.getHour();
        boolean hasBusinessHourRecords = countsByHour.keySet().stream().anyMatch(hour -> hour >= 8 && hour <= 18);
        List<HourlyCount> hourlyTrend = !hasBusinessHourRecords ? List.of() : IntStream.rangeClosed(8, 18)
                .mapToObj(hour -> new HourlyCount(hour, hour <= currentHour ? countsByHour.getOrDefault(hour, 0L) : null))
                .toList();
        // 유형이 없는 상담은 전체 건수에 포함하고 유형 통계에서는 제외합니다.
        var types = jdbc.query("SELECT TRIM(c.inquiry_type) AS label, COUNT(*) AS total "
                + visibleConsultations + todayFilter + """
                AND NULLIF(TRIM(c.inquiry_type), '') IS NOT NULL
                GROUP BY TRIM(c.inquiry_type) ORDER BY total DESC, label LIMIT 5
                """, parameters, (row, index) -> new InquiryCount(row.getString("label"), row.getLong("total")));
        var recordedDays = jdbc.query("SELECT DATE(c.created_at) AS day, COUNT(*) AS total "
                + visibleConsultations + """
                AND c.created_at >= :trendStart AND c.created_at <= :now
                GROUP BY DATE(c.created_at) ORDER BY day
                """, parameters, (row, index) -> new DailyCount(row.getObject("day", LocalDate.class),
                row.getLong("total")));
        var countsByDay = recordedDays.stream().collect(Collectors.toMap(DailyCount::day, DailyCount::count));
        List<DailyCount> weeklyTrend = dailyTrend(weekStart, today, countsByDay);
        List<DailyCount> monthlyTrend = dailyTrend(monthStart, today, countsByDay);
        return new DashboardData(today, todayCount, monthCount, types, hourlyTrend, weeklyTrend, monthlyTrend,
                recentConsultations, recentManuals);
    }

    private List<DailyCount> dailyTrend(LocalDate start, LocalDate today, Map<LocalDate, Long> countsByDay) {
        // 선택 기간에 기록이 있을 때만 날짜 사이 빈 구간을 0건으로 채웁니다.
        if (countsByDay.keySet().stream().allMatch(day -> day.isBefore(start))) {
            return List.of();
        }
        return start.datesUntil(today.plusDays(1))
                .map(day -> new DailyCount(day, countsByDay.getOrDefault(day, 0L)))
                .toList();
    }

    public record DashboardData(LocalDate today, long todayCount, long monthCount, List<InquiryCount> inquiryTypes,
                                List<HourlyCount> hourlyTrend, List<DailyCount> weeklyTrend, List<DailyCount> monthlyTrend,
                                List<RecentConsultation> recentConsultations,
                                List<RecentManual> recentManuals) {}
    public record InquiryCount(String label, long count) {}
    public record HourlyCount(int hour, Long count) {}
    public record DailyCount(LocalDate day, long count) {}
    public record RecentConsultation(int id, String schoolName, String inquiryType, String username,
                                     LocalDateTime createdAt) {}
    public record RecentManual(int id, String title, int versionNumber, LocalDateTime updatedAt) {}
}
