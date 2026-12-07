/* 숨터 화면 3개(보호자 앱 · 부모님 링크 · 관리자)가 함께 쓰는 도우미.
 *  - api()      : 서버 호출. 토큰을 붙이고, 만료되면 한 번 재발급해서 다시 부른다.
 *  - el()       : 화면 조각 만들기. 사용자 입력은 항상 글자(textContent)로만 넣는다.
 *  - LABEL      : 서버 코드(SENT, TOO_FAR …)를 한글로.
 */

// ---------------------------------------------------------------- 서버 호출
/* 로그인 정보는 sessionStorage 에 둔다 (수업 web 예제와 같은 방식).
 * sessionStorage 는 창(탭)마다 따로라서, 한 브라우저에서 관리자 창과 보호자 창을 같이 열어도 서로의 로그인을 덮어쓰지 않는다.
 * 창을 닫으면 지워진다 → 다시 열면 로그인부터. */
const STORE = sessionStorage;
const TOKENS = {
  get access() { return STORE.getItem('sumteo.access'); },
  get refresh() { return STORE.getItem('sumteo.refresh'); },
  get role() { return STORE.getItem('sumteo.role'); },
  get name() { return STORE.getItem('sumteo.name') || ''; },
  save(d) {
    if (d.accessToken) STORE.setItem('sumteo.access', d.accessToken);
    if (d.refreshToken) STORE.setItem('sumteo.refresh', d.refreshToken);
    if (d.role) STORE.setItem('sumteo.role', d.role);
    if (d.displayName) STORE.setItem('sumteo.name', d.displayName);
  },
  clear() { ['access', 'refresh', 'role', 'name'].forEach(k => STORE.removeItem('sumteo.' + k)); },
};

/** 서버 응답은 항상 {status, code, data}. 성공이면 data 를 돌려주고, 실패면 한글 사유를 담은 Error 를 던진다. */
/** 부모님이 문자를 안 여실 때 보호자에게 2차 알림을 보내기까지의 분. 서버 설정값을 받아 쓴다 (못 받으면 기획안의 30분) */
let ESCALATE_MIN = 30;
fetch('/health').then(r => r.json()).then(j => { if (j && j.data && j.data.escalateMinutes) ESCALATE_MIN = j.data.escalateMinutes; }).catch(() => {});

async function api(method, path, body, retried) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (TOKENS.access) headers['Authorization'] = 'Bearer ' + TOKENS.access;
  let res;
  try {
    res = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch (e) {
    throw new Error('서버에 연결할 수 없습니다. 서버가 켜져 있는지 확인하세요.');
  }
  const json = await res.json().catch(() => null);
  if (json && json.status === 'SUCCESS') return json.data;

  // 401(JWT_EXPIRED 등) = 토큰이 만료됐거나 없다. refreshToken 으로 accessToken 을 새로 받아 같은 요청을 한 번만 다시 보낸다.
  const code = json && json.data && json.data.code;
  const tokenProblem = res.status === 401;
  if (tokenProblem && !retried && TOKENS.refresh && path !== '/auth/refresh') {
    try {
      TOKENS.save(await api('POST', '/auth/refresh', { refreshToken: TOKENS.refresh }, true));
      return api(method, path, body, true);
    } catch (e) { /* 재발급도 실패 → 아래에서 로그아웃 처리 */ }
  }
  // 실패 응답: {status:"ERROR", code:404, data:{code:"NOT_FOUND_ELDER", ko, en, detail}}
  const d = (json && json.data) || {};
  const err = new Error((d.ko || '요청을 처리하지 못했습니다.') + (d.detail && d.code === 'INVALID_REQUEST' ? ' (' + String(d.detail).replace(/^[A-Za-z0-9_.\[\]]+:\s*/, '') + ')' : ''));
  err.code = code;
  if (tokenProblem) { TOKENS.clear(); if (window.onSessionExpired) window.onSessionExpired(); }
  throw err;
}

// ---------------------------------------------------------------- 화면 조각
/** el('div', {class:'card', onclick:fn}, '글자', 다른요소, …) */
function el(tag, attrs, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k === 'class') node.className = v;
    else if (k.startsWith('on')) node.addEventListener(k.slice(2), v);
    else if (k === 'value') node.value = v;
    else if (k === 'checked' || k === 'disabled' || k === 'selected') node[k] = !!v;
    else node.setAttribute(k, v);
  }
  for (const c of children.flat()) {
    if (c === null || c === undefined || c === false) continue;
    node.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return node;
}

