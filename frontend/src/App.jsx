import { useEffect, useState } from 'react';
import './App.css';

/** 로그인, 현재 세션 표시, 로그아웃을 제공합니다. */
export default function App() {
  const [csrf, setCsrf] = useState(null);
  const [user, setUser] = useState(null);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(true);

  async function loadCsrfToken() {
    const response = await fetch('/api/auth/csrf', { credentials: 'same-origin' });
    if (!response.ok) throw new Error('보안 토큰을 가져오지 못했습니다.');
    return response.json();
  }

  async function loadCurrentUser() {
    const response = await fetch('/api/auth/me', { credentials: 'same-origin' });
    return response.ok ? response.json() : null;
  }

  useEffect(() => {
    let mounted = true;
    Promise.all([loadCsrfToken(), loadCurrentUser()])
      .then(([token, currentUser]) => {
        if (!mounted) return;
        setCsrf(token);
        setUser(currentUser);
      })
      .catch(() => {
        if (mounted) setError('서버에 연결할 수 없습니다. 백엔드 실행 상태를 확인해주세요.');
      })
      .finally(() => {
        if (mounted) setBusy(false);
      });
    return () => {
      mounted = false;
    };
  }, []);

  async function handleLogin(event) {
    event.preventDefault();
    if (!csrf) return;
    setBusy(true);
    setError('');

    try {
      const body = new URLSearchParams({ username, password });
      const response = await fetch('/api/auth/login', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
          [csrf.headerName]: csrf.token,
        },
        body,
        credentials: 'same-origin',
      });
      if (!response.ok) {
        setError('아이디 또는 비밀번호를 확인해주세요.');
        return;
      }

      const [token, currentUser] = await Promise.all([
        loadCsrfToken(),
        loadCurrentUser(),
      ]);
      setCsrf(token);
      setUser(currentUser);
      setPassword('');
    } catch {
      setError('로그인 요청에 실패했습니다. 잠시 후 다시 시도해주세요.');
    } finally {
      setBusy(false);
    }
  }

  async function handleLogout() {
    if (!csrf) return;
    setBusy(true);
    setError('');
    try {
      const response = await fetch('/api/auth/logout', {
        method: 'POST',
        headers: { [csrf.headerName]: csrf.token },
        credentials: 'same-origin',
      });
      if (!response.ok) throw new Error('로그아웃에 실패했습니다.');
      setUser(null);
      setCsrf(await loadCsrfToken());
    } catch {
      setError('로그아웃 요청에 실패했습니다. 다시 시도해주세요.');
    } finally {
      setBusy(false);
    }
  }

  if (busy && !csrf) {
    return <main className="auth-page"><p className="status-message">연결 중...</p></main>;
  }

  if (user) {
    return (
      <main className="auth-page">
        <section className="auth-card">
          <p className="eyebrow">K-ONE MANUAL SYSTEM</p>
          <h1>로그인되었습니다</h1>
          <p className="account-summary">
            <strong>{user.username}</strong>
            <span className={'role-badge role-' + user.role.toLowerCase()}>{user.role}</span>
          </p>
          {user.role === 'ADMIN' && <p className="status-message">관리자 권한으로 접속했습니다.</p>}
          {error && <p className="error-message" role="alert">{error}</p>}
          <button className="secondary-button" onClick={handleLogout} disabled={busy}>
            로그아웃
          </button>
        </section>
      </main>
    );
  }

  return (
    <main className="auth-page">
      <section className="auth-card">
        <p className="eyebrow">K-ONE MANUAL SYSTEM</p>
        <h1>로그인</h1>
        <p className="intro">관리자가 발급한 계정으로 로그인하세요.</p>
        <form onSubmit={handleLogin}>
          <label htmlFor="username">아이디</label>
          <input
            id="username"
            name="username"
            autoComplete="username"
            value={username}
            onChange={(event) => setUsername(event.target.value)}
            maxLength={50}
            required
          />
          <label htmlFor="password">비밀번호</label>
          <input
            id="password"
            name="password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            required
          />
          {error && <p className="error-message" role="alert">{error}</p>}
          <button className="primary-button" type="submit" disabled={busy || !csrf}>
            {busy ? '처리 중...' : '로그인'}
          </button>
        </form>
      </section>
    </main>
  );
}
