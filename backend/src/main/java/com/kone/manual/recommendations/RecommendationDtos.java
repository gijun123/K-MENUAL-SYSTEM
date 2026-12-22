package com.kone.manual.recommendations;

import java.util.List;

/** 추천 검색, 열람, 평가 API에서 사용하는 요청과 응답을 정의합니다. */
public final class RecommendationDtos {
    private RecommendationDtos() {}

    public record Search(String query, Integer consultationPage) {}
    public record Target(TargetType targetType, int targetId) {}
    public record Rating(TargetType targetType, int targetId, Feedback feedback) {}
    public enum TargetType { MANUAL, CONSULTATION }
    public enum Feedback { LIKE, DISLIKE }

    public record Results(List<Item> manuals, List<Item> consultations, int consultationPage,
                          int consultationTotalPages, int consultationTotal) {}
    public record Item(int id, String title, String summary, Integer versionId, Integer pageNumber,
                       int score, String myFeedback) {}
}
