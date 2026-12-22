/** 담당: 권현재 — 매뉴얼 검색·목록·등록 화면입니다. */
import { useCallback, useEffect, useState } from 'react';
import { deleteManual, getManual, getManualCapabilities, getManualPage, searchManualPages } from '../api/manualApi.js';
import ManualUploadDialog from './ManualUploadDialog.jsx';
import ManualMergeDialog from './ManualMergeDialog.jsx';
import RecommendationPanel from './RecommendationPanel.jsx';

const RECENT_SEARCHES_KEY = 'kmanual.recentManualSearches';
const RECENT_SEARCHES_LIMIT = 5;
const SEARCH_SCOPES = {
  all: '전체 검색',
  manual: '매뉴얼',
  body: '본문',
  recommendation: '추천 검색',
};

function readRecentSearches() {
  try {
    const saved = JSON.parse(window.localStorage.getItem(RECENT_SEARCHES_KEY) || '[]');
    return Array.isArray(saved) ? saved.filter((item) => typeof item.query === 'string' && item.query.trim()).slice(0, RECENT_SEARCHES_LIMIT) : [];
  } catch {
    return [];
  }
}

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString('sv-SE') : '—';
}

function formatVersion(manual) {
  if (!manual.latestVersionNumber) return 'PDF 없음';
  return `V${manual.latestVersionNumber}`;
}

