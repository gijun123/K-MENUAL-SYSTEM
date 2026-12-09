/** 기존 매뉴얼의 최신 PDF를 선택해 다른 매뉴얼의 버전으로 추가합니다. */
import { useEffect, useRef, useState } from 'react';
import { getManuals, mergeManualVersion } from '../api/manualApi.js';

function normalize(value = '') {
  return value.normalize('NFC').trim().toLowerCase();
}

function relatedScore(manual, candidate) {
  const title = normalize(manual.title);
  const candidateTitle = normalize(candidate.title);
  const fileName = normalize(manual.latestFileName ?? '');
  if (candidateTitle === title || (fileName && fileName === normalize(candidate.latestFileName ?? ''))) return 100;
  const words = new Set(title.split(/[^\p{L}\p{N}]+/u).filter((word) => word.length > 1));
  return [...words].filter((word) => candidateTitle.includes(word)).length;
}

export default function ManualMergeDialog({ manual, onClose, onComplete }) {
  const dialogRef = useRef(null);
  const [query, setQuery] = useState('');
  const [candidates, setCandidates] = useState(null);
  const [sourceId, setSourceId] = useState('');
  const [loadError, setLoadError] = useState('');
  const [attempt, setAttempt] = useState(0);
  const [isSaving, setIsSaving] = useState(false);
  const [isConfirming, setIsConfirming] = useState(false);
  const [error, setError] = useState('');
  const confirmBackRef = useRef(null);

  useEffect(() => {
    dialogRef.current?.showModal();
  }, []);

  useEffect(() => {
    if (isConfirming) confirmBackRef.current?.focus();
  }, [isConfirming]);

  useEffect(() => {
    let active = true;
    getManuals()
      .then((items) => {
        if (!active) return;
        // 같은 제목이나 파일명을 우선하고, 나머지는 제목에 공통으로 들어간 단어 수로 정렬합니다.
        setCandidates(items.filter((item) => item.id !== manual.id && item.latestVersionId != null)
          .map((item) => ({ ...item, score: relatedScore(manual, item) }))
          .sort((first, second) => second.score - first.score));
      })
      .catch(() => { if (active) setLoadError('매뉴얼을 불러오지 못했습니다.'); });
    return () => { active = false; };
  }, [manual, attempt]);

  const keyword = normalize(query);
  const shown = keyword
    ? candidates?.filter((item) =>
      String(item.id) === keyword.replace(/^#/, '') ||
      normalize(item.title).includes(keyword) ||
      normalize(item.latestFileName ?? '').includes(keyword) ||
      (item.registeredAt ?? '').slice(0, 10).includes(keyword))
    : candidates?.filter((item) => item.score > 0).slice(0, 3);
  const source = shown?.find((item) => String(item.id) === sourceId);

  async function handleMerge() {
    if (!source || isSaving) return;
    setIsSaving(true);
    setError('');
    try {
      await mergeManualVersion(manual.id, source);
      onComplete();
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setIsSaving(false);
    }
  }

  function backToSearch() {
    setError('');
    setIsConfirming(false);
  }

  return (
    <dialog
      ref={dialogRef}
      className="manual-dialog manual-merge-dialog"
      aria-labelledby="manual-merge-title"
      onClose={onClose}
      onCancel={(event) => {
        if (!isConfirming) return;
        event.preventDefault();
        if (!isSaving) backToSearch();
      }}
    >
      <h2 id="manual-merge-title">{isConfirming ? '새 버전으로 추가할까요?' : '버전으로 합치기'}</h2>
      <div hidden={isConfirming}>
        <input
          type="search"
          aria-label="합칠 매뉴얼 검색"
          placeholder="번호, 제목, 등록일, 파일명"
          value={query}
          onChange={(event) => {
            setQuery(event.target.value);
            setSourceId('');
            setError('');
          }}
          disabled={isSaving}
        />
        {!candidates && !loadError && <p role="status">불러오는 중…</p>}
        {loadError && (
          <p role="alert">{loadError} <button type="button" onClick={() => {
            setLoadError('');
            setAttempt((value) => value + 1);
          }}>다시 시도</button></p>
        )}
        {shown && (
          <fieldset className="manual-merge-results" disabled={isSaving}>
            <legend>{keyword ? '검색 결과' : '추천 매뉴얼'}</legend>
            {shown.length === 0 && <p>{keyword ? '검색 결과가 없습니다.' : '관련 추천이 없습니다. 매뉴얼을 검색하세요.'}</p>}
            <div className="manual-merge-choices">
              {shown.map((item) => (
                <label key={item.id} className="manual-merge-choice">
                  <input
                    type="radio"
                    name="merge-source"
                    checked={sourceId === String(item.id)}
                    onChange={() => { setSourceId(String(item.id)); setError(''); }}
                  />
                  <span>
                    <strong title={item.title}>{item.title}</strong>
                    <small>{`#${item.id} · ${(item.registeredAt ?? '').slice(0, 10) || '등록일 없음'} · V${item.latestVersionNumber}`}</small>
                  </span>
                </label>
              ))}
            </div>
          </fieldset>
        )}
      </div>
      {isConfirming && <p>합치면 선택한 매뉴얼이 목록에서 사라집니다.</p>}
      {error && <p role="alert">{error}</p>}
      <div className="dialog-actions">
        <button
          ref={confirmBackRef}
          type="button"
          onClick={isConfirming ? backToSearch : () => dialogRef.current?.close()}
          disabled={isSaving}
        >
          {isConfirming ? '돌아가기' : '취소'}
        </button>
        <button type="button" className="manual-merge-submit"
          onClick={isConfirming ? handleMerge : () => setIsConfirming(true)} disabled={!source || isSaving}>
          {isSaving ? '합치는 중…' : isConfirming ? '합치기' : '새 버전으로 추가'}
        </button>
      </div>
    </dialog>
  );
}
