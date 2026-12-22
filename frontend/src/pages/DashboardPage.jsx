/** 상담 현황, 최근 자료, 팀 활동 상태를 대시보드에 표시합니다. */
import { useContext, useEffect, useState } from 'react';
import { activityLabels, getDashboard } from '../api/dashboardApi.js';
import { getManuals } from '../api/manualApi.js';
import { getMyConsultations } from '../api/myPageApi.js';
import { readRecentManualIds } from '../api/recentManuals.js';
import { TeamActivityContext } from '../layout/AppLayout.jsx';
import DashboardNotices from './DashboardNotices.jsx';

const empty = '데이터 없음';
const number = new Intl.NumberFormat('ko-KR');
const axisNumber = new Intl.NumberFormat('ko-KR', { notation: 'compact' });

function Panel({ title, href, actions, children, className = '' }) {
  return (
    <section className={`dashboard-panel ${className}`.trim()}>
      <header>
        <h2>{title}</h2>
        {href && (
          <a className="dashboard-panel-more" href={href} aria-label={`${title} 전체 보기`} title="전체 보기">
            <svg aria-hidden="true" viewBox="0 0 20 20" fill="none">
              <path d="M3.5 10h12m-5-5 5 5-5 5" />
            </svg>
          </a>
        )}
        {actions}
      </header>
      {children}
    </section>
  );
}

function LoadError({ onRetry }) {
  return (
    <div className="dashboard-error" role="alert">
      데이터를 불러오지 못했습니다. <button type="button" onClick={onRetry}>다시 시도</button>
    </div>
  );
}

function TrendChart({ trend, hourly = false }) {
  const [hovered, setHovered] = useState(null);
  const [focused, setFocused] = useState(null);
  const maximum = Math.max(...trend.map(({ count }) => count ?? 0), 1);
  const tickStep = Math.ceil(maximum / 4);
  const ticks = Array.from({ length: 5 }, (_, index) => index * tickStep);
  const chartWidth = 760;
  const chartHeight = 144;
  const plotTop = 26;
  const plotBottom = 136;
  const plotY = (count) => plotBottom - (count / (tickStep * 4)) * (plotBottom - plotTop);
  const columns = Math.max(trend.length, 5);
  const coordinates = trend.map(({ count, hour, day }, index) => ({
    label: hourly ? `${String(hour).padStart(2, '0')}시` : day.slice(5).replace('-', '/'),
    count,
    x: ((index + 0.5) / columns) * chartWidth,
    y: count == null ? null : plotY(count),
  }));
  const recordedCoordinates = coordinates.filter(({ y }) => y != null);
  const activePoint = recordedCoordinates.find(({ label }) => label === (hovered ?? focused));
  return (
    <div className="dashboard-chart-scroll" role={columns > 11 ? 'region' : undefined}
      tabIndex={columns > 11 ? 0 : undefined}
      aria-label={columns > 11 ? '상담 추이 그래프 가로 스크롤 영역' : undefined}>
      <figure className="dashboard-trend" style={{ minWidth: columns > 11 ? columns * 36 + 48 : undefined }}>
        <div className="dashboard-trend-plot">
          <div className="dashboard-trend-axis" aria-hidden="true">
            <span style={{ top: '6%' }}>건수</span>
            {ticks.map((value) => (
              <span key={value} style={{ top: `${(plotY(value) / chartHeight) * 100}%` }}>{axisNumber.format(value)}</span>
            ))}
          </div>
          <svg viewBox={`0 0 ${chartWidth} ${chartHeight}`} preserveAspectRatio="none"
            role="group" aria-label="상담 건수 그래프">
            <g aria-hidden="true">
              {ticks.map((value) => (
                <line key={value} x1="0" x2={chartWidth} y1={plotY(value)} y2={plotY(value)} className="dashboard-gridlines" />
              ))}
              <line x1="0" x2="0" y1={plotTop} y2={plotBottom} className="dashboard-gridlines" />
              <polyline points={recordedCoordinates.map(({ x, y }) => `${x},${y}`).join(' ')} />
            </g>
            {recordedCoordinates.map(({ x, y, label, count }) => (
              <g key={label} className="dashboard-trend-point" tabIndex={0} role="img"
                aria-label={`${label} ${number.format(count)}건`}
                onPointerEnter={() => setHovered(label)} onPointerLeave={() => setHovered(null)}
                onFocus={() => setFocused(label)} onBlur={() => setFocused(null)}
                onKeyDown={(event) => {
                  if (event.key === 'Escape') {
                    setHovered(null);
                    setFocused(null);
                  }
                }}>
                <circle className="dashboard-trend-hit" cx={x} cy={y} r="10" />
                <circle className="dashboard-trend-dot" cx={x} cy={y} r="0.25"
                  data-active={activePoint?.label === label} />
              </g>
            ))}
          </svg>
          {activePoint && (
            <span className="dashboard-trend-tooltip" data-below={activePoint.y < plotTop + 20} aria-hidden="true" style={{
              left: `clamp(3rem, ${(activePoint.x / chartWidth) * 100}%, calc(100% - 3rem))`,
              top: `${(activePoint.y / chartHeight) * 100}%`,
            }}>
              {activePoint.label} · {number.format(activePoint.count)}건
            </span>
          )}
        </div>
        <figcaption className={hourly ? 'dashboard-hour-labels' : columns <= 7 ? 'dashboard-week-labels' : undefined}
          style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}>
          {coordinates.map(({ label }) => (
            <span key={label}>
              <span>{label}</span>
              {!hourly && columns <= 7 && (
                <span className="dashboard-week-day" aria-hidden="true">{label.slice(-2)}</span>
              )}
            </span>
          ))}
        </figcaption>
      </figure>
    </div>
  );
}