function clear(node) { while (node.firstChild) node.removeChild(node.firstChild); return node; }

/** 비밀번호 칸 + "보기" 버튼. 누르면 입력한 글자가 보이고, 다시 누르면 가려진다. */
function passwordInput(attrs) {
  const input = el('input', Object.assign({ type: 'password', required: true }, attrs));
  const toggle = el('button', { type: 'button', class: 'pw-toggle', 'aria-label': '비밀번호 보기', 'aria-pressed': 'false' }, '보기');
  toggle.addEventListener('click', () => {
    const show = input.type === 'password';
    input.type = show ? 'text' : 'password';
    toggle.textContent = show ? '숨기기' : '보기';
    toggle.setAttribute('aria-pressed', String(show));
  });
  return el('span', { class: 'pw-box' }, input, toggle);
}

/**
 * 숫자만 남겨 010-1234-5678 모양으로 만든다. 11자리를 넘는 숫자는 버린다.
 * @param done 입력을 마쳤는가 — 10자리 번호(011-123-4567)는 마친 뒤에만 3-3-4 로 나눈다 (치는 도중에 모양이 바뀌지 않게)
 */
function formatPhone(text, done) {
  const d = String(text || '').replace(/\D/g, '').slice(0, 11);
  if (d.length <= 3) return d;
  if (d.length <= 7) return d.slice(0, 3) + '-' + d.slice(3);
  if (done && d.length === 10) return d.slice(0, 3) + '-' + d.slice(3, 6) + '-' + d.slice(6);
  return d.slice(0, 3) + '-' + d.slice(3, 7) + '-' + d.slice(7);
}

/** 휴대전화 칸. 숫자만 쳐도 - 가 붙고, 010-0000-0000 길이를 넘겨 칠 수 없다. */
function phoneInput(attrs) {
  const input = el('input', Object.assign({ inputmode: 'tel', autocomplete: 'tel', maxlength: 13, placeholder: '010-0000-0000' }, attrs));
  const fix = done => { const v = formatPhone(input.value, done); if (v !== input.value) input.value = v; };
  input.addEventListener('input', () => fix(false));
  input.addEventListener('blur', () => fix(true));
  return input;
}

let toastTimer;
function toast(message, isError) {
  let t = document.getElementById('toast');
  if (!t) t = el('div', { id: 'toast', role: 'status' });
  (document.querySelector('dialog[open]') || document.body).append(t); // 팝업 창이 열려 있으면 그 안에 넣어야 가려지지 않는다
  t.textContent = message;
  t.className = 'show' + (isError ? ' error' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.className = ''; }, 3500);
}

/** 버튼을 누른 동안 잠그고, 실패하면 사유를 토스트로 보여 준다. */
async function run(button, work) {
  if (button) button.disabled = true;
  try { return await work(); }
  catch (e) { toast(e.message, true); }
  finally { if (button) button.disabled = false; }
}

