package com.kone.manual.recommendations;

import com.kone.manual.manuals.ManualSearchScorer;
import com.kone.manual.recommendations.RecommendationDtos.Item;
import com.kone.manual.recommendations.RecommendationService.Signals;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 기존 본문 검색 점수, 조회·평가 보정 범위와 추천 순위를 검증합니다. */
class RecommendationServiceTest {
    @Test
    void 기본점수는_본문_단어별_다섯번과_제목_일치를_반영한다() {
        var scorer = new ManualSearchScorer();
        assertEquals(40 + 6 * 15 + 25 + 2 * 6, scorer.score("프린터 연결",
                "프린터 연결 프린터 프린터 프린터 프린터 프린터", "프린터 연결 방법"));
        assertEquals(0, scorer.score("프린터 연결", "비밀번호 수정", "로그인"));
    }

    @Test
    void 열람_횟수와_평가_보정은_각각_상한을_지킨다() {
        assertEquals(List.of(0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5),
                IntStream.of(0, 1, 4, 5, 9, 10, 19, 20, 49, 50, 500)
                        .map(n -> new Signals(n, 0, null).adjustment()).boxed().toList());
        assertEquals(15, new Signals(50, 3, null).adjustment());
        assertEquals(-10, new Signals(0, -3, null).adjustment());
        assertEquals(5, new Signals(0, 1, null).adjustment());
        assertEquals(-5, new Signals(0, -1, null).adjustment());
    }

    @Test
    void 보정후_점수순으로_최대_다섯건을_고른다() {
        var items = IntStream.rangeClosed(1, 6).mapToObj(id ->
                new Item(id, "제목", null, null, null, id == 1 ? 10 : id, null));
        assertEquals(List.of(1, 6, 5, 4, 3), RecommendationService.topFive(items).stream().map(Item::id).toList());
    }

    @Test
    void 상담등록_추천은_기존처럼_매뉴얼과_과거상담을_각각_다섯건으로_제한한다() {
        var results = RecommendationService.rankedResults(items(8), items(23), null);

        assertEquals(List.of(8, 7, 6, 5, 4), results.manuals().stream().map(Item::id).toList());
        assertEquals(List.of(23, 22, 21, 20, 19), results.consultations().stream().map(Item::id).toList());
    }

    @Test
    void 매뉴얼추천_검색은_전체_과거상담을_점수순_열건씩_조회한다() {
        var first = RecommendationService.rankedResults(items(8), items(23), 1);
        var second = RecommendationService.rankedResults(items(8), items(23), 2);
        var last = RecommendationService.rankedResults(items(8), items(23), 3);

        assertEquals(first.manuals(), second.manuals());
        assertEquals(5, last.manuals().size());
        assertEquals(23, second.consultationTotal());
        assertEquals(3, second.consultationTotalPages());
        assertEquals(2, second.consultationPage());
        assertEquals(List.of(23, 22, 21, 20, 19, 18, 17, 16, 15, 14), first.consultations().stream().map(Item::id).toList());
        assertEquals(List.of(13, 12, 11, 10, 9, 8, 7, 6, 5, 4), second.consultations().stream().map(Item::id).toList());
        assertEquals(List.of(3, 2, 1), last.consultations().stream().map(Item::id).toList());
    }

    @Test
    void 마지막_페이지_초과와_검색결과_없음을_처리한다() {
        var last = RecommendationService.rankedResults(items(1), items(12), 99);
        var empty = RecommendationService.rankedResults(Stream.empty(), Stream.empty(), 1);

        assertEquals(2, last.consultationPage());
        assertEquals(List.of(2, 1), last.consultations().stream().map(Item::id).toList());
        assertEquals(1, empty.consultationPage());
        assertEquals(0, empty.consultationTotalPages());
        assertEquals(0, empty.consultationTotal());
        assertEquals(List.of(), empty.consultations());
        assertThrows(ResponseStatusException.class, () -> new RecommendationService(null, null).search("user", "검색", 0));
    }

    private Stream<Item> items(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(id -> new Item(id, "제목", null, null, null, 10, null));
    }
}
