/** 상담 이력과 선택 항목을 Spring API와 연결합니다. */
async function request(path, options = {}) {
  const response = await fetch(path, {
    credentials: 'same-origin',
    ...options,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.message || body?.detail || `요청에 실패했습니다. (${response.status})`);
  }
  return response.status === 204 ? null : response.json();
}

async function writeJson(path, method, body, signal) {
  const csrf = await request('/api/auth/csrf', { signal });
  return request(path, {
    method,
    signal,
    headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
    body: JSON.stringify(body),
  });
}

export function getConsultations({ query = '', page = 1, size = 20 } = {}) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (query.trim()) params.set('q', query.trim());
  return request(`/api/consultations?${params.toString()}`);
}

export function getConsultation(id) {
  return request(`/api/consultations/${id}`);
}

export function getConsultationOptions(type) {
  return request(`/api/consultations/options?type=${encodeURIComponent(type)}`);
}

export function createConsultation(body) {
  return writeJson('/api/consultations', 'POST', body);
}

export function updateConsultation(id, body) {
  return writeJson(`/api/consultations/${id}`, 'PUT', body);
}

export function addConsultationOption(type, name) {
  return writeJson('/api/consultations/options', 'POST', { type, name });
}

export function searchRecommendations(query, signal, consultationPage) {
  return writeJson('/api/recommendations/search', 'POST', { query, consultationPage }, signal);
}

export function rateRecommendation(targetType, targetId, feedback) {
  const target = { targetType, targetId };
  return feedback
    ? writeJson('/api/recommendations/feedback', 'PUT', { ...target, feedback })
    : writeJson('/api/recommendations/feedback', 'DELETE', target);
}

// 추천 링크에서 상세 조회가 성공한 경우에만 기록하고 새로고침 시 중복 집계를 막습니다.
export async function recordRecommendedDetail(targetType, targetId) {
  const url = new URL(window.location.href);
  if (url.searchParams.get('from') !== 'recommendation') return;
  url.searchParams.delete('from');
  window.history.replaceState(window.history.state, '', url);
  await writeJson('/api/recommendations/views', 'POST', { targetType, targetId });
}