// ---------------------------------------------------------------- 코드 → 한글
const LABEL = {
  risk: { HEAT: '폭염', COLD: '한파', PM: '미세먼지' },
  severity: { ADVISORY: '주의보', WARNING: '경보', BAD: '나쁨', VERY_BAD: '매우 나쁨' },
  riskStatus: { ACTIVE: '발효 중', LIFTED: '해제' },
  caseStatus: { CREATED: '준비 중', SENT: '문자 보냄', OPENED: '열람함', ESCALATED: '2차 알림 보냄', CLOSED: '종료' },
  closeReason: { LIFTED: '특보 해제', EXPIRED: '시간 만료', MANUAL: '수동 종료', CONSENT_REVOKED: '동의 철회', REGION_CHANGED: '지역 변경' },
  decision: { SELECTED: '추천', EXCLUDED: '제외', UNVERIFIED: '미확인' },
  reason: {
    TOO_FAR: '멀어요 (직선 360m 밖)', WALK_TOO_FAR: '길이 멀어요 (걸어서 20분 넘음)', MEMBER_ONLY: '회원만 이용', CLOSED_AT_WINDOW: '지금은 닫혀 있어요',
    HOURS_UNKNOWN: '운영시간을 알 수 없어요', ELIGIBILITY_UNKNOWN: '이용 조건을 알 수 없어요',
    COORDINATE_SUSPECT: '위치가 확인되지 않았어요', OVER_LIMIT: '더 가까운 곳 3곳을 먼저 안내', SAME_PLACE: '먼저 고른 곳과 같은 장소',
  },
  resultCode: { FOUND: '추천할 쉼터가 있어요', NONE: '조건에 맞는 쉼터가 없어요', DATA_UNKNOWN: '정보가 부족해 추천하지 못했어요' },
  recipient: { ELDER: '부모님', GUARDIAN: '보호자' },
  channel: { SMS: '문자', PUSH: '앱 알림', EMAIL: '메일(시험)', MOCK: '모의 발송' },
  notificationType: { FIRST: '1차 안내', ESCALATION: '2차 알림', LIFTED: '해제 안내' },
  deliveryStatus: { PENDING: '대기', SENDING: '보내는 중', SENT: '보냄', FAILED: '실패', UNKNOWN: '결과 불명', CANCELLED: '취소' },
  origin: { RULE: '기본 문장', LLM: 'AI 문장' },
  validation: { OK: '정상', REVIEW: '확인필요', REJECTED: '격리' },
  rejectCode: {
    E01: '칸 수가 열 이름과 다름', E02: '쉼터 이름 없음', E11: '좌표 없음·범위 밖', E20: '수용인원 이상',
    E21: '운영시간 못 읽음', E30: '같은 파일에 중복', E40: '인천 밖',
  },
  eligibility: { OPEN: '누구나', MEMBER_ONLY: '회원제', UNKNOWN: '미상' },
  hoursStatus: { VERIFIED: '확인됨', LLM_PARSED: 'AI가 읽음', UNKNOWN: '미상' },
  shelterType: { HEAT: '무더위쉼터', COLD: '한파쉼터' },
  day: { WEEKDAY: '평일', SAT: '토요일', SUN: '일요일', HOLIDAY: '공휴일' },
  condition: { NORMAL: '평소', HEAT_WARNING: '폭염특보 시', COLD_WARNING: '한파특보 시' },
  useCase: { HEADER_MAP: '① 열 이름 맞추기', REMARK_PARSE: '② 비고 해석', MESSAGE_FIRST: '③ 1차 안내문', MESSAGE_ESCALATION: '③ 2차 알림문', MESSAGE_LIFTED: '③ 해제 안내문' },
  failReason: { TIMEOUT: '시간 초과', PARSE_ERROR: '형식 오류', UNKNOWN_FACT: '없는 사실 사용', MISSING_FACT: '사실 누락', LIMIT_REACHED: 'LLM 사용량 초과 또는 꺼짐' },
  ingest: { ISSUED: '새 특보 → 안내를 보냈습니다', UPGRADED: '격상 → 안내를 다시 보냈습니다', DUPLICATE: '이미 같은(또는 더 높은) 특보가 발효 중 → 다시 보내지 않았습니다', LIFTED: '해제 → 종료 안내를 보냈습니다' },
};
function label(group, code) { return code === null || code === undefined ? '-' : (LABEL[group] && LABEL[group][code]) || code; }
function riskText(row) { return label('risk', row.riskType) + ' ' + label('severity', row.severityCode); }

// ---------------------------------------------------------------- 날짜·시각
/** "2026-11-11T23:04:26" → "11/11 23:04" */
function when(iso) {
  if (!iso) return '-';
  const m = String(iso).match(/^\d{4}-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/);
  return m ? `${+m[1]}/${+m[2]} ${m[3]}:${m[4]}` : String(iso);
}
/** 시각을 말하듯이: "09:00" → "오전 9시", "18:00" → "저녁 6시", "22:30" → "밤 10시 30분", "23:59" → "자정" (서버의 TextUtil.koTime 과 같은 규칙) */
function hm(time) {
  if (!time) return '';
  const [h, m] = String(time).split(':').map(Number);
  if (h === 23 && m === 59) return '자정';
  const part = h < 6 ? '새벽' : h < 12 ? '오전' : h === 12 ? '낮' : h < 18 ? '오후' : h < 21 ? '저녁' : '밤';
  return `${part} ${h % 12 === 0 ? 12 : h % 12}시` + (m ? ` ${m}분` : '');
}

// ---------------------------------------------------------------- 자동 새로 고침
/** 15초마다 work() 를 부른다. 창이 가려져 있을 때는 쉬고, 다시 보이면 바로 한 번 부른다. 돌려주는 함수를 부르면 멈춘다. */
function every15s(work) {
  const tick = () => { if (!document.hidden) work().catch(() => { /* 다음 차례에 다시 */ }); };
  const timer = setInterval(tick, 15000);
  document.addEventListener('visibilitychange', tick);
  return () => { clearInterval(timer); document.removeEventListener('visibilitychange', tick); };
}

