/** 담당: 권현재 — 매뉴얼 검색·목록·등록 화면입니다. */
import { useEffect, useState } from 'react';
import { deleteManual, getManual, getManualCapabilities, getManualPage } from '../api/manualApi.js';
import ManualUploadDialog from './ManualUploadDialog.jsx';
import ManualMergeDialog from './ManualMergeDialog.jsx';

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

function getRecommendedManuals(manuals, query) {
  const keyword = query.toLowerCase();
  const titleRank = ({ title }) => {
    const normalizedTitle = title.toLowerCase();
    if (normalizedTitle.startsWith(keyword)) return 0;
    return normalizedTitle.includes(keyword) ? 1 : 2;
  };

  // 제목에서 일치하는 문서를 먼저 보여주고, 같은 우선순위는 목록 순서를 유지합니다.
  return [...manuals].sort((first, second) => titleRank(first) - titleRank(second)).slice(0, 3);
}

export default function ManualsPage() {
  const [manualPage, setManualPage] = useState({ items: [], page: 1, totalPages: 0, total: 0 });
  const manuals = manualPage.items;
  const [query, setQuery] = useState('');
  const [submittedQuery, setSubmittedQuery] = useState('');
  const [isComposing, setIsComposing] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [requestedPage, setRequestedPage] = useState(1);
  const [canManage, setCanManage] = useState(false);
  const [isLoading, setIsLoading] = useState(true);
  const [listError, setListError] = useState('');
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [uploadTarget, setUploadTarget] = useState(null);
  const [mergeTarget, setMergeTarget] = useState(null);
  const [contextMenu, setContextMenu] = useState(null);

  useEffect(() => {
    getManualCapabilities()
      .then((capabilities) => setCanManage(capabilities.canManage))
      .catch(() => setCanManage(false));
  }, []);

  useEffect(() => {
    if (isComposing || query.trim() === submittedQuery) return;

    // 한글 입력이 끝난 뒤 잠시 기다려 마지막 검색어만 조회합니다.
    const searchTimer = window.setTimeout(() => {
      setRequestedPage(1);
      setSubmittedQuery(query.trim());
    }, 250);
    return () => window.clearTimeout(searchTimer);
  }, [query, submittedQuery, isComposing]);

  useEffect(() => {
    let isCurrent = true;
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
  }, [submittedQuery, requestedPage, reloadKey]);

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
    const normalizedQuery = query.trim();
    setQuery(normalizedQuery);
    setSubmittedQuery(normalizedQuery);
    setRequestedPage(1);
    setReloadKey((currentKey) => currentKey + 1);
  }

  const recommendations = !isComposing && !isLoading && !listError && submittedQuery && submittedQuery === query.trim()
    ? getRecommendedManuals(manuals, submittedQuery)
    : [];

  return (
    <section className="page-content manual-list-page">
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
          <label className="search-input">
            <span className="visually-hidden">매뉴얼 번호, 제목, 등록일 또는 최신 파일명</span>
            <input
              type="search"
              placeholder="번호, 제목, 등록일 또는 파일명"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onCompositionStart={() => setIsComposing(true)}
              onCompositionEnd={(event) => {
                setQuery(event.currentTarget.value);
                setIsComposing(false);
              }}
            />
          </label>
          <button type="submit" className="manual-search-submit">검색</button>
        </form>
        {recommendations.length > 0 && (
          <section className="manual-recommendations" aria-labelledby="manual-recommendations-heading">
            <h3 id="manual-recommendations-heading">추천 매뉴얼</h3>
            <ul className="dashboard-list dashboard-manual-list">
              {recommendations.map((manual) => (
                <li key={manual.id}>
                  <a className="dashboard-row-title" href={`/manuals/${manual.id}`} title={manual.title}>
                    {manual.title}
                  </a>
                  <small>{formatVersion(manual)}</small>
                </li>
              ))}
            </ul>
          </section>
        )}
      </section>

      <section className="dashboard-panel manual-results" aria-labelledby="manual-list-heading">
        <div className="manual-list-heading">
          <h2 id="manual-list-heading">매뉴얼 목록</h2>
          <p role="status">
            {!isLoading && !listError && (submittedQuery ? `검색 결과 ${manualPage.total}건` : `전체 ${manualPage.total}건`)}
          </p>
        </div>
        {message && <p role="status">{message}</p>}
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
          <div className="manual-table-scroll" role="region" aria-label="매뉴얼 목록 표" tabIndex={0}>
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
                {manuals.map((manual) => (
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
        {manualPage.totalPages > 1 && (
          <nav className="manual-pagination" aria-label="매뉴얼 목록 페이지">
            <button type="button" disabled={isLoading || manualPage.page <= 1}
              onClick={() => setRequestedPage(manualPage.page - 1)}>이전</button>
            <span role="status">{manualPage.page} / {manualPage.totalPages}</span>
            <button type="button" disabled={isLoading || manualPage.page >= manualPage.totalPages}
              onClick={() => setRequestedPage(manualPage.page + 1)}>다음</button>
          </nav>
        )}
      </section>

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
