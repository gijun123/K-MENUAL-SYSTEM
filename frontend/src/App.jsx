/** 경로와 페이지를 연결하며, 이 파일의 통합 담당은 권현재입니다. */
import AppLayout from './layout/AppLayout.jsx';
import AdminPage from './pages/AdminPage.jsx';
import ConsultationsPage from './pages/ConsultationsPage.jsx';
import DashboardPage from './pages/DashboardPage.jsx';
import LoginPage from './pages/LoginPage.jsx';
import ManualDetailPage from './pages/ManualDetailPage.jsx';
import ManualsPage from './pages/ManualsPage.jsx';
import MyPage from './pages/MyPage.jsx';
import './styles/layout.css';

const routes = {
  '/': { component: DashboardPage, activePage: 'dashboard' },
  '/login': { component: LoginPage, public: true },
  '/consultations': { component: ConsultationsPage, activePage: 'consultations' },
  '/manuals': { component: ManualsPage, activePage: 'manuals' },
  '/mypage': { component: MyPage },
  '/admin': { component: AdminPage },
};

export default function App() {
  const pathname = window.location.pathname.replace(/\/+$/, '') || '/';
  const manualDetailMatch = pathname.match(/^\/manuals\/(\d+)$/);
  if (manualDetailMatch) {
    return (
      <AppLayout activePage="manuals">
        <ManualDetailPage manualId={Number(manualDetailMatch[1])} />
      </AppLayout>
    );
  }

  const route = routes[pathname];

  if (!route) {
    return (
      <main className="page-content">
        <h1>페이지를 찾을 수 없습니다.</h1>
        <a href="/">대시보드로 이동</a>
      </main>
    );
  }

  const Page = route.component;
  const pageContent = <Page />;

  if (route.public) return pageContent;

  return <AppLayout activePage={route.activePage}>{pageContent}</AppLayout>;
}