// ---------------------------------------------------------------- 지도 (카카오맵 → 안 되면 Leaflet)
/**
 * 지도를 하나 연다. 카카오맵(config.js 의 JavaScript 키)을 먼저 쓰고, 못 불러오면 Leaflet + OpenStreetMap 으로 그린다.
 * 카카오맵은 카카오 개발자 사이트에 등록한 주소에서만 뜬다 → 등록하지 않은 주소(다른 PC 의 localhost 등)에서는 저절로 Leaflet 이 된다.
 * 두 지도의 쓰는 법이 달라서, 화면 코드는 아래 여덟 가지 동작만 쓴다. 좌표는 언제나 [위도, 경도], 확대 단계는 Leaflet 기준(클수록 가깝다).
 *   view(점, 단계) · zoom() · fit(점들) · resize() · onClick((위도, 경도) => …)
 *   marker(점, { draggable, opacity, popup }) → { move(점), onClick(fn), onDragEnd((위도, 경도) => …) }
 *   circle(점, 반경m, 색, 채움, popup) → { show(true/false) }       dot(점, 설명) — 기준 위치의 파란 점
 * @returns 지도를 하나도 못 불러오면 null — 화면은 목록만으로도 쓸 수 있게 만든다
 */
async function openMap(container, center, zoom, options) {
  let useKakao = false;
  if (addressSearchEnabled()) { try { await loadKakao(); useKakao = true; } catch (e) { /* 아래에서 Leaflet */ } }
  if (!useKakao && !window.L) return null;
  container.replaceChildren();
  if (useKakao) {
    const K = kakao.maps, at = p => new K.LatLng(+p[0], +p[1]), level = z => Math.min(14, Math.max(1, 19 - z));
    const map = new K.Map(container, { center: at(center), level: level(zoom) });
    map.addControl(new K.ZoomControl(), K.ControlPosition.RIGHT);
    const info = new K.InfoWindow({ removable: true });
    const say = (p, node) => { info.setContent(el('div', { class: 'map-popup' }, node)); info.setPosition(at(p)); info.open(map); };
    return {
      engine: 'kakao',
      view: (p, z) => { map.setLevel(level(z)); map.setCenter(at(p)); },
      zoom: () => 19 - map.getLevel(),
      fit: points => { const b = new K.LatLngBounds(); points.forEach(p => b.extend(at(p))); map.setBounds(b, 30, 30, 30, 30); },
      resize: () => { const c = map.getCenter(); map.relayout(); map.setCenter(c); },
      onClick: fn => K.event.addListener(map, 'click', ev => fn(ev.latLng.getLat(), ev.latLng.getLng())),
      marker: (p, o = {}) => {
        const m = new K.Marker({ position: at(p), map, draggable: !!o.draggable, opacity: o.opacity ?? 1 });
        if (o.popup) K.event.addListener(m, 'click', () => { const q = m.getPosition(); say([q.getLat(), q.getLng()], o.popup()); });
        return { move: q => m.setPosition(at(q)), onClick: fn => K.event.addListener(m, 'click', fn),
          onDragEnd: fn => K.event.addListener(m, 'dragend', () => { const q = m.getPosition(); fn(q.getLat(), q.getLng()); }) };
      },
      circle: (p, radius, color, fill, popup) => {
        const c = new K.Circle({ center: at(p), radius, strokeWeight: 1, strokeColor: color, strokeOpacity: 0.9, fillColor: color, fillOpacity: fill });
        K.event.addListener(c, 'click', () => say(p, popup()));
        return { show: on => c.setMap(on ? map : null) };
      },
      dot: (p, text) => { new K.CustomOverlay({ map, position: at(p), content: el('div', { class: 'map-dot', title: text }), zIndex: 3 }); },
    };
  }
  const map = L.map(container, { preferCanvas: !!(options && options.many) }).setView(center, zoom);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '© OpenStreetMap' }).addTo(map);
  setTimeout(() => map.invalidateSize(), 50);
  return {
    engine: 'leaflet',
    view: (p, z) => map.setView(p, z),
    zoom: () => map.getZoom(),
    fit: points => map.fitBounds(points, { padding: [30, 30] }),
    resize: () => map.invalidateSize(),
    onClick: fn => map.on('click', ev => fn(ev.latlng.lat, ev.latlng.lng)),
    marker: (p, o = {}) => {
      const m = L.marker(p, { draggable: !!o.draggable, opacity: o.opacity ?? 1 }).addTo(map);
      if (o.popup) m.bindPopup(() => o.popup());
      return { move: q => m.setLatLng(q), onClick: fn => m.on('click', fn),
        onDragEnd: fn => m.on('dragend', () => { const q = m.getLatLng(); fn(q.lat, q.lng); }) };
    },
    circle: (p, radius, color, fill, popup) => {
      const c = L.circle(p, { radius, color, weight: 1, fillColor: color, fillOpacity: fill }).bindPopup(() => popup());
      return { show: on => on ? c.addTo(map) : c.remove() };
    },
    dot: (p, text) => { L.circleMarker(p, { radius: 9, color: '#0b5cad', fillColor: '#0b5cad', fillOpacity: 0.9 }).addTo(map).bindPopup(el('span', {}, text)); },
  };
}

