/** 담당: 권현재 — 매뉴얼 검색·목록·등록 화면입니다. */
import { useEffect, useState } from 'react';
import { deleteManual, getManualCapabilities, getManuals } from '../api/manualApi.js';
import ManualUploadDialog from './ManualUploadDialog.jsx';

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString('sv-SE') : '—';
}

export default function ManualsPage() {
  const [manuals, setManuals] = useState([]);
  const [query, setQuery] = useState('');
  const [submittedQuery, setSubmittedQuery] = useState('');
  const [reloadKey, setReloadKey] = useState(0);
  const [canManage, setCanManage] = useState(false);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [uploadTarget, setUploadTarget] = useState(null);
  const [contextMenu, setContextMenu] = useState(null);

  useEffect(() => {
    getManualCapabilities()
      .then((capabilities) => setCanManage(capabilities.canManage))
      .catch(() => setCanManage(false));
  }, []);

  useEffect(() => {
    let isCurrent = true;
    setIsLoading(true);
    setError('');
    getManuals(submittedQuery)
      .then((items) => {
        if (isCurrent) setManuals(items);
      })
      .catch((requestError) => {
        if (isCurrent) setError(requestError.message);
      })
      .finally(() => {
        if (isCurrent) setIsLoading(false);
      });
    return () => {
      isCurrent = false;
    };
  }, [submittedQuery, reloadKey]);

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
      y: Math.min(y, window.innerHeight - 100),
    });
  }

  async function handleDelete(manual) {
    setContextMenu(null);
    if (!window.confirm(`'${manual.title}' 매뉴얼을 목록에서 숨길까요?`)) return;
    try {
      await deleteManual(manual.id);
      setMessage('매뉴얼을 목록에서 숨겼습니다.');
      setReloadKey((currentKey) => currentKey + 1);
    } catch (requestError) {
      setError(requestError.message);
    }
  }

  function handleUploadComplete() {
    setUploadTarget(null);
    setMessage(uploadTarget?.mode === 'create' ? '매뉴얼을 등록했습니다.' : '새 버전을 등록했습니다.');
    setReloadKey((currentKey) => currentKey + 1);
  }

  return (
    <section className="page-content">
      <header className="page-header">
        <div>
          <h1>매뉴얼</h1>
          <p>매뉴얼을 검색하고 버전별 PDF를 확인합니다.</p>
        </div>
        {canManage && (
          <button type="button" onClick={() => setUploadTarget({ mode: 'create' })}>
            등록
          </button>
        )}
      </header>
      <hr className="separator" />

      <section className="page-section" aria-labelledby="manual-search-heading">
        <h2 id="manual-search-heading">매뉴얼 검색</h2>
        <form
          className="search-form"
          onSubmit={(event) => {
            event.preventDefault();
            setSubmittedQuery(query);
            setReloadKey((currentKey) => currentKey + 1);
          }}
        >
          <label className="search-input">
            <span className="visually-hidden">매뉴얼 제목 또는 파일명</span>
            <input
              type="search"
              placeholder="매뉴얼 제목 또는 파일명"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
            />
          </label>
          <button type="submit">검색</button>
        </form>
      </section>
      <hr className="separator" />

      <section className="page-section" aria-labelledby="manual-list-heading">
        <h2 id="manual-list-heading">매뉴얼 목록</h2>
        {message && <p role="status">{message}</p>}
        {error && <p role="alert">{error}</p>}
        {isLoading ? (
          <p>목록을 불러오는 중입니다.</p>
        ) : manuals.length === 0 ? (
          <p>조회된 매뉴얼이 없습니다.</p>
        ) : (
          <table className="manual-table">
            <thead>
              <tr>
                <th scope="col">번호</th>
                <th scope="col">등록일</th>
                <th scope="col">매뉴얼명</th>
                {canManage && <th scope="col">작업</th>}
              </tr>
            </thead>
            <tbody>
              {manuals.map((manual) => (
                <tr
                  key={manual.id}
                  onContextMenu={(event) => openContextMenu(event, manual)}
                >
                  <td>{manual.id}</td>
                  <td>{formatDate(manual.registeredAt)}</td>
                  <td>
                    <a href={`/manuals/${manual.id}`}>{manual.title}</a>
                  </td>
                  {canManage && (
                    <td>
                      <button
                        type="button"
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
    </section>
  );
}
