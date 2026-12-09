/** 대시보드에서 공지 목록을 표시하고 열람·등록·수정 모달을 관리합니다. */
import { useEffect, useRef, useState } from 'react';
import { deleteNotice, getNotice, getNoticePage, getNotices, saveNotice } from '../api/dashboardApi.js';

function NoticeDialog({ target, canManage, onClose, onSaved }) {
  const dialogRef = useRef(null);
  const [notice, setNotice] = useState(null);
  const [editing, setEditing] = useState(target.id == null);
  const [detailError, setDetailError] = useState('');
  const [detailAttempt, setDetailAttempt] = useState(0);
  const [saveError, setSaveError] = useState('');
  const [saving, setSaving] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState('');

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

  async function handleDelete() {
    if (!canManage || target.id == null || deleting) return;
    if (!window.confirm('이 공지사항을 삭제하시겠습니까?')) return;
    setDeleting(true);
    setDeleteError('');
    try {
      await deleteNotice(target.id);
      dialogRef.current?.close();
      onSaved();
    } catch {
      setDeleteError('공지를 삭제하지 못했습니다. 다시 시도하세요.');
    } finally {
      setDeleting(false);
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
          {deleteError && <p role="alert">{deleteError}</p>}
          <div className="dialog-actions">
            {canManage && notice && <button type="button" onClick={() => setEditing(true)}>수정</button>}
            {canManage && notice && <button type="button" disabled={deleting} onClick={handleDelete}>
              {deleting ? '삭제 중…' : '삭제'}
            </button>}
            <button type="button" onClick={() => dialogRef.current.close()}>닫기</button>
          </div>
        </>
      )}
    </dialog>
  );
}

function NoticeListDialog({ onClose, onSelect }) {
  const dialogRef = useRef(null);
  const [page, setPage] = useState(null);
  const [pageNumber, setPageNumber] = useState(1);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!dialogRef.current.open) dialogRef.current.showModal();
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setError('');
    getNoticePage(pageNumber, controller.signal).then((result) => {
      if (!controller.signal.aborted) setPage(result);
    }).catch(() => {
      if (!controller.signal.aborted) setError('공지 목록을 불러오지 못했습니다.');
    });
    return () => controller.abort();
  }, [pageNumber]);

  return (
    <dialog className="notice-list-dialog" ref={dialogRef} aria-labelledby="notice-list-heading" onClose={onClose}>
      <header>
        <h2 id="notice-list-heading">공지사항</h2>
        <button type="button" aria-label="공지 목록 닫기" onClick={() => dialogRef.current.close()}>×</button>
      </header>
      {error ? <p role="alert">{error}</p> : page ? (
        <>
          <ul className="notice-modal-list">
            {page.items.map((notice) => (
              <li key={notice.id}>
                <button type="button" title={notice.title} onClick={() => onSelect(notice.id)}>
                  <span>{notice.title}</span><small>#{notice.id}</small>
                </button>
              </li>
            ))}
          </ul>
          {!page.items.length && <p>등록된 공지사항이 없습니다.</p>}
          {page.totalPages > 1 && (
            <nav className="notice-pagination" aria-label="공지사항 목록 페이지">
              <button type="button" disabled={page.page <= 1} onClick={() => setPageNumber(page.page - 1)}>이전</button>
              <span>{page.page} / {page.totalPages}</span>
              <button type="button" disabled={page.page >= page.totalPages} onClick={() => setPageNumber(page.page + 1)}>다음</button>
            </nav>
          )}
        </>
      ) : <p role="status">불러오는 중…</p>}
    </dialog>
  );
}

export default function DashboardNotices({ canManage }) {
  const [notices, setNotices] = useState(null);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);
  const [target, setTarget] = useState(null);
  const [listOpen, setListOpen] = useState(false);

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
        <div className="notice-header-actions">
          {canManage && <button type="button" className="notice-register" onClick={() => setTarget({})}>+ 등록</button>}
          <button type="button" className="dashboard-panel-more" aria-label="공지사항 전체 보기" title="전체 보기"
            onClick={() => setListOpen(true)}>
            <svg aria-hidden="true" viewBox="0 0 20 20" fill="none"><path d="M3.5 10h12m-5-5 5 5-5 5" /></svg>
          </button>
        </div>
      </header>
      {error && (
        <div className="dashboard-error" role="alert">
          {error} <button type="button" onClick={reload}>다시 시도</button>
        </div>
      )}
      {notices?.length > 0 ? (
        <ul className="dashboard-list dashboard-notice-list">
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
      {listOpen && <NoticeListDialog onClose={() => setListOpen(false)} onSelect={(id) => {
        setListOpen(false);
        setTarget({ id });
      }} />}
    </section>
  );
}
