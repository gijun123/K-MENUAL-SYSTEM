import { useEffect, useState } from 'react';
import '../styles/admin.css';

/** 사용자 계정 발급과 관리자 권한 변경 화면을 제공합니다. */
async function requestUsers(path = '', options = {}) {
  const response = await fetch('/api/admin/users' + path, { credentials: 'same-origin', ...options });
  if (!response.ok) {
    const messages = {
      400: '이름, 아이디와 비밀번호 입력값을 확인하세요.',
      401: '로그인 세션이 만료되었습니다. 다시 로그인하세요.',
      403: '관리자 권한이 필요합니다.',
      404: '사용자 계정을 찾을 수 없습니다.',
      409: '이미 사용 중인 아이디입니다.',
    };
    throw new Error(messages[response.status] ?? '요청에 실패했습니다. 다시 시도하세요.');
  }
  if (response.status === 200) return response.json();
}

export default function AdminPage({ username, csrf }) {
  const [accountPage, setAccountPage] = useState(null);
  const [requestedPage, setRequestedPage] = useState({ number: 1 });
  const [isLoading, setIsLoading] = useState(true);
  const [listError, setListError] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    requestUsers(`?page=${requestedPage.number}`, { signal: controller.signal })
      .then((result) => {
        if (!controller.signal.aborted) setAccountPage(result);
      })
      .catch((exception) => {
        if (!controller.signal.aborted) setListError(exception.message);
      })
      .finally(() => {
        if (!controller.signal.aborted) setIsLoading(false);
      });
    return () => controller.abort();
  }, [requestedPage]);

  function loadPage(number) {
    setListError('');
    setIsLoading(true);
    // 계정 생성 후 목록을 갱신하거나 실패한 같은 페이지를 다시 요청할 수 있습니다.
    setRequestedPage({ number });
  }

  async function submit(path, method, data, onSuccess) {
    setBusy(true);
    setError('');
    setNotice('');
    try {
      await requestUsers(path, {
        method,
        headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
        body: JSON.stringify(data),
      });
      await onSuccess();
    } catch (exception) {
      setError(exception.message);
    } finally {
      setBusy(false);
    }
  }

  function createAccount(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = Object.fromEntries(new FormData(form));
    if (new TextEncoder().encode(data.password).length > 72) {
      setError('비밀번호는 UTF-8 기준 72바이트 이하로 입력하세요.');
      return;
    }
    submit('', 'POST', data, () => {
      form.reset();
      setNotice(`${data.username.trim()} 계정을 생성했습니다.`);
      loadPage(accountPage.page);
    });
  }

  function changeRole(account) {
    const role = account.role === 'ADMIN' ? 'USER' : 'ADMIN';
    submit('/' + account.id + '/role', 'PUT', { role }, () => {
      // 서버에 저장된 권한만 목록에 반영합니다.
      setAccountPage((current) => ({
        ...current,
        items: current.items.map((item) => item.id === account.id ? { ...item, role } : item),
      }));
      setNotice(account.username + ' 계정의 관리자 권한을 ' + (role === 'ADMIN' ? '부여했습니다.' : '해제했습니다.'));
    });
  }

  return (
    <section className="page-content">
      <header className="page-header"><h1>관리자 페이지</h1></header>
      <hr className="separator" />
      <section className="page-section" aria-labelledby="create-account-heading">
        <h2 id="create-account-heading">사용자 계정 생성</h2>
        <form onSubmit={createAccount} autoComplete="off">
          <fieldset className="consultation-form-grid" disabled={busy || isLoading || !csrf || !accountPage}>
            <label>이름<input name="name" maxLength={100} required /></label>
            <label>아이디<input name="username" maxLength={50} required /></label>
            <label>초기 비밀번호<input name="password" type="password" autoComplete="new-password" minLength={8} maxLength={72} required /></label>
            <div><button className="primary-button" type="submit">계정 생성</button></div>
          </fieldset>
        </form>
      </section>
      {error && <p className="error-message" role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <section className="page-section" aria-labelledby="user-list-heading">
        <header className="admin-users-heading">
          <h2 id="user-list-heading">사용자 목록</h2>
          {accountPage && <span>전체 {accountPage.total.toLocaleString('ko-KR')}명</span>}
        </header>
        <div className="admin-users-list" aria-busy={isLoading}>
          <table className="account-table admin-users-table">
            <thead><tr><th scope="col">이름</th><th scope="col">아이디</th><th scope="col">관리자 권한</th></tr></thead>
            <tbody>
              {accountPage?.items.map((account) => (
                <tr key={account.id}>
                  <td>{account.name ?? '미등록'}</td>
                  <td>{account.username}{account.username === username && ' (본인)'}</td>
                  <td>
                    <button
                      className="admin-role-toggle"
                      type="button"
                      role="switch"
                      aria-checked={account.role === 'ADMIN'}
                      aria-label={account.username + ' 관리자 권한'}
                      disabled={busy || isLoading || !csrf || account.username === username}
                      onClick={() => changeRole(account)}
                    >
                      {account.role === 'ADMIN' ? '켜짐' : '꺼짐'}
                    </button>
                  </td>
                </tr>
              ))}
              {!accountPage?.items.length && !listError && (
                <tr>
                  <td colSpan={3} className="admin-users-empty">
                    {isLoading ? '사용자 목록을 불러오는 중입니다.' : '등록된 사용자가 없습니다.'}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
          {listError && (
            <div className="consultation-load-error admin-users-error">
              <p role="alert">{listError}</p>
              <button type="button" disabled={busy} onClick={() => loadPage(requestedPage.number)}>다시 시도</button>
            </div>
          )}
        </div>
        {accountPage?.totalPages > 1 && (
          <nav className="consultation-pagination" aria-label="사용자 목록 페이지">
            <button type="button" disabled={busy || isLoading || accountPage.page <= 1}
              onClick={() => loadPage(accountPage.page - 1)}>이전</button>
            <span role="status">{accountPage.page} / {accountPage.totalPages}페이지</span>
            <button type="button" disabled={busy || isLoading || accountPage.page >= accountPage.totalPages}
              onClick={() => loadPage(accountPage.page + 1)}>다음</button>
          </nav>
        )}
      </section>
    </section>
  );
}
