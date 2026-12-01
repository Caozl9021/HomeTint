// "My uploads" on the community's web pages (Web.kt): a library zip chosen in a file field is sent as the request's
// body (with the session's form token), with progress: sending, then the server's checks. The page reloads when it is
// in; a refusal is said in the server's words.
(() => {
  'use strict';
  const section = document.getElementById('upload');
  if (!section) return;
  const token = section.dataset.token;
  const bar = section.querySelector('progress');
  const status = section.querySelector('.status');
  const privateBox = section.querySelector('input[name="private"]');

  function send(file, replace) {
    if (!file) return;
    const query = new URLSearchParams({ token });
    if (replace) query.set('replace', replace);
    if (privateBox && privateBox.checked) query.set('private', '1');
    const xhr = new XMLHttpRequest();
    xhr.open('POST', 'web/upload?' + query.toString());
    xhr.setRequestHeader('Content-Type', 'application/zip');
    bar.hidden = false;
    bar.value = 0;
    status.textContent = section.dataset.sending;
    xhr.upload.onprogress = (e) => {
      if (!e.lengthComputable) return;
      bar.value = e.loaded / e.total;
      // (Every byte handed over: the server checks it now; no measure of that.)
      if (e.loaded >= e.total) {
        bar.removeAttribute('value');
        status.textContent = section.dataset.checking;
      }
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        location.reload();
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

  document.querySelectorAll('input[type="file"]').forEach((input) => {
    input.addEventListener('change', () => {
      send(input.files && input.files[0], input.dataset.replace || null);
      input.value = '';
    });
  });
})();
