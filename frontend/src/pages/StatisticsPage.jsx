/** 기간과 조건별 상담 통계를 조회하고 CSV로 내려받습니다. */
import { useEffect, useMemo, useState } from 'react';
import { downloadStatistics, getStatistics } from '../api/statisticsApi.js';
import '../styles/statistics.css';

const number = new Intl.NumberFormat('ko-KR');
const today = () => new Date().toLocaleDateString('sv-SE');
const shiftDate = (date, amount) => {
  const next = new Date(`${date}T12:00:00`);
  next.setDate(next.getDate() + amount);
  return next.toLocaleDateString('sv-SE');
};
const initialFilters = () => ({ from: shiftDate(today(), -29), to: today(), inquiryType: '', businessName: '', osName: '', schoolName: '', username: '' });

function StatCard({ title, items }) {
  const maximum = Math.max(...items.map((item) => item.count), 1);
  return (
    <section className="statistics-card">
      <h2>{title}</h2>
      {items.length ? (
        <ul className="statistics-bars">
          {items.map(({ label, count }) => (
            <li key={label}>
              <span className="statistics-bar-label" title={label}>{label}</span>
              <span className="statistics-bar-track" aria-hidden="true">
                <span style={{ width: `${(count / maximum) * 100}%` }} />
              </span>
              <strong>{number.format(count)}건</strong>
            </li>
          ))}
        </ul>
      ) : <p className="statistics-empty">표시할 데이터가 없습니다.</p>}
    </section>
  );
}

function DailyChart({ items }) {
  const width = 900;
  const height = 230;
  const left = 36;
  const right = width - 8;
  const top = 14;
  const bottom = height - 34;
  const maxValue = Math.max(...items.map((item) => item.count), 1);
  const step = Math.ceil(maxValue / 4);
  const maxAxis = step * 4;
  const points = items.map((item, index) => ({
    ...item,
    x: items.length < 2 ? width / 2 : left + (index / (items.length - 1)) * (right - left),
    y: bottom - (item.count / maxAxis) * (bottom - top),
  }));
  const labelStep = Math.max(1, Math.ceil(items.length / 7));
  return (
    <div className="statistics-chart-wrap">
      <svg className="statistics-chart" viewBox={`0 0 ${width} ${height}`} role="img"
        aria-label={`일자별 상담 건수 추이, ${items[0]?.label ?? ''}부터 ${items.at(-1)?.label ?? ''}까지`}>
        {[0, 1, 2, 3, 4].map((index) => {
          const count = maxAxis - index * step;
          const y = top + (index / 4) * (bottom - top);
          return <g key={index}><line x1={left} x2={right} y1={y} y2={y} />
            <text x={left - 8} y={y + 4} textAnchor="end">{number.format(count)}</text></g>;
        })}
        <polyline points={points.map(({ x, y }) => `${x},${y}`).join(' ')} />
        {points.map(({ x, y, label, count }, index) => (
          <g key={label}>
            <circle cx={x} cy={y} r="3.5" />
            {index % labelStep === 0 || index === points.length - 1 ? (
              <text className="statistics-date-label" x={x} y={height - 8}
                textAnchor={index === points.length - 1 ? 'end' : 'middle'}>{label.slice(5).replace('-', '/')}</text>
            ) : null}
            <title>{label} {number.format(count)}건</title>
          </g>
        ))}
      </svg>
    </div>
  );
}

export default function StatisticsPage({ role }) {
  const [filters, setFilters] = useState(initialFilters);
  const [applied, setApplied] = useState(initialFilters);
  const [data, setData] = useState(null);
  const [options, setOptions] = useState(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [downloading, setDownloading] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError('');
    getStatistics(applied, controller.signal)
      .then((result) => {
        if (controller.signal.aborted) return;
        setData(result);
        setOptions(result.filterOptions);
      })
      .catch((requestError) => {
        if (!controller.signal.aborted) setError(requestError.message);
      })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [applied]);

  const categories = useMemo(() => [
    { title: '문의 유형별', key: 'inquiryTypes' },
    { title: '사업명별', key: 'businesses' },
    { title: 'OS별', key: 'operatingSystems' },
    ...(role === 'ADMIN' ? [{ title: '담당자별', key: 'receivers' }] : []),
  ], [role]);

  function setDateRange(from, to = today()) {
    const next = { ...filters, from, to };
    setFilters(next);
    setApplied(next);
  }

  function handleSubmit(event) {
    event.preventDefault();
    setApplied({ ...filters, username: role === 'ADMIN' ? filters.username : '' });
  }

  async function handleDownload(format) {
    setDownloading(format);
    const exportFilters = { ...filters, username: role === 'ADMIN' ? filters.username : '' };
    setApplied(exportFilters);
    try {
      await downloadStatistics(exportFilters, format);
    } catch (downloadError) {
      setError(downloadError.message);
    } finally {
      setDownloading('');
    }
  }

  const optionLists = {
    inquiryType: options?.inquiryTypes ?? [],
    businessName: options?.businesses ?? [],
    osName: options?.operatingSystems ?? [],
    schoolName: options?.schools ?? [],
    username: options?.receivers ?? [],
  };
  const total = data?.total ?? 0;
  return (
    <section className="page-content statistics-page">
      <header className="page-header statistics-heading">
        <h1>통계</h1>
        <div className="statistics-download-actions">
          {['csv', 'xlsx'].map((format) => (
            <button key={format} className={`statistics-download-button${format === 'xlsx' ? ' is-primary' : ''}`}
              type="button" onClick={() => handleDownload(format)} disabled={loading || Boolean(downloading) || !data}
              aria-label={`${format.toUpperCase()} 다운로드`} title={`${format.toUpperCase()} 다운로드`}>
              <span>{downloading === format ? '준비 중…' : format.toUpperCase()}</span>
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path d="M12 3v11m0 0 5-5m-5 5-5-5M4 16v4h16v-4" />
              </svg>
            </button>
          ))}
        </div>
      </header>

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
                {optionLists[key].map((value) => <option key={value} value={value}>{value}</option>)}
              </select>
            </label>
          ))}
          <button className="primary-button" type="submit" disabled={loading}>조회</button>
        </div>
      </form>

      {error && <div className="statistics-error" role="alert">{error}
        <button type="button" onClick={() => setApplied({ ...applied })}>다시 시도</button>
      </div>}
      <div className="statistics-result-meta" aria-live="polite">
        <span>{data ? `${data.from} ~ ${data.to}` : '통계를 불러오는 중입니다.'}</span>
        <strong>{loading ? '조회 중…' : `전체 ${number.format(total)}건`}</strong>
      </div>
      <div className="statistics-summary">
        <article><span>상담 건수</span><strong>{number.format(total)}<small>건</small></strong></article>
        <article><span>조회 일수</span><strong>{number.format(data?.dailyCounts.length ?? 0)}<small>일</small></strong></article>
        <article><span>문의 유형 수</span><strong>{number.format(data?.inquiryTypes.length ?? 0)}<small>종</small></strong></article>
      </div>
      <section className="statistics-card statistics-daily-card">
        <h2>일자별 상담 건수</h2>
        {data?.dailyCounts.length ? <DailyChart items={data.dailyCounts} /> : <p className="statistics-empty">기간 내 상담 데이터가 없습니다.</p>}
      </section>
      <div className="statistics-breakdowns">
        {categories.map(({ title, key }) => <StatCard key={key} title={title} items={data?.[key] ?? []} />)}
      </div>
    </section>
  );
}
