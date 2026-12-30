/** 상담 DB와 선택한 파일로 보고서를 자동 생성하고 초안 편집을 관리합니다. */
import { useEffect, useMemo, useRef, useState } from 'react';
import '../styles/aiReport.css';

/** 페이지의 기본 분석 기간을 브라우저 날짜로 지정합니다. */
function initialReportPeriod() {
  const end = new Date();
  const start = new Date(end);
  start.setDate(start.getDate() - 29);
  return { from: start.toLocaleDateString('sv-SE'), to: end.toLocaleDateString('sv-SE') };
}

/** 세션과 CSRF 토큰을 사용해 보고서 조회·파일 분석·Word 출력을 요청합니다. */
const endpoint = '/api/statistics/report';

async function request(url, options = {}) {
  const response = await fetch(url, { credentials: 'same-origin', ...options });
  if (!response.ok) {
    const reason = await response.json().catch(() => null);
    throw new Error(reason?.message || reason?.detail || '요청에 실패했습니다. 로그인 상태와 입력 조건을 확인하세요.');
  }
  return response;
}

async function post(path, body, signal) {
  const csrf = await (await request('/api/auth/csrf', { signal })).json();
  const headers = { [csrf.headerName]: csrf.token };
  if (typeof body === 'string') headers['Content-Type'] = 'application/json';
  return request(endpoint + path, { method: 'POST', signal, headers, body });
}

async function databaseReport(filters, signal, includeSchools = true) {
  const query = new URLSearchParams(Object.entries(filters).filter(([, value]) => value));
  query.set('includeSchools', String(includeSchools));
  return (await request(endpoint + '?' + query, { signal })).json();
}

async function uploadReport(file, sheet, period, signal, includeSchools = true) {
  const body = new FormData();
  body.append('file', file);
  body.append('includeSchools', String(includeSchools));
  if (sheet) body.append('sheet', sheet);
  if (period?.from) body.append('from', period.from);
  if (period?.to) body.append('to', period.to);
  const result = await (await post(period ? '/file' : '/sheets', body, signal)).json();
  return result;
}

async function downloadWord(selection, preview) {
  const charts = await captureReportCharts(preview);
  const response = await post('/word/preview', JSON.stringify({ ...selection, charts }));
  const link = document.createElement('a');
  link.href = URL.createObjectURL(await response.blob());
  link.download = '상담통계보고서.docx';
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}

async function saveReportFeedback(token, excludedIds, addedIds) {
  await post('/feedback', JSON.stringify({ token, excludedIds, addedIds }));
}

/** 현재 보고서의 SVG 그래프를 Word에 넣을 PNG로 변환합니다. */
async function captureReportCharts(container) {
  if (!container) throw new Error('보고서 미리보기를 찾지 못했습니다.');
  // 캡처 중 조건이 바뀌어도 클릭 시점의 그래프와 본문을 함께 사용합니다.
  const figures = [...container.querySelectorAll('figure[data-chart-key]')].map(figure => {
    const svg = figure.querySelector('svg');
    if (!svg) throw new Error('보고서 그래프를 읽지 못했습니다.');
    const { width, height } = svg.viewBox.baseVal;
    if (!width || !height) throw new Error('보고서 그래프 크기를 확인해 주세요.');
    const clone = svg.cloneNode(true);
    clone.setAttribute('xmlns', 'http://www.w3.org/2000/svg');
    clone.setAttribute('width', width);
    clone.setAttribute('height', height);
    const style = document.createElementNS('http://www.w3.org/2000/svg', 'style');
    style.textContent = '.trend-grid{stroke:#e5eaed;stroke-width:1}.trend-line{fill:none;stroke:#315b73;stroke-width:3;stroke-linecap:round;stroke-linejoin:round}.trend-point{fill:#527f98;stroke:#fff;stroke-width:2}.trend-axis{fill:#647985;font-family:Arial,sans-serif;font-size:11px}.bar-mark{fill:#527f98}.daily-chart .bar-mark{fill:#6d9680}.comparison-previous{fill:#9aacb5}.comparison-current{fill:#527f98}.axis-break{fill:none;stroke:#fff;stroke-width:2.5}';
    clone.insertBefore(style, clone.firstChild);
    return { key: figure.dataset.chartKey, width, height, svg: new XMLSerializer().serializeToString(clone) };
  });
  const charts = {};
  for (const figure of figures) {
    const url = URL.createObjectURL(new Blob([figure.svg], { type: 'image/svg+xml;charset=utf-8' }));
    try {
      const image = new Image();
      image.src = url;
      await image.decode();
      const canvas = document.createElement('canvas');
      canvas.width = Math.round(figure.width * 2);
      canvas.height = Math.round(figure.height * 2);
      const context = canvas.getContext('2d');
      if (!context) throw new Error('보고서 그래프를 만들지 못했습니다.');
      context.fillStyle = '#ffffff';
      context.fillRect(0, 0, canvas.width, canvas.height);
      context.drawImage(image, 0, 0, canvas.width, canvas.height);
      charts[figure.key] = canvas.toDataURL('image/png').split(',')[1];
    } finally {
      URL.revokeObjectURL(url);
    }
  }
  return charts;
}