function MyRecentConsultations() {
  const [items, setItems] = useState(null);
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getMyConsultations(1, controller.signal)
      .then(({ items }) => { if (!controller.signal.aborted) setItems(items.slice(0, 5)); })
      .catch(() => { if (!controller.signal.aborted) setFailed(true); });
    return () => controller.abort();
  }, [attempt]);

  return (
    <Panel title="내가 등록한 상담" href="/mypage" className="dashboard-my-consultations">
      {failed ? <LoadError onRetry={() => { setFailed(false); setAttempt((value) => value + 1); }} /> : items?.length ? (
        <ul className="dashboard-list dashboard-consultation-list">
          {items.map(({ id, schoolName, inquiryType }) => (
            <li key={id}>
              <a className="dashboard-consultation-row is-mine" href={`/consultations?id=${id}`}>
                <span className="dashboard-consultation-school" title={schoolName}>{schoolName || '학교명 없음'}</span>
                <span className="dashboard-consultation-type" title={inquiryType || '문의 유형 없음'}>
                  {inquiryType || '—'}
                </span>
              </a>
            </li>
          ))}
        </ul>
      ) : <p className="dashboard-placeholder">{items ? '등록한 상담이 없습니다.' : '불러오는 중…'}</p>}
    </Panel>
  );
}

function DashboardContent({ data, loading, activity, canManageNotices, recentManuals, manualError, onManualRetry }) {
  const [period, setPeriod] = useState('weekly');
  const {
    today, todayCount, monthCount, inquiryTypes = [], hourlyTrend = [], weeklyTrend = [], monthlyTrend = [],
    recentConsultations = [],
  } = data ?? {};
  const dailyTrend = period === 'weekly' ? weeklyTrend : monthlyTrend;
  const placeholder = loading ? '불러오는 중…' : empty;
  const highest = inquiryTypes[0]?.count;
  const metrics = [
    { label: '오늘 상담 건수', count: todayCount, primary: true },
    { label: today ? `${Number(today.slice(5, 7))}월 상담 건수` : '이번 달 상담 건수', count: monthCount },
  ];

  return (
    <>
      <div className="dashboard-summary">
        <dl className="dashboard-metrics">
          {metrics.map(({ label, count, primary }) => (
            <div key={label} className={primary ? 'dashboard-metric-primary' : undefined}>
              <dt>{label}</dt>
              {count ? (
                <dd>{number.format(count)}<span className="dashboard-metric-unit">건</span></dd>
              ) : <dd className="dashboard-metric-empty">{placeholder}</dd>}
            </div>
          ))}
        </dl>
        {activity}
        <Panel title="문의 유형별 상담 건수">
          {inquiryTypes.length ? (
            <ul className="dashboard-bars">
              {inquiryTypes.slice(0, 5).map(({ label, count }) => (
                <li key={label}>
                  <span>{label}</span>
                  <span className="dashboard-bar-track" aria-hidden="true">
                    <span className="dashboard-bar-fill" style={{ width: `${(count / highest) * 100}%` }} />
                  </span>
                  <strong>{number.format(count)}건</strong>
                </li>
              ))}
            </ul>
          ) : <p className="dashboard-placeholder">{placeholder}</p>}
        </Panel>
      </div>
      <div className="dashboard-grid">
        <Panel title="최근 상담 이력" href="/consultations">
          {recentConsultations.length ? (
            <ul className="dashboard-list dashboard-consultation-list">
              {recentConsultations.slice(0, 5).map(({ id, schoolName, inquiryType, username, createdAt }) => (
                <li key={id}>
                  <a className="dashboard-consultation-row" href={`/consultations?id=${id}`}>
                    <span className="dashboard-consultation-school" title={schoolName}>{schoolName || '학교명 없음'}</span>
                    <span className="dashboard-consultation-type" title={inquiryType || '문의 유형 없음'}>
                      {inquiryType || '—'}
                    </span>
                    <small className="dashboard-row-author" title={username}>{username}</small>
                    {createdAt ? (
                      <time dateTime={createdAt} title={createdAt.slice(0, 16).replace('T', ' ')}>
                        {createdAt.slice(5, 16).replace('T', ' ')}
                      </time>
                    ) : <small>시각 없음</small>}
                  </a>
                </li>
              ))}
            </ul>
          ) : <p className="dashboard-placeholder">{placeholder}</p>}
        </Panel>
        <Panel title="최근 조회 매뉴얼" href="/manuals">
          {manualError ? <LoadError onRetry={onManualRetry} /> : recentManuals?.length ? (
            <ul className="dashboard-list dashboard-manual-list">
              {recentManuals.map(({ id, title, latestVersionNumber }) => (
                <li key={id}>
                  <a className="dashboard-manual-row" href={`/manuals/${id}`} title={title}>
                    <span className="dashboard-row-title">{title}</span>
                    {latestVersionNumber != null && <small>V{latestVersionNumber}</small>}
                  </a>
                </li>
              ))}
            </ul>
          ) : <p className="dashboard-placeholder">{recentManuals ? empty : '불러오는 중…'}</p>}
        </Panel>
        <MyRecentConsultations />
        <DashboardNotices canManage={canManageNotices} />
      </div>
      <div className="dashboard-charts">
        <Panel title="시간대별 상담 건수 추이" href="/statistics">
          {hourlyTrend.length ? <TrendChart trend={hourlyTrend} hourly /> : <p className="dashboard-placeholder">{placeholder}</p>}
        </Panel>
        <Panel title="일자별 상담 건수 추이" href="/statistics" actions={(
          <div className="dashboard-period-switch" role="group" aria-label="상담 추이 조회 기간">
            <button type="button" aria-pressed={period === 'weekly'} onClick={() => setPeriod('weekly')}>일주일</button>
            <button type="button" aria-pressed={period === 'monthly'} onClick={() => setPeriod('monthly')}>이번 달</button>
          </div>
        )}>
          {dailyTrend.length ? <TrendChart key={period} trend={dailyTrend} /> : <p className="dashboard-placeholder">{placeholder}</p>}
        </Panel>
      </div>
    </>
  );
}

