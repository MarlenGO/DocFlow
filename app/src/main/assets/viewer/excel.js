'use strict';
/* Excel: показ листов, правка ячеек и пересчёт формул. В файле меняются только затронутые ячейки. */
const IDX = '000000FFFFFFFF000000FF000000FFFFFF00FF00FF00FFFF000000FFFFFFFF000000FF000000FFFFFF00FF00FF00FFFF800000008000000080808000800080008080C0C0C08080809999FF993366FFFFCCCCFFFF660066FF80800066CCCCCCFF000080FF00FFFFFF0000FFFF8000808000000080800000FF00CCFFCCFFFFCCFFCCFFFF9999CCFFFF99CCCC99FFFFCC993366FF33CCCC99CC00FFCC00FF9900FF6600666699969696003366339966003300333300993300993366333399333333'.match(/.{6}/g);
const colName = n => { let s = ''; for (n++; n; n = (n - 1) / 26 | 0) s = String.fromCharCode(65 + (n - 1) % 26) + s; return s; };
const colNum = a => [...a.match(/[A-Z]+/)[0]].reduce((n, c) => n * 26 + c.charCodeAt(0) - 64, 0) - 1;
const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const els = (n, t) => n ? [...n.getElementsByTagNameNS('*', t)] : [], el = (n, t) => els(n, t)[0], kid = (n, t) => n && [...n.children].find(c => c.localName === t);
const BUILTIN = { 1: '0', 2: '0.00', 3: '#,##0', 4: '#,##0.00', 9: '0%', 10: '0.00%', 14: 'dd.mm.yyyy', 15: 'd-mmm-yy', 16: 'd-mmm', 17: 'mmm-yy', 18: 'h:mm', 19: 'h:mm:ss', 20: 'h:mm', 21: 'h:mm:ss', 22: 'dd.mm.yyyy h:mm', 37: '#,##0', 38: '#,##0', 39: '#,##0.00', 40: '#,##0.00', 45: 'mm:ss', 46: 'h:mm:ss', 47: 'mm:ss' };
const MON = ['янв', 'фев', 'мар', 'апр', 'май', 'июн', 'июл', 'авг', 'сен', 'окт', 'ноя', 'дек'], P2 = n => String(n).padStart(2, '0');
function fmt(v, f) {
  if (!f || f === 'General' || f === '@') return String(+(+v).toPrecision(11)).replace('.', ',');
  const parts = f.split(';'); let neg = v < 0; const sec = neg && parts[1] ? parts[1] : v === 0 && parts[2] ? parts[2] : parts[0];
  const bare = sec.replace(/"[^"]*"|\\.|\[[^\]]*\]|_./g, '');
  if (/[ymdhs]/i.test(bare)) {
    const d = new Date(Math.round((v - 25569) * 86400) * 1000); let hour = false;
    return sec.replace(/\[[^\]]*\]|_./g, '').replace(/"([^"]*)"|\\(.)|y+|m+|d+|h+|s+/gi, (t, q, e) => {
      if (q !== undefined) return q; if (e) return e; const c = t[0].toLowerCase(), n = t.length;
      if (c === 'y') return n > 2 ? d.getUTCFullYear() : P2(d.getUTCFullYear() % 100);
      if (c === 'h') { hour = true; return n > 1 ? P2(d.getUTCHours()) : d.getUTCHours(); }
      if (c === 's') return P2(d.getUTCSeconds());
      if (c === 'd') return n > 1 ? P2(d.getUTCDate()) : d.getUTCDate();
      if (hour) { hour = false; return P2(d.getUTCMinutes()); }
      return n > 2 ? MON[d.getUTCMonth()] : n > 1 ? P2(d.getUTCMonth() + 1) : d.getUTCMonth() + 1;
    });
  }
  const num = bare.match(/[#0?][#0?,.]*/); if (!num) return sec.replace(/["\\]/g, '');
  let x = Math.abs(v); if (bare.includes('%')) x *= 100;
  const dec = (num[0].split('.')[1] || ''), min = (dec.match(/0/g) || []).length;
  let s = x.toFixed(dec.length); while (s.includes('.') && dec.length - 0 > min && s.endsWith('0') && s.split('.')[1].length > min) s = s.slice(0, -1);
  let [a, b] = s.replace(/\.$/, '').split('.'); if (num[0].includes(',')) a = a.replace(/\B(?=(\d{3})+$)/g, '\u00a0');
  const body = b ? a + ',' + b : a; let put = false;
  let out = sec.replace(/\[\$([^\-\]]*)[^\]]*\]/g, '"$1"').replace(/\[[^\]]*\]|_./g, '').replace(/\*./g, '').replace(/"([^"]*)"|\\(.)|[#0?][#0?,.]*/g, (t, q, e) => q !== undefined ? q : e ? e : put ? '' : (put = true, body));
  if (neg && !parts[1] && +x.toFixed(dec.length) !== 0) out = '-' + out;
  return out.trim();
}