/** 사용자가 선택한 요약을 현재 미리보기 본문에 반영합니다. */
function insertSummary(report, selected) {
  if (!selected.length) return report;
  const section = ['## AI 분석', ...selected.map(item => `[[ai]] ${item.text}`), ''].join('\n');
  return report.replace(/^## /m, () => section + '\n## ');
}

/** 보고서의 표와 선정된 그래프를 미리보기로 변환합니다. */
function renderMarkdown(text, charts = new Map(), summaryIndexes = null, excludedIndexes = []) {
  const safe = text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  const lines = safe.split('\n');
  const inline = (line) => line.replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>');
  const blocks = [];
  let dailyAppendixOpen = false;
  let summaryIndex = 0;
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    const chart = line.match(/^\[\[chart:([a-z0-9-]+)\]\]$/);
    if (chart) {
      if (charts.has(chart[1])) blocks.push(charts.get(chart[1]));
      continue;
    }
    if (dailyAppendixOpen && (line.startsWith('# ') || line.startsWith('## ') || (line.startsWith('### ') && !line.startsWith('### 부록 일별 상담 건수')))) {
      blocks.push('</details>');
      dailyAppendixOpen = false;
    }
    if (line === '### 부록 일별 상담 건수') {
      blocks.push('<details class="daily-appendix"><summary>일별 상세 내역 보기</summary>');
      dailyAppendixOpen = true;
      continue;
    }
    if (line.startsWith('|')) {
      const rows = [];
      while (i < lines.length && lines[i].startsWith('|')) {
        const cells = lines[i].split('|').slice(1, -1).map((cell) => cell.trim());
        if (!cells.every((cell) => /^:?-{3,}:?$/.test(cell))) rows.push(cells);
        i++;
      }
      i--;
      const numericColumns = rows[0]?.map((heading) => /건수|비율|대비|수$/.test(heading)) || [];
      const rowHtml = (row, header) => `<tr>${row.map((cell, index) => {
        const alignment = numericColumns[index] ? ' class="numeric-cell"' : '';
        return header ? `<th scope="col"${alignment}>${inline(cell)}</th>` : `<td${alignment}>${inline(cell)}</td>`;
      }).join('')}</tr>`;
      if (rows.length) {
        const summary = rows[0][0] === '전체 상담 건수' ? ' report-summary' : '';
        blocks.push(`<table class="report-table${summary}"><thead>${rowHtml(rows[0], true)}</thead><tbody>${rows.slice(1).map((row) => rowHtml(row, false)).join('')}</tbody></table>`);
      }
      continue;
    }
    if (line.startsWith('# ')) blocks.push(`<h2>${inline(line.slice(2))}</h2>`);
    else if (line.startsWith('## ')) {
      const emptySummary = line === '## AI 분석' && summaryIndexes?.length > 0 && summaryIndexes.every(index => excludedIndexes.includes(index));
      blocks.push(`<h3${emptySummary ? ' class="ai-empty-heading"' : ''}>${inline(line.slice(3))}</h3>`);
    }
    else if (line.startsWith('### ')) {
      const appendix = line.startsWith('### 부록 ');
      blocks.push(`<h4${appendix ? ' class="report-appendix-title"' : ''}>${inline(line.slice(4))}</h4>`);
    }
    else if (line.startsWith('- ')) blocks.push(`<p class="report-bullet">${inline(line.slice(2))}</p>`);
    else if (line.startsWith('[[ai]] ')) {
      const index = summaryIndexes?.[summaryIndex++];
      if (index !== undefined && excludedIndexes.includes(index)) {
        blocks.push(`<p class="ai-annotation ai-annotation-excluded"><span><span class="ai-excluded-label">제외됨</span> ${inline(line.slice(7))}</span><button type="button" class="summary-restore" data-summary-index="${index}" aria-label="요약 문장 ${index + 1} 복원">복원</button></p>`);
        continue;
      }
      const remove = index === undefined ? '' : `<button type="button" class="summary-remove" data-summary-index="${index}" aria-label="요약 문장 ${index + 1} 제외" title="문장 제외"><img src="/icons/ai-summary-close.png" alt="" aria-hidden="true"></button>`;
      blocks.push(`<p class="ai-annotation"><span>${inline(line.slice(7))}</span>${remove}</p>`);
    }
    else if (line) blocks.push(`<p>${inline(line)}</p>`);
  }
  if (dailyAppendixOpen) blocks.push('</details>');
  return blocks.join('');
}
function renderTrendChart(items, unit = 'monthly') {
  const trend = items.map((item) => ({ ...item, label: item.label || item.month, shortLabel: item.shortLabel || item.month?.slice(2) }));
  if (!trend.length || trend.every((item) => item.count === null)) return '';
  const title = '문의 건수 추이';
  const width = 720; const height = 250;
  const left = 54; const right = 16; const top = 12; const bottom = 42;
  const plotWidth = width - left - right; const plotHeight = height - top - bottom;
  const maximum = Math.max(0, ...trend.filter((item) => item.count !== null).map((item) => item.count));
  const scale = maximum || 1;
  const firstDay = unit === 'daily' ? Date.parse(trend[0].label) : NaN;
  const lastDay = unit === 'daily' ? Date.parse(trend[trend.length - 1].label) : NaN;
  const point = (item, index) => ({
    x: trend.length === 1 ? left + plotWidth / 2 : left + (lastDay > firstDay
      ? (Date.parse(item.label) - firstDay) / (lastDay - firstDay) : index / (trend.length - 1)) * plotWidth,
    y: top + plotHeight * (1 - (item.count || 0) / scale),
  });
  const segments = []; let segment = [];
  trend.forEach((item, index) => {
    if (item.count === null) {
      if (segment.length) segments.push(segment);
      segment = [];
    } else segment.push(point(item, index));
  });
  if (segment.length) segments.push(segment);
  const grid = Array.from({ length: 5 }, (_, index) => {
    const value = Math.round(scale * (4 - index) / 4);
    const y = top + index * plotHeight / 4;
    return '<line x1="' + left + '" y1="' + y + '" x2="' + (width - right) + '" y2="' + y + '" class="trend-grid"/><text x="' + (left - 9) + '" y="' + (y + 4) + '" text-anchor="end" class="trend-axis">' + value.toLocaleString('ko-KR') + '</text>';
  }).join('');
  const lines = segments.map((points) => points.length > 1
    ? '<polyline points="' + points.map((item) => item.x + ',' + item.y).join(' ') + '" class="trend-line"/>'
    : '').join('');
  const dots = trend.map((item, index) => {
    if (item.count === null) return '';
    const itemPoint = point(item, index);
    // 0건은 실제 값임을 표시하되 연속 구간에서는 시작·끝에만 라벨을 둡니다.
    const showZero = item.count === 0 && (trend.length <= 12 || index === 0 || index === trend.length - 1
      || trend[index - 1]?.count !== 0 || trend[index + 1]?.count !== 0);
    const zeroLabel = showZero ? '<text x="' + itemPoint.x + '" y="' + (itemPoint.y - 9) + '" text-anchor="middle" class="trend-axis">0건</text>' : '';
    return '<circle cx="' + itemPoint.x + '" cy="' + itemPoint.y + '" r="4" class="trend-point"><title>' + escapeXml(item.label) + ': ' + item.count.toLocaleString('ko-KR') + '건</title></circle>' + zeroLabel;
  }).join('');
  const labelStep = Math.max(1, Math.ceil(trend.length / 7));
  const labels = trend.map((item, index) => index % labelStep === 0 || index === trend.length - 1
    ? '<text x="' + point(item, index).x + '" y="' + (height - 12) + '" text-anchor="middle" class="trend-axis">' + escapeXml(item.shortLabel || item.label) + '</text>'
    : '').join('');
  return '<figure class="trend-chart" data-chart-key="trend"><figcaption>' + title + '</figcaption><svg viewBox="0 0 ' + width + ' ' + height + '" role="img" aria-label="' + title + ' 그래프">' + grid + lines + dots + labels + '</svg></figure>';
}
function renderBarChart(items, title, limit = 8, key = 'category') {
  if (!items.length) return '';
  const visible = items.slice(0, limit);
  const width = 720; const rowHeight = 30; const height = Math.max(92, 48 + visible.length * rowHeight);
  const labelWidth = 160; const valueWidth = 58; const plotWidth = width - labelWidth - valueWidth - 20;
  const max = Math.max(1, ...visible.map((item) => item.count || 0));
  const bars = visible.map((item, index) => {
    const y = 34 + index * rowHeight; const barWidth = item.count ? Math.max(2, item.count / max * plotWidth) : 0;
    return '<text x="' + (labelWidth - 10) + '" y="' + (y + 13) + '" text-anchor="end" class="trend-axis">' + escapeXml(item.name) + '</text><rect x="' + labelWidth + '" y="' + y + '" width="' + barWidth + '" height="16" rx="3" class="bar-mark"><title>' + escapeXml(item.name) + ': ' + item.count.toLocaleString('ko-KR') + '건</title></rect><text x="' + (labelWidth + barWidth + 7) + '" y="' + (y + 13) + '" class="trend-axis">' + item.count.toLocaleString('ko-KR') + '</text>';
  }).join('');
  return '<figure class="data-chart" data-chart-key="' + escapeXml(key) + '"><figcaption>' + escapeXml(title) + '</figcaption><svg viewBox="0 0 ' + width + ' ' + height + '" role="img" aria-label="' + escapeXml(title) + ' 막대 그래프">' + bars + '</svg></figure>';
}
function renderComparisonChart(items, title, key, axisBreakThreshold) {
  if (!items.length) return '';
  const values = items.flatMap((item) => [item.previous, item.current]);
  const maximum = Math.max(0, ...values);
  const useBreak = axisBreakThreshold != null;
  const threshold = axisBreakThreshold ?? 0;
  const width = 760; const labelWidth = 172; const plotWidth = 500; const top = 44; const rowHeight = 48;
  const height = top + Math.min(items.length, 12) * rowHeight + (useBreak ? 24 : 12);
  const scaleWidth = (value) => {
    if (!maximum) return 0;
    if (!useBreak || value <= threshold) return value / (useBreak ? threshold : maximum) * (useBreak ? plotWidth * 0.3 : plotWidth);
    return plotWidth * 0.3 + (value - threshold) / (maximum - threshold) * plotWidth * 0.7;
  };
  const rows = items.slice(0, 12).map((item, index) => {
    const y = top + index * rowHeight;
    const series = [{ value: item.previous, y, className: 'comparison-previous' }, { value: item.current, y: y + 21, className: 'comparison-current' }];
    const shapes = series.map((entry) => {
      const barWidth = scaleWidth(entry.value); const breakLine = useBreak && entry.value > threshold
        ? '<path d="M ' + (labelWidth + plotWidth * .3 - 3) + ' ' + (entry.y + 2) + ' l 7 14 m 2 -14 l 7 14" class="axis-break"/>' : '';
      const valueX = entry.value === 0 ? labelWidth + 5 : labelWidth + plotWidth + 70;
      const anchor = entry.value === 0 ? 'start' : 'end';
      const valueLabel = entry.value === 0 ? '0건' : entry.value.toLocaleString('ko-KR');
      return '<rect x="' + labelWidth + '" y="' + entry.y + '" width="' + barWidth + '" height="15" rx="3" class="' + entry.className + '"><title>' + escapeXml(item.name) + ': ' + entry.value.toLocaleString('ko-KR') + '건</title></rect>' + breakLine + '<text x="' + valueX + '" y="' + (entry.y + 12) + '" text-anchor="' + anchor + '" class="trend-axis">' + valueLabel + '</text>';
    }).join('');
    return '<text x="' + (labelWidth - 12) + '" y="' + (y + 22) + '" text-anchor="end" class="trend-axis">' + escapeXml(item.name) + '</text>' + shapes;
  }).join('');
  const legend = '<rect x="' + labelWidth + '" y="15" width="10" height="10" class="comparison-previous"/><text x="' + (labelWidth + 15) + '" y="24" class="trend-axis">비교 기간</text><rect x="' + (labelWidth + 90) + '" y="15" width="10" height="10" class="comparison-current"/><text x="' + (labelWidth + 105) + '" y="24" class="trend-axis">대상 기간</text>';
  const note = useBreak ? '<text x="' + labelWidth + '" y="' + (height - 2) + '" class="trend-axis">축 일부 생략 · 기준 ' + threshold.toLocaleString('ko-KR') + '건 · 막대 옆 수치는 실제 건수</text>' : '';
  return '<figure class="data-chart comparison-chart" data-chart-key="' + escapeXml(key) + '"><figcaption>' + escapeXml(title) + '</figcaption><svg viewBox="0 0 ' + width + ' ' + height + '" role="img" aria-label="' + escapeXml(title) + ' 비교 막대 그래프">' + legend + rows + note + '</svg></figure>';
}
function renderDailyChart(days) {
  if (!days.length) return '';
  const width = 760; const height = 270; const left = 48; const right = 12; const top = 16; const bottom = 38;
  const plotWidth = width - left - right; const plotHeight = height - top - bottom; const max = Math.max(1, ...days.map((item) => item.count));
  const step = plotWidth / days.length; const barWidth = Math.max(1, Math.min(12, step * 0.7));
  const bars = days.map((item, index) => {
    const barHeight = item.count / max * plotHeight; const x = left + index * step + (step - barWidth) / 2;
    return '<rect x="' + x + '" y="' + (top + plotHeight - barHeight) + '" width="' + barWidth + '" height="' + barHeight + '" class="bar-mark"><title>' + item.date + ': ' + item.count.toLocaleString('ko-KR') + '건</title></rect>';
  }).join('');
  const labelStep = Math.max(1, Math.ceil(days.length / 8));
  const labels = days.map((item, index) => index % labelStep === 0 || index === days.length - 1
    ? '<text x="' + (left + index * step) + '" y="' + (height - 12) + '" text-anchor="middle" class="trend-axis">' + item.date.slice(5) + '</text>' : '').join('');
  return '<figure class="data-chart daily-chart" data-chart-key="daily"><figcaption>일별 상담 건수 · 막대를 가리키면 날짜와 건수를 확인할 수 있습니다</figcaption><svg viewBox="0 0 ' + width + ' ' + height + '" role="img" aria-label="일별 상담 건수 막대 그래프">' + bars + labels + '</svg></figure>';
}
function escapeXml(value) { return String(value).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&apos;'); }
function renderSelectedChart(chart) {
  switch (chart.type) {
    case 'trend': return renderTrendChart(chart.items, chart.unit);
    case 'bar': return renderBarChart(chart.items, chart.title, chart.items.length, chart.key);
    case 'comparison': return renderComparisonChart(chart.items, chart.title, chart.key, chart.axisBreakThreshold);
    case 'daily': return renderDailyChart(chart.items);
    default: return '';
  }
}


/** 보고서 본문과 선택된 그래프를 미리보기와 인쇄에 표시합니다. */

function ReportPreview({ markdown, charts, summaryIndexes, excludedIndexes, onExclude, onRestore }) {
  const content = useMemo(() => {
    const figures = new Map(charts.map(chart => [chart.key, renderSelectedChart(chart)]));
    return renderMarkdown(markdown, figures, summaryIndexes, excludedIndexes);
  }, [markdown, charts, summaryIndexes, excludedIndexes]);

  function handleClick(event) {
    const button = event.target.closest('.summary-remove');
    if (button && event.currentTarget.contains(button)) onExclude(Number(button.dataset.summaryIndex));
    const restore = event.target.closest('.summary-restore');
    if (restore && event.currentTarget.contains(restore)) onRestore(Number(restore.dataset.summaryIndex));
  }

  return (
    <article className="report-content">
      <img className="report-logo" src={`${import.meta.env.BASE_URL}brand/k-one-logo.png`} alt="케이원" />
      <div onClick={handleClick} dangerouslySetInnerHTML={{ __html: content }} />
    </article>
  );
}

export default function AiReportPage() {
  const [period, setPeriod] = useState(() => {
    return initialReportPeriod();
  });
  const [file, setFile] = useState(null);
  const [source, setSource] = useState('db');
  const [sheets, setSheets] = useState([]);
  const [sheet, setSheet] = useState('');
  const [sheetLoading, setSheetLoading] = useState(false);
  const [includeSchools, setIncludeSchools] = useState(true);
  const [report, setReport] = useState(null);
  const [reportType, setReportType] = useState('ai');
  const [excluded, setExcluded] = useState([]);
  const [added, setAdded] = useState([]);
  const [loading, setLoading] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  const [dragging, setDragging] = useState(false);
  const fileInput = useRef(null);
  const previewBody = useRef(null);
  const sheetRequest = useRef(null);
  const fileRevision = useRef(0);

  useEffect(() => () => {
    fileRevision.current += 1;
    sheetRequest.current?.abort();
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setReport(null);
    setExcluded([]);
    setAdded([]);
    if (!period.from || !period.to || period.from > period.to || (source === 'file' && (!file || sheetLoading))) {
      setLoading(false);
      return () => controller.abort();
    }
    setError('');
    setLoading(true);
    const timer = window.setTimeout(async () => {
      try {
        const result = source === 'db'
          ? await databaseReport(period, controller.signal, includeSchools)
          : await uploadReport(file, sheet, period, controller.signal, includeSchools);
        if (!controller.signal.aborted) {
          setReport(result);
          if (!result.feedbackAvailable) setError('요약 평가를 조회하지 못해 기본 점수로 보고서를 만들었습니다.');
        }
      } catch (reason) {
        if (!controller.signal.aborted) setError(reason.message);
      } finally {
        if (!controller.signal.aborted) setLoading(false);
      }
    }, 400);
    // 입력이 바뀌면 앞선 요청의 응답이 현재 초안을 덮어쓰지 못하게 합니다.
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [period, source, file, sheet, sheetLoading, includeSchools, retry]);

  async function chooseFile(next) {
    if (!next) return;
    const revision = ++fileRevision.current;
    sheetRequest.current?.abort();
    setSource('file');
    setFile(null);
    setSheets([]);
    setSheet('');
    setSheetLoading(false);
    setReport(null);
    setError('');
    if (!/\.(csv|xlsx)$/i.test(next.name) || !next.size || next.size > 12 * 1024 * 1024) {
      setError('12MB 이하의 비어 있지 않은 CSV 또는 XLSX 파일을 선택해 주세요.');
      return;
    }
    if (/\.xlsx$/i.test(next.name)) {
      const controller = new AbortController();
      sheetRequest.current = controller;
      setSheetLoading(true);
      try {
        const names = await uploadReport(next, '', null, controller.signal);
        if (revision !== fileRevision.current || controller.signal.aborted) return;
        if (!names.length) throw new Error('선택할 수 있는 Excel 시트가 없습니다.');
        setSheets(names);
        setSheet(names[0]);
      } catch (reason) {
        if (revision === fileRevision.current && !controller.signal.aborted) setError(reason.message);
        return;
      } finally {
        if (revision === fileRevision.current) setSheetLoading(false);
      }
    }
    if (revision === fileRevision.current) setFile(next);
  }

  function useDatabase() {
    fileRevision.current += 1;
    sheetRequest.current?.abort();
    setSheetLoading(false);
    setFile(null);
    setSheets([]);
    setSheet('');
    setSource('db');
    setError('');
    if (fileInput.current) fileInput.current.value = '';
    // 파일 선택을 해제하고 현재 기간의 DB 보고서를 다시 불러옵니다.
    setRetry(value => value + 1);
  }

  const sentences = useMemo(() => report ? [...report.summary, ...added.map(item => item.text)] : [], [report, added]);
  const visibleIndexes = useMemo(() => sentences.map((_, index) => index)
    .filter(index => !excluded.includes(index)), [sentences, excluded]);
  const visibleSentences = visibleIndexes.map(index => ({ text: sentences[index] }));
  const markdown = report ? reportType === 'ai'
    ? insertSummary(report.baseReport, visibleSentences) : report.baseReport : '';
  // 미리보기에서만 제외된 문장을 제자리에 표시해 즉시 복원할 수 있게 합니다.
  const previewMarkdown = report && reportType === 'ai'
    ? insertSummary(report.baseReport, sentences.map(text => ({ text }))) : markdown;
  const review = report?.review?.filter(item => !added.some(selected => selected.id === item.id)) ?? [];

  async function copyReport() {
    try {
      await navigator.clipboard.writeText(markdown.replace(/^\[\[chart:[a-z0-9-]+\]\]\s*$/gm, '')
        .replace(/^\[\[ai\]\] /gm, '').trim());
    } catch {
      setError('클립보드에 복사하지 못했습니다.');
    }
  }

  async function saveWord() {
    setExporting(true);
    setError('');
    try {
      const selection = reportSelection();
      await downloadWord(selection, previewBody.current);
      await saveFeedbackAfterOutput(selection);
    } catch (reason) {
      setError(reason.message);
    } finally {
      setExporting(false);
    }
  }

  function reportSelection() {
    const ids = [...report.selectedIds, ...added.map(item => item.id)];
    return { token: report.feedbackToken, reportType, excludedIds: excluded.map(index => ids[index]).filter(Boolean),
      addedIds: added.map(item => item.id) };
  }

  async function saveFeedbackAfterOutput(selection) {
    if (selection.reportType !== 'ai') return;
    try {
      await saveReportFeedback(selection.token, selection.excludedIds, selection.addedIds);
    } catch (reason) {
      setError('보고서 출력을 요청했지만 요약 선택 기록을 저장하지 못했습니다. ' + reason.message);
    }
  }

  async function printReport() {
    setExporting(true);
    setError('');
    try {
      const selection = reportSelection();
      window.print();
      // 브라우저는 인쇄 취소 여부를 알려주지 않으므로 대화상자 종료 후 기록합니다.
      await saveFeedbackAfterOutput(selection);
    } catch (reason) {
      setError(reason.message);
    } finally {
      setExporting(false);
    }
  }

  return (
    <section className="page-content ai-report">
      <header className="page-header"><h1>AI 통계보고서 (Beta)</h1></header>
      <div className="report-workspace">
        <section className="report-input" aria-labelledby="report-setup">
          <div className="report-panel-heading">
            <div><small className="report-step">STEP 01</small><h2 id="report-setup">분석 조건</h2></div>
          </div>
          <p className="report-field-label">파일 업로드</p>
          <div className={`report-drop-zone${dragging ? ' is-dragging' : ''}${file ? ' has-file' : ''}`}
            onDragOver={event => { event.preventDefault(); setDragging(true); }}
            onDragLeave={() => setDragging(false)}
            onDrop={event => { event.preventDefault(); setDragging(false); chooseFile(event.dataTransfer.files[0]); }}>
            <input ref={fileInput} id="report-file" type="file" accept=".csv,.xlsx" className="report-file-input"
              onChange={event => { chooseFile(event.target.files[0]); event.target.value = ''; }} />
            <label htmlFor="report-file">
              <span className="report-upload-icon" aria-hidden="true">↑</span>
              <strong>{file ? file.name : <>파일을 끌어오거나 <u>찾아보기</u></>}</strong>
              <small>{file ? `${(file.size / 1024).toFixed(1)} KB · 선택됨` : 'CSV 또는 Excel (.xlsx) · 최대 12MB'}</small>
            </label>
          </div>
          {source === 'file' && <button type="button" className="report-clear-file" onClick={useDatabase}>
            파일 선택 해제
          </button>}
          {sheets.length > 0 && <label className="report-field">Excel 시트
            <select value={sheet} onChange={event => setSheet(event.target.value)}>
              {sheets.map(name => <option key={name} value={name}>{name}</option>)}
            </select>
          </label>}
          <div className="report-divider"><span>분석 기간</span></div>
          <div className="report-dates">
            {['from', 'to'].map(key => (
              <label key={key} className="report-field">{key === 'from' ? '시작일' : '종료일'}
                <input type="date" value={period[key]} onChange={event => {
                  const value = event.target.value;
                  setPeriod(current => ({ ...current, [key]: value }));
                }} />
              </label>
            ))}
          </div>
          <label className="report-school-option">
            <input type="checkbox" checked={includeSchools} onChange={event => setIncludeSchools(event.target.checked)} />
            학교명별 상세 통계 포함
          </label>
          <button type="button" className="report-generate-button"
            disabled={loading || sheetLoading || !period.from || !period.to || period.from > period.to || (source === 'file' && !file)}
            onClick={() => setRetry(value => value + 1)}>
            보고서 생성
          </button>
        </section>
        <section className="report-result" aria-labelledby="report-result-title" aria-busy={loading || sheetLoading}>
          <div className="report-panel-heading report-result-heading">
            <div><small className="report-step">STEP 02</small><h2 id="report-result-title">분석 결과</h2></div>
            {report && <div className="report-actions">
              <button type="button" aria-pressed={reportType === 'baseline'}
                onClick={() => setReportType(current => current === 'ai' ? 'baseline' : 'ai')}>
                {reportType === 'ai' ? 'AI 요약 제거' : 'AI 요약 복원'}
              </button>
              <button type="button" onClick={copyReport}>복사</button>
              <button type="button" disabled={exporting} onClick={saveWord}>{exporting ? '준비 중…' : 'Word 저장'}</button>
              <button type="button" disabled={exporting} onClick={printReport}>PDF 저장</button>
            </div>}
          </div>
          {report && error && <p className="report-action-error" role="alert">{error}</p>}
          {report && <>
            {reportType === 'ai' && review.length > 0 && <details className="report-review">
              <summary>추가 검토 후보</summary>
              {review.map(item => <p key={item.id}>{item.text} <button type="button"
                onClick={() => setAdded(current => current.some(selected => selected.id === item.id)
                  ? current : [...current, item])}>요약에 추가</button></p>)}
            </details>}
          </>}
          <div ref={previewBody} className="report-result-body" tabIndex="0" aria-live="polite" aria-label="보고서 미리보기">
            {sheetLoading || loading ? <div className="report-empty"><span className="report-spinner" aria-hidden="true" />
              <strong>{sheetLoading ? 'Excel 시트를 불러오는 중입니다' : '보고서 생성 중'}</strong></div>
              : error && !report ? <div className="report-empty" role="alert"><strong>{error}</strong>
                {source === 'db' && <button type="button" onClick={() => setRetry(value => value + 1)}>다시 시도</button>}</div>
                : report ? <ReportPreview markdown={previewMarkdown} charts={report.charts}
                  summaryIndexes={reportType === 'ai' ? sentences.map((_, index) => index) : undefined}
                  excludedIndexes={excluded}
                  onExclude={index => setExcluded(current => current.includes(index) ? current : [...current, index])}
                  onRestore={index => setExcluded(current => current.filter(item => item !== index))} />
                  : <div className="report-empty"><strong>{!period.from || !period.to || period.from > period.to
                    ? '분석 기간을 확인해 주세요' : source === 'file' ? '업로드할 파일을 선택해 주세요' : '보고서를 불러오는 중입니다'}</strong></div>}
          </div>
        </section>
      </div>
    </section>
  );
}
