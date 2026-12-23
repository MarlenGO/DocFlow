'use strict';
/* Правка Word: меняем текст внутри w:t, делим и соединяем абзацы. Всё остальное в файле остаётся как было. */
const Word = (() => {
  const NS = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main', PART = 'word/document.xml';
  const q = (n, t) => [...n.getElementsByTagNameNS(NS, t)], kids = (n, t) => [...n.children].filter(c => c.namespaceURI === NS && c.localName === t);
  let zip, doc, texts = [], blank = new Set(), decl = '';

  const make = t => doc.createElementNS(NS, 'w:' + t);
  const alt = n => { for (; n; n = n.parentElement) if (n.localName === 'AlternateContent' || n.localName === 'del') return true; return false; };

  /** Каждый кусок текста получает номер. Номер едет в разметку через язык текста (w:lang). */
  async function prepare(buf) {
    zip = await JSZip.loadAsync(buf);
    const f = zip.file(PART); if (!f) return null;
    const src = await f.async('string'); doc = new DOMParser().parseFromString(src, 'application/xml');
    if (doc.querySelector('parsererror')) return null;
    decl = (src.match(/^\s*<\?xml[^>]*\?>\s*/) || [''])[0];
    for (const r of q(doc, 'r')) {
      if (alt(r)) continue;
      const pr = kids(r, 'rPr')[0], body = [...r.children].filter(c => c !== pr);
      if (body.length > 1 && body.some(c => c.localName === 't')) {
        body.slice(1).reduce((prev, c) => { const n = r.cloneNode(false); if (pr) n.append(pr.cloneNode(true)); n.append(c); prev.after(n); return n; }, r);
      }
    }
    for (const p of q(doc, 'p')) {
      if (alt(p) || [...p.children].some(c => !['pPr', 'bookmarkStart', 'bookmarkEnd', 'proofErr'].includes(c.localName))) continue;
      const r = make('r'), t = make('t'), pr = kids(p, 'pPr')[0], mark = pr && kids(pr, 'rPr')[0];
      if (mark) { const c = mark.cloneNode(true); [...c.children].forEach(x => { if (/^(ins|del|moveFrom|moveTo|rPrChange)$/.test(x.localName)) x.remove(); }); r.append(c); }
      r.append(t); p.append(r); blank.add(t);
    }
    const undo = [];
    for (const r of q(doc, 'r')) {
      const t = kids(r, 't')[0]; if (!t || alt(r)) continue;
      const i = texts.push(t) - 1; let pr = kids(r, 'rPr')[0];
      if (!pr) { pr = make('rPr'); r.prepend(pr); const x = pr; undo.push(() => x.remove()); }
      let l = kids(pr, 'lang')[0];
      if (!l) { l = make('lang'); pr.append(l); const x = l; undo.push(() => x.remove()); }
      else { const x = l, old = l.getAttributeNS(NS, 'val'); undo.push(() => old === null ? x.removeAttributeNS(NS, 'val') : x.setAttributeNS(NS, 'w:val', old)); }
      l.setAttributeNS(NS, 'w:val', 'df' + i);
    }
    zip.file(PART, new XMLSerializer().serializeToString(doc));
    const out = await zip.generateAsync({ type: 'arraybuffer', compression: 'STORE' });
    undo.reverse().forEach(f => f()); zip.file(PART, src);
    return out;
  }

  /** Связываем показанный текст с файлом. Если они хоть в чём-то расходятся, кусок не редактируем. */
  function bind(root) {
    const seen = new Set();
    root.querySelectorAll('section.docx article span[lang^="df"]').forEach(s => {
      const i = +s.lang.slice(2); s.removeAttribute('lang');
      if (seen.has(i) || s.textContent !== texts[i].textContent) return;
      seen.add(i); s.dataset.t = i;
    });
    root.querySelectorAll('[lang^="df"],[lang="null"]').forEach(s => s.removeAttribute('lang'));
    return seen.size;
  }

  /* У каждого абзаца номер data-p. seg — из каких кусков он состоит, snaps — его вид после последней правки. */
  let base, tell = () => {}, last = 0; const seg = new Map(), snaps = new Map(), shells = new Map(), done = [], undone = [];
  const note = t => { if (window.DocFlow?.note) DocFlow.note(t); };
  const byId = id => base.querySelector(`[data-p="${id}"]`);
  const setText = (i, v) => { const t = texts[i]; if (t.textContent === v) return; t.textContent = v; t.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve'); };
  const locked = n => { for (n = n.parentElement; n && !n.dataset.p; n = n.parentElement) if (n.contentEditable === 'false') return true; return false; };
  function nodes(p) { const w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT), o = []; let n; while ((n = w.nextNode())) if (!locked(n) && n.parentElement.closest('[data-p]') === p) o.push(n); return o; }
  const read = p => nodes(p).map(n => n.data).join('');
  const snap = p => ({ html: p.innerHTML, seg: seg.get(p.dataset.p).map(s => ({ ...s })) });
  const keep = p => { const s = snap(p); snaps.set(p.dataset.p, s); return s; };
  function restore(id, s) { byId(id).innerHTML = s.html; seg.set(id, s.seg.map(x => ({ ...x }))); s.seg.forEach(x => setText(x.i, x.t)); snaps.set(id, s); }
  function push(e) { done.push(e); undone.length = 0; tell(); }

  function edit(root, on, changed) {
    if (!base) {
      base = root; tell = changed;
      root.addEventListener('beforeinput', guard); root.addEventListener('input', e => { const p = host(e.target); if (p) sync(p); });
      root.addEventListener('keydown', e => { const p = host(e.target); if (p && e.key === 'Backspace' && atStart(p)) { e.preventDefault(); merge(p); } });
    }
    root.querySelectorAll('section.docx article p').forEach(p => {
      if (!p.dataset.p) {
        const spans = [...p.querySelectorAll('[data-t]')].filter(s => s.closest('p') === p); if (!spans.length) return;
        p.dataset.p = ++last; seg.set(p.dataset.p, spans.map(s => { shells.set(+s.dataset.t, s.cloneNode(false)); return { i: +s.dataset.t, t: s.textContent }; }));
        p.querySelectorAll('*').forEach(e => { if (e.closest('p') === p && !e.dataset.t && !e.closest('[data-t]') && !e.querySelector('[data-t]')) e.contentEditable = 'false'; });
        p.spellcheck = false;
      }
      if (on) p.contentEditable = 'true'; else p.removeAttribute('contenteditable');
    });
    if (on) root.querySelectorAll('[data-p]').forEach(keep);
  }
  const host = n => (n.nodeType === 1 ? n : n.parentElement)?.closest('[data-p]');

  function guard(e) {
    const p = host(e.target); if (!p) return;
    if (/^insert(Paragraph|LineBreak)$/.test(e.inputType)) { e.preventDefault(); return split(p); }
    if (/^history/.test(e.inputType)) { e.preventDefault(); return e.inputType === 'historyUndo' ? undo() : redo(); }
    if (/^delete.*Backward$/.test(e.inputType) && atStart(p)) { e.preventDefault(); return merge(p); }
    if (/^(insertText|insertCompositionText|insertReplacementText|delete)/.test(e.inputType) && !(e.data || '').includes('\n')) return;
    e.preventDefault();
    if (/^insertFrom(Paste|Drop)/.test(e.inputType)) {
      const t = (e.dataTransfer?.getData('text/plain') || e.data || '').replace(/\s*[\r\n]+\s*/g, ' '); if (t) document.execCommand('insertText', false, t);
    }
  }

  /** Где курсор: сколько букв абзаца стоит до него. */
  function where(p) {
    const g = getSelection(); if (!g.rangeCount) return null; const r = g.getRangeAt(0); if (!p.contains(r.startContainer)) return null;
    let n = 0; for (const t of nodes(p)) { if (t === r.startContainer) return { n: n + r.startOffset, r }; if (r.comparePoint(t, 0) < 0) n += t.length; } return { n, r };
  }
  const atStart = p => { const w = where(p); return !!w && w.r.collapsed && w.n === 0; };
  function caret(p, n) {
    const r = document.createRange(), l = nodes(p); let t = l.find(x => { if (n <= x.length) return true; n -= x.length; return false; });
    if (t) r.setStart(t, n); else if ((t = l[l.length - 1])) r.setStart(t, t.length); else r.setStart(p.querySelector('[data-t]') || p, 0);
    p.focus({ preventScroll: true }); const g = getSelection(); g.removeAllRanges(); g.addRange(r); p.scrollIntoView({ block: 'nearest' });
  }

  /** Находим, что изменилось, и вносим ровно это в нужные куски: оформление соседних не страдает. */
  function sync(p) {
    const id = p.dataset.p, list = seg.get(id), a = list.map(s => s.t).join(''), b = read(p); if (a === b) return;
    let x = 0; while (x < a.length && x < b.length && a[x] === b[x]) x++;
    let y = 0; while (y < a.length - x && y < b.length - x && a[a.length - 1 - y] === b[b.length - 1 - y]) y++;
    const end = a.length - y; let put = b.slice(x, b.length - y), pos = 0;
    const ends = list.map(s => (pos += s.t.length));
    let own = end > x ? ends.findIndex(e => e > x) : ends.findIndex(e => e >= x && e > 0); if (own < 0) own = 0;
    pos = 0;
    list.forEach((s, k) => {
      const from = Math.max(0, x - pos), to = Math.max(from, Math.min(s.t.length, end - pos)); pos += s.t.length;
      const cut = Math.min(from, s.t.length), n = s.t.slice(0, cut) + (k === own ? put : '') + s.t.slice(Math.max(cut, to));
      if (n !== s.t) { s.t = n; setText(s.i, n); }
    });
    const was = snaps.get(id), now = keep(p), e = done[done.length - 1], at = Date.now();
    if (e && e.id === id && at - e.at < 900 && !undone.length) { e.now = now; e.at = at; return tell(); }
    push({ id, was, now, at, undo() { restore(id, this.was); return id; }, redo() { restore(id, this.now); return id; } });
  }

  /** Браузер иногда пишет текст мимо размеченного куска (например, в пустом абзаце). Возвращаем его на место. */
  function tidy(p) {
    const list = seg.get(p.dataset.p), span = i => p.querySelector(`[data-t="${i}"]`), stray = nodes(p).filter(n => !n.parentElement.closest('[data-t]')), gone = list.filter(s => !span(s.i));
    if (!stray.length && !gone.length) return; const n = where(p)?.n;
    gone.forEach(s => { const e = shells.get(s.i).cloneNode(false); if (stray[0]) stray[0].before(e); else p.append(e); });
    stray.forEach(x => x.remove()); list.forEach(s => { const e = span(s.i); if (e.textContent !== s.t) e.textContent = s.t; });
    keep(p); if (n !== undefined) caret(p, n);
  }

  const para = p => texts[seg.get(p.dataset.p)[0].i].closest('p');
  const sect = P => { const pr = kids(P, 'pPr')[0]; return pr && kids(pr, 'sectPr')[0]; };

  /** Enter: текст после курсора уходит в новый абзац с тем же оформлением. */
  function split(p) {
    if (!getSelection().isCollapsed) document.execCommand('delete');
    tidy(p); const w = where(p); if (!w) return; const id = p.dataset.p, list = seg.get(id), was = keep(p);
    const el = host(w.r.startContainer) === p && (w.r.startContainer.nodeType === 1 ? w.r.startContainer : w.r.startContainer.parentElement).closest('[data-t]');
    let k = el ? list.findIndex(s => s.i === +el.dataset.t) : -1, before = 0;
    if (k >= 0) before = list.slice(0, k).reduce((n, s) => n + s.t.length, 0);
    if (k < 0 || w.n < before || w.n > before + list[k].t.length) { before = 0; k = list.findIndex(s => { if (w.n <= before + s.t.length) return true; before += s.t.length; return false; }); if (k < 0) return; }
    const s = list[k], o = w.n - before, R = texts[s.i].parentNode, P = R.parentNode;
    if (P.localName !== 'p' || p.querySelector('p')) return note('Здесь нельзя начать новый абзац');
    // страница
    const look = p.querySelector(`[data-t="${s.i}"]`), r = document.createRange(); r.setStart(w.r.startContainer, w.r.startOffset); r.setEnd(p, p.childNodes.length);
    const q = p.cloneNode(false), j = texts.length; q.removeAttribute('id'); q.dataset.p = ++last; const css = look && getComputedStyle(look), font = css && [css.fontFamily, css.fontSize, css.fontWeight, css.fontStyle, css.color];
    q.append(r.extractContents());
    let head = q.querySelector(`[data-t="${s.i}"]`); if (!head) { head = (look || document.createElement('span')).cloneNode(false); q.prepend(head); } head.dataset.t = j; shells.set(j, head.cloneNode(false));
    if (!p.querySelector(`[data-t="${s.i}"]`)) { const h = head.cloneNode(false); h.dataset.t = s.i; h.textContent = s.t.slice(0, o); p.append(h); }
    if (font) [q.style.fontFamily, q.style.fontSize, q.style.fontWeight, q.style.fontStyle, q.style.color] = font;
    const left = [...list.slice(0, k), { i: s.i, t: s.t.slice(0, o) }].map(x => ({ ...x })), right = [{ i: j, t: s.t.slice(o) }, ...list.slice(k + 1)].map(x => ({ ...x }));
    const sum = l => l.map(x => x.t).join('');
    p.after(q); if (read(p) !== sum(left) || read(q) !== sum(right)) { q.remove(); restore(id, was); caret(p, w.n); return note('Здесь нельзя начать новый абзац'); }
    // файл
    const N = P.cloneNode(false), pr = kids(P, 'pPr')[0], R2 = R.cloneNode(true), tail = [], sec = sect(P);
    [...N.attributes].forEach(a => { if (/^(paraId|textId)$/.test(a.localName)) N.removeAttributeNode(a); });
    if (pr) N.append(pr.cloneNode(true)); N.append(R2); texts.push(kids(R2, 't')[0]);
    for (let n = R.nextSibling; n; n = n.nextSibling) tail.push(n);
    const file = on => { if (on) { N.append(...tail); P.after(N); sec?.remove(); } else { P.append(...tail); N.remove(); if (sec) pr.append(sec); } };
    const qid = q.dataset.p; seg.set(id, left); seg.set(qid, right); left.concat(right).forEach(x => setText(x.i, x.t)); file(true);
    const a = keep(p), b = keep(q); caret(q, 0);
    push({ undo() { file(false); q.remove(); restore(id, was); return id; }, redo() { file(true); byId(id).after(q); restore(id, a); restore(qid, b); return qid; } });
  }

  /** Backspace в начале абзаца: он приклеивается к предыдущему. */
  function merge(q) {
    const p = q.previousElementSibling; if (!p?.dataset.p || p.querySelector('p') || q.querySelector('p')) return;
    const id = p.dataset.p, qid = q.dataset.p, P = para(p), Q = para(q); if (!P || !Q || Q.previousElementSibling !== P || sect(P) || sect(Q)) return;
    tidy(p); tidy(q); const was = keep(p), wasq = keep(q), n = read(p).length, body = [...Q.childNodes].filter(c => c.localName !== 'pPr');
    const file = on => { if (on) { P.append(...body); Q.remove(); } else { Q.append(...body); P.after(Q); } };
    p.append(...q.childNodes); q.remove(); seg.set(id, [...seg.get(id), ...seg.get(qid)]); file(true); const a = keep(p); caret(p, n);
    push({ undo() { file(false); byId(id).after(q); restore(id, was); restore(qid, wasq); return qid; }, redo() { file(true); q.remove(); restore(id, a); return id; } });
  }

  function step(from, to, act) { const e = from.pop(); if (!e) return; const p = byId(e[act]()); to.push(e); e.at = 0; caret(p, 1e9); tell(); }
  const undo = () => step(done, undone, 'undo'), redo = () => step(undone, done, 'redo');

  async function bytes() {
    const off = [...blank].filter(t => !t.textContent).map(t => t.parentNode).map(r => { const c = doc.createComment(''); r.replaceWith(c); return () => c.replaceWith(r); });
    const s = new XMLSerializer().serializeToString(doc).replace(/^\s*<\?xml[^>]*\?>\s*/, ''); off.forEach(f => f());
    zip.file(PART, decl + s);
    return zip.generateAsync({ type: 'uint8array', compression: 'DEFLATE' });
  }
  return { prepare, bind, edit, bytes, undo, redo };
})();
