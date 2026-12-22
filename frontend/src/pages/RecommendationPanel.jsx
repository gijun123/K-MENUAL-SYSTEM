/** 상담 등록과 매뉴얼 검색에서 추천 자료 및 항목별 평가를 공통으로 제공합니다. */
import { useEffect, useState } from 'react';
import { rateRecommendation, searchRecommendations } from '../api/consultationsApi.js';
import '../styles/recommendations.css';

function RecommendationItem({ type, item }) {
  const [rating, setRating] = useState(item.myFeedback);
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState(false);
  const manual = type === 'MANUAL';
  const href = manual
    ? `/manuals/${item.id}?version=${item.versionId}&page=${item.pageNumber}&from=recommendation`
    : `/consultations?id=${item.id}&from=recommendation`;

  async function rate(value) {
    const next = value === rating ? null : value;
    setSaving(true);
    setFailed(false);
    try {
      await rateRecommendation(type, item.id, next);
      setRating(next);
    } catch {
      setFailed(true);
    } finally {
      setSaving(false);
    }
  }

  return (
    <li className="recommendation-item">
      <a href={href} target="_blank" rel="noopener noreferrer">
        <strong>{item.title}</strong>
        <span>{manual ? `PDF · ${item.pageNumber}쪽` : item.summary}</span>
        <span className="visually-hidden">새 탭에서 열기</span>
      </a>
      <div className="recommendation-votes" role="group" aria-label={`${item.title} 추천 평가`}>
        {['LIKE', 'DISLIKE'].map((value) => {
          const label = value === 'LIKE' ? '좋아요' : '싫어요';
          return (
            <button key={value} type="button" disabled={saving} aria-pressed={rating === value}
              aria-label={label} title={rating === value ? `${label} 취소` : label}
              onClick={() => rate(value)}>
              {value === 'LIKE' ? '👍' : '👎'}
            </button>
          );
        })}
      </div>
      {failed && <span role="alert">평가를 저장하지 못했습니다. 다시 시도해주세요.</span>}
    </li>
  );
}

function RecommendationList({ title, type, items, total = items.length, children }) {
  return (
    <section>
      <h3>{title}<span>{total}건</span></h3>
      {items.length === 0 ? <p>일치하는 자료가 없습니다.</p> : (
        <ol>
          {items.map((item) => <RecommendationItem key={item.id} type={type} item={item} />)}
        </ol>
      )}
      {children}
    </section>
  );
}

function ConsultationPagination({ page, totalPages, onChange }) {
  if (totalPages <= 1) return null;
  return (
    <nav className="manual-pagination" aria-label="과거 상담 추천 페이지">
      <button type="button" disabled={page <= 1} onClick={() => onChange(page - 1)}>이전</button>
      <span role="status">{page} / {totalPages}</span>
      <button type="button" disabled={page >= totalPages} onClick={() => onChange(page + 1)}>다음</button>
    </nav>
  );
}

export default function RecommendationPanel({ inquiry, composing, manualSearch = false }) {
  const query = inquiry.trim().replace(/\s+/g, ' ');
  const [result, setResult] = useState(null);
  const [retry, setRetry] = useState(0);
  const [requestedPage, setRequestedPage] = useState(1);
  const consultationPage = manualSearch ? requestedPage : undefined;
  const ready = !composing && query.length >= 2 && query.length <= 10000;

  useEffect(() => {
    setResult(null);
    if (!ready) return;
    const controller = new AbortController();
    const timer = setTimeout(async () => {
      try {
        const data = await searchRecommendations(query, controller.signal, consultationPage);
        if (!controller.signal.aborted) setResult({ query, consultationPage, data });
      } catch {
        if (!controller.signal.aborted) setResult({ query, consultationPage, failed: true });
      }
    }, 500);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [query, ready, retry, consultationPage]);

  let content;
  if (query.length < 2) {
    content = <p>{manualSearch
      ? '검색어를 두 글자 이상 입력하면 관련 매뉴얼 최대 5건과 과거 상담을 페이지당 10건씩 보여드립니다.'
      : '문의사항을 두 글자 이상 입력하면 관련 매뉴얼과 과거 상담을 각각 최대 5건까지 보여드립니다.'}</p>;
  } else if (query.length > 10000) {
    content = <p>추천 검색은 10,000자까지 가능합니다.</p>;
  } else if (composing || result?.query !== query || result.consultationPage !== consultationPage) {
    content = <p role="status">{composing ? '입력을 마치면 검색합니다.' : '관련 자료를 찾고 있습니다.'}</p>;
  } else if (result.failed) {
    content = <p role="alert">추천을 불러오지 못했습니다. <button type="button" onClick={() => setRetry(retry + 1)}>다시 시도</button></p>;
  } else {
    content = (
      <div className="recommendation-results">
        <RecommendationList title="관련 매뉴얼" type="MANUAL" items={result.data.manuals} />
        <RecommendationList title="과거 상담" type="CONSULTATION" items={result.data.consultations}
          total={manualSearch ? result.data.consultationTotal : undefined}>
          {manualSearch && <ConsultationPagination page={result.data.consultationPage}
            totalPages={result.data.consultationTotalPages} onChange={setRequestedPage} />}
        </RecommendationList>
      </div>
    );
  }

  return (
    <aside className={`recommendation-panel${manualSearch ? ' recommendation-panel--manual' : ''}`}
      aria-label={manualSearch ? '매뉴얼 추천 자료' : '상담 참고 자료'}>
      <h2>추천 자료</h2>
      {content}
    </aside>
  );
}
