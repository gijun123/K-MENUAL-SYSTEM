/** 좌측 공통 네비게이션이며 담당자는 권현재입니다. */
const navigationItems = [
  { href: '/', label: '대시보드', page: 'dashboard' },
  { href: '/consultations', label: '상담 이력', page: 'consultations' },
  { href: '/manuals', label: '매뉴얼', page: 'manuals' },
];

export default function Sidebar({ activePage, user = null, onLogout }) {
  const handleLogout = () => {
    if (onLogout) {
      onLogout();
      return;
    }

    window.location.assign('/login');
  };

  return (
    <aside className="sidebar">
      <header className="sidebar-header">
        <a className="brand" href="/">K-ONE MANUAL SYSTEM</a>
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
          <details className="account-menu">
            <summary className="account-trigger">
              <strong>{user.name}</strong>
              {user.role && <span>{user.role}</span>}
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
        ) : (
          <a className="login-link" href="/login">로그인</a>
        )}
      </section>
    </aside>
  );
}
