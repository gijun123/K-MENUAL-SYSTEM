/** 담당: 권현재 — 최신 PDF와 버전 기록을 보여주는 매뉴얼 상세 화면입니다. */
import { useEffect, useState } from 'react';
import { recordRecommendedDetail } from '../api/consultationsApi.js';
import { getManual } from '../api/manualApi.js';
import { rememberManual } from '../api/recentManuals.js';

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString('sv-SE') : '—';
}

export default function ManualDetailPage({ manualId, username }) {
  const [viewError, setViewError] = useState(false);
  const [manual, setManual] = useState(null);
  const [selectedVersionId, setSelectedVersionId] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    let isCurrent = true;
    getManual(manualId)
      .then((data) => {
        if (!isCurrent) return;
        setManual(data);
        recordRecommendedDetail('MANUAL', data.id).catch(() => setViewError(true));
        // 검색 목록에서 지정한 버전이 이 매뉴얼에 속하는 경우 먼저 표시합니다.
        const requestedId = Number(new URLSearchParams(window.location.search).get('version'));
        const requestedVersion = data.versions.find((version) => version.id === requestedId);
        setSelectedVersionId(requestedVersion?.id ?? data.versions[0]?.id ?? null);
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
        <a className="manual-back-link" href="/manuals">← 매뉴얼 목록</a>
        <p role="alert">{error}</p>
      </section>
    );
  }
  if (!manual) return <section className="page-content"><p>매뉴얼을 불러오는 중입니다.</p></section>;

  const selectedVersion = manual.versions.find((version) => version.id === selectedVersionId);
  const requestedPage = Math.max(1, Number(new URLSearchParams(window.location.search).get('page')) || 1);
  const pdfUrl = selectedVersion
    ? `/api/manuals/${manual.id}/versions/${selectedVersion.id}/file`
    : null;

  return (
    <section className="page-content manual-detail-page">
      <a className="manual-back-link" href="/manuals">← 매뉴얼 목록</a>
      {viewError && <p role="status">추천 열람 기록을 저장하지 못했습니다.</p>}
      <header className="dashboard-panel manual-detail-toolbar">
        <div className="manual-detail-heading">
          <h1>{manual.title}</h1>
          <p>최초 등록일 {formatDate(manual.registeredAt)}</p>
        </div>
        {pdfUrl && (
          <div className="manual-detail-actions">
            <label>
              <span>버전</span>
              <select
                value={selectedVersionId}
                title={selectedVersion.originalFileName}
                onChange={(event) => setSelectedVersionId(Number(event.target.value))}
              >
                {manual.versions.map((version) => (
                  <option key={version.id} value={version.id}>
                    {`V${version.versionNumber}`}
                  </option>
                ))}
              </select>
            </label>
            <a className="manual-open-link" href={pdfUrl} target="_blank" rel="noopener noreferrer">
              새 탭 <span aria-hidden="true">↗</span>
            </a>
          </div>
        )}
      </header>
      <section className="manual-document" aria-label="매뉴얼 PDF">
        {pdfUrl ? (
          <iframe
            className="manual-pdf-viewer"
            src={`${pdfUrl}#page=${requestedPage}&view=FitH&navpanes=0`}
            title={selectedVersion.originalFileName}
          />
        ) : <p>등록된 PDF가 없습니다.</p>}
      </section>
    </section>
  );
}
