/** 좌측 공통 네비게이션이며 담당자는 권현재입니다. */
import { activityLabels } from '../api/dashboardApi.js';

const navigationItems = [
  { href: '/', label: '대시보드', page: 'dashboard', icon: 'dashboard' },
  { href: '/consultations', label: '상담 이력', page: 'consultations', icon: 'consultations' },
  { href: '/manuals', label: '매뉴얼', page: 'manuals', icon: 'manuals' },
  { href: '/statistics', label: '통계', page: 'statistics', icon: 'statistics' },
  { href: '/ai-report', label: 'AI 통계보고서 (Beta)', page: 'ai-report', icon: 'report' },
];

export default function Sidebar({
  activePage, user = null, onLogout, activityStatus, onActivityChange, activitySaving, activityError,
  collapsed, onToggleCollapse,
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
    <aside className={collapsed ? 'sidebar is-collapsed' : 'sidebar'} id="app-sidebar">
      <header className="sidebar-header">
        <a className="brand" href="/" aria-label="케이원 대시보드">
          <img src={`${import.meta.env.BASE_URL}brand/k-one-logo.png`} alt="케이원" width="120" />
          <span>K-ONE MENUAL SYSTEM</span>
        </a>
        <button type="button" className="sidebar-toggle" onClick={onToggleCollapse}
          aria-label={collapsed ? '사이드바 펼치기' : '사이드바 접기'}
          aria-expanded={!collapsed} aria-controls="primary-sidebar-navigation"
          title={collapsed ? '사이드바 펼치기' : '사이드바 접기'}>
          <img src={`${import.meta.env.BASE_URL}icons/sidebar-toggle.svg`} alt="" />
        </button>
      </header>
      <hr className="separator" />
      <nav className="primary-nav" id="primary-sidebar-navigation" aria-label="주요 메뉴">
        {navigationItems.map((item) => (
          <a
            className="nav-link"
            href={item.href}
            aria-current={activePage === item.page ? 'page' : undefined}
            title={collapsed ? item.label : undefined}
            key={item.page}
          >
            <svg className="nav-link-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              {item.icon === 'dashboard' && <><rect x="3.5" y="3.5" width="7" height="7" rx="1.2" /><rect x="13.5" y="3.5" width="7" height="7" rx="1.2" /><rect x="3.5" y="13.5" width="7" height="7" rx="1.2" /><rect x="13.5" y="13.5" width="7" height="7" rx="1.2" /></>}
              {item.icon === 'consultations' && <><path d="M5 5.5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-7l-5 3v-3H5a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2Z" /><path d="M7.5 10h9M7.5 13h6" /></>}
              {item.icon === 'manuals' && <><path d="M4 5.5a2 2 0 0 1 2-2h5v16H6a2 2 0 0 0-2 2V5.5Z" /><path d="M20 5.5a2 2 0 0 0-2-2h-5v16h5a2 2 0 0 1 2 2V5.5Z" /><path d="M7 7.5h1.5M15.5 7.5H17" /></>}
              {item.icon === 'report' && <path d="M5 3h10l4 4v14H5zM14 3v5h5M8 17v-3m4 3v-7m4 7v-5" />}
              {item.icon === 'statistics' && <><path d="M4 19.5V12m5 7.5V5m5 14.5v-10m5 10V8" /><path d="M2.5 20.5h19" /></>}
            </svg>
            <span className="nav-link-label">{item.label}</span>
          </a>
        ))}
      </nav>
      <hr className="separator" />
      <section className="sidebar-account" aria-label="로그인 정보">
        {user ? (
          <div className="account-controls">
            <details className="activity-menu" name="sidebar-account-menu">
              <summary className={collapsed ? 'activity-trigger is-collapsed' : 'activity-trigger'} aria-label={`내 활동상태 변경 · ${activityLabel}`} title={collapsed ? activityLabel : undefined}>
                <span className="activity-dot" data-status={activityStatus} aria-hidden="true" />
                <span className="activity-label">{activityLabel}</span>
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
              <summary className={collapsed ? 'account-trigger is-collapsed' : 'account-trigger'} aria-label={`계정 메뉴 · ${user.name} · ${user.role ?? ''}`}>
                <span className="account-avatar" aria-hidden="true">{user.name?.slice(0, 1) ?? user.username?.slice(0, 1)}</span>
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
