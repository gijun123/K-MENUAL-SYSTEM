/** 마이페이지의 상담 이력 조회와 비밀번호 변경 요청을 담당합니다. */
async function request(url, options) {
  const response = await fetch(url, options);
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.detail || body?.message || `요청에 실패했습니다. (${response.status})`);
  }
  if (response.status === 204) return null;
  return response.json();
}

export function getMyConsultations(page, signal) {
  return request(`/api/consultations/mine?page=${page}`, { credentials: 'same-origin', signal });
}

export function changeMyPassword(currentPassword, newPassword, csrf) {
  return request('/api/auth/password', {
    method: 'PUT',
    headers: {
      'Content-Type': 'application/json',
      [csrf.headerName]: csrf.token,
    },
    credentials: 'same-origin',
    body: JSON.stringify({ currentPassword, newPassword }),
  });
}
