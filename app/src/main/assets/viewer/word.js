'use strict';
/* Правка Word: меняем только текст внутри w:t, всё остальное в файле остаётся как было. */
const Word = (() => {
  const NS = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main', PART = 'word/document.xml';
  const q = (n, t) => [...n.getElementsByTagNameNS(NS, t)], kids = (n, t) => [...n.children].filter(c => c.namespaceURI === NS && c.localName === t);
  let zip, doc, texts = [], blank = new Set(), touched = new Set(), decl = '';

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

  const locked = n => { for (n = n.parentElement; n && !n._seg; n = n.parentElement) if (n.contentEditable === 'false') return true; return false; };
  function read(p) { const w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT); let s = '', n; while ((n = w.nextNode())) if (!locked(n)) s += n.data; return s; }

  function edit(root, on, changed) {
    root.querySelectorAll('section.docx article p').forEach(p => {
      const spans = [...p.querySelectorAll('[data-t]')].filter(s => s.closest('p') === p); if (!spans.length) return;
      if (!p._seg) {
        p._seg = spans.map(s => ({ i: +s.dataset.t, t: s.textContent }));
        p.querySelectorAll('*').forEach(e => { if (!e.dataset.t && !e.closest('[data-t]') && !e.querySelector('[data-t]')) e.contentEditable = 'false'; });
        p.spellcheck = false; p.addEventListener('beforeinput', guard); p.addEventListener('input', () => { sync(p); changed(); });
      }
      if (on) p.contentEditable = 'true'; else p.removeAttribute('contenteditable');
    });
  }

  function guard(e) {
    if (/^(insertText|insertCompositionText|insertReplacementText|delete|history)/.test(e.inputType) && !(e.data || '').includes('\n')) return;
    e.preventDefault();
    if (/^insertFrom(Paste|Drop)/.test(e.inputType)) {
      const t = (e.dataTransfer?.getData('text/plain') || e.data || '').replace(/\s*[\r\n]+\s*/g, ' '); if (t) document.execCommand('insertText', false, t);
    }
  }

  /** Находим, что изменилось, и вносим ровно это в нужные куски: оформление соседних не страдает. */
  function sync(p) {
    const seg = p._seg, a = seg.map(s => s.t).join(''), b = read(p); if (a === b) return;
    let x = 0; while (x < a.length && x < b.length && a[x] === b[x]) x++;
    let y = 0; while (y < a.length - x && y < b.length - x && a[a.length - 1 - y] === b[b.length - 1 - y]) y++;
    const end = a.length - y; let put = b.slice(x, b.length - y), pos = 0;
    const ends = seg.map(s => (pos += s.t.length));
    let own = end > x ? ends.findIndex(e => e > x) : ends.findIndex(e => e >= x && e > 0); if (own < 0) own = 0;
    pos = 0;
    seg.forEach((s, k) => {
      const from = Math.max(0, x - pos), to = Math.max(from, Math.min(s.t.length, end - pos)); pos += s.t.length;
      const cut = Math.min(from, s.t.length), n = s.t.slice(0, cut) + (k === own ? put : '') + s.t.slice(Math.max(cut, to));
      if (n !== s.t) { s.t = n; const t = texts[s.i]; t.textContent = n; t.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve'); touched.add(s.i); }
    });
  }

  async function bytes() {
    const off = [...blank].filter(t => !t.textContent).map(t => t.parentNode).map(r => { const p = r.parentNode; r.remove(); return () => p.append(r); });
    const s = new XMLSerializer().serializeToString(doc).replace(/^\s*<\?xml[^>]*\?>\s*/, ''); off.forEach(f => f());
    zip.file(PART, decl + s);
    return zip.generateAsync({ type: 'uint8array', compression: 'DEFLATE' });
  }
  return { prepare, bind, edit, bytes, undo: () => document.execCommand('undo'), redo: () => document.execCommand('redo') };
})();