/** 걸어서 몇 분: 직선거리 × 1.3(길은 돌아간다) ÷ 분속 48m(어르신 걸음, 초속 0.8m). 360m → 약 10분. 어림값이다 */
const walkMinutes = meters => Math.max(1, Math.ceil(meters * 1.3 / 48));

/**
 * 쉼터 한 곳의 "걸어서 약 N분 · 거리". 서버가 실제 길 기준 값(walkMinutes · walkDistanceM, 카카오 도보 경로)을 줬으면 그것을,
 * 못 받았으면(키 없음 · 실패 · 하루 한도) 직선거리로 어림한 값을 쓴다.
 */
const walkText = s => s.walkMinutes
  ? '걸어서 약 ' + s.walkMinutes + '분 · 길 따라 ' + s.walkDistanceM + 'm'
  : '걸어서 약 ' + walkMinutes(s.distanceM) + '분 · 직선 ' + s.distanceM + 'm';

/** 카카오맵 길찾기 주소 — 도착지만 넣는다. 출발지는 카카오맵이 그 휴대폰의 현재 위치로 잡는다 (집 좌표를 주소에 싣지 않는다) */
const routeLink = s => 'https://map.kakao.com/link/to/' + encodeURIComponent(String(s.shelterName).replace(/[,\/]/g, ' ')) + ',' + s.latitude + ',' + s.longitude;
const routeButton = s => el('a', { class: 'btn ghost', href: routeLink(s), target: '_blank', rel: 'noopener' }, '길찾기 (카카오맵)');

/** 추천 결과 지도: 기준 위치(파란 점) + 후보 쉼터. 추천된 곳은 진하게, 빠진 곳은 흐리게 */
async function drawMap(container, center, shelters, onPick) {
  const kit = await openMap(container, center || [37.4563, 126.7052], 16);
  if (!kit) { container.replaceChildren(el('p', { class: 'muted' }, '지도를 불러오지 못했어요. 아래 목록으로 안내합니다.')); return null; }
  const points = [];
  if (center) { kit.dot(center, '기준 위치'); points.push(center); }
  shelters.forEach((s, i) => {
    const selected = s.decisionCode === 'SELECTED';
    const marker = kit.marker([s.latitude, s.longitude], { opacity: selected ? 1 : 0.45,
      popup: () => el('span', {}, (selected ? s.rankNo + '. ' : '') + s.shelterName) });   // 글자로만 넣는다 (쉼터 이름은 외부 데이터)
    if (onPick) marker.onClick(() => onPick(i));
    if (selected) points.push([s.latitude, s.longitude]);
  });
  if (points.length > 1) kit.fit(points);
  return kit;
}

/** 인천 군·구의 대략적인 가운데 (집 위치를 고르는 지도가 처음 보여 줄 곳. 정확한 값일 필요는 없다) */
const REGION_CENTER = {
  '미추홀구': [37.4635, 126.6503], '연수구': [37.4102, 126.6783], '남동구': [37.4470, 126.7310], '부평구': [37.5070, 126.7219],
  '계양구': [37.5372, 126.7377], '서해구': [37.5455, 126.6760], '제물포구': [37.4738, 126.6322], '영종구': [37.4930, 126.5340],
  '검단구': [37.6020, 126.6600], '강화군': [37.7467, 126.4880], '옹진군': [37.2560, 126.4830],
};

/**
 * 집 위치를 고르는 지도. 지도를 누르면(또는 표시를 끌면) onPick(위도, 경도) 를 부른다.
 * @param point 이미 정해진 위치 [위도, 경도] 또는 null   @param fallback 위치가 없을 때 보여 줄 곳
 * @returns { move(위도, 경도, 그쪽으로 옮길지), show(가운데) } — 밖에서 표시를 옮길 때 쓴다
 */