function ManualVersionDropdown({ manual }) {
  const [versions, setVersions] = useState(null);
  const [status, setStatus] = useState('');

  async function handleToggle(event) {
    if (event.newState !== 'open' || versions || status === 'loading') return;
    setStatus('loading');
    try {
      const detail = await getManual(manual.id);
      setVersions(detail.versions);
      setStatus('');
    } catch {
      setStatus('error');
    }
  }

  if (!manual.latestVersionId) return 'PDF 없음';

  const popoverId = `manual-versions-${manual.id}`;

  return (
    <div className="manual-version-dropdown">
      <button
        type="button"
        className="manual-version-trigger"
        popoverTarget={popoverId}
        aria-label={`${manual.title} 버전 선택, 최신 ${formatVersion(manual)}`}
      >
        {formatVersion(manual)}
      </button>
      <div id={popoverId} className="manual-version-popover" popover="auto" onToggle={handleToggle}>
        {status === 'loading' && <small role="status">불러오는 중…</small>}
        {status === 'error' && <small role="status">조회 실패. 닫은 뒤 다시 열어 주세요.</small>}
        {versions && (
          <ul>
            {versions.map((version, index) => (
              <li key={version.id}>
                <a
                  className={index === 0 ? 'is-latest' : 'is-older'}
                  href={`/manuals/${manual.id}?version=${version.id}`}
                  title={version.originalFileName}
                >
                  {`V${version.versionNumber}`}
                </a>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}

function HighlightedExcerpt({ text, query }) {
  const words = query.trim().split(/\s+/).filter(Boolean);
  const normalizedText = text.toLocaleLowerCase();
  const match = words
    .map((word) => ({ word, index: normalizedText.indexOf(word.toLocaleLowerCase()) }))
    .filter((item) => item.index >= 0)
    .sort((first, second) => first.index - second.index)[0];

  if (!match) return text;
  return <>{text.slice(0, match.index)}<mark>{text.slice(match.index, match.index + match.word.length)}</mark>{text.slice(match.index + match.word.length)}</>;
}

function MoreButton({ label, expanded, onClick }) {
  return (
    <button
      type="button"
      className={`dashboard-panel-more${expanded ? ' is-expanded' : ''}`}
      aria-label={expanded ? `${label} 미리보기로 접기` : `${label} 더보기`}
      title={expanded ? '미리보기로 접기' : '더보기'}
      onClick={onClick}
    >
      <svg aria-hidden="true" viewBox="0 0 20 20" fill="none">
        <path d="M3.5 10h12m-5-5 5 5-5 5" />
      </svg>
    </button>
  );
}

function ResultPagination({ page, totalPages, label, disabled, onChange }) {
  if (totalPages <= 1) return null;
  return (
    <nav className="manual-pagination" aria-label={`${label} 페이지`}>
      <button type="button" disabled={disabled || page <= 1} onClick={() => onChange(page - 1)}>이전</button>
      <span role="status">{page} / {totalPages}</span>
      <button type="button" disabled={disabled || page >= totalPages} onClick={() => onChange(page + 1)}>다음</button>
    </nav>
  );
}

export default function ManualsPage() {
  const [manualPage, setManualPage] = useState({ items: [], page: 1, totalPages: 0, total: 0 });
  const manuals = manualPage.items;
  const [query, setQuery] = useState('');
  const [submittedQuery, setSubmittedQuery] = useState('');
  const [searchScope, setSearchScope] = useState('all');
  const [recentSearches, setRecentSearches] = useState(readRecentSearches);
  const [isRecentSearchesOpen, setIsRecentSearchesOpen] = useState(false);
  const [isComposing, setIsComposing] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [requestedPage, setRequestedPage] = useState(1);
  const [canManage, setCanManage] = useState(false);
  const [isLoading, setIsLoading] = useState(true);
  const [listError, setListError] = useState('');
  const [bodySearchPage, setBodySearchPage] = useState({ items: [], page: 1, totalPages: 0, total: 0 });
  const [bodySearchQuery, setBodySearchQuery] = useState('');
  const [bodyRequestedPage, setBodyRequestedPage] = useState(1);
  const [expandedResults, setExpandedResults] = useState(null);
  const [isPageSearchLoading, setIsPageSearchLoading] = useState(false);
  const [pageSearchError, setPageSearchError] = useState('');
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [uploadTarget, setUploadTarget] = useState(null);
  const [mergeTarget, setMergeTarget] = useState(null);
  const [contextMenu, setContextMenu] = useState(null);
  const isRecommendationMode = searchScope === 'recommendation';
  const isSearchCurrent = submittedQuery === query.trim() && !isComposing;
  const isSearchMode = !isRecommendationMode && Boolean(submittedQuery && isSearchCurrent);

  const rememberSearch = useCallback((value, scope) => {
    if (!value) return;
    const nextSearches = [
      { query: value, scope },
      ...recentSearches.filter((item) => item.query !== value || item.scope !== scope),
    ].slice(0, RECENT_SEARCHES_LIMIT);
    setRecentSearches(nextSearches);
    try {
      window.localStorage.setItem(RECENT_SEARCHES_KEY, JSON.stringify(nextSearches));
    } catch {
      // 저장 공간 제한이나 브라우저 개인정보 설정으로 저장되지 않아도 검색은 계속할 수 있습니다.
    }
  }, [recentSearches]);

  useEffect(() => {
    if (!message) return undefined;
    const timeoutId = window.setTimeout(() => setMessage(''), 3000);
    return () => window.clearTimeout(timeoutId);
  }, [message]);

  useEffect(() => {
    getManualCapabilities()
      .then((capabilities) => setCanManage(capabilities.canManage))
      .catch(() => setCanManage(false));
  }, []);

  useEffect(() => {
    if (isComposing || query.trim() === submittedQuery) return;

    // 한글 입력이 끝난 뒤 잠시 기다려 마지막 검색어만 조회합니다.
    const searchTimer = window.setTimeout(() => {
      rememberSearch(query.trim(), searchScope);
      setRequestedPage(1);
      setBodyRequestedPage(1);
      setExpandedResults(null);
      setSubmittedQuery(query.trim());
    }, 250);
    return () => window.clearTimeout(searchTimer);
  }, [query, submittedQuery, isComposing, searchScope, rememberSearch]);

  useEffect(() => {
    let isCurrent = true;
    // 추천 검색에서는 공통 추천 API만 사용하고 기존 목록·본문 조회를 중단합니다.
    if (isRecommendationMode || (submittedQuery && searchScope === 'body')) {
      setIsLoading(false);
      setListError('');
      return () => { isCurrent = false; };
    }
    setIsLoading(true);
    setListError('');
    getManualPage(submittedQuery, requestedPage)
      .then((result) => {
        if (isCurrent) setManualPage(result);
      })
      .catch((requestError) => {
        if (isCurrent) setListError(requestError.message);
      })
      .finally(() => {
        if (isCurrent) setIsLoading(false);
      });
    return () => {
      isCurrent = false;
    };
  }, [submittedQuery, requestedPage, reloadKey, searchScope, isRecommendationMode]);

  useEffect(() => {
    let isCurrent = true;
    setPageSearchError('');
    if (!submittedQuery || searchScope === 'manual' || isRecommendationMode) {
      setBodySearchPage({ items: [], page: 1, totalPages: 0, total: 0 });
      setBodySearchQuery('');
      setIsPageSearchLoading(false);
      return () => { isCurrent = false; };
    }
    setIsPageSearchLoading(true);
    searchManualPages(submittedQuery, bodyRequestedPage)
      .then((result) => {
        if (!isCurrent) return;
        setBodySearchPage(result);
        setBodySearchQuery(submittedQuery);
      })
      .catch((requestError) => {
        if (!isCurrent) return;
        setBodySearchPage({ items: [], page: 1, totalPages: 0, total: 0 });
        setBodySearchQuery(submittedQuery);
        setPageSearchError(requestError.message);
      })
      .finally(() => { if (isCurrent) setIsPageSearchLoading(false); });
    return () => { isCurrent = false; };
  }, [submittedQuery, bodyRequestedPage, reloadKey, searchScope, isRecommendationMode]);

  useEffect(() => {
    if (!contextMenu) return undefined;
    const closeOnOutsideClick = () => setContextMenu(null);
    const closeOnEscape = (event) => {
      if (event.key === 'Escape') setContextMenu(null);
    };
    document.addEventListener('click', closeOnOutsideClick);
    document.addEventListener('keydown', closeOnEscape);
    return () => {
      document.removeEventListener('click', closeOnOutsideClick);
      document.removeEventListener('keydown', closeOnEscape);
    };
  }, [contextMenu]);

  function openContextMenu(event, manual) {
    if (!canManage) return;
    event.preventDefault();
    const bounds = event.currentTarget.getBoundingClientRect();
    const x = event.type === 'contextmenu' ? event.clientX : bounds.right;
    const y = event.type === 'contextmenu' ? event.clientY : bounds.top;
    setContextMenu({
      manual,
      x: Math.min(x, window.innerWidth - 190),
      y: Math.max(0, Math.min(y, window.innerHeight - 140)),
    });
  }

  async function handleDelete(manual) {
    setContextMenu(null);
    if (!window.confirm(`'${manual.title}' 매뉴얼을 목록에서 숨길까요?`)) return;
    setError('');
    try {
      await deleteManual(manual.id);
      setMessage('매뉴얼을 목록에서 숨겼습니다.');
      setReloadKey((currentKey) => currentKey + 1);
    } catch (requestError) {
      setError(requestError.message);
    }
  }

  function handleUploadComplete(isNewVersion) {
    setUploadTarget(null);
    setMessage(isNewVersion ? '새 버전을 등록했습니다.' : '매뉴얼을 등록했습니다.');
    setReloadKey((currentKey) => currentKey + 1);
  }

  function handleSearch(event) {
    event.preventDefault();
    if (isComposing) return;
    setIsRecentSearchesOpen(false);
    const normalizedQuery = query.trim();
    rememberSearch(normalizedQuery, searchScope);
    setQuery(normalizedQuery);
    setSubmittedQuery(normalizedQuery);
    setRequestedPage(1);
    setBodyRequestedPage(1);
    setExpandedResults(null);
    setReloadKey((currentKey) => currentKey + 1);
  }

  function selectRecentSearch(item) {
    setQuery(item.query);
    setSubmittedQuery(item.query);
    setSearchScope(item.scope || 'all');
    setRequestedPage(1);
    setBodyRequestedPage(1);
    setExpandedResults(null);
    setIsRecentSearchesOpen(false);
    setReloadKey((currentKey) => currentKey + 1);
  }

  function clearRecentSearches() {
    setRecentSearches([]);
    try {
      window.localStorage.removeItem(RECENT_SEARCHES_KEY);
    } catch {
      // 브라우저 저장소를 사용할 수 없는 경우 현재 화면의 목록만 비웁니다.
    }
  }

  function handleSearchScopeChange(event) {
    const nextScope = event.target.value;
    rememberSearch(query.trim(), nextScope);
    setSearchScope(nextScope);
    setRequestedPage(1);
    setBodyRequestedPage(1);
    setExpandedResults(null);
  }

  function toggleExpandedResults(view) {
    if (expandedResults === view) {
      setExpandedResults(null);
      if (view === 'body') setBodyRequestedPage(1);
      if (view === 'list') setRequestedPage(1);
      return;
    }
    setExpandedResults(view);
    if (view === 'body') setBodyRequestedPage(1);
    if (view === 'list') setRequestedPage(1);
  }

  return (
    <section className={`page-content manual-list-page${isRecommendationMode ? ' has-recommendation-results' : isSearchMode ? (expandedResults ? ' has-expanded-results' : ' has-search-results') : ''}`}>
      {message && <div className="manual-toast" role="status" aria-live="polite">{message}</div>}
      <header className="page-header">
        <h1>매뉴얼</h1>
        {canManage && (
          <button type="button" onClick={() => setUploadTarget({ mode: 'create' })}>
            등록
          </button>
        )}
      </header>

      <section className="dashboard-panel manual-search-panel" aria-labelledby="manual-search-heading">
        <h2 id="manual-search-heading">매뉴얼 검색</h2>
        <form className="search-form" role="search" aria-label="매뉴얼 검색" onSubmit={handleSearch}>
          <label className="manual-search-scope-label">
            <span className="visually-hidden">검색 범위</span>
            <select className="manual-search-scope" value={searchScope} onChange={handleSearchScopeChange}>
              {Object.entries(SEARCH_SCOPES).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </select>
          </label>
          <div className="manual-search-input-wrap" onBlur={(event) => {
            if (!event.currentTarget.contains(event.relatedTarget)) setIsRecentSearchesOpen(false);
          }}>
            <label className="search-input">
              <span className="visually-hidden">{isRecommendationMode ? '관련 매뉴얼과 과거 상담 추천 검색' : '선택한 범위에서 매뉴얼 정보 또는 PDF 본문 검색'}</span>
              <input
                type="search"
                placeholder={isRecommendationMode ? '문의 내용 또는 찾고 싶은 자료 입력' : '제목, 파일명, 번호, 등록일 또는 본문 검색'}
                value={query}
                onFocus={() => setIsRecentSearchesOpen(true)}
                onChange={(event) => setQuery(event.target.value)}
                onCompositionStart={() => setIsComposing(true)}
                onCompositionEnd={(event) => {
                  setQuery(event.currentTarget.value);
                  setIsComposing(false);
                }}
              />
            </label>
            {isRecentSearchesOpen && recentSearches.length > 0 && (
              <div className="manual-recent-searches" role="group" aria-label="최근 검색어">
                <div className="manual-recent-searches-heading">
                  <span>최근 검색어</span>
                  <button type="button" onClick={clearRecentSearches}>전체 삭제</button>
                </div>
                {recentSearches.map((item, index) => (
                  <button
                    type="button"
                    className="manual-recent-search-item"
                    key={`${item.scope}-${item.query}-${index}`}
                    onClick={() => selectRecentSearch(item)}
                  >
                    <span>{item.query}</span>
                    <small>{SEARCH_SCOPES[item.scope] || SEARCH_SCOPES.all}</small>
                  </button>
                ))}
              </div>
            )}
          </div>
          <button type="submit" className="manual-search-submit">검색</button>
        </form>
      </section>

      {isRecommendationMode && (
        // 검색어가 바뀌거나 다시 검색하면 과거 상담의 첫 페이지부터 조회합니다.
        <RecommendationPanel key={`${query.trim().replace(/\s+/g, ' ')}:${reloadKey}`}
          inquiry={query} composing={isComposing} manualSearch />
      )}

      {isSearchMode && searchScope !== 'manual' && expandedResults !== 'list' && (
        <section className={`dashboard-panel manual-body-results${expandedResults === 'body' ? ' is-expanded' : ' is-preview'}`} aria-labelledby="manual-body-results-heading">
          <div className="manual-list-heading">
            <h2 id="manual-body-results-heading">본문 검색 결과</h2>
            <div className="manual-list-heading-actions">
              <p role="status">{isPageSearchLoading || bodySearchQuery !== submittedQuery ? '검색 중' : `전체 ${bodySearchPage.total}건`}</p>
              {bodySearchQuery === submittedQuery && bodySearchPage.total > 3 && (
                <MoreButton label="본문 검색 결과" expanded={expandedResults === 'body'}
                  onClick={() => toggleExpandedResults('body')} />
              )}
            </div>
          </div>
          {isPageSearchLoading || bodySearchQuery !== submittedQuery ? <p className="manual-list-status">본문을 검색하고 있습니다.</p>
            : pageSearchError ? <p className="manual-list-status" role="alert">{pageSearchError}</p>
              : bodySearchPage.items.length ? (
                <ul className="manual-page-search-results">
                  {(expandedResults === 'body' ? bodySearchPage.items : bodySearchPage.items.slice(0, 3)).map((result) => (
                    <li key={`${result.manualId}-${result.versionId}-${result.pageNumber}`}>
                      <a href={`/manuals/${result.manualId}?version=${result.versionId}&page=${result.pageNumber}`}>
                        <span className="manual-page-result-heading">
                          <strong title={result.title}>{result.title}</strong>
                          <span className="manual-page-result-page">P. {result.pageNumber}</span>
                          <b aria-label={`상대 점수 ${result.relevancePercent}%`}>{result.relevancePercent}%</b>
                        </span>
                        <span className="manual-page-result-excerpt">
                          <HighlightedExcerpt text={result.excerpt} query={submittedQuery} />
                        </span>
                      </a>
                    </li>
                  ))}
                </ul>
              ) : !isLoading && manuals.length === 0 ? (
                <p className="manual-list-status">본문과 제목, 파일명, 번호, 등록일에서 일치하는 매뉴얼이 없습니다.</p>
              ) : <p className="manual-list-status">본문에서 일치하는 페이지가 없습니다. 매뉴얼 목록 결과를 확인해 주세요.</p>}
          {expandedResults === 'body' && (
            <ResultPagination page={bodySearchPage.page} totalPages={bodySearchPage.totalPages}
              label="본문 검색 결과" disabled={isPageSearchLoading} onChange={setBodyRequestedPage} />
          )}
        </section>
      )}

      {!isRecommendationMode && (!isSearchMode || searchScope !== 'body') && (expandedResults !== 'body' || searchScope === 'manual') && <section className={`dashboard-panel manual-results${isSearchMode && expandedResults !== 'list' ? ' is-preview' : ''}${expandedResults === 'list' ? ' is-expanded' : ''}`} aria-labelledby="manual-list-heading">
        <div className="manual-list-heading">
          <h2 id="manual-list-heading">매뉴얼 목록</h2>
          <div className="manual-list-heading-actions">
            <p role="status">
              {!isLoading && !listError && `전체 ${manualPage.total}건`}
            </p>
            {isSearchMode && manualPage.total > 3 && (
              <MoreButton label="매뉴얼 목록" expanded={expandedResults === 'list'}
                onClick={() => toggleExpandedResults('list')} />
            )}
          </div>
        </div>
        {error && <p role="alert">{error}</p>}
        {isLoading ? (
          <p className="manual-list-status">목록을 불러오는 중입니다.</p>
        ) : listError ? (
          <p className="manual-list-status" role="alert">{listError}</p>
        ) : manuals.length === 0 ? (
          <p className="manual-list-status">
            {submittedQuery ? '검색 조건에 맞는 매뉴얼이 없습니다.' : '등록된 매뉴얼이 없습니다.'}
          </p>
        ) : (
          <div className={`manual-table-scroll${isSearchMode && expandedResults !== 'list' ? ' is-preview' : ''}`} role="region" aria-label="매뉴얼 목록 표" tabIndex={0}>
            <table className={canManage ? 'manual-table manual-table-manage' : 'manual-table'}>
              <thead>
                <tr>
                  <th scope="col">번호</th>
                  <th scope="col">등록일</th>
                  <th scope="col">매뉴얼명</th>
                  <th scope="col">최신 파일명</th>
                  <th scope="col">버전 선택</th>
                  {canManage && <th scope="col" aria-hidden="true"></th>}
                </tr>
              </thead>
              <tbody>
                {(isSearchMode && expandedResults !== 'list' ? manuals.slice(0, 3) : manuals).map((manual) => (
                  <tr
                    key={manual.id}
                    onContextMenu={(event) => openContextMenu(event, manual)}
                  >
                    <td data-label="번호">{manual.id}</td>
                    <td data-label="등록일">{formatDate(manual.registeredAt)}</td>
                    <td data-label="매뉴얼명">
                      <a className="manual-title-link" href={`/manuals/${manual.id}`} title={manual.title}>
                        <span>{manual.title}</span>
                      </a>
                    </td>
                    <td data-label="최신 파일명" title={manual.latestFileName || '등록된 PDF 없음'}>
                      <span className="manual-file-name">{manual.latestFileName || '등록된 PDF 없음'}</span>
                    </td>
                    <td data-label="버전 선택"><ManualVersionDropdown key={manual.latestVersionId} manual={manual} /></td>
                    {canManage && (
                      <td data-label="관리">
                        <button
                          type="button"
                          className="manual-row-actions"
                          aria-haspopup="menu"
                          aria-label={`${manual.title} 작업 메뉴`}
                          onClick={(event) => {
                            event.stopPropagation();
                            openContextMenu(event, manual);
                          }}
                        >
                          ⋯
                        </button>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {(!isSearchMode || expandedResults === 'list') && (
          <ResultPagination page={manualPage.page} totalPages={manualPage.totalPages}
            label="매뉴얼 목록" disabled={isLoading} onChange={setRequestedPage} />
        )}
      </section>}

      {contextMenu && (
        <div
          className="manual-context-menu"
          role="menu"
          style={{ left: contextMenu.x, top: contextMenu.y }}
          onClick={(event) => event.stopPropagation()}
        >
          <button
            type="button"
            role="menuitem"
            onClick={() => {
              const target = contextMenu.manual;
              setContextMenu(null);
              setUploadTarget({ mode: 'version', manual: target });
            }}
          >
            파일 변경
          </button>
          <button
            type="button"
            role="menuitem"
            onClick={() => {
              setMergeTarget(contextMenu.manual);
              setContextMenu(null);
            }}
          >
            버전으로 합치기
          </button>
          <button
            type="button"
            role="menuitem"
            onClick={() => handleDelete(contextMenu.manual)}
          >
            삭제
          </button>
        </div>
      )}

      {uploadTarget && (
        <ManualUploadDialog
          mode={uploadTarget.mode}
          manual={uploadTarget.manual}
          onClose={() => setUploadTarget(null)}
          onComplete={handleUploadComplete}
        />
      )}
      {mergeTarget && (
        <ManualMergeDialog
          manual={mergeTarget}
          onClose={() => setMergeTarget(null)}
          onComplete={() => {
            setMergeTarget(null);
            setMessage('새 버전을 추가하고 원본 매뉴얼을 목록에서 숨겼습니다.');
            setReloadKey((currentKey) => currentKey + 1);
          }}
        />
      )}
    </section>
  );
}
