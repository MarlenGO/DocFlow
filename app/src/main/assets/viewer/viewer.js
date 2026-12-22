'use strict';
const root = document.getElementById('root'), type = new URLSearchParams(location.search).get('t');
const say = t => { root.innerHTML = ''; const d = document.createElement('div'); d.className = 'msg'; d.textContent = t; root.append(d); };
const load = src => new Promise((ok, no) => { const s = document.createElement('script'); s.src = src; s.onload = ok; s.onerror = () => no(new Error('Нет ' + src)); document.head.append(s); });
const PINCH = 'width=device-width,maximum-scale=8', viewport = c => { document.querySelector('meta[name=viewport]').content = c; };

/* ---------- Word ---------- */
async function showDocx(buf) {
  await load('docx-preview.min.js');
  await docx.renderAsync(buf, root, null, { useBase64URL: true, ignoreLastRenderedPageBreak: false, renderAltChunks: false });
  await document.fonts.ready;
  fixCrops(); fixFloats();
  for (let s = root.querySelector('section.docx'); s; s = s.nextElementSibling) splitPage(s);
  const w = Math.max(...[...root.querySelectorAll('section.docx')].map(s => s.offsetWidth));
  document.body.style.zoom = innerWidth / (w + 16);
}
// Обрезанные в Word картинки библиотека рисует крупнее их рамки: режем сами.
function fixCrops() {
  root.querySelectorAll('section.docx img').forEach(im => {
    const m = im.style.clipPath.match(/rect\(([\d.]+)% ([\d.]+)% ([\d.]+)% ([\d.]+)%/); if (!m) return;
    const [t, r, b, l] = m.slice(1).map(n => n / 100), box = document.createElement('span');
    box.style.cssText = `display:inline-block;position:relative;overflow:hidden;vertical-align:bottom;width:${im.style.width};height:${im.style.height}`;
    im.replaceWith(box); box.append(im);
    im.style.cssText = `position:absolute;max-width:none;width:${100 / (r - l)}%;height:${100 / (b - t)}%;left:${-100 * l / (r - l)}%;top:${-100 * t / (b - t)}%`;
  });
}
// Строка с отрицательным отступом заезжает под картинку: переносим отступ внутрь блока.
function fixFloats() {
  const floats = [...root.querySelectorAll('section.docx div')].filter(d => /left|right/.test(d.style.float));
  if (!floats.length) return;
  floats.forEach(f => {
    const host = f.closest('td') || f.closest('article');
    // Как в Word: если рядом с картинкой меньше дюйма, текст идёт под ней.
    if (host && host.clientWidth - f.offsetWidth < 110) { f.style.float = 'none'; f.style.display = 'block'; }
    else f.style.margin = f.style.float === 'left' ? '0 9pt 0 0' : '0 0 0 9pt';
  });
  root.querySelectorAll('section.docx p').forEach(p => {
    const c = getComputedStyle(p);
    if (parseFloat(c.textIndent) >= 0 || floats.some(f => p.contains(f))) return;
    p.style.paddingLeft = c.marginLeft; p.style.marginLeft = '0'; p.style.display = 'flow-root';
  });
}
// Библиотека не делит длинные таблицы и абзацы по страницам, делаем это сами по высоте листа.
function splitPage(sec) {
  const art = sec.querySelector('article'); if (!art) return;
  const c = getComputedStyle(sec), page = parseFloat(c.minHeight) || 0; if (!page) return;
  const limit = art.getBoundingClientRect().top + page - parseFloat(c.paddingTop) - parseFloat(c.paddingBottom) + 12;
  const kids = [...art.children]; let cut = -1, tail = null;
  for (let i = 0; i < kids.length; i++) {
    const k = kids[i], r = k.getBoundingClientRect(); if (r.bottom <= limit || !r.height) continue;
    if (k.tagName === 'TABLE') {
      const rows = [...k.rows], j = rows.findIndex(x => x.getBoundingClientRect().bottom > limit);
      if (j > 0) {
        tail = k.cloneNode(false); const g = k.querySelector('colgroup'); if (g) tail.append(g.cloneNode(true));
        const body = document.createElement('tbody'); rows.slice(j).forEach(x => body.append(x)); tail.append(body);
        cut = i + 1; break;
      }
    }
    if (i > 0) { cut = i; break; }
  }
  if (cut < 0 || (!tail && !kids.slice(cut).some(k => k.textContent.trim() || k.querySelector('img')))) return;
  const next = sec.cloneNode(false), body = art.cloneNode(false);
  for (const ch of sec.children) next.append(ch === art ? body : ch.cloneNode(true));
  if (tail) body.append(tail);
  kids.slice(cut).forEach(k => body.append(k));
  sec.after(next);
}

/* ---------- PowerPoint ---------- */
async function showPptx(buf) {
  await load('chart.js'); await load('pptxview.js');
  await document.fonts.ready;
  const zip = await JSZip.loadAsync(buf), m = (await zip.file('ppt/presentation.xml').async('string')).match(/<p:sldSz[^>]*>/);
  const cx = m ? +m[0].match(/cx="(\d+)"/)[1] : 12192000, cy = m ? +m[0].match(/cy="(\d+)"/)[1] : 6858000;
  await Promise.all(['Calibri', 'Cambria', 'Arial', 'Times New Roman'].flatMap(f => ['', 'bold ', 'italic '].map(s => document.fonts.load(s + '16px "' + f + '"', 'Жә'))));
  const v = new PV2.PPTXViewer(); await v.loadFile(buf);
  for (let i = 0; i < v.getSlideCount(); i++) {
    const k = document.createElement('canvas'); k.width = 1600; k.height = Math.round(1600 * cy / cx); k.className = 'slide';
    root.append(k); await v.renderSlide(i, k); k.style.cssText = '';
  }
}

/* ---------- Excel ---------- */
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
async function showXlsx(buf) {
  document.body.className = 'x'; viewport('width=device-width,maximum-scale=1,user-scalable=no');
  const zip = await JSZip.loadAsync(buf), xml = async p => { const f = zip.file(p.replace(/^\//, '')); return f ? new DOMParser().parseFromString(await f.async('string'), 'application/xml') : null; };
  const wb = await xml('xl/workbook.xml'), rel = {}; els(await xml('xl/_rels/workbook.xml.rels'), 'Relationship').forEach(r => { const t = r.getAttribute('Target'); rel[r.getAttribute('Id')] = t[0] === '/' ? t : 'xl/' + t; });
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
  const xfs = [...(el(st, 'cellXfs')?.children || [])].map(x => {
    const a = kid(x, 'alignment'), i = k => +x.getAttribute(k) || 0; let s = fonts[i('fontId')] || ''; const f = fills[i('fillId')]; if (f) s += `background:${f};`;
    const h = a && a.getAttribute('horizontal'), v = a && a.getAttribute('vertical'), wrap = a && a.getAttribute('wrapText') === '1';
    if (v) s += `vertical-align:${v === 'center' ? 'middle' : v === 'top' ? 'top' : 'bottom'};`; if (wrap) s += 'white-space:pre-wrap;overflow-wrap:break-word;';
    if (a && +a.getAttribute('indent')) s += `padding-left:${3 + 9 * +a.getAttribute('indent')}px;`;
    return { s, h: h && h !== 'general' ? h.replace('Continuous', '') : '', b: borders[i('borderId')] || {}, f: nf[i('numFmtId')], wrap };
  });
  root.innerHTML = '<div id="fx"><b></b><span></span></div><div id="grid"></div><div id="tabs"></div>';
  const [addr, val] = root.querySelector('#fx').children, grid = root.querySelector('#grid'), tabs = root.querySelector('#tabs');
  const sheets = els(wb, 'sheet').filter(s => !/idden/.test(s.getAttribute('state') || '') && /worksheets/.test(rel[s.getAttribute('r:id')] || ''));
  async function open(i) {
    [...tabs.children].forEach((b, j) => b.classList.toggle('on', i === j)); addr.textContent = val.textContent = '';
    const x = await xml(rel[sheets[i].getAttribute('r:id')]), cells = {}, hs = {}; let mr = 0, mc = 0, r = -1;
    for (const row of kid(x.documentElement, 'sheetData')?.children || []) {
      r = row.hasAttribute('r') ? +row.getAttribute('r') - 1 : r + 1; let c = -1; const o = cells[r] = {}; hs[r] = row.getAttribute('hidden') === '1' ? 0 : row.hasAttribute('ht') ? +row.getAttribute('ht') * 4 / 3 : null;
      for (const q of row.children) {
        c = q.hasAttribute('r') ? colNum(q.getAttribute('r')) : c + 1; const t = q.getAttribute('t'), v = kid(q, 'v')?.textContent, f = kid(q, 'f'), xf = xfs[+q.getAttribute('s') || 0] || { s: '', b: {} };
        let s = '', a = '';
        if (t === 's') s = sst[+v] ?? ''; else if (t === 'inlineStr') s = els(q, 't').map(n => n.textContent).join(''); else if (v != null) {
          if (t === 'b') { s = v === '1' ? 'ИСТИНА' : 'ЛОЖЬ'; a = 'center'; } else if (t === 'str' || t === 'e') s = v; else { s = fmt(+v, xf.f); a = 'right'; } }
        o[c] = { s, a: xf.h || a, xf, raw: f && f.textContent ? '=' + f.textContent : t ? s : v == null ? '' : String(+v).replace('.', ',') }; mc = Math.max(mc, c);
      } mr = Math.max(mr, r);
    }
    const span = {}, skip = new Set(); els(x, 'mergeCell').forEach(m => { const [a, b = a] = m.getAttribute('ref').split(':'), r1 = parseInt(a.match(/\d+/)) - 1, r2 = parseInt(b.match(/\d+/)) - 1, c1 = colNum(a), c2 = colNum(b);
      span[r1 + ',' + c1] = [r2 - r1 + 1, c2 - c1 + 1]; if ((r2 - r1) * (c2 - c1) < 1e5) for (let p = r1; p <= r2; p++) for (let q = c1; q <= c2; q++) if (p !== r1 || q !== c1) skip.add(p + ',' + q); mc = Math.max(mc, Math.min(c2, 300)); mr = Math.max(mr, r2); });
    mc = Math.max(mc + 2, 7); const last = Math.max(mr + 10, 40), fp = el(x, 'sheetFormatPr'), dw = +(fp?.getAttribute('defaultColWidth') || 8.43), px = w => Math.round(w * 7 + 5), ws = Array(mc + 1).fill(px(dw));
    els(x, 'col').forEach(c => { for (let k = +c.getAttribute('min') - 1; k < Math.min(+c.getAttribute('max'), mc + 1); k++) ws[k] = c.getAttribute('hidden') === '1' ? 0 : px(+c.getAttribute('width')); });
    const line = r => {
      const o = cells[r] || {}, h = hs[r]; if (h === 0) return ''; let s = `<tr style="height:${Math.round(h || 20)}px"><th>${r + 1}</th>`;
      for (let c = 0; c <= mc; c++) {
        const key = r + ',' + c; if (skip.has(key)) continue; const q = o[c], m = span[key]; let css = '';
        if (q) { css = q.xf.s + (q.a ? `text-align:${q.a};` : ''); for (const b in q.xf.b) if (b === 'right' || b === 'bottom' || (b === 'left' && c === 0) || (b === 'top' && r === 0) || (b === 'top' && !cells[r - 1]?.[c]?.xf.b.bottom) || (b === 'left' && !o[c - 1]?.xf.b.right)) css += `border-${b}:${q.xf.b[b]};`; if (q.s && (o[c + 1]?.s || q.a === 'right' || m)) css += 'overflow:hidden;'; }
        s += `<td data-a="${r},${c}"${m ? ` rowspan="${m[0]}" colspan="${m[1]}"` : ''}${css ? ` style="${esc(css)}"` : ''}>${q ? esc(q.s) : ''}</td>`;
      } return s + '</tr>';
    };
    const total = 36 + ws.reduce((a, b) => a + b, 0);
    grid.innerHTML = `<table style="width:${total}px"><colgroup><col style="width:36px">${ws.map(w => `<col style="width:${w}px">`).join('')}</colgroup><thead><tr><th></th>${ws.map((_, c) => `<th>${colName(c)}</th>`).join('')}</tr></thead><tbody></tbody></table>`;
    const body = grid.querySelector('tbody'); let done = 0;
    const add = () => { const n = Math.min(last, done + 1000); let s = ''; for (; done < n; done++) s += line(done); body.insertAdjacentHTML('beforeend', s); };
    if (z !== 1) grid.firstElementChild.style.zoom = z;
    add(); grid.onscroll = () => { if (done < last && grid.scrollTop + grid.clientHeight * 3 > grid.scrollHeight) add(); }; grid.scrollTo(0, 0);
    grid.onclick = e => { const t = e.target.closest('td'); if (!t) return; grid.querySelector('.sel')?.classList.remove('sel'); t.classList.add('sel'); const [r, c] = t.dataset.a.split(',').map(Number); addr.textContent = colName(c) + (r + 1); val.textContent = cells[r]?.[c]?.raw || ''; };
  }
  let z = 1, d0 = 0, z0 = 1; const dist = t => Math.hypot(t[0].clientX - t[1].clientX, t[0].clientY - t[1].clientY);
  grid.addEventListener('touchstart', e => { if (e.touches.length === 2) { d0 = dist(e.touches); z0 = z; } }, { passive: true });
  grid.addEventListener('touchmove', e => {
    if (e.touches.length !== 2 || !d0) return; e.preventDefault(); const k = Math.min(3, Math.max(.4, z0 * dist(e.touches) / d0)); if (Math.abs(k - z) < .02) return;
    const b = grid.getBoundingClientRect(), x = (e.touches[0].clientX + e.touches[1].clientX) / 2 - b.left, y = (e.touches[0].clientY + e.touches[1].clientY) / 2 - b.top;
    const px = (grid.scrollLeft + x) / z, py = (grid.scrollTop + y) / z; z = k; grid.firstElementChild.style.zoom = z; grid.scrollTo(px * z - x, py * z - y);
  }, { passive: false });
  sheets.forEach((s, i) => { const b = document.createElement('button'); b.textContent = s.getAttribute('name'); b.onclick = () => open(i); tabs.append(b); });
  if (!sheets.length) return say('В этом файле нет листов с таблицами.'); await open(0);
}

// В приложении байты отдаёт Kotlin через мост, в проверке на компьютере их отдаёт сервер.
async function bytes() {
  if (window.DocFlow) {
    const s = atob(DocFlow.read()), u = new Uint8Array(s.length); for (let i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u.buffer;
  }
  return (await fetch('/doc')).arrayBuffer();
}
(async () => {
  try {
    say('Открываю…'); await load('jszip.min.js');
    viewport(PINCH); const buf = await bytes();
    const head = new Uint8Array(buf.slice(0, 4)); if (head[0] === 0xD0 && head[1] === 0xCF) throw new Error('Это старый формат (.doc, .xls, .ppt) или файл защищён паролем. DocFlow открывает .docx, .xlsx и .pptx.');
    if (head[0] !== 0x50 || head[1] !== 0x4b) throw new Error('Похоже, файл повреждён или это не документ Office.');
    root.innerHTML = ''; await ({ docx: showDocx, pptx: showPptx, xlsx: showXlsx })[type](buf); document.title = 'ok';
  } catch (e) { console.error(e); document.title = 'err'; document.body.className = ''; say('Не удалось открыть файл. ' + (e.message || '')); }
})();
