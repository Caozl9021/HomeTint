// "My uploads" on the community's web pages (Web.kt): a library zip chosen in a file field is sent as the request's
// body (with the session's form token), with progress: sending, then the server's checks. The page reloads when it is
// in; a refusal is said in the server's words. Also the page's menus (one open at a time; a click elsewhere or Escape
// closes it) and dialogs.
(() => {
  'use strict';

  // ---- menus and dialogs ----------------------------------------------------------------------------------------
  const menus = Array.from(document.querySelectorAll('details.menu-anchor'));
  menus.forEach((m) => m.addEventListener('toggle', () => {
    if (m.open) menus.forEach((o) => { if (o !== m) o.open = false; });
  }));
  document.addEventListener('click', (e) => menus.forEach((m) => { if (m.open && !m.contains(e.target)) m.open = false; }));
  document.addEventListener('keydown', (e) => {
    if (e.key !== 'Escape') return;
    menus.forEach((m) => {
      if (!m.open) return;
      m.open = false;
      m.querySelector('summary').focus();
    });
  });
  document.querySelectorAll('[data-dialog]').forEach((b) => b.addEventListener('click', () => {
    const d = document.getElementById(b.dataset.dialog);
    const menu = b.closest('details');
    if (menu) menu.open = false;
    if (!d || typeof d.showModal !== 'function') return;
    d.showModal();
    // (Closed again: focus goes back to what opened it, or the menu's button when that was a menu item.)
    d.addEventListener('close', () => (menu ? menu.querySelector('summary') : b).focus(), { once: true });
  }));
  document.querySelectorAll('dialog [data-close]').forEach((b) => b.addEventListener('click', () => b.closest('dialog').close()));

  // ---- snackbars and sharing --------------------------------------------------------------------------------------
  // (One live region, there from the start, so screen readers announce what is put in it.)
  const live = document.createElement('div');
  live.className = 'vh';
  live.setAttribute('role', 'status');
  document.body.appendChild(live);
  /** Says [text] in a snackbar for a few seconds (as the server's own, web.css: gone after its animation). */
  function snackbar(text) {
    document.querySelectorAll('.snackbar').forEach((s) => s.remove());
    const s = document.createElement('div');
    s.className = 'snackbar';
    s.setAttribute('aria-hidden', 'true');
    s.textContent = text;
    document.body.appendChild(s);
    live.textContent = text;
    s.addEventListener('animationend', () => s.remove());
  }
  // A page's share button: the system's share sheet where there is one, else its address copied.
  document.querySelectorAll('[data-share]').forEach((b) => {
    if (!navigator.share && !(navigator.clipboard && window.isSecureContext)) return;
    b.hidden = false;
    b.addEventListener('click', () => {
      const url = b.dataset.share;
      if (navigator.share) {
        navigator.share({ title: document.title, url }).catch(() => { /* closed */ });
      } else {
        navigator.clipboard.writeText(url).then(() => snackbar(b.dataset.copied), () => { /* refused */ });
      }
    });
  });

  // A snackbar the server put in the page (after a change): said by the live region too, as one from this script is.
  const told = document.querySelector('.snackbar[role="status"]');
  if (told) setTimeout(() => { live.textContent = told.textContent; }, 300);

  // ---- one's picture (the account page) -------------------------------------------------------------------------
  // The picture chosen is cropped to its middle square and drawn at most 512 px (64 at least), then sent as a PNG with
  // the form token in a header; the server keeps it and shows it at once, so the page reloads. A refusal is said.
  const avatar = document.querySelector('[data-avatar-upload]');
  if (avatar) {
    const input = avatar.querySelector('input[type="file"]');
    const said = avatar.querySelector('.status');
    const LIMIT = 1024 * 1024;
    const png = (canvas) => new Promise((ok, fail) => canvas.toBlob((b) => (b ? ok(b) : fail(new Error('png'))), 'image/png'));
    input.addEventListener('change', async () => {
      const file = input.files && input.files[0];
      input.value = '';
      if (!file) return;
      said.textContent = avatar.dataset.sending;
      // (A file the browser can't read as a picture is the picture's fault, not the server's.)
      let picture;
      try {
        picture = await createImageBitmap(file);
      } catch (e) {
        said.textContent = avatar.dataset.badImage;
        return;
      }
      try {
        const side = Math.min(picture.width, picture.height);
        const x = (picture.width - side) / 2;
        const y = (picture.height - side) / 2;
        let body = null;
        // (A busy photo can make a large PNG: smaller sizes until it fits the server's 1 MB.)
        for (const size of [512, 384, 256, 128, 64]) {
          const out = Math.max(64, Math.min(size, side));
          const canvas = document.createElement('canvas');
          canvas.width = out;
          canvas.height = out;
          const g = canvas.getContext('2d');
          g.imageSmoothingQuality = 'high';
          g.drawImage(picture, x, y, side, side, 0, 0, out, out);
          body = await png(canvas);
          if (body.size <= LIMIT) break;
        }
        if (picture.close) picture.close();
        const r = await fetch('web/avatar', {
          method: 'POST', credentials: 'same-origin', body,
          headers: { 'Content-Type': 'image/png', 'X-Form-Token': avatar.dataset.token },
        });
        if (r.ok) {
          location.reload();
          return;
        }
        let message = avatar.dataset.error;
        try { message = (await r.json()).message || message; } catch (e) { /* the default */ }
        said.textContent = message;
      } catch (e) {
        said.textContent = avatar.dataset.error;
      }
    });
  }

  // ---- uploading --------------------------------------------------------------------------------------------------
  const section = document.getElementById('upload');
  if (!section) return;
  const token = section.dataset.token;
  const bar = section.querySelector('.progress');
  const status = section.querySelector('.status');
  const privateBox = section.querySelector('input[name="private"]');

  /** Shows how far the upload is (0 to 1), or that the server is checking it (null: no measure of that). */
  function progress(p) {
    bar.hidden = false;
    if (p === null) {
      bar.classList.add('indeterminate');
      bar.removeAttribute('aria-valuenow');
    } else {
      bar.classList.remove('indeterminate');
      bar.style.setProperty('--p', String(p));
      bar.setAttribute('aria-valuenow', String(Math.round(p * 100)));
    }
  }

  function send(file, replace) {
    if (!file) return;
    // (The form token in a header, not the address: addresses end up in logs. A new version keeps who sees the
    // library, so only a new upload says "private".)
    const query = new URLSearchParams();
    if (replace) query.set('replace', replace);
    else if (privateBox && privateBox.checked) query.set('private', '1');
    const xhr = new XMLHttpRequest();
    xhr.open('POST', 'web/upload' + (query.toString() ? '?' + query.toString() : ''));
    xhr.setRequestHeader('Content-Type', 'application/zip');
    xhr.setRequestHeader('X-Form-Token', token);
    progress(0);
    status.textContent = section.dataset.sending;
    xhr.upload.onprogress = (e) => {
      if (!e.lengthComputable) return;
      progress(e.loaded / e.total);
      // (Every byte handed over: the server checks it now.)
      if (e.loaded >= e.total) {
        progress(null);
        status.textContent = section.dataset.checking;
      }
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        // (My uploads again, naming what came in.)
        let id = '';
        try { id = JSON.parse(xhr.responseText).library.id || ''; } catch (e) { /* none */ }
        location.replace(id ? 'me?uploaded=' + encodeURIComponent(id) : 'me');
        return;
      }
      bar.hidden = true;
      let message = section.dataset.error;
      try { message = JSON.parse(xhr.responseText).message || message; } catch (e) { /* the default */ }
      status.textContent = message;
    };
    xhr.onerror = () => {
      bar.hidden = true;
      status.textContent = section.dataset.error;
    };
    xhr.send(file);
  }

  // A library zip dropped anywhere on the page goes up as a new library (the list shows where while one is dragged).
  let depth = 0;
  const carriesFile = (e) => e.dataTransfer && Array.from(e.dataTransfer.types || []).includes('Files');
  document.addEventListener('dragenter', (e) => {
    if (!carriesFile(e)) return;
    depth++;
    section.classList.add('dropping');
  });
  document.addEventListener('dragleave', (e) => {
    if (!carriesFile(e)) return;
    depth = Math.max(0, depth - 1);
    if (depth === 0) section.classList.remove('dropping');
  });
  document.addEventListener('dragover', (e) => {
    if (!carriesFile(e)) return;
    e.preventDefault();
    e.dataTransfer.dropEffect = 'copy';
  });
  document.addEventListener('drop', (e) => {
    if (!carriesFile(e)) return;
    e.preventDefault();
    depth = 0;
    section.classList.remove('dropping');
    const file = Array.from(e.dataTransfer.files).find((f) => /\.zip$/i.test(f.name) || f.type === 'application/zip');
    if (file) send(file, null);
  });

  document.querySelectorAll('input[type="file"]').forEach((input) => {
    input.addEventListener('change', () => {
      const menu = input.closest('details');
      if (menu) menu.open = false;
      send(input.files && input.files[0], input.dataset.replace || null);
      input.value = '';
    });
  });
})();