function ActivityMembers({ members }) {
  return (
    <ul className="dashboard-team" tabIndex={members.length > 3 ? 0 : undefined} aria-label="팀원 활동상태 목록">
      {members.map(({ username, status }) => (
        <li key={username}>
          <strong title={username}>{username}</strong>
          <span className="dashboard-member-status">
            <span className="activity-dot" data-status={status} aria-hidden="true" />{activityLabels[status]}
          </span>
        </li>
      ))}
    </ul>
  );
}

export default function DashboardPage({ username, role }) {
  const [data, setData] = useState(null);
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [recentManuals, setRecentManuals] = useState(null);
  const [manualError, setManualError] = useState(false);
  const [manualAttempt, setManualAttempt] = useState(0);
  const { team, teamError, reloadTeam } = useContext(TeamActivityContext);

  useEffect(() => {
    const controller = new AbortController();
    getDashboard(controller.signal).then((result) => {
      if (!controller.signal.aborted) setData(result);
    }).catch(() => {
      if (!controller.signal.aborted) setFailed(true);
    });
    return () => controller.abort();
  }, [attempt]);

  useEffect(() => {
    const ids = readRecentManualIds(username);
    if (!ids.length) {
      setRecentManuals([]);
      return;
    }
    let current = true;
    getManuals().then((manuals) => {
      if (!current) return;
      const available = new Map(manuals.map((manual) => [manual.id, manual]));
      setRecentManuals(ids.map((id) => available.get(id)).filter(Boolean));
    }).catch(() => {
      if (current) setManualError(true);
    });
    return () => { current = false; };
  }, [username, manualAttempt]);

  function retry() {
    setFailed(false);
    setAttempt((value) => value + 1);
  }

  const activity = (
    <Panel title="활동상태">
      {teamError && <LoadError onRetry={reloadTeam} />}
      {team?.length > 0 ? (
        <ActivityMembers members={team} />
      ) : (
        <p className="dashboard-placeholder" role="status">{team || teamError ? empty : '불러오는 중…'}</p>
      )}
    </Panel>
  );

  return (
    <div className="page-content dashboard">
      <header className="dashboard-heading">
        <h1>대시보드</h1>
      </header>
      {failed && <LoadError onRetry={retry} />}
      <DashboardContent data={data} loading={!data && !failed} activity={activity} canManageNotices={role === 'ADMIN'}
        recentManuals={recentManuals} manualError={manualError}
        onManualRetry={() => { setManualError(false); setManualAttempt((value) => value + 1); }} />
    </div>
  );
}
