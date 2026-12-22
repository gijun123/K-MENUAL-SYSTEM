/** 로그인 후 페이지에서 공유하는 기본 레이아웃입니다. */
import { createContext, useEffect, useRef, useState } from 'react';
import { getTeamStatus, sendActivityHeartbeat, updateActivity } from '../api/dashboardApi.js';
import Sidebar from './Sidebar.jsx';

export const TeamActivityContext = createContext(null);

export default function AppLayout({ activePage, user = null, onLogout, children }) {
  const [isSidebarCollapsed, setIsSidebarCollapsed] = useState(() => {
    try {
      return window.localStorage.getItem('kmanual.sidebar-collapsed') === 'true';
    } catch {
      return false;
    }
  });
  const [team, setTeam] = useState(null);
  const [teamError, setTeamError] = useState(false);
  const [revision, setRevision] = useState(0);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(false);
  const [updatedStatus, setUpdatedStatus] = useState(null);
  const updating = useRef(false);
  const readVersion = useRef(0);
  const username = user?.username;

  useEffect(() => {
    if (!username) return;
    const controller = new AbortController();
    async function refresh() {
      if (updating.current) return;
      const version = ++readVersion.current;
      try {
        const members = await getTeamStatus(controller.signal);
        if (controller.signal.aborted || version !== readVersion.current) return;
        setTeam(members);
        setTeamError(false);
      } catch {
        if (!controller.signal.aborted && version === readVersion.current) setTeamError(true);
      }
    }
    refresh();
    const interval = window.setInterval(refresh, 30000);
    return () => {
      controller.abort();
      if (interval !== null) window.clearInterval(interval);
    };
  }, [revision, username]);

  useEffect(() => {
    if (!username) return;
    const controller = new AbortController();
    let heartbeatPending = false;
    async function heartbeat() {
      if (heartbeatPending || controller.signal.aborted) return;
      heartbeatPending = true;
      try {
        await sendActivityHeartbeat(controller.signal);
      } catch {
        // 세션이 만료되면 다음 인증 요청에서 로그인 화면으로 안내합니다.
      } finally {
        heartbeatPending = false;
      }
    }
    function heartbeatWhenVisible() {
      if (document.visibilityState === 'visible') heartbeat();
    }
    heartbeat();
    const interval = window.setInterval(heartbeat, 30000);
    document.addEventListener('visibilitychange', heartbeatWhenVisible);
    window.addEventListener('focus', heartbeat);
    window.addEventListener('pageshow', heartbeat);
    return () => {
      controller.abort();
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', heartbeatWhenVisible);
      window.removeEventListener('focus', heartbeat);
      window.removeEventListener('pageshow', heartbeat);
    };
  }, [username]);

  async function selectStatus(status) {
    if (updating.current) return;
    updating.current = true;
    // 저장 전에 시작된 조회가 새 상태를 덮어쓰지 않게 합니다.
    readVersion.current++;
    setSaving(true);
    setSaveError(false);
    try {
      await updateActivity(status);
      setUpdatedStatus({ username, status });
      setTeam((members) => members?.map((member) => (
        member.username === username ? { ...member, status } : member
      )) ?? null);
    } catch {
      setSaveError(true);
    } finally {
      updating.current = false;
      setSaving(false);
      setRevision((value) => value + 1);
    }
  }

  const ownStatus = team?.find((member) => member.username === username)?.status
    ?? (updatedStatus?.username === username ? updatedStatus?.status : user?.activityStatus);
  const reloadTeam = () => setRevision((value) => value + 1);

  function toggleSidebar() {
    setIsSidebarCollapsed((collapsed) => {
      const nextCollapsed = !collapsed;
      try {
        window.localStorage.setItem('kmanual.sidebar-collapsed', String(nextCollapsed));
      } catch {
        // 저장소를 사용할 수 없어도 현재 화면에서는 접기 상태를 적용합니다.
      }
      return nextCollapsed;
    });
  }

  return (
    <TeamActivityContext.Provider value={{ team, teamError, reloadTeam }}>
      <div className={isSidebarCollapsed ? 'app-shell is-sidebar-collapsed' : 'app-shell'}>
        <Sidebar activePage={activePage} user={user} onLogout={onLogout}
          activityStatus={ownStatus} onActivityChange={selectStatus} activitySaving={saving}
          activityError={saveError} collapsed={isSidebarCollapsed} onToggleCollapse={toggleSidebar} />
        <main className="main-panel">{children}</main>
      </div>
    </TeamActivityContext.Provider>
  );
}
