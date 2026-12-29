/** 통계와 DB 보고서의 기간·필터·담당자 선택을 공유합니다. */
export const today = () => new Date().toLocaleDateString('sv-SE');
const shiftDate = (date, amount) => {
  const next = new Date(`${date}T12:00:00`);
  next.setDate(next.getDate() + amount);
  return next.toLocaleDateString('sv-SE');
};
export const initialFilters = () => ({ from: shiftDate(today(), -29), to: today(), inquiryType: '', businessName: '', osName: '', schoolName: '', username: '' });

export function StatisticsFilters({
  filters, setFilters, role, options, setDateRange, handleSubmit, loading, buttonText = '조회',
}) {
  const optionLists = {
    inquiryType: options?.inquiryTypes ?? [],
    businessName: options?.businesses ?? [],
    osName: options?.operatingSystems ?? [],
    schoolName: options?.schools ?? [],
    username: options?.receivers ?? [],
  };
  return (
    <form className="statistics-filters" onSubmit={handleSubmit}>
      <div className="statistics-filter-row">
        <label>시작일<input type="date" value={filters.from} max={filters.to}
          onChange={(event) => setFilters((current) => ({ ...current, from: event.target.value }))} /></label>
        <label>종료일<input type="date" value={filters.to} min={filters.from} max={today()}
          onChange={(event) => setFilters((current) => ({ ...current, to: event.target.value }))} /></label>
        <div className="statistics-presets" role="group" aria-label="기간 빠른 선택">
          <button type="button" onClick={() => setDateRange(shiftDate(today(), -6))}>최근 7일</button>
          <button type="button" onClick={() => setDateRange(shiftDate(today(), -29))}>최근 30일</button>
          <button type="button" onClick={() => setDateRange(`${today().slice(0, 8)}01`)}>이번 달</button>
        </div>
      </div>
      <div className="statistics-filter-row statistics-filter-selects">
        {[
          ['inquiryType', '문의 유형'], ['businessName', '사업명'], ['osName', 'OS'], ['schoolName', '학교명'],
          ...(role === 'ADMIN' ? [['username', '담당자']] : []),
        ].map(([key, label]) => (
          <label key={key}>{label}
            <select value={filters[key]} onChange={(event) => setFilters((current) => ({ ...current, [key]: event.target.value }))}>
              <option value="">전체</option>
              {filters[key] && !optionLists[key].includes(filters[key]) && (
                <option value={filters[key]}>{filters[key]} (선택됨)</option>
              )}
              {optionLists[key].map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
          </label>
        ))}
        <button className="primary-button" type="submit" disabled={loading}>{buttonText}</button>
      </div>
    </form>
  );
}
