/** 매뉴얼 조회와 파일 변경 요청을 Spring API로 보냅니다. */
async function request(url, options) {
  const response = await fetch(url, options);
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    if (response.status === 413 || /maximum upload size exceeded/i.test(body?.detail || body?.message || '')) {
      throw new Error('PDF 용량이 제한을 초과했습니다. 30MB 이하 파일을 선택해 주세요.');
    }
    throw new Error(body?.detail || body?.message || `요청에 실패했습니다. (${response.status})`);
  }
  if (response.status === 204) return null;
  return response.json();
}

export function getManualCapabilities() {
  return request('/api/manuals/capabilities');
}

export function getManuals(query = '') {
  const search = new URLSearchParams();
  if (query.trim()) search.set('q', query.trim());
  const suffix = search.size ? `?${search.toString()}` : '';
  return request(`/api/manuals${suffix}`);
}

export function getManualPage(query = '', page = 1) {
  const search = new URLSearchParams({ page: String(page) });
  if (query.trim()) search.set('q', query.trim());
  return request(`/api/manuals/page?${search.toString()}`);
}

export function searchManualPages(query, page = 1) {
  const search = new URLSearchParams({ q: query.trim(), page: String(page) });
  return request(`/api/manuals/search?${search.toString()}`);
}

export function getManual(manualId) {
  return request(`/api/manuals/${manualId}`);
}

async function writeManual(url, method, body) {
  const csrf = await request('/api/auth/csrf');
  return request(url, { method, body, headers: { [csrf.headerName]: csrf.token } });
}

export function createManual(title, file) {
  const formData = new FormData();
  formData.append('title', title);
  formData.append('file', file);
  return writeManual('/api/manuals', 'POST', formData);
}

export function addManualVersion(manualId, file) {
  const formData = new FormData();
  formData.append('file', file);
  return writeManual(`/api/manuals/${manualId}/versions`, 'POST', formData);
}

export function deleteManual(manualId) {
  return writeManual(`/api/manuals/${manualId}`, 'DELETE');
}

export function mergeManualVersion(manualId, source) {
  const query = new URLSearchParams({ sourceManualId: source.id, sourceVersionId: source.latestVersionId });
  return writeManual(`/api/manuals/${manualId}/versions/merge?${query}`, 'POST');
}
