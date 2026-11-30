/** 매뉴얼 조회와 파일 변경 요청을 Spring API로 보냅니다. */
async function request(url, options) {
  const response = await fetch(url, options);
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.message || `요청에 실패했습니다. (${response.status})`);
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

export function getManual(manualId) {
  return request(`/api/manuals/${manualId}`);
}

export function createManual(title, file) {
  const formData = new FormData();
  formData.append('title', title);
  formData.append('file', file);
  return request('/api/manuals', { method: 'POST', body: formData });
}

export function addManualVersion(manualId, file) {
  const formData = new FormData();
  formData.append('file', file);
  return request(`/api/manuals/${manualId}/versions`, { method: 'POST', body: formData });
}

export function deleteManual(manualId) {
  return request(`/api/manuals/${manualId}`, { method: 'DELETE' });
}
