/** 담당: 권현재 — 내 상담 이력 조회와 비밀번호 변경을 제공합니다. */
import { useEffect, useState } from 'react';
import { changeMyPassword, getMyConsultations } from '../api/myPageApi.js';

export default function MyPage({ user, csrf }) {
  const [consultationPage, setConsultationPage] = useState(null);
  const [requestedPage, setRequestedPage] = useState(1);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [isSaving, setIsSaving] = useState(false);
  const [passwordError, setPasswordError] = useState('');
  const [message, setMessage] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    getMyConsultations(requestedPage, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setConsultationPage(result);
      })
      .catch((error) => {
        if (!controller.signal.aborted) setLoadError(error.message);
      })
      .finally(() => {
        if (!controller.signal.aborted) setIsLoading(false);
      });

    return () => controller.abort();
  }, [requestedPage, loadAttempt]);

  function requestConsultationPage(page) {
    setLoadError('');
    setIsLoading(true);
    setRequestedPage(page);
    setLoadAttempt((attempt) => attempt + 1);
  }

  async function handlePasswordChange(event) {
    event.preventDefault();
    setPasswordError('');
    setMessage('');

    if (newPassword.length < 8 || newPassword.length > 72) {
      setPasswordError('새 비밀번호는 8~72자로 입력하세요.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setPasswordError('새 비밀번호 확인이 일치하지 않습니다.');
      return;
    }

    setIsSaving(true);
    try {
      await changeMyPassword(currentPassword, newPassword, csrf);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setMessage('비밀번호를 변경했습니다.');
    } catch (error) {
      setPasswordError(error.message);
    } finally {
      setIsSaving(false);
    }
  }

  return (
    <section className="page-content">
      <header className="page-header">
        <div>
          <h1>마이페이지</h1>
        </div>
      </header>
      <div className="mypage-grid">
        <section className="dashboard-panel mypage-card" aria-labelledby="my-consultations-heading">
          <h2 id="my-consultations-heading">내가 등록한 상담 이력</h2>
          {isLoading ? (
            <p role="status">상담 이력을 불러오는 중입니다.</p>
          ) : loadError ? (
            <div className="consultation-load-error">
              <p role="alert">{loadError}</p>
              <button type="button" onClick={() => requestConsultationPage(requestedPage)}>다시 시도</button>
            </div>
          ) : !consultationPage?.items.length ? (
            <p>등록한 상담 이력이 없습니다.</p>
          ) : (
            <div className="table-scroll mypage-table-scroll" role="region" aria-label="내 상담 이력 표" tabIndex={0}>
              <table className="account-table mypage-consultation-table">
                <thead>
                  <tr>
                    <th scope="col">번호</th>
                    <th scope="col">학교명</th>
                    <th scope="col">문의 유형</th>
                    <th scope="col">문의 내용</th>
                  </tr>
                </thead>
                <tbody>
                  {consultationPage.items.map(({ id, schoolName, inquiryType, inquiryContentExcerpt }) => (
                    <tr key={id}>
                      <td data-label="번호">{id}</td>
                      <td data-label="학교명" title={schoolName || '학교명 없음'}>
                        <a className="mypage-consultation-link" href={`/consultations?id=${id}`} title={schoolName || '학교명 없음'}>
                          <span>{schoolName || '학교명 없음'}</span>
                        </a>
                      </td>
                      <td data-label="문의 유형" title={inquiryType || '문의 유형 없음'}>
                        <span className="mypage-consultation-type">{inquiryType || '—'}</span>
                      </td>
                      <td data-label="문의 내용" title={inquiryContentExcerpt || '문의 내용 없음'}>
                        <span className="mypage-consultation-content">{inquiryContentExcerpt || '—'}</span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {consultationPage?.totalPages > 1 && (
            <nav className="consultation-pagination" aria-label="내 상담 이력 페이지">
              <button type="button" disabled={isLoading || consultationPage.page <= 1}
                onClick={() => requestConsultationPage(consultationPage.page - 1)}>이전</button>
              <span role="status">{consultationPage.page} / {consultationPage.totalPages}페이지</span>
              <button type="button" disabled={isLoading || consultationPage.page >= consultationPage.totalPages}
                onClick={() => requestConsultationPage(consultationPage.page + 1)}>다음</button>
            </nav>
          )}
        </section>

        <section className="dashboard-panel mypage-card" aria-labelledby="password-change-heading">
          <h2 id="password-change-heading">비밀번호 변경</h2>
          <form className="password-form" onSubmit={handlePasswordChange}>
            <label>
              <span>현재 비밀번호</span>
              <input
                type="password"
                autoComplete="current-password"
                value={currentPassword}
                onChange={(event) => setCurrentPassword(event.target.value)}
                required
              />
            </label>
            <label>
              <span>새 비밀번호</span>
              <input
                type="password"
                autoComplete="new-password"
                minLength={8}
                maxLength={72}
                value={newPassword}
                onChange={(event) => setNewPassword(event.target.value)}
                required
              />
            </label>
            <label>
              <span>새 비밀번호 확인</span>
              <input
                type="password"
                autoComplete="new-password"
                minLength={8}
                maxLength={72}
                value={confirmPassword}
                onChange={(event) => setConfirmPassword(event.target.value)}
                required
              />
            </label>
            {passwordError && <p className="form-error" role="alert">{passwordError}</p>}
            {message && <p className="form-status" role="status">{message}</p>}
            <button type="submit" disabled={isSaving || !csrf}>
              {isSaving ? '변경 중...' : '비밀번호 변경'}
            </button>
          </form>
        </section>
      </div>
    </section>
  );
}
