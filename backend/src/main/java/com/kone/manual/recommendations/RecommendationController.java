package com.kone.manual.recommendations;

import com.kone.manual.recommendations.RecommendationDtos.Rating;
import com.kone.manual.recommendations.RecommendationDtos.Results;
import com.kone.manual.recommendations.RecommendationDtos.Search;
import com.kone.manual.recommendations.RecommendationDtos.Target;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

/** 상담 작성과 매뉴얼 검색의 추천 조회 및 열람·평가 기록을 처리합니다. */
@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {
    private final RecommendationService service;

    public RecommendationController(RecommendationService service) {
        this.service = service;
    }

    @PostMapping("/search")
    public Results search(Principal user, @RequestBody Search request) {
        return service.search(user.getName(), request.query(), request.consultationPage());
    }

    @PostMapping("/views")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void view(Principal user, @RequestBody Target target) {
        service.view(user.getName(), target);
    }

    @PutMapping("/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rate(Principal user, @RequestBody Rating rating) {
        if (rating.feedback() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "평가를 선택해주세요.");
        }
        service.feedback(user.getName(), new Target(rating.targetType(), rating.targetId()), rating.feedback());
    }

    @DeleteMapping("/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(Principal user, @RequestBody Target target) {
        service.feedback(user.getName(), target, null);
    }
}
