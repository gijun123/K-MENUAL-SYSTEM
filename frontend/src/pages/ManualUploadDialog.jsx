/** 신규 매뉴얼 등록과 기존 매뉴얼 파일 변경 모달입니다. */
import { useEffect, useRef, useState } from 'react';
import { addManualVersion, createManual } from '../api/manualApi.js';

export default function ManualUploadDialog({ mode, manual, onClose, onComplete }) {
  const dialogRef = useRef(null);
  const [title, setTitle] = useState('');
  const [fileName, setFileName] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) dialog.showModal();
    setTitle('');
    setFileName('');
    setError('');
  }, [mode, manual?.id]);

  async function handleSubmit(event) {
    event.preventDefault();
    const formData = new FormData(event.currentTarget);
    const file = formData.get('file');
    if (!(file instanceof File) || file.size === 0) {
      setError('PDF 파일을 선택하세요.');
      return;
    }

    setIsSubmitting(true);
    setError('');
    try {
      if (mode === 'create') {
        await createManual(title, file);
      } else {
        await addManualVersion(manual.id, file);
      }
      onComplete();
      dialogRef.current?.close();
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <dialog
      className="manual-dialog"
      ref={dialogRef}
      aria-labelledby="manual-dialog-title"
      onClose={onClose}
    >
      <form onSubmit={handleSubmit}>
        <h2 id="manual-dialog-title">
          {mode === 'create' ? '매뉴얼 등록' : '파일 변경'}
        </h2>

        {mode === 'create' && (
          <label>
            매뉴얼 제목
            <input
              name="title"
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              maxLength={200}
              required
            />
          </label>
        )}

        <label>
          PDF 파일
          <input
            name="file"
            type="file"
            accept="application/pdf,.pdf"
            required
            onChange={(event) => setFileName(event.target.files?.[0]?.name ?? '')}
          />
        </label>
        {fileName && <p>선택한 파일: {fileName}</p>}
        {error && <p role="alert">{error}</p>}

        <div className="dialog-actions">
          <button type="button" onClick={() => dialogRef.current?.close()} disabled={isSubmitting}>
            취소
          </button>
          <button type="submit" disabled={isSubmitting}>
            {isSubmitting ? '업로드 중…' : mode === 'create' ? '등록' : '새 버전 등록'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
