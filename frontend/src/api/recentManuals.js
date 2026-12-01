/** 로그인 계정별로 이 탭에서 최근 연 매뉴얼 ID를 보관합니다. */
const storageKey = (username) => `recent-manuals:${username}`;
const recentLimit = 5;

export function readRecentManualIds(username) {
  if (!username) return [];
  try {
    const ids = JSON.parse(sessionStorage.getItem(storageKey(username)) ?? '[]');
    return Array.isArray(ids) ? ids.filter(Number.isSafeInteger).slice(0, recentLimit) : [];
  } catch {
    return [];
  }
}

export function rememberManual(username, manualId) {
  if (!username) return;
  const ids = [manualId, ...readRecentManualIds(username).filter((id) => id !== manualId)];
  try {
    sessionStorage.setItem(storageKey(username), JSON.stringify(ids.slice(0, recentLimit)));
  } catch {
    // 브라우저 저장 공간을 쓸 수 없어도 매뉴얼 열람은 계속합니다.
  }
}
