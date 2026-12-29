package com.kone.manual.dashboard;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** 통계·원자료·보고서에서 동일한 기간과 서버 권한으로 조회 조건을 만듭니다. */
public final class StatisticsQueryService {
    private StatisticsQueryService() {}
    private static final int MAX_RANGE_DAYS = 366;
    public static Filters filters(HttpServletRequest request, LocalDate from, LocalDate to,
                            String inquiryType, String businessName, String osName, String schoolName,
                            String username) {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || end.isAfter(today)
                || ChronoUnit.DAYS.between(start, end) >= MAX_RANGE_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "조회 기간은 오늘까지 최대 1년으로 선택하세요.");
        }
        boolean admin = request.isUserInRole("ADMIN");
        return new Filters(start, end, clean(inquiryType), clean(businessName), clean(osName),
                clean(schoolName), admin ? clean(username) : null,
                admin ? null : request.getUserPrincipal().getName());
    }

    public static Query query(Filters filters) {
        List<String> conditions = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        conditions.add("c.created_at >= ? AND c.created_at < ?");
        parameters.add(filters.from().atStartOfDay());
        parameters.add(filters.to().plusDays(1).atStartOfDay());
        if (filters.owner() != null) {
            conditions.add("u.username = ?");
            parameters.add(filters.owner());
        }
        if (filters.username() != null) {
            conditions.add("u.username = ?");
            parameters.add(filters.username());
        }
        addCondition(conditions, parameters, "c.inquiry_type", filters.inquiryType());
        addCondition(conditions, parameters, "c.business_name", filters.businessName());
        addCondition(conditions, parameters, "c.os_name", filters.osName());
        addCondition(conditions, parameters, "c.school_name", filters.schoolName());
        return new Query(" WHERE " + String.join(" AND ", conditions), parameters);
    }

    private static void addCondition(List<String> conditions, List<Object> parameters, String column, String value) {
        if (value != null) {
            conditions.add("COALESCE(NULLIF(TRIM(" + column + "), ''), '미지정') = ?");
            parameters.add(value);
        }
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Filters(LocalDate from, LocalDate to, String inquiryType, String businessName,
                           String osName, String schoolName, String username, String owner) {}
    public record Query(String where, List<Object> parameters) {}
}
