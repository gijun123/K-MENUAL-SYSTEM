/** 담당: 권현재 — 최신 PDF와 버전 기록을 보여주는 매뉴얼 상세 화면입니다. */
import { useEffect, useState } from 'react';
import { getManual } from '../api/manualApi.js';
import { rememberManual } from '../api/recentManuals.js';

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString('sv-SE') : '—';
}

export default function ManualDetailPage({ manualId, username }) {
  const [manual, setManual] = useState(null);
  const [selectedVersionId, setSelectedVersionId] = useState(null);
  const [showAllVersions, setShowAllVersions] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let isCurrent = true;
    getManual(manualId)
      .then((data) => {
        if (!isCurrent) return;
        setManual(data);
        setSelectedVersionId(data.versions[0]?.id ?? null);
        if (data.versions.length) rememberManual(username, data.id);
      })
      .catch((requestError) => {
        if (isCurrent) setError(requestError.message);
      });
    return () => {
      isCurrent = false;
    };
  }, [manualId, username]);

  if (error) {
    return (
      <section className="page-content">
        <a href="/manuals">매뉴얼 목록</a>
        <p role="alert">{error}</p>
      </section>
    );
  }
  if (!manual) return <section className="page-content"><p>매뉴얼을 불러오는 중입니다.</p></section>;

  const selectedVersion = manual.versions.find((version) => version.id === selectedVersionId);
  const visibleVersions = showAllVersions ? manual.versions : manual.versions.slice(0, 3);

  return (
    <section className="page-content">
      <header className="page-header manual-detail-header">
        <div>
          <a href="/manuals">매뉴얼 목록</a>
          <h1>{manual.title}</h1>
          <p>최초 등록일: {formatDate(manual.registeredAt)}</p>
        </div>
      </header>
      <hr className="separator" />

      <div className="manual-detail-layout">
        <section className="manual-pdf-section" aria-label="매뉴얼 PDF">
          <h2>{selectedVersion?.originalFileName ?? '등록된 PDF가 없습니다.'}</h2>
          {selectedVersion && (
            <iframe
              className="manual-pdf-viewer"
              src={`/api/manuals/${manual.id}/versions/${selectedVersion.id}/file`}
              title={`${manual.title} PDF`}
            />
          )}
        </section>

        <aside className="manual-version-sidebar" aria-labelledby="version-history-heading">
          <h2 id="version-history-heading">버전 기록</h2>
          {manual.versions.length === 0 ? (
            <p>등록된 버전이 없습니다.</p>
          ) : (
            <>
              <ol>
                {visibleVersions.map((version) => (
                  <li key={version.id}>
                    <button
                      type="button"
                      aria-pressed={selectedVersionId === version.id}
                      onClick={() => setSelectedVersionId(version.id)}
                    >
                      {formatDate(version.registeredAt)} | {version.originalFileName}
                    </button>
                  </li>
                ))}
              </ol>
              {manual.versions.length > 3 && (
                <button type="button" onClick={() => setShowAllVersions((value) => !value)}>
                  {showAllVersions ? '접기' : '더 보기'}
                </button>
              )}
            </>
          )}
        </aside>
      </div>
    </section>
  );
}
