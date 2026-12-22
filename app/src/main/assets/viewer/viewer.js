'use strict';
const root = document.getElementById('root'), type = new URLSearchParams(location.search).get('t');
const say = t => { root.innerHTML = ''; const d = document.createElement('div'); d.className = 'msg'; d.textContent = t; root.append(d); };
const load = src => new Promise((ok, no) => { const s = document.createElement('script'); s.src = src; s.onload = ok; s.onerror = () => no(new Error('Нет ' + src)); document.head.append(s); });
const PINCH = 'width=device-width,maximum-scale=8', viewport = c => { document.querySelector('meta[name=viewport]').content = c; };

/* ---------- Мост с приложением ---------- */
let editor = null; // { edit(on), bytes(), undo(), redo() }
const changed = () => { if (window.DocFlow) DocFlow.changed(); };
const DF = {
  edit: on => { document.body.classList.toggle('editing', on); editor.edit(on); if (!on) document.activeElement?.blur(); },
  undo: () => editor.undo(), redo: () => editor.redo(),
  draft: () => DF.save("draft"),
  async save(to = "save") {
    try {
      const u = await editor.bytes(); let s = ''; for (let i = 0; i < u.length; i += 32768) s += String.fromCharCode.apply(null, u.subarray(i, i + 32768));
      DocFlow[to](btoa(s));
    } catch (e) { console.error(e); if (to === "save") DocFlow.failed(); }
  }
};

/* ---------- Word ---------- */
async function showDocx(buf) {
  await load('docx-preview.min.js'); await load('word.js');
  let own = null; try { own = await Word.prepare(buf); } catch (e) { console.error(e); }
  await docx.renderAsync(own || buf, root, null, { useBase64URL: true, ignoreLastRenderedPageBreak: false, renderAltChunks: false });
  await document.fonts.ready;
  fixCrops(); fixFloats();
  for (let s = root.querySelector('section.docx'); s; s = s.nextElementSibling) splitPage(s);
  const w = Math.max(...[...root.querySelectorAll('section.docx')].map(s => s.offsetWidth));
  document.body.style.zoom = innerWidth / (w + 16);
  if (own && Word.bind(root)) editor = { edit: on => Word.edit(root, on, changed), bytes: Word.bytes, undo: Word.undo, redo: Word.redo };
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
async function showXlsx(buf) {
  document.body.className = 'x'; viewport('width=device-width,maximum-scale=1,user-scalable=no');
  await load('formula.js'); await load('excel.js');
  editor = await Excel.show(buf, root);
}

// В приложении байты отдаёт Kotlin через мост, в проверке на компьютере их отдаёт сервер.
async function bytes() {
  if (window.DocFlow?.read) {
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
    root.innerHTML = ''; await ({ docx: showDocx, pptx: showPptx, xlsx: showXlsx })[type](buf); document.title = 'ok'; if (window.DocFlow) DocFlow.ready(!!editor);
  } catch (e) { console.error(e); document.title = 'err'; document.body.className = ''; say('Не удалось открыть файл. ' + (e.message || '')); }
})();
