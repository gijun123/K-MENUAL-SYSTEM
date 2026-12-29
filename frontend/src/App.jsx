import { useEffect, useState } from 'react';
import AppLayout from './layout/AppLayout.jsx';
import AdminPage from './pages/AdminPage.jsx';
import ConsultationsPage from './pages/ConsultationsPage.jsx';
import DashboardPage from './pages/DashboardPage.jsx';
import ManualDetailPage from './pages/ManualDetailPage.jsx';
import ManualsPage from './pages/ManualsPage.jsx';
import MyPage from './pages/MyPage.jsx';
import AiReportPage from './pages/AiReportPage.jsx';
import StatisticsPage from './pages/StatisticsPage.jsx';
import './styles/layout.css';
import './App.css';
import './styles/dashboard.css';
import './styles/manual.css';
import './styles/mypage.css';
import './styles/dashboard-notices.css';
import './styles/sidebar.css';
import './styles/statistics.css';

const routes = {
    '/': { component: DashboardPage, activePage: 'dashboard' },
    '/consultations': { component: ConsultationsPage, activePage: 'consultations' },
    '/manuals': { component: ManualsPage, activePage: 'manuals' },
    '/mypage': { component: MyPage },
    '/ai-report': { component: AiReportPage, activePage: 'ai-report' },
    '/statistics': { component: StatisticsPage, activePage: 'statistics' },
    '/admin': { component: AdminPage, activePage: 'admin' },
};

function LoginForm({ csrf, busy, error, username, password, onUsernameChange, onPasswordChange, onSubmit }) {
    return (
        <main className="auth-page">
            <section className="auth-card">
                <h1>로그인</h1>
                <p className="intro">관리자가 발급한 계정으로 로그인하세요.</p>

                <form onSubmit={onSubmit}>
                    <label htmlFor="username">아이디</label>
                    <input
                        id="username"
                        name="username"
                        autoComplete="username"
                        value={username}
                        onChange={(event) => onUsernameChange(event.target.value)}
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
                        onChange={(event) => onPasswordChange(event.target.value)}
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

export default function App() {
    const [csrf, setCsrf] = useState(null);
    const [user, setUser] = useState(null);
    const [username, setUsername] = useState('');
    const [password, setPassword] = useState('');
    const [error, setError] = useState('');
    const [busy, setBusy] = useState(true);

    const pathname = window.location.pathname.replace(/\/+$/, '') || '/';

    async function loadCsrfToken() {
        const response = await fetch('/api/auth/csrf', {
            credentials: 'same-origin',
        });

        if (!response.ok) {
            throw new Error('보안 토큰을 가져오지 못했습니다.');
        }

        return response.json();
    }

    async function loadCurrentUser() {
        const response = await fetch('/api/auth/me', {
            credentials: 'same-origin',
        });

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
                if (mounted) {
                    setError('서버에 연결할 수 없습니다. 백엔드 실행 상태를 확인해주세요.');
                }
            })
            .finally(() => {
                if (mounted) setBusy(false);
            });

        return () => {
            mounted = false;
        };
    }, []);

    useEffect(() => {
        if (!busy && user && pathname === '/login') {
            window.location.replace('/');
        }
    }, [busy, pathname, user]);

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

            if (currentUser && pathname === '/login') {
                window.location.assign('/');
            }
        } catch {
            setError('로그인 요청에 실패했습니다. 잠시 후 다시 시도해주세요.');
        } finally {
            setBusy(false);
        }
    }

    async function handleLogout() {
        if (!csrf) return;

        const logoutErrorMessage = '로그아웃 요청에 실패했습니다. 다시 시도해주세요.';
        setBusy(true);
        setError('');

        try {
            const response = await fetch('/api/auth/logout', {
                method: 'POST',
                headers: { [csrf.headerName]: csrf.token },
                credentials: 'same-origin',
            });

            if (!response.ok) {
                setError(logoutErrorMessage);
                return;
            }

            setUser(null);
            window.location.assign('/login');
        } catch {
            setError(logoutErrorMessage);
        } finally {
            setBusy(false);
        }
    }

    if (busy && !csrf) {
        return (
            <main className="auth-page">
                <section className="auth-card">
                    <p className="status-message" role="status">연결 중...</p>
                    {error && <p className="error-message" role="alert">{error}</p>}
                </section>
            </main>
        );
    }

    if (!user) {
        return (
            <LoginForm
                csrf={csrf}
                busy={busy}
                error={error}
                username={username}
                password={password}
                onUsernameChange={setUsername}
                onPasswordChange={setPassword}
                onSubmit={handleLogin}
            />
        );
    }

    if (pathname === '/login') {
        return (
            <main className="auth-page">
                <p className="status-message" role="status">대시보드로 이동 중...</p>
            </main>
        );
    }

    const manualDetailMatch = pathname.match(/^\/manuals\/(\d+)$/);

    let pageContent;
    let activePage;

    if (manualDetailMatch) {
        activePage = 'manuals';
        pageContent = <ManualDetailPage manualId={Number(manualDetailMatch[1])} username={user.username} />;
    } else {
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
        activePage = route.activePage;
        pageContent = <Page username={user.username} role={user.role} />;
    }

    const sidebarUser = {
        ...user,
        name: user.name ?? user.username,
    };

    if (pathname === '/admin' && user.role !== 'ADMIN') {
        return (
            <AppLayout activePage="admin" user={sidebarUser} onLogout={handleLogout}>
                <section className="page-content">
                    <h1>접근 권한이 없습니다</h1>
                    <p>관리자 계정만 이 페이지를 열 수 있습니다.</p>
                </section>
            </AppLayout>
        );
    }

    if (pathname === '/mypage') {
        pageContent = <MyPage user={sidebarUser} csrf={csrf} />;
    }
    if (pathname === '/admin') {
        pageContent = <AdminPage username={user.username} csrf={csrf} />;
    }

    return (
        <AppLayout
            activePage={activePage}
            user={sidebarUser}
            onLogout={handleLogout}
        >
            {pageContent}
            {error && <p role="alert">{error}</p>}
        </AppLayout>
    );
}