const NX = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main';
const isDate = f => !!f && f !== 'General' && /[ymdhs]/i.test(f.replace(/"[^"]*"|\\.|\[[^\]]*\]|_./g, ''));
const RU = { 'СУММ': 'SUM', 'СРЗНАЧ': 'AVERAGE', 'МИН': 'MIN', 'МАКС': 'MAX', 'СЧЁТ': 'COUNT', 'СЧЕТ': 'COUNT', 'СЧЁТЗ': 'COUNTA', 'СЧЕТЗ': 'COUNTA', 'ЕСЛИ': 'IF', 'ЕСЛИОШИБКА': 'IFERROR', 'И': 'AND', 'ИЛИ': 'OR', 'НЕ': 'NOT', 'ОКРУГЛ': 'ROUND', 'СУММЕСЛИ': 'SUMIF', 'СЧЁТЕСЛИ': 'COUNTIF', 'СЧЕТЕСЛИ': 'COUNTIF', 'ПРОИЗВЕД': 'PRODUCT', 'ВПР': 'VLOOKUP', 'СЕГОДНЯ': 'TODAY', 'СЦЕПИТЬ': 'CONCATENATE', 'ABS': 'ABS', 'СТЕПЕНЬ': 'POWER', 'КОРЕНЬ': 'SQRT', 'ЦЕЛОЕ': 'INT' };
const outside = (f, fn) => f.split(/("(?:[^"]|"")*")/).map((p, i) => i % 2 ? p : fn(p)).join('');
/** =СУММ(A1;B1) и =SUM(A1,B1) означают одно и то же. */
const toFile = f => outside(f, p => { if (f.includes(';')) p = p.replace(/(\d),(\d)/g, '$1.$2').replace(/;/g, ','); return p.replace(/[А-ЯЁа-яё]+(?=\s*\()/g, w => RU[w.toUpperCase()] || w); });
/** Общие формулы Excel хранит один раз: для остальных ячеек сдвигаем ссылки. */
const shift = (f, dr, dc) => outside(f, p => p.replace(/(^|[^A-Za-z0-9_.$])(\$?)([A-Z]{1,3})(\$?)(\d+)(?![\d(A-Za-z_])/g, (t, b, a, c, d, r) => b + a + (a ? c : colName(colNum(c + '1') + dc)) + d + (d ? r : +r + dr)));

const Excel = { async show(buf, root) {
  const zip = await JSZip.loadAsync(buf), xml = async p => { const f = zip.file(p.replace(/^\//, '')); return f ? new DOMParser().parseFromString(await f.async('string'), 'application/xml') : null; };
  const wb = await xml('xl/workbook.xml'), rel = {}; els(await xml('xl/_rels/workbook.xml.rels'), 'Relationship').forEach(r => { const t = r.getAttribute('Target'); rel[r.getAttribute('Id')] = (t[0] === '/' ? t.slice(1) : 'xl/' + t); });
  const sst = els(await xml('xl/sharedStrings.xml'), 'si').map(si => els(si, 't').filter(t => t.parentNode.localName !== 'rPh').map(t => t.textContent).join(''));
  const themeX = el(await xml('xl/theme/theme1.xml'), 'clrScheme'), th = themeX ? [...themeX.children].map(c => { const k = c.children[0]; return k.getAttribute('lastClr') || k.getAttribute('val'); }) : [];
  const theme = [th[1], th[0], th[3], th[2], ...th.slice(4)];
  const color = n => {
    if (!n) return ''; let h = n.getAttribute('rgb'); if (h) h = h.slice(-6); else if (n.hasAttribute('theme')) h = theme[+n.getAttribute('theme')]; else if (n.hasAttribute('indexed')) h = IDX[+n.getAttribute('indexed')];
    if (!h) return ''; const t = +n.getAttribute('tint') || 0;
    return '#' + h.match(/../g).map(x => { let v = parseInt(x, 16); v = t < 0 ? v * (1 + t) : v + (255 - v) * t; return Math.round(v).toString(16).padStart(2, '0'); }).join('');
  };
  const st = await xml('xl/styles.xml'), nf = { ...BUILTIN }; els(st, 'numFmt').forEach(n => { nf[n.getAttribute('numFmtId')] = n.getAttribute('formatCode'); });
  const on = n => n && !['0', 'false'].includes(n.getAttribute('val'));
  const fonts = [...(el(st, 'fonts')?.children || [])].map(f => {
    const g = t => kid(f, t), z = g('sz'), c = color(g('color')), n = g('name'); let s = '';
    if (z) s += `font-size:${(+z.getAttribute('val') * 4 / 3).toFixed(1)}px;`; if (on(g('b'))) s += 'font-weight:700;'; if (on(g('i'))) s += 'font-style:italic;';
    if (g('u')) s += 'text-decoration:underline;'; if (on(g('strike'))) s += 'text-decoration:line-through;'; if (c) s += `color:${c};`;
    if (n && n.getAttribute('val') !== 'Calibri') s += `font-family:'${n.getAttribute('val').replace(/['";<>&]/g, '')}',Calibri;`; return s;
  });
  const fills = [...(el(st, 'fills')?.children || [])].map(f => { const p = kid(f, 'patternFill'); return p && p.getAttribute('patternType') === 'solid' ? color(kid(p, 'fgColor')) : ''; });
  const W = { thin: '1px solid', medium: '2px solid', thick: '3px solid', double: '3px double', dashed: '1px dashed', dotted: '1px dotted', hair: '1px dotted', mediumDashed: '2px dashed' };
  const borders = [...(el(st, 'borders')?.children || [])].map(b => { const r = {}; for (const s of ['left', 'right', 'top', 'bottom']) { const n = kid(b, s), k = n && n.getAttribute('style'); if (k) r[s] = (W[k] || '1px solid') + ' ' + (color(kid(n, 'color')) || '#000'); } return r; });
  const look = x => {
    const a = kid(x, 'alignment'), i = k => +x.getAttribute(k) || 0; let s = fonts[i('fontId')] || ''; const f = fills[i('fillId')]; if (f) s += `background:${f};`;
    const h = a && a.getAttribute('horizontal'), v = a && a.getAttribute('vertical'), wrap = a && a.getAttribute('wrapText') === '1';
    if (v) s += `vertical-align:${v === 'center' ? 'middle' : v === 'top' ? 'top' : 'bottom'};`; if (wrap) s += 'white-space:pre-wrap;overflow-wrap:break-word;';
    if (a && +a.getAttribute('indent')) s += `padding-left:${3 + 9 * +a.getAttribute('indent')}px;`;
    return { s, h: h && h !== 'general' ? h.replace('Continuous', '') : '', b: borders[i('borderId')] || {}, f: nf[i('numFmtId')] };
  };
  const xfNodes = el(st, 'cellXfs'), xfs = [...(xfNodes?.children || [])].map(look), plain = { s: '', b: {}, h: '' };
  let stylesDirty = false; const dated = {};
  const styleWith = (s, id) => {
    const k = s + ':' + id; if (dated[k] !== undefined) return dated[k]; if (!xfNodes) return s;
    const x = xfNodes.children[s].cloneNode(true); x.setAttribute('numFmtId', id); x.setAttribute('applyNumberFormat', '1'); xfNodes.append(x); xfNodes.setAttribute('count', xfNodes.children.length);
    stylesDirty = true; xfs.push(look(x)); return dated[k] = xfs.length - 1;
  };

  /* ----- листы ----- */
  const all = els(wb, 'sheet').map(s => ({ name: s.getAttribute('name'), hidden: /idden/.test(s.getAttribute('state') || ''), path: rel[s.getAttribute('r:id')] || '' })).filter(s => /worksheets/.test(s.path));
  const sheets = all.filter(s => !s.hidden);
  if (!sheets.length) throw new Error('В этом файле нет листов с таблицами.');
  /** Ячейка: v — значение (число, строка, логическое или null), f — формула, e — код ошибки. */
  const shown = q => q.e ? q.e : q.v === null ? '' : typeof q.v === 'boolean' ? (q.v ? 'ИСТИНА' : 'ЛОЖЬ') : typeof q.v === 'number' ? fmt(q.v, q.xf.f) : q.v;
  const side = q => q.xf.h || (q.e || typeof q.v === 'boolean' ? 'center' : typeof q.v === 'number' ? 'right' : '');
  async function model(sh) {
    if (sh.cells) return sh;
    const x = sh.x = await xml(sh.path), cells = sh.cells = {}, hs = sh.hs = {}, share = {}; sh.formulas = new Map(); let mr = 0, mc = 0, r = -1;
    for (const row of kid(x.documentElement, 'sheetData')?.children || []) {
      r = row.hasAttribute('r') ? +row.getAttribute('r') - 1 : r + 1; row.setAttribute('r', r + 1); let c = -1; const o = cells[r] = {};
      hs[r] = row.getAttribute('hidden') === '1' ? 0 : row.hasAttribute('ht') ? +row.getAttribute('ht') * 4 / 3 : null;
      for (const n of row.children) {
        c = n.hasAttribute('r') ? colNum(n.getAttribute('r')) : c + 1; if (!n.hasAttribute('r')) n.setAttribute('r', colName(c) + (r + 1));
        const t = n.getAttribute('t'), v = kid(n, 'v')?.textContent, f = kid(n, 'f'), s = +n.getAttribute('s') || 0, q = o[c] = { n, s, xf: xfs[s] || plain, v: null, e: null, f: null };
        if (t === 's') q.v = sst[+v] ?? ''; else if (t === 'inlineStr') q.v = els(n, 't').map(z => z.textContent).join(''); else if (v != null) { if (t === 'b') q.v = v === '1'; else if (t === 'e') q.e = v; else q.v = t === 'str' ? v : +v; }
        if (f) {
          const k = f.getAttribute('t'), si = f.getAttribute('si');
          if (k === 'shared') { if (f.textContent) share[si] = { f: f.textContent, r, c }; q.shared = true; const b = share[si]; q.f = b ? shift(b.f, r - b.r, c - b.c) : f.textContent; }
          else { q.f = f.textContent; if (k === 'array' || k === 'dataTable') q.fixed = true; }
          sh.formulas.set(r + ',' + c, q);
        }
        mc = Math.max(mc, c);
      } mr = Math.max(mr, r);
    }
    const span = sh.span = {}, skip = sh.skip = new Set(); els(x, 'mergeCell').forEach(m => { const [a, b = a] = m.getAttribute('ref').split(':'), r1 = parseInt(a.match(/\d+/)) - 1, r2 = parseInt(b.match(/\d+/)) - 1, c1 = colNum(a), c2 = colNum(b);
      span[r1 + ',' + c1] = [r2 - r1 + 1, c2 - c1 + 1]; if ((r2 - r1) * (c2 - c1) < 1e5) for (let p = r1; p <= r2; p++) for (let q = c1; q <= c2; q++) if (p !== r1 || q !== c1) skip.add(p + ',' + q); mc = Math.max(mc, Math.min(c2, 300)); mr = Math.max(mr, r2); });
    sh.mr = mr; sh.mc = Math.max(mc + 2, 7); sh.last = Math.max(mr + 10, 40);
    const px = w => Math.round(w * 7 + 5), ws = sh.ws = Array(sh.mc + 1).fill(px(+(el(x, 'sheetFormatPr')?.getAttribute('defaultColWidth') || 8.43))), cs = sh.cs = {};
    els(x, 'col').forEach(c => { for (let k = +c.getAttribute('min') - 1; k < Math.min(+c.getAttribute('max'), sh.mc + 1); k++) { if (c.hasAttribute('width')) ws[k] = px(+c.getAttribute('width')); if (c.getAttribute('hidden') === '1') ws[k] = 0; cs[k] = +c.getAttribute('style') || 0; } });
    return sh;
  }

  /* Число, которое не влезло в столбец, нельзя обрезать: Excel округляет дробь или показывает ###. */
  const pen = document.createElement('canvas').getContext('2d');
  const wide = (t, q) => { const g = (k, d) => (q.xf.s.match(new RegExp(k + ':([^;]+)')) || [0, d])[1]; pen.font = `${g('font-weight', 400)} ${g('font-size', '14.7px')} ${g('font-family', 'Calibri')}`; return pen.measureText(t).width + 8; };
  function fit(q, t, w) {
    if (typeof q.v !== 'number' || q.e || wide(t, q) <= w) return t;
    if (!q.xf.f || q.xf.f === 'General') for (let d = 9; d >= 0; d--) { const r = fmt(+q.v.toFixed(d), 'General'); if ((+q.v.toFixed(d) || !q.v) && wide(r, q) <= w) return r; }
    return '#'.repeat(Math.max(1, Math.floor((w - 8) / 7.5)));
  }
  /** Введённое число или дата должны быть видны целиком: столбец расширяется, как в Excel. */
  function widen(sh, r, c) {
    const q = sh.cells[r][c], w = Math.ceil(wide(shown(q), q)) + 2; if (typeof q.v !== 'number' || q.f !== null || sh.span[r + ',' + c] || w <= sh.ws[c]) return false;
    const d = sh.x; let cols = kid(d.documentElement, 'cols'); if (!cols) { cols = mk(d, 'cols'); d.documentElement.insertBefore(cols, kid(d.documentElement, 'sheetData')); }
    const n = c + 1, hit = [...cols.children].find(x => +x.getAttribute('min') <= n && +x.getAttribute('max') >= n), one = hit ? hit.cloneNode(false) : mk(d, 'col');
    if (hit) { const a = +hit.getAttribute('min'), b = +hit.getAttribute('max'); if (a < n) { const l = hit.cloneNode(false); l.setAttribute('max', n - 1); hit.before(l); } hit.before(one); if (b > n) hit.setAttribute('min', n + 1); else hit.remove(); }
    else cols.insertBefore(one, [...cols.children].find(x => +x.getAttribute('min') > n) || null);
    one.setAttribute('min', n); one.setAttribute('max', n); one.setAttribute('width', ((w - 5) / 7).toFixed(2)); one.setAttribute('customWidth', '1'); sh.ws[c] = w; return true;
  }

  /* ----- показ ----- */
  root.innerHTML = '<div id="fx"><b></b><span></span><input aria-label="Значение ячейки" autocomplete="off" autocapitalize="off" spellcheck="false" enterkeyhint="done"><button id="kb" aria-label="Сменить клавиатуру">абв</button><button id="ok" aria-label="Готово">✓</button></div><div id="grid"></div><div id="tabs"></div>';
  const [addr, val, inp, kb, okb] = root.querySelector('#fx').children, grid = root.querySelector('#grid'), tabs = root.querySelector('#tabs');
  let cur = null, sel = null, editing = false, z = 1; const undo = [], redo = [];
  const raw = q => { if (!q) return ''; if (q.f) return '=' + q.f; if (q.e) return q.e; if (typeof q.v === 'number') { if (isDate(q.xf.f)) return fmt(q.v, q.v % 1 ? 'dd.mm.yyyy h:mm' : 'dd.mm.yyyy'); if ((q.xf.f || '').includes('%')) return fmt(q.v * 100) + '%'; return String(q.v).replace('.', ','); } return shown(q); };
  function line(r) {
    const sh = cur, o = sh.cells[r] || {}, h = sh.hs[r]; if (h === 0) return ''; let s = `<tr data-r="${r}" style="height:${Math.round(h || 20)}px"><th>${r + 1}</th>`;
    for (let c = 0; c <= sh.mc; c++) {
      const key = r + ',' + c; if (sh.skip.has(key)) continue; const q = o[c], m = sh.span[key], t = q ? (m ? shown(q) : fit(q, shown(q), sh.ws[c])) : '', a = q ? side(q) : ''; let css = '';
      if (q) { css = q.xf.s + (a ? `text-align:${a};` : ''); for (const b in q.xf.b) if (b === 'right' || b === 'bottom' || (b === 'left' && c === 0) || (b === 'top' && r === 0) || (b === 'top' && !sh.cells[r - 1]?.[c]?.xf.b.bottom) || (b === 'left' && !o[c - 1]?.xf.b.right)) css += `border-${b}:${q.xf.b[b]};`; const nx = o[c + 1]; if (t && (a === 'right' || m || (nx && (nx.v !== null || nx.e)))) css += 'overflow:hidden;'; }
      s += `<td data-a="${key}"${m ? ` rowspan="${m[0]}" colspan="${m[1]}"` : ''}${css ? ` style="${esc(css)}"` : ''}>${esc(t)}</td>`;
    } return s + '</tr>';
  }
  const td = (r, c) => grid.querySelector(`td[data-a="${r},${c}"]`);
  const redraw = r => { const t = grid.querySelector(`tr[data-r="${r}"]`); if (t) t.outerHTML = line(r); };
  function mark() { grid.querySelector('.sel')?.classList.remove('sel'); if (sel) td(sel[0], sel[1])?.classList.add('sel'); }
  function select(r, c) { sel = [r, c]; mark(); const t = raw(cur.cells[r]?.[c]); addr.textContent = colName(c) + (r + 1); val.textContent = t; inp.value = t; inp.dataset.old = t; const q = cur.cells[r]?.[c]; pad(!!q && !q.f && typeof q.v === 'number' && !isDate(q.xf.f)); }
  const pad = num => { inp.inputMode = num ? 'decimal' : 'text'; kb.textContent = num ? 'абв' : '123'; };
  async function open(sh) {
    commit(); cur = await model(sh); sel = null; [...tabs.children].forEach((b, j) => b.classList.toggle('on', sheets[j] === sh)); addr.textContent = val.textContent = inp.value = inp.dataset.old = '';
    const total = 36 + sh.ws.reduce((a, b) => a + b, 0);
    grid.innerHTML = `<table style="width:${total}px"><colgroup><col style="width:36px">${sh.ws.map(w => `<col style="width:${w}px">`).join('')}</colgroup><thead><tr><th></th>${sh.ws.map((_, c) => `<th>${colName(c)}</th>`).join('')}</tr></thead><tbody></tbody></table>`;
    const body = grid.querySelector('tbody'); let done = 0; if (z !== 1) grid.firstElementChild.style.zoom = z;
    const add = () => { const n = Math.min(sh.last, done + 1000); let s = ''; for (; done < n; done++) s += line(done); body.insertAdjacentHTML('beforeend', s); };
    add(); grid.onscroll = () => { if (done < sh.last && grid.scrollTop + grid.clientHeight * 3 > grid.scrollHeight) add(); }; grid.scrollTo(0, 0);
  }

  /* ----- пересчёт ----- */
  const byName = n => all.find(s => s.name.toLowerCase() === n.toLowerCase());
  const names = {}; els(wb, 'definedName').forEach(n => { if (!n.hasAttribute('localSheetId')) names[n.getAttribute('name')] = n.textContent; });
  const REF = /(?:('(?:[^']|'')+'|[A-Za-zА-Яа-яЁё0-9_.]+)!)?\$?([A-Z]{1,3})\$?(\d+)(?::\$?([A-Z]{1,3})\$?(\d+))?(?![\d(A-Za-z_])|(?:('(?:[^']|'')+'|[A-Za-zА-Яа-яЁё0-9_.]+)!)?\$?([A-Z]{1,3}):\$?([A-Z]{1,3})(?![\d(A-Za-z_])/g;
  function refs(f, sh, deep) {
    const out = []; const un = s => s ? s.replace(/^'|'$/g, '').replace(/''/g, "'") : sh.name;
    if (!deep) for (const n in names) if (new RegExp('(^|[^\\p{L}\\d_.])' + n.replace(/[.\\?]/g, '\\$&') + '(?![\\p{L}\\d_.(!])', 'iu').test(f)) out.push(...refs(names[n], sh, true));
    outside(f, p => { for (const m of p.matchAll(REF)) out.push(m[2] ? { s: un(m[1]), r1: +m[3] - 1, c1: colNum(m[2] + '1'), r2: +(m[5] || m[3]) - 1, c2: colNum((m[4] || m[2]) + '1') } : { s: un(m[6]), r1: 0, r2: 1e7, c1: colNum(m[7] + '1'), c2: colNum(m[8] + '1') }); return p; });
    return out;
  }
  const pending = new Set();
  /** Пересчитываем только то, что зависит от изменённой ячейки. Остальные значения Excel не трогаем. */
  function recalc(sh, r, c, self) {
    const list = []; for (const s of all) for (const [k, q] of s.formulas) { const [a, b] = k.split(',').map(Number); if (!q.refs || q.refsOf !== q.f) { q.refs = refs(q.f, s); q.refsOf = q.f; } list.push({ s, r: a, c: b, q }); }
    const hit = new Map(), queue = [{ s: sh, r, c }]; if (self) hit.set(sh.name + '!' + r + ',' + c, { s: sh, r, c, q: sh.cells[r][c] });
    while (queue.length) { const a = queue.pop(); for (const x of list) { const k = x.s.name + '!' + x.r + ',' + x.c; if (hit.has(k)) continue; if (x.q.refs.some(f => f.s.toLowerCase() === a.s.name.toLowerCase() && a.r >= f.r1 && a.r <= f.r2 && a.c >= f.c1 && a.c <= f.c2)) { hit.set(k, x); queue.push(x); } } }
    const state = new Map(), get = (s, a, b) => { const k = s.name + '!' + a + ',' + b, x = hit.get(k); if (x) calc(k, x); const q = s.cells[a]?.[b]; return !q ? null : q.e ? FormulaParser.FormulaError.VALUE && errorOf(q.e) : q.v; };
    const parser = new FormulaParser({
      onCell: ({ sheet, row, col }) => { const s = byName(sheet); if (!s) throw new Error('лист'); return get(s, row - 1, col - 1); },
      onRange: ({ sheet, from, to }) => { const s = byName(sheet); if (!s) throw new Error('лист'); const o = [], rr = Math.min(to.row, s.mr + 1), cc = Math.min(to.col, s.mc + 1); for (let a = from.row; a <= Math.max(rr, from.row); a++) { const l = []; for (let b = from.col; b <= Math.max(cc, from.col); b++) l.push(get(s, a - 1, b - 1)); o.push(l); } return o; },
      onVariable: (n, sheet) => { const t = Object.keys(names).find(x => x.toLowerCase() === n.toLowerCase()), f = t && refs(names[t], byName(sheet), true)[0]; if (!f) throw new Error('имя'); return f.r1 === f.r2 && f.c1 === f.c2 ? { sheet: f.s, row: f.r1 + 1, col: f.c1 + 1 } : { sheet: f.s, from: { row: f.r1 + 1, col: f.c1 + 1 }, to: { row: f.r2 + 1, col: f.c2 + 1 } }; }
    });
    function calc(k, x) {
      if (state.has(k)) { if (state.get(k) === 1) state.set(k, 3); return; } state.set(k, 1); let v, bad = !!x.q.fixed;
      if (!bad) try { v = parser.parse(x.q.f, { sheet: x.s.name, row: x.r + 1, col: x.c + 1 }); while (Array.isArray(v)) v = v[0]; } catch (e) { bad = true; }
      if (state.get(k) === 3) bad = true; const er = v && typeof v === 'object' && (v._error || v.error || v.name); if (er === '#NAME?' || (v && typeof v === 'object' && !er)) bad = true;
      state.set(k, 2); if (bad) { pending.add(k); return; } pending.delete(k);
      if (er) { x.q.e = String(er); x.q.v = null; } else { x.q.e = null; x.q.v = v ?? 0; if (typeof x.q.v === 'number' && !isFinite(x.q.v)) { x.q.v = null; x.q.e = '#NUM!'; } }
      store(x.q); x.s.dirty = true;
    }
    for (const [k, x] of hit) calc(k, x);
    return [...hit.values()];
  }
  const errorOf = e => { const E = FormulaParser.FormulaError; return { '#DIV/0!': E.DIV0, '#N/A': E.NA, '#NAME?': E.NAME, '#NULL!': E.NULL, '#NUM!': E.NUM, '#REF!': E.REF }[e] || E.VALUE; };

  /* ----- запись ----- */
  const mk = (d, t, s) => { const n = d.createElementNS(NX, d.documentElement.prefix ? d.documentElement.prefix + ':' + t : t); if (s !== undefined) n.textContent = s; return n; };
  function store(q) {
    const n = q.n, d = n.ownerDocument, f = kid(n, 'f'); [...n.children].forEach(c => { if (c !== f && c.localName !== 'extLst') c.remove(); }); n.removeAttribute('t');
    if (q.f === null) f?.remove(); const put = v => { const e = mk(d, 'v', v); f && q.f !== null ? f.after(e) : n.prepend(e); };
    if (q.e) { n.setAttribute('t', 'e'); put(q.e); } else if (q.v === null) return; else if (typeof q.v === 'number') put(String(q.v)); else if (typeof q.v === 'boolean') { n.setAttribute('t', 'b'); put(q.v ? '1' : '0'); }
    else if (q.f !== null) { n.setAttribute('t', 'str'); put(q.v); }
    else { n.setAttribute('t', 'inlineStr'); const i = mk(d, 'is'), t = mk(d, 't', q.v); t.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve'); i.append(t); n.prepend(i); }
  }
  function cellAt(sh, r, c) {
    if (sh.cells[r]?.[c]) return sh.cells[r][c];
    const d = sh.x, data = kid(d.documentElement, 'sheetData'); let row = [...data.children].find(x => +x.getAttribute('r') >= r + 1);
    if (!row || +row.getAttribute('r') !== r + 1) { const n = mk(d, 'row'); n.setAttribute('r', r + 1); data.insertBefore(n, row || null); row = n; } row.removeAttribute('spans');
    const n = mk(d, 'c'); n.setAttribute('r', colName(c) + (r + 1)); const s = +row.getAttribute('s') || sh.cs[c] || 0; if (s) n.setAttribute('s', s);
    row.insertBefore(n, [...row.children].find(x => colNum(x.getAttribute('r')) > c) || null); (sh.cells[r] ||= {})[c] = { n, s, xf: xfs[s] || plain, v: null, e: null, f: null };
    sh.mr = Math.max(sh.mr, r); el(d, 'dimension')?.remove(); return sh.cells[r][c];
  }
  let formulasMoved = false;
  function parse(t, q) {
    const s = t.trim(); if (!s) return { v: null }; if (q.xf.f === '@') return { v: t }; if (s[0] === '=' && s.length > 1) return { f: toFile(s.slice(1)) }; if (s[0] === "'") return { v: s.slice(1) };
    if (/^(истина|true)$/i.test(s)) return { v: true }; if (/^(ложь|false)$/i.test(s)) return { v: false };
    const d = s.match(/^(\d{1,2})[./](\d{1,2})[./](\d{4}|\d{2})$/);
    if (d) { const y = d[3].length === 2 ? 2000 + +d[3] : +d[3], u = new Date(Date.UTC(y, d[2] - 1, +d[1])); if (u.getUTCDate() === +d[1] && u.getUTCMonth() === d[2] - 1 && y > 1900) return { v: u.getTime() / 864e5 + 25569, like: 14 }; }
    const n = s.replace(/[\s\u00a0]/g, '').replace(',', '.').replace(/[₸₽$€]$/, ''), m = n.match(/^([-+]?)(\d*\.?\d+|\d+\.)(%?)$/);
    if (m && !/^0\d/.test(m[2]) && m[2].replace('.', '').length <= 15 && !(m[1] === '+' && m[2].length > 9)) { let v = +(m[1] + m[2]); if (m[3]) return { v: +(v / 100).toPrecision(15), like: v % 1 ? 10 : 9 }; return { v }; }
    return { v: t };
  }
  function set(sh, r, c, text, keep) {
    const q = cellAt(sh, r, c), k = r + ',' + c, was = { sh, r, c, text: raw(q), s: q.s };
    // Главную ячейку общей формулы нельзя просто убрать: на неё опираются остальные.
    if (q.shared) for (const x of sh.formulas.values()) if (x.shared) { const f = kid(x.n, 'f'); f.removeAttribute('t'); f.removeAttribute('si'); f.removeAttribute('ref'); f.textContent = x.f; x.shared = false; }
    const p = parse(text, q); if (keep !== undefined && keep !== q.s) { q.s = keep; q.xf = xfs[keep] || plain; q.n.setAttribute('s', keep); }
    else if (p.like && (p.like === 14 ? !isDate(q.xf.f) : !(q.xf.f || '').includes('%'))) { q.s = styleWith(q.s, p.like); q.xf = xfs[q.s] || plain; q.n.setAttribute('s', q.s); }
    let f = kid(q.n, 'f'); if (q.f !== null || p.f) formulasMoved = true;
    if (p.f) { if (!f) { f = mk(sh.x, 'f'); q.n.prepend(f); } f.textContent = p.f; [...f.attributes].forEach(a => f.removeAttribute(a.name)); q.f = p.f; q.fixed = false; q.v = null; q.e = null; sh.formulas.set(k, q); }
    else { q.f = null; q.v = p.v; q.e = null; sh.formulas.delete(k); }
    store(q); sh.dirty = true; const hit = recalc(sh, r, c, !!p.f);
    if (widen(sh, r, c) && sh === cur) { const g = grid.querySelectorAll('col'); g[c + 1].style.width = sh.ws[c] + 'px'; grid.firstElementChild.style.width = 36 + sh.ws.reduce((a, b) => a + b, 0) + 'px'; grid.querySelectorAll('tbody tr').forEach(t => { const y = +t.dataset.r; if (typeof cur.cells[y]?.[c]?.v === 'number') redraw(y); }); }
    new Set([r, ...hit.filter(x => x.s === cur).map(x => x.r)]).forEach(redraw); mark(); changed(); return was;
  }
  function commit() {
    if (!editing || !sel || inp.value === inp.dataset.old) return; const [r, c] = sel;
    if (cur.cells[r]?.[c]?.fixed) { inp.value = inp.dataset.old; note('Формулу массива можно изменить только в Excel'); return; }
    undo.push(set(cur, r, c, inp.value)); redo.length = 0; select(r, c); if (pending.size) note('Часть формул пересчитает Excel при открытии');
  }
  const note = t => { if (window.DocFlow?.note) DocFlow.note(t); };
  async function step(from, to) { commit(); const a = from.pop(); if (!a) return; if (cur !== a.sh) await open(a.sh); to.push(set(a.sh, a.r, a.c, a.text, a.s)); select(a.r, a.c); }

  grid.onclick = e => { const t = e.target.closest('td'); if (!t) return; commit(); const [r, c] = t.dataset.a.split(',').map(Number); select(r, c); if (editing) { inp.focus({ preventScroll: true }); inp.select(); } };
  inp.onkeydown = e => { if (e.key !== 'Enter') return; e.preventDefault(); commit(); const n = Math.min(sel[0] + 1, cur.last - 1); select(n, sel[1]); td(n, sel[1])?.scrollIntoView({ block: 'nearest', inline: 'nearest' }); inp.select(); };
  inp.oninput = changed;
  okb.onclick = () => { commit(); inp.blur(); }; kb.onpointerdown = e => { e.preventDefault(); pad(inp.inputMode !== 'decimal'); inp.blur(); inp.focus({ preventScroll: true }); };
  sheets.forEach(s => { const b = document.createElement('button'); b.textContent = s.name; b.onclick = () => open(s); tabs.append(b); });
  let d0 = 0, z0 = 1; const dist = t => Math.hypot(t[0].clientX - t[1].clientX, t[0].clientY - t[1].clientY);
  grid.addEventListener('touchstart', e => { if (e.touches.length === 2) { d0 = dist(e.touches); z0 = z; } }, { passive: true });
  grid.addEventListener('touchmove', e => {
    if (e.touches.length !== 2 || !d0) return; e.preventDefault(); const k = Math.min(3, Math.max(.4, z0 * dist(e.touches) / d0)); if (Math.abs(k - z) < .02) return;
    const b = grid.getBoundingClientRect(), x = (e.touches[0].clientX + e.touches[1].clientX) / 2 - b.left, y = (e.touches[0].clientY + e.touches[1].clientY) / 2 - b.top;
    const px = (grid.scrollLeft + x) / z, py = (grid.scrollTop + y) / z; z = k; grid.firstElementChild.style.zoom = z; grid.scrollTo(px * z - x, py * z - y);
  }, { passive: false });
  await open(sheets[0]);

  const out = (p, d) => zip.file(p, '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n' + new XMLSerializer().serializeToString(d).replace(/^\s*<\?xml[^>]*\?>\s*/, ''));
  return {
    async edit(v) { if (v) for (const s of all) await model(s); else commit(); editing = v; if (v && !sel) select(0, 0); },
    undo: () => step(undo, redo), redo: () => step(redo, undo),
    async bytes() {
      commit(); for (const s of all) if (s.dirty) out(s.path, s.x); if (stylesDirty) out('xl/styles.xml', st);
      if (pending.size) { let p = el(wb, 'calcPr'); if (!p) { p = mk(wb, 'calcPr'); (el(wb, 'definedNames') || el(wb, 'externalReferences') || el(wb, 'sheets')).after(p); } p.setAttribute('fullCalcOnLoad', '1'); out('xl/workbook.xml', wb); }
      // Порядок пересчёта Excel построит заново сам; старый после замены формул считался бы повреждением.
      if (formulasMoved && zip.file('xl/calcChain.xml')) {
        zip.remove('xl/calcChain.xml'); const t = await xml('[Content_Types].xml'); els(t, 'Override').filter(x => /calcChain/.test(x.getAttribute('PartName'))).forEach(x => x.remove()); out('[Content_Types].xml', t);
        const r = await xml('xl/_rels/workbook.xml.rels'); els(r, 'Relationship').filter(x => /calcChain/.test(x.getAttribute('Target'))).forEach(x => x.remove()); out('xl/_rels/workbook.xml.rels', r);
      }
      return zip.generateAsync({ type: 'uint8array', compression: 'DEFLATE' });
    }
  };
} };
