/** 담당: 권기준 — 상담 목록과 작성·상세·수정 화면을 제공합니다. */
import { useCallback, useEffect, useState } from 'react';
import {
  addConsultationOption,
  createConsultation,
  getConsultation,
  getConsultationOptions,
  getConsultations,
  recordRecommendedDetail,
  updateConsultation,
} from '../api/consultationsApi.js';

import RecommendationPanel from './RecommendationPanel.jsx';

const PAGE_SIZE = 20;
const REQUESTER_CATEGORIES = ['학교', '학부모', '학생', '튜터'];
const OPERATING_SYSTEMS = ['안드로이드', '아이패드', '웨일', '크롬', '윈도우'];

function currentDateTime() {
  const now = new Date();
  const pad = (value) => String(value).padStart(2, '0');
  return {
    date: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`,
    time: `${pad(now.getHours())}:${pad(now.getMinutes())}`,
  };
}

function formatDate(value) {
  return value ? value.slice(0, 10) : '—';
}

function formatTime(value) {
  return value ? value.slice(11, 16) : '—';
}

function formatPhoneNumber(value) {
  const digits = value.replace(/\D/g, '').slice(0, 11);
  if (digits.length === 0) return '';

  const isSeoulNumber = digits.startsWith('02');
  const prefixLength = isSeoulNumber ? 2 : 3;
  if (digits.length <= prefixLength) return digits;

  const middleLength = isSeoulNumber
    ? (digits.length > 9 ? 4 : 3)
    : (digits.length > 10 ? 4 : 3);
  const prefix = digits.slice(0, prefixLength);
  const remainder = digits.slice(prefixLength);
  if (remainder.length <= middleLength) return `${prefix}-${remainder}`;
  return `${prefix}-${remainder.slice(0, middleLength)}-${remainder.slice(middleLength)}`;
}

function emptyForm() {
  return {
    schoolName: '',
    requesterCategory: '',
    requesterName: '',
    contactPhone: '',
    osName: '',
    businessName: '',
    inquiryType: '',
    inquiryContent: '',
    actionContent: '',
  };
}

function OptionSelect({ id, label, type, value, options, onChange, onAdd }) {
  const [adding, setAdding] = useState(false);
  const [newName, setNewName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submitOption() {
    if (!newName.trim()) return;
    setBusy(true);
    setError('');
    try {
      const option = await addConsultationOption(type, newName);
      onAdd(option);
      onChange(option.name);
      setNewName('');
      setAdding(false);
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="consultation-option-field">
      <div className="consultation-label-row">
        <label htmlFor={id}>{label}</label>
        <button type="button" className="consultation-text-button" onClick={() => setAdding((open) => !open)}>
          {adding ? '취소' : '항목 추가'}
        </button>
      </div>
      <select id={id} value={value} onChange={(event) => onChange(event.target.value)}>
        <option value="">선택하세요</option>
        {options.map((option) => <option key={option.id} value={option.name}>{option.name}</option>)}
      </select>
      {adding && (
        <div className="consultation-add-option">
          <label className="visually-hidden" htmlFor={`${id}-new`}>{label} 새 항목</label>
          <input
            id={`${id}-new`}
            value={newName}
            onChange={(event) => setNewName(event.target.value)}
            maxLength={100}
            placeholder={`새 ${label} 이름`}
          />
          <button type="button" disabled={busy || !newName.trim()} onClick={submitOption}>
            {busy ? '추가 중' : '추가'}
          </button>
          {error && <span role="alert">{error}</span>}
        </div>
      )}
    </div>
  );
}

function ConsultationForm({ consultation, options, username, onCancel, onSave }) {
  const [form, setForm] = useState(() => consultation ? {
    schoolName: consultation.schoolName ?? '',
    requesterCategory: consultation.requesterCategory ?? '',
    requesterName: consultation.requesterName ?? '',
    contactPhone: formatPhoneNumber(consultation.contactPhone ?? ''),
    osName: consultation.osName ?? '',
    businessName: consultation.businessName ?? '',
    inquiryType: consultation.inquiryType ?? '',
    inquiryContent: consultation.inquiryContent ?? '',
    actionContent: consultation.actionContent ?? '',
  } : emptyForm());
  const [composing, setComposing] = useState(false);
  const [receivedAt] = useState(() => consultation?.createdAt ? {
    date: consultation.createdAt.slice(0, 10),
    time: consultation.createdAt.slice(11, 16),
  } : currentDateTime());
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [businessOptions, setBusinessOptions] = useState(options.businesses);
  const [inquiryOptions, setInquiryOptions] = useState(options.inquiryTypes);

  function updateField(name, value) {
    setForm((current) => ({ ...current, [name]: value }));
    setFieldErrors((current) => ({ ...current, [name]: '' }));
    setError('');
  }

  async function submit(event) {
    event.preventDefault();
    const requiredFields = {
      schoolName: '학교명',
      contactPhone: '연락처',
      inquiryContent: '문의사항',
      actionContent: '조치 내용',
    };
    const missingFields = Object.entries(requiredFields)
      .filter(([name]) => !form[name]?.trim());
    const targetErrors = Object.fromEntries(missingFields
      .map(([name]) => [name, ({
        schoolName: '학교명을 입력해주세요.',
        contactPhone: '연락처를 입력해주세요.',
        inquiryContent: '문의사항을 입력해주세요.',
        actionContent: '조치 내용을 입력해주세요.',
      })[name]]));
    setFieldErrors(targetErrors);
    if (missingFields.length > 0) {
      const highlightedNames = missingFields
        .filter(([name]) => Object.hasOwn(targetErrors, name))
        .map(([, label]) => label);
      setError(highlightedNames.length > 0
        ? `작성하지 않은 항목을 확인해주세요: ${highlightedNames.join(', ')}`
        : `필수 항목을 확인해주세요: ${missingFields.map(([, label]) => label).join(', ')}`);
      const focusTargets = {
        schoolName: 'schoolName',
        requesterCategory: 'requesterCategory',
        requesterName: 'requesterName',
        contactPhone: 'contactPhone',
        osName: 'osName',
        businessName: 'consultation-business',
        inquiryType: 'consultation-inquiry-type',
        inquiryContent: 'inquiryContent',
        actionContent: 'actionContent',
      };
      document.getElementById(focusTargets[missingFields[0][0]])?.focus();
      return;
    }
    setSaving(true);
    setError('');
    try {
      await onSave(form);
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="consultation-form" noValidate onSubmit={submit}>
      <div className="consultation-form-grid">
        <label>
          접수일자
          <input type="date" value={receivedAt.date} readOnly />
        </label>
        <label>
          접수시간
          <input type="time" value={receivedAt.time} readOnly />
        </label>
        <label>
          학교명
          <input
            id="schoolName"
            value={form.schoolName}
            onChange={(event) => updateField('schoolName', event.target.value)}
            maxLength={150}
            required
            aria-invalid={Boolean(fieldErrors.schoolName)}
            aria-describedby={fieldErrors.schoolName ? 'schoolName-error' : undefined}
          />
          {fieldErrors.schoolName && <span id="schoolName-error" className="consultation-field-error">{fieldErrors.schoolName}</span>}
        </label>
        <label>
          요청자구분
          <select id="requesterCategory" value={form.requesterCategory} onChange={(event) => updateField('requesterCategory', event.target.value)}>
            <option value="">선택하세요</option>
            {REQUESTER_CATEGORIES.map((category) => <option key={category} value={category}>{category}</option>)}
          </select>
        </label>
        <label>
          요청자
          <input id="requesterName" value={form.requesterName} onChange={(event) => updateField('requesterName', event.target.value)} maxLength={100} />
        </label>
        <label>
          접수자
          <input value={username} readOnly />
        </label>
        <label>
          연락처
          <input
            id="contactPhone"
            type="tel"
            value={form.contactPhone}
            onChange={(event) => updateField('contactPhone', formatPhoneNumber(event.target.value))}
            maxLength={30}
            required
            aria-invalid={Boolean(fieldErrors.contactPhone)}
            aria-describedby={fieldErrors.contactPhone ? 'contactPhone-error' : undefined}
          />
          {fieldErrors.contactPhone && <span id="contactPhone-error" className="consultation-field-error">{fieldErrors.contactPhone}</span>}
        </label>
        <label>
          OS명
          <select
            id="osName"
            className="consultation-os-select"
            data-os={form.osName}
            value={form.osName}
            onChange={(event) => updateField('osName', event.target.value)}
          >
            <option value="">선택하세요</option>
            {OPERATING_SYSTEMS.map((system) => <option key={system} value={system}>{system}</option>)}
          </select>
        </label>
        <OptionSelect
          id="consultation-business"
          label="사업명"
          type="BUSINESS"
          value={form.businessName}
          options={businessOptions}
          onChange={(value) => updateField('businessName', value)}
          onAdd={(option) => setBusinessOptions((items) => [...items, option])}
        />
        <OptionSelect
          id="consultation-inquiry-type"
          label="문의유형"
          type="INQUIRY_TYPE"
          value={form.inquiryType}
          options={inquiryOptions}
          onChange={(value) => updateField('inquiryType', value)}
          onAdd={(option) => setInquiryOptions((items) => [...items, option])}
        />
        <label className="consultation-wide-field">
          문의사항
          <textarea
            id="inquiryContent"
            onCompositionStart={() => setComposing(true)}
            onCompositionEnd={() => setComposing(false)}
            value={form.inquiryContent}
            onChange={(event) => updateField('inquiryContent', event.target.value)}
            rows={5}
            required
            aria-invalid={Boolean(fieldErrors.inquiryContent)}
            aria-describedby={fieldErrors.inquiryContent ? 'inquiryContent-error' : undefined}
          />
          {fieldErrors.inquiryContent && <span id="inquiryContent-error" className="consultation-field-error">{fieldErrors.inquiryContent}</span>}
        </label>
        <label className="consultation-wide-field">
          조치 내용
          <textarea
            id="actionContent"
            value={form.actionContent}
            onChange={(event) => updateField('actionContent', event.target.value)}
            rows={5}
            maxLength={10000}
            required
            aria-invalid={Boolean(fieldErrors.actionContent)}
            aria-describedby={fieldErrors.actionContent ? 'actionContent-error' : undefined}
          />
          {fieldErrors.actionContent && <span id="actionContent-error" className="consultation-field-error">{fieldErrors.actionContent}</span>}
        </label>
      </div>
      {!consultation && <RecommendationPanel inquiry={form.inquiryContent} composing={composing} />}
      {error && <p className="consultation-error" role="alert">{error}</p>}
      <div className="consultation-dialog-actions">
        <button type="button" onClick={onCancel}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '저장 중...' : '저장'}</button>
      </div>
    </form>
  );
}

function ConsultationDetail({ consultation, onClose, onEdit }) {
  return (
    <div className="consultation-detail">
      <dl>
        <div><dt>접수일자</dt><dd>{formatDate(consultation.createdAt)}</dd></div>
        <div><dt>접수시간</dt><dd>{formatTime(consultation.createdAt)}</dd></div>
        <div><dt>학교명</dt><dd>{consultation.schoolName || '—'}</dd></div>
        <div><dt>요청자구분</dt><dd>{consultation.requesterCategory || '—'}</dd></div>
        <div><dt>요청자</dt><dd>{consultation.requesterName || '—'}</dd></div>
        <div><dt>접수자</dt><dd>{consultation.receiverUsername || '—'}</dd></div>
        <div><dt>연락처</dt><dd>{consultation.contactPhone || '—'}</dd></div>
        <div><dt>OS명</dt><dd><span className="consultation-os-badge" data-os={consultation.osName}>{consultation.osName || '—'}</span></dd></div>
        <div><dt>사업명</dt><dd>{consultation.businessName || '—'}</dd></div>
        <div><dt>문의유형</dt><dd>{consultation.inquiryType || '—'}</dd></div>
        <div className="consultation-detail-wide"><dt>문의사항</dt><dd>{consultation.inquiryContent || '—'}</dd></div>
        <div className="consultation-detail-wide"><dt>조치 내용</dt><dd>{consultation.actionContent || '—'}</dd></div>
      </dl>
      <div className="consultation-dialog-actions">
        <button type="button" onClick={onClose}>닫기</button>
        <button type="button" onClick={onEdit}>수정</button>
      </div>
    </div>
  );
}

export default function ConsultationsPage({ username = '' }) {
  const [pageData, setPageData] = useState({ items: [], page: 1, totalPages: 0, total: 0 });
  const [options, setOptions] = useState({ businesses: [], inquiryTypes: [] });
  const [query, setQuery] = useState('');
  const [submittedQuery, setSubmittedQuery] = useState('');
  const [page, setPage] = useState(1);
  const [reloadKey, setReloadKey] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [modal, setModal] = useState(null);

  useEffect(() => {
    let active = true;
    Promise.all([
      getConsultationOptions('BUSINESS'),
      getConsultationOptions('INQUIRY_TYPE'),
    ]).then(([businesses, inquiryTypes]) => {
      if (active) setOptions({ businesses, inquiryTypes });
    }).catch((requestError) => {
      if (active) setError(requestError.message);
    });
    return () => { active = false; };
  }, []);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    getConsultations({ query: submittedQuery, page, size: PAGE_SIZE })
      .then((result) => { if (active) setPageData(result); })
      .catch((requestError) => { if (active) setError(requestError.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [submittedQuery, page, reloadKey]);

  const openDetail = useCallback(async (id) => {
    setError('');
    try {
      const consultation = await getConsultation(id);
      setModal({ mode: 'detail', consultation });
      recordRecommendedDetail('CONSULTATION', id).catch(() => setError('추천 열람 기록을 저장하지 못했습니다.'));
    } catch (requestError) {
      setError(requestError.message);
    }
  }, []);

  useEffect(() => {
    // 대시보드에서 선택한 상담을 기존 상세 모달로 엽니다.
    const id = Number(new URLSearchParams(window.location.search).get('id'));
    if (Number.isSafeInteger(id) && id > 0) openDetail(id);
  }, [openDetail]);

  async function openEdit(consultation) {
    try {
      const fullConsultation = await getConsultation(consultation.id);
      setModal({ mode: 'edit', consultation: fullConsultation });
    } catch (requestError) {
      setError(requestError.message);
    }
  }

  async function saveConsultation(form) {
    if (modal.mode === 'edit') {
      await updateConsultation(modal.consultation.id, form);
    } else {
      await createConsultation(form);
      setPage(1);
    }
    setModal(null);
    setReloadKey((key) => key + 1);
  }

  return (
    <section className="page-content consultation-page">
      <header className="page-header">
        <div>
          <h1>상담 이력</h1>
          <p>상담 내용을 기록하고 이전 상담을 확인합니다.</p>
        </div>
        <button type="button" onClick={() => setModal({ mode: 'create' })}>상담 등록</button>
      </header>
      <hr className="separator" />

      <form
        className="consultation-search-form"
        onSubmit={(event) => {
          event.preventDefault();
          setPage(1);
          setSubmittedQuery(query);
        }}
      >
        <label className="visually-hidden" htmlFor="consultation-search">상담 검색</label>
        <input
          id="consultation-search"
          type="search"
          placeholder="학교명, 요청자, 연락처, 문의 내용 검색"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
        <button type="submit">검색</button>
      </form>

      {error && <p className="consultation-error" role="alert">{error}</p>}
      <div className="consultation-table-scroll">
        <table className="consultation-table">
          <thead>
            <tr>
              <th scope="col">NO</th>
              <th scope="col">접수일자</th>
              <th scope="col">접수시간</th>
              <th scope="col">학교명</th>
              <th scope="col">요청구분</th>
              <th scope="col">요청자</th>
              <th scope="col">접수자</th>
              <th scope="col">연락처</th>
              <th scope="col">OS명</th>
              <th scope="col">사업명</th>
              <th scope="col">문의유형</th>
              <th scope="col">문의사항</th>
              <th scope="col">조치 내용</th>
              <th scope="col">작업</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr><td colSpan="14">상담 이력을 불러오는 중입니다.</td></tr>
            ) : pageData.items.length === 0 ? (
              <tr><td colSpan="14">등록된 상담 이력이 없습니다.</td></tr>
            ) : pageData.items.map((item) => (
              <tr key={item.id}>
                <td>{item.id}</td>
                <td>{formatDate(item.createdAt)}</td>
                <td>{formatTime(item.createdAt)}</td>
                <td>{item.schoolName || '—'}</td>
                <td>{item.requesterCategory || '—'}</td>
                <td>{item.requesterName || '—'}</td>
                <td>{item.receiverUsername || '—'}</td>
                <td>{item.contactPhone || '—'}</td>
                <td><span className="consultation-os-badge" data-os={item.osName}>{item.osName || '—'}</span></td>
                <td>{item.businessName || '—'}</td>
                <td>{item.inquiryType || '—'}</td>
                <td className="consultation-long-text">{item.inquiryContent || '—'}</td>
                <td className="consultation-long-text">{item.actionContent || '—'}</td>
                <td className="consultation-row-actions">
                  <button type="button" onClick={() => openDetail(item.id)}>상세</button>
                  <button type="button" onClick={() => openEdit(item)}>수정</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <nav className="consultation-pagination" aria-label="상담 목록 페이지">
        <button type="button" disabled={pageData.page <= 1 || loading} onClick={() => setPage((current) => current - 1)}>이전</button>
        <span>{pageData.total === 0 ? 0 : pageData.page} / {pageData.totalPages}</span>
        <button type="button" disabled={pageData.page >= pageData.totalPages || loading} onClick={() => setPage((current) => current + 1)}>다음</button>
      </nav>

      {modal && (
        <div className="consultation-modal-backdrop" onMouseDown={(event) => {
          if (event.target === event.currentTarget) setModal(null);
        }}>
          <section className={modal.mode === 'create' ? 'consultation-modal consultation-create' : 'consultation-modal'} role="dialog" aria-modal="true" aria-labelledby="consultation-modal-title">
            <header>
              <h2 id="consultation-modal-title">
                {modal.mode === 'detail' ? '상담 상세' : modal.mode === 'edit' ? '상담 수정' : '상담 등록'}
              </h2>
              <button type="button" aria-label="닫기" onClick={() => setModal(null)}>×</button>
            </header>
            {modal.mode === 'detail' ? (
              <ConsultationDetail
                consultation={modal.consultation}
                onClose={() => setModal(null)}
                onEdit={() => setModal({ mode: 'edit', consultation: modal.consultation })}
              />
            ) : (
              <ConsultationForm
                key={`${modal.mode}-${modal.consultation?.id ?? 'new'}`}
                consultation={modal.consultation}
                options={options}
                username={username}
                onCancel={() => setModal(null)}
                onSave={saveConsultation}
              />
            )}
          </section>
        </div>
      )}
    </section>
  );
}
