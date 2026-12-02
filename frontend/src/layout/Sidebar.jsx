/** 좌측 공통 네비게이션이며 담당자는 권현재입니다. */
import { activityLabels } from '../api/dashboardApi.js';

const navigationItems = [
  { href: '/', label: '대시보드', page: 'dashboard' },
  { href: '/consultations', label: '상담 이력', page: 'consultations' },
  { href: '/manuals', label: '매뉴얼', page: 'manuals' },
];

export default function Sidebar({
  activePage, user = null, onLogout, activityStatus, onActivityChange, activitySaving, activityError,
}) {
  const handleLogout = () => {
    if (onLogout) {
      onLogout();
      return;
    }

    window.location.assign('/login');
  };
  const activityLabel = activityLabels[activityStatus] ?? '활동 상태';

  return (
    <aside className="sidebar">
      <header className="sidebar-header">
        <a className="brand" href="/" aria-label="케이원 대시보드">
          <img src={`${import.meta.env.BASE_URL}brand/k-one-logo.png`} alt="케이원" width="120" />
          <span>K-ONE MENUAL SYSTEM</span>
        </a>
      </header>
      <hr className="separator" />
      <nav className="primary-nav" aria-label="주요 메뉴">
        {navigationItems.map((item) => (
          <a
            className="nav-link"
            href={item.href}
            aria-current={activePage === item.page ? 'page' : undefined}
            key={item.page}
          >
            {item.label}
          </a>
        ))}
      </nav>
      <hr className="separator" />
      <section className="sidebar-account" aria-label="로그인 정보">
        {user ? (
          <div className="account-controls">
            <details className="activity-menu" name="sidebar-account-menu">
              <summary className="activity-trigger" aria-label={`내 활동상태 변경 · ${activityLabel}`}>
                <span className="activity-dot" data-status={activityStatus} aria-hidden="true" />
                {activityLabel}
              </summary>
              <fieldset className="activity-options" disabled={activitySaving}>
                <legend className="visually-hidden">내 활동 상태 선택</legend>
                {Object.entries(activityLabels).map(([status, label]) => (
                  <label key={status}>
                    <input type="radio" name="activity-status" checked={activityStatus === status}
                      onChange={() => onActivityChange(status)} />
                    <span className="activity-dot" data-status={status} aria-hidden="true" />
                    {label}
                  </label>
                ))}
              </fieldset>
            </details>
            <details className="account-menu" name="sidebar-account-menu">
              <summary className="account-trigger">
                <span className="account-identity">
                  <strong>{user.name}</strong>
                  {user.role && <span className="account-role">{user.role}</span>}
                </span>
                <svg className="account-chevron" viewBox="0 0 16 16" width="16" height="16"
                  fill="none" aria-hidden="true" focusable="false">
                  <path d="m4 6 4 4 4-4" stroke="currentColor" strokeWidth="1.5"
                    strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </summary>
              <nav className="account-quick-menu" aria-label="사용자 메뉴">
                <a href="/mypage">마이페이지</a>
                {user.role === 'ADMIN' && (
                  <a href="/admin" aria-current={activePage === 'admin' ? 'page' : undefined}>
                    관리자 페이지
                  </a>
                )}
                <button type="button" onClick={handleLogout}>로그아웃</button>
              </nav>
            </details>
            {activityError && <p className="form-error sidebar-activity-error" role="alert">상태를 변경하지 못했습니다.</p>}
          </div>
        ) : (
          <a className="login-link" href="/login">로그인</a>
        )}
      </section>
    </aside>
  );
}
