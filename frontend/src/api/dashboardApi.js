/** 대시보드, 활동상태, 공지사항 API를 호출합니다. */
async function request(path, options) {
  const response = await fetch(path, { credentials: 'same-origin', ...options });
  if (!response.ok) throw new Error('요청을 처리하지 못했습니다.');
  return response.status === 204 ? null : response.json();
}

export function getDashboard(signal) {
  return request('/api/dashboard', { signal });
}

export function getTeamStatus(signal) {
  return request('/api/activity', { signal });
}

export function sendActivityHeartbeat(signal) {
  return request('/api/activity/heartbeat', { method: 'PUT', signal });
}

async function writeJson(path, method, body, signal) {
  const csrf = await request('/api/auth/csrf', { signal });
  return request(path, {
    method,
    headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
    body: JSON.stringify(body),
    signal,
  });
}

export function updateActivity(status, signal) {
  return writeJson('/api/activity/me', 'PUT', { status }, signal);
}

export function getNotices(signal) {
  return request('/api/notices', { signal });
}

export function getNoticePage(page, signal) {
  return request(`/api/notices/page?page=${page}`, { signal });
}

export function getNotice(id, signal) {
  return request(`/api/notices/${id}`, { signal });
}

export function saveNotice(id, body) {
  return id == null
    ? writeJson('/api/admin/notices', 'POST', body)
    : writeJson(`/api/admin/notices/${id}`, 'PUT', body);
}

export function deleteNotice(id) {
  return writeJson(`/api/admin/notices/${id}`, 'DELETE', {});
}
export const activityLabels = {
  ACTIVE: '활동 중',
  AWAY: '자리 비움',
  OFFLINE: '오프라인',
};
