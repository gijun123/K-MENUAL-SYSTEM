/** 신규 매뉴얼 등록과 기존 매뉴얼 파일 변경 모달입니다. */
import { useEffect, useRef, useState } from 'react';
import { addManualVersion, createManual, getManuals } from '../api/manualApi.js';

const MAX_PDF_FILE_SIZE_BYTES = 30 * 1024 * 1024;

export default function ManualUploadDialog({ mode, manual, onClose, onComplete }) {
  const dialogRef = useRef(null);
  const [title, setTitle] = useState('');
  const [fileName, setFileName] = useState('');
  const [matchingManuals, setMatchingManuals] = useState([]);
  const [registrationTarget, setRegistrationTarget] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState('');
  const addsVersion = mode === 'version' || (registrationTarget !== '' && registrationTarget !== 'new');

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) dialog.showModal();
    setTitle('');
    setFileName('');
    setMatchingManuals([]);
    setRegistrationTarget('');
    setError('');
  }, [mode, manual?.id]);

  function handleFileChange(event) {
    const nextFileName = event.target.files?.[0]?.name ?? '';
    setFileName(nextFileName);
    setMatchingManuals([]);
    setRegistrationTarget('');

    // 파일을 다시 골라도 사용자가 직접 편집한 제목은 보존합니다.
    const previousTitle = fileName.replace(/\.pdf$/i, '').trim().slice(0, 200);
    if (mode === 'create' && (!title.trim() || title === previousTitle)) {
      setTitle(nextFileName.replace(/\.pdf$/i, '').trim().slice(0, 200));
    }
  }

  async function handleSubmit(event) {
    event.preventDefault();
    const formData = new FormData(event.currentTarget);
    const file = formData.get('file');
    if (!(file instanceof File) || file.size === 0) {
      setError('PDF 파일을 선택하세요.');
      return;
    }
    if (file.size > MAX_PDF_FILE_SIZE_BYTES) {
      setError('PDF 용량이 제한을 초과했습니다. 30MB 이하 파일을 선택해 주세요.');
      return;
    }

    setIsSubmitting(true);
    setError('');
    try {
      if (mode === 'create' && matchingManuals.length === 0) {
        // 최신 파일명이 일치하면 저장 전에 개정할 매뉴얼을 선택하게 합니다.
        const normalizedFileName = file.name.trim().toLowerCase();
        const manuals = await getManuals(file.name);
        const matches = manuals.filter((item) => item.latestFileName?.toLowerCase() === normalizedFileName);
        if (matches.length > 0) {
          setMatchingManuals(matches);
          return;
        }
      }

      const versionTarget = mode === 'version'
        ? manual.id
        : matchingManuals.find((item) => String(item.id) === registrationTarget)?.id;
      if (versionTarget != null) {
        await addManualVersion(versionTarget, file);
      } else {
        await createManual(title, file);
      }
      onComplete(versionTarget != null);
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
              disabled={isSubmitting}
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
            disabled={isSubmitting}
            onChange={handleFileChange}
          />
        </label>
        {fileName && <p>선택한 파일: {fileName}</p>}
        {matchingManuals.length > 0 && (
          <label>
            {fileName}와 같은 이름의 PDF가 있습니다. 새 버전으로 추가할 매뉴얼을 선택하세요.
            <select
              value={registrationTarget}
              onChange={(event) => setRegistrationTarget(event.target.value)}
              required
              disabled={isSubmitting}
            >
              <option value="">등록 방법 선택</option>
              {matchingManuals.map((item) => (
                <option key={item.id} value={item.id}>
                  {`${item.title} (V${item.latestVersionNumber}, #${item.id})`}
                </option>
              ))}
              <option value="new">별도 매뉴얼로 등록</option>
            </select>
          </label>
        )}
        {error && <p role="alert">{error}</p>}

        <div className="dialog-actions">
          <button type="button" onClick={() => dialogRef.current?.close()} disabled={isSubmitting}>
            취소
          </button>
          <button type="submit" disabled={isSubmitting}>
            {isSubmitting ? '처리 중…' : addsVersion ? '새 버전 등록' : '등록'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
