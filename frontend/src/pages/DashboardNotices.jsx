/** 대시보드에서 공지 목록을 표시하고 열람·등록·수정 모달을 관리합니다. */
import { useEffect, useRef, useState } from 'react';
import { getNotice, getNotices, saveNotice } from '../api/dashboardApi.js';

function NoticeDialog({ target, canManage, onClose, onSaved }) {
  const dialogRef = useRef(null);
  const [notice, setNotice] = useState(null);
  const [editing, setEditing] = useState(target.id == null);
  const [detailError, setDetailError] = useState('');
  const [detailAttempt, setDetailAttempt] = useState(0);
  const [saveError, setSaveError] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog.open) dialog.showModal();
  }, []);

  useEffect(() => {
    if (target.id == null) return;
    const controller = new AbortController();
    getNotice(target.id, controller.signal).then((result) => {
      if (!controller.signal.aborted) setNotice(result);
    }).catch(() => {
      if (!controller.signal.aborted) setDetailError('공지를 불러오지 못했습니다.');
    });
    return () => controller.abort();
  }, [target.id, detailAttempt]);

  async function handleSubmit(event) {
    event.preventDefault();
    if (saving || !canManage) return;
    const fields = new FormData(event.currentTarget);
    const title = fields.get('title').trim();
    const content = fields.get('content').trim();
    if (!title || !content) {
      setSaveError('제목과 본문을 입력하세요.');
      return;
    }

    setSaveError('');
    setSaving(true);
    try {
      await saveNotice(target.id, { title, content });
      dialogRef.current?.close();
      onSaved();
    } catch {
      setSaveError('공지를 저장하지 못했습니다. 다시 시도하세요.');
    } finally {
      setSaving(false);
    }
  }

  const dialogTitle = editing ? (target.id == null ? '공지 등록' : '공지 수정') : (notice?.title ?? '공지사항');

  return (
    <dialog className="notice-dialog" ref={dialogRef} aria-labelledby="notice-dialog-title"
      onClose={onClose} onCancel={(event) => { if (saving) event.preventDefault(); }}>
      <h2 id="notice-dialog-title">{dialogTitle}</h2>
      {editing ? (
        <form onSubmit={handleSubmit}>
          <label>
            제목
            <input name="title" defaultValue={notice?.title ?? ''} maxLength={150} required readOnly={saving} />
          </label>
          <label>
            본문
            <textarea name="content" defaultValue={notice?.content ?? ''} rows={6}
              maxLength={5000} required readOnly={saving} />
          </label>
          {saveError && <p role="alert">{saveError}</p>}
          <div className="dialog-actions">
            <button type="button" disabled={saving} onClick={() => {
              if (target.id == null) {
                dialogRef.current.close();
              } else {
                setEditing(false);
                setSaveError('');
              }
            }}>취소</button>
            <button type="submit" disabled={saving}>{saving ? '저장 중…' : '저장'}</button>
          </div>
        </form>
      ) : (
        <>
          {detailError ? (
            <div className="dashboard-error" role="alert">
              {detailError} <button type="button" onClick={() => {
                setDetailError('');
                setDetailAttempt((attempt) => attempt + 1);
              }}>다시 시도</button>
            </div>
          ) : notice ? (
            <>
              <time dateTime={notice.createdAt}>{notice.createdAt.slice(0, 16).replace('T', ' ')}</time>
              <p className="notice-content">{notice.content}</p>
            </>
          ) : <p role="status">불러오는 중…</p>}
          <div className="dialog-actions">
            {canManage && notice && <button type="button" onClick={() => setEditing(true)}>수정</button>}
            <button type="button" onClick={() => dialogRef.current.close()}>닫기</button>
          </div>
        </>
      )}
    </dialog>
  );
}

export default function DashboardNotices({ canManage }) {
  const [notices, setNotices] = useState(null);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);
  const [target, setTarget] = useState(null);

  useEffect(() => {
    const controller = new AbortController();
    getNotices(controller.signal).then((items) => {
      if (!controller.signal.aborted) setNotices(items);
    }).catch(() => {
      if (!controller.signal.aborted) setError('공지 목록을 불러오지 못했습니다.');
    });
    return () => controller.abort();
  }, [revision]);

  function reload() {
    setError('');
    setRevision((value) => value + 1);
  }

  function finishSaving() {
    setTarget(null);
    reload();
  }

  return (
    <section className="dashboard-panel" aria-labelledby="dashboard-notice-heading">
      <header>
        <h2 id="dashboard-notice-heading">공지사항</h2>
        {canManage && <button type="button" className="notice-register" onClick={() => setTarget({})}>+ 등록</button>}
      </header>
      {error && (
        <div className="dashboard-error" role="alert">
          {error} <button type="button" onClick={reload}>다시 시도</button>
        </div>
      )}
      {notices?.length > 0 ? (
        <ul className="dashboard-list">
          {notices.map(({ id, title }) => (
            <li key={id}>
              <button type="button" className="dashboard-row-title notice-link" title={title}
                onClick={() => setTarget({ id })}>{title}</button>
            </li>
          ))}
        </ul>
      ) : !error && <p className="dashboard-placeholder">{notices ? '데이터 없음' : '불러오는 중…'}</p>}
      {target && (
        <NoticeDialog key={target.id ?? 'new'} target={target} canManage={canManage}
          onClose={() => setTarget(null)} onSaved={finishSaving} />
      )}
    </section>
  );
}
