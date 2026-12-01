/** 로그인 후 페이지에서 공유하는 기본 레이아웃입니다. */
import Sidebar from './Sidebar.jsx';

export default function AppLayout({ activePage, user = null, onLogout, children }) {
  return (
    <div className="app-shell">
      <Sidebar activePage={activePage} user={user} onLogout={onLogout} />
      <main className="main-panel">{children}</main>
    </div>
  );
}
