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

async function writeJson(path, method, body) {
  const csrf = await request('/api/auth/csrf');
  return request(path, {
    method,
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
