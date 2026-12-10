package com.kone.manual.manuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 매뉴얼 검색 점수 규칙을 확인합니다. */
class ManualSearchScorerTest {
    @Test
    void 검색어_전체가_연속으로_나오는_페이지가_더_높은_점수를_받는다() {
        ManualSearchScorer scorer = new ManualSearchScorer();

        int exactPhraseScore = scorer.score("양품화 수거", "양품화 수거 당일 학교 측 준비사항", "");
        int separateWordsScore = scorer.score("양품화 수거", "양품화 일정 안내. 기기 수거 절차를 확인한다.", "");

        assertTrue(exactPhraseScore > separateWordsScore);
    }

    @Test
    void 검색어의_모든_단어가_포함된_페이지가_한_단어만_포함된_페이지보다_높은_점수를_받는다() {
        ManualSearchScorer scorer = new ManualSearchScorer();

        int allWordsScore = scorer.score("양품화 수거", "양품화와 수거 절차를 안내합니다.", "");
        int oneWordScore = scorer.score("양품화 수거", "양품화 진행 절차를 안내합니다.", "");

        assertTrue(allWordsScore > oneWordScore);
    }

    @Test
    void 같은_페이지에서_검색어가_더_자주_나오면_점수가_높다() {
        ManualSearchScorer scorer = new ManualSearchScorer();

        int frequentScore = scorer.score("양품화 수거", "양품화 수거 절차. 양품화 수거 준비사항.", "");
        int onceScore = scorer.score("양품화 수거", "양품화 수거 절차를 안내합니다.", "");

        assertTrue(frequentScore > onceScore);
    }

    @Test
    void 제목에_검색어가_포함된_매뉴얼은_같은_본문_점수에서_우선한다() {
        ManualSearchScorer scorer = new ManualSearchScorer();

        int matchingTitleScore = scorer.score("양품화 수거", "양품화 관리 절차를 안내합니다.", "양품화 수거 안내");
        int otherTitleScore = scorer.score("양품화 수거", "양품화 관리 절차를 안내합니다.", "학교 업무 안내");

        assertTrue(matchingTitleScore > otherTitleScore);
    }
}
