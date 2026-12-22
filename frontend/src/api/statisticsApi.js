/** 통계 조회와 Excel 호환 CSV 다운로드를 담당합니다. */
const buildQuery = (filters) => new URLSearchParams(
  Object.entries(filters).filter(([, value]) => value),
).toString();

export async function getStatistics(filters, signal) {
  const response = await fetch(`/api/statistics?${buildQuery(filters)}`, {
    credentials: 'same-origin',
    signal,
  });
  if (!response.ok) throw new Error('통계를 불러오지 못했습니다. 조건을 확인하고 다시 시도해주세요.');
  return response.json();
}

export async function downloadStatistics(filters, format = 'csv') {
  const path = format === 'xlsx' ? '/api/statistics/export/xlsx' : '/api/statistics/export';
  const response = await fetch(`${path}?${buildQuery(filters)}`, {
    credentials: 'same-origin',
  });
  if (!response.ok) throw new Error('통계 파일을 내려받지 못했습니다. 다시 시도해주세요.');
  const blob = await response.blob();
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = `상담내역_${filters.from}_${filters.to}.${format}`;
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}
