/** 담당: 권현재 — 내 상담 이력 조회와 비밀번호 변경을 제공합니다. */
import { useEffect, useState } from 'react';
import { changeMyPassword, getMyConsultations } from '../api/myPageApi.js';

export default function MyPage({ user, csrf }) {
  const [consultations, setConsultations] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [isSaving, setIsSaving] = useState(false);
  const [passwordError, setPasswordError] = useState('');
  const [message, setMessage] = useState('');

  useEffect(() => {
    let isCurrent = true;
    getMyConsultations()
      .then((items) => {
        if (isCurrent) setConsultations(items);
      })
      .catch((error) => {
        if (isCurrent) setLoadError(error.message);
      })
      .finally(() => {
        if (isCurrent) setIsLoading(false);
      });

    return () => {
      isCurrent = false;
    };
  }, []);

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
          <p>{user?.name ?? user?.username}님의 계정과 상담 이력을 관리합니다.</p>
        </div>
      </header>
      <hr className="separator" />

      <div className="mypage-grid">
        <section className="mypage-card" aria-labelledby="my-consultations-heading">
          <h2 id="my-consultations-heading">내가 등록한 상담 이력</h2>
          {loadError && <p role="alert">{loadError}</p>}
          {isLoading ? (
            <p>상담 이력을 불러오는 중입니다.</p>
          ) : consultations.length === 0 ? (
            <p>등록한 상담 이력이 없습니다.</p>
          ) : (
            <div className="table-scroll">
              <table className="account-table">
                <thead>
                  <tr>
                    <th scope="col">번호</th>
                    <th scope="col">상담 제목</th>
                  </tr>
                </thead>
                <tbody>
                  {consultations.map((consultation) => (
                    <tr key={consultation.id}>
                      <td>{consultation.id}</td>
                      <td>{consultation.title}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>

        <section className="mypage-card" aria-labelledby="password-change-heading">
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