function pickMap(container, point, fallback, onPick) {
  let kit = null, marker = null, wanted = point;   // 지도가 열리기 전에 move() 가 불리면 wanted 에 적어 두었다가 열린 뒤 찍는다
  const move = (lat, lng, recenter) => {
    wanted = [lat, lng];
    if (!kit) return;
    if (!marker) { marker = kit.marker([lat, lng], { draggable: true }); marker.onDragEnd(onPick); }
    else marker.move([lat, lng]);
    if (recenter) kit.view([lat, lng], Math.max(kit.zoom(), 16));
  };
  openMap(container, point || fallback, point ? 17 : 14).then(opened => {
    if (!opened) { container.replaceChildren(el('p', { class: 'muted small' }, '지도를 불러오지 못했어요. "주소로 찾기"나 "지금 내 위치"를 이용해 주세요.')); return; }
    kit = opened;
    if (wanted) move(wanted[0], wanted[1]);
    kit.onClick((lat, lng) => { move(lat, lng); onPick(lat, lng); });
    // 접혀 있던 영역(정보 수정)이 펼쳐지면 지도 상자의 크기가 바뀐다 → 그때 지도를 다시 맞춘다
    new ResizeObserver(() => kit.resize()).observe(container);
  });
  return { move, show: center => { if (kit) kit.view(center, 14); } };
}

// ================================================================ 주소 검색 (도로명 · 지번 → 위도 · 경도)
/** 바깥 스크립트를 한 번만 불러온다 */
function loadScript(src) {
  return new Promise((resolve, reject) => {
    const found = document.querySelector(`script[data-src="${src}"]`);
    if (found) return found.dataset.ready ? resolve() : found.addEventListener('load', resolve);
    const script = el('script', { src, 'data-src': src });
    script.addEventListener('load', () => { script.dataset.ready = '1'; resolve(); });
    script.addEventListener('error', () => { script.remove(); reject(new Error('스크립트를 불러오지 못했습니다: ' + src)); });
    document.head.append(script);
  });
}

/** 카카오 지도 · "주소로 찾기"를 쓸 수 있는가 (config.js 에 카카오 JavaScript 키가 있는가) */
const addressSearchEnabled = () => !!(window.SUMTEO_CONFIG && window.SUMTEO_CONFIG.kakaoJsKey);

/** 카카오 지도 SDK 를 한 번만 불러온다 (지도 + 주소→좌표 변환). 등록되지 않은 주소에서 열면 실패한다 */
let kakaoReady = null;
function loadKakao() {
  if (!kakaoReady) {
    kakaoReady = loadScript(`https://dapi.kakao.com/v2/maps/sdk.js?appkey=${window.SUMTEO_CONFIG.kakaoJsKey}&libraries=services&autoload=false`)
      .then(() => new Promise(resolve => kakao.maps.load(resolve)));
    kakaoReady.catch(() => { kakaoReady = null; });
  }
  return kakaoReady;
}

/**
 * 주소 검색 창을 box 안에 띄운다. 주소를 고르면 좌표로 바꿔 onFound 에 넘긴다.
 *   ① 카카오(다음) 우편번호 서비스 — 도로명 · 지번 · 건물 이름으로 찾는 창 (키가 필요 없다)
 *   ② 카카오 지도 API 의 주소 → 좌표 변환 (JavaScript 키가 필요하다)
 * 서버는 지금처럼 위도 · 경도만 받는다. 주소를 좌표로 바꾸는 일은 화면에서 끝난다.
 * @param onFound ({ lat, lng, address, sido, sigungu }) => void
 */
async function openAddressSearch(box, onFound) {
  try {
    await loadScript('https://t1.daumcdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js');
    await loadKakao();
  } catch (e) {
    return toast('주소 검색을 불러오지 못했어요. 지도에서 골라 주세요.', true);
  }
  box.classList.remove('hidden');
  new daum.Postcode({
    width: '100%', height: '100%',
    oncomplete: data => {
      box.classList.add('hidden');
      const address = data.roadAddress || data.jibunAddress;
      new kakao.maps.services.Geocoder().addressSearch(address, (result, status) => {
        if (status !== kakao.maps.services.Status.OK || !result.length) return toast('이 주소의 위치를 찾지 못했어요. 지도에서 골라 주세요.', true);
        onFound({ lat: +result[0].y, lng: +result[0].x, address, sido: data.sido, sigungu: data.sigungu });
      });
    },
  }).embed(box);
}
