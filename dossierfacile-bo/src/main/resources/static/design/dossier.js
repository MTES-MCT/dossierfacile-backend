/*
 * Enhancements of the "process a dossier" page. The form itself, its validation and the
 * time tracking still come from /js/process-file.js, unchanged.
 */
(function () {
  'use strict';

  var DF = window.DF || {};
  var root = document.documentElement;
  var form = document.getElementById('processFileForm');
  if (!form) return;

  var docs = Array.prototype.slice.call(document.querySelectorAll('.doc'));
  var top = document.getElementById('dossier-top');
  var verdict = document.getElementById('verdict');
  var verdictLabel = document.getElementById('verdict-label');
  var verdictDetail = document.getElementById('verdict-detail');
  var summary = document.getElementById('send-summary');
  var railProgress = document.getElementById('rail-progress');
  var railCounter = document.getElementById('rail-counter');
  var seen = {};
  var currentIndex = 0;

  function linked(doc) {
    return document.querySelectorAll('[data-for="' + doc.id + '"]');
  }

  /* ---------- Height of the sticky headers (main menu, then dossier header), used to size the viewers ---------- */
  var nav = document.querySelector('.appnav');
  function measure() {
    var navBottom = 0;
    if (nav) {
      var navStyle = getComputedStyle(nav);
      if (navStyle.position === 'sticky') {
        navBottom = (parseFloat(navStyle.top) || 0) + nav.offsetHeight + (parseFloat(navStyle.marginBottom) || 0);
      }
    }
    root.style.setProperty('--nav-h', navBottom + 'px');
    var topHeight = getComputedStyle(top).position === 'sticky' ? top.offsetHeight : 0;
    root.style.setProperty('--top-h', navBottom + topHeight + 'px');
  }

  /* ---------- Facts that would be cut (long name, long values) get their own line ---------- */
  var head = top.querySelector('.dossier-head');
  var facts = top.querySelector('.facts');
  function overflows(element) {
    return !!element && element.scrollWidth > element.clientWidth + 1;
  }
  function fit() {
    if (head) {
      head.classList.remove('is-stacked');
      head.classList.toggle('is-stacked', overflows(head) || overflows(facts) ||
        Array.prototype.some.call(head.querySelectorAll('.fact__value'), overflows));
    }
    measure();
  }
  fit();
  if ('ResizeObserver' in window) {
    var headers = new ResizeObserver(measure);
    headers.observe(top);
    if (nav) headers.observe(nav);
  }
  window.addEventListener('resize', fit);
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(fit);

  /* ---------- Status of each document: refused as soon as a reason is ticked or a comment is written ---------- */
  function plural(n, one, many) {
    return n + ' ' + (n > 1 ? many : one);
  }

  function refresh() {
    var refused = 0;
    verdictDetail.textContent = '';
    docs.forEach(function (doc) {
      var reasons = doc.querySelectorAll('.reason__box:checked').length;
      var comment = doc.querySelector('.comment__input');
      var hasComment = !!comment && comment.value.length > 0;
      var state = reasons > 0 || hasComment ? 'ko' : 'ok';
      if (doc.dataset.state !== state) {
        doc.dataset.state = state;
        doc.classList.remove('is-flipping');
        void doc.offsetWidth; // restart the state animation
        doc.classList.add('is-flipping');
      }
      var count = doc.querySelector('.reasons__count');
      if (count) {
        count.textContent = state === 'ko'
          ? [reasons > 0 ? plural(reasons, 'motif', 'motifs') : null, hasComment ? 'commentaire' : null].filter(Boolean).join(' + ')
          : '';
      }
      linked(doc).forEach(function (item) { item.dataset.state = state; });
      if (state === 'ko') {
        refused++;
        var line = document.createElement('li');
        line.textContent = doc.querySelector('.panel-head__title').textContent.trim() +
          (doc.dataset.owner === 'guarantor' ? ' (garant)' : '') + ' : ' + count.textContent;
        verdictDetail.appendChild(line);
      }
    });
    verdict.dataset.state = refused ? 'ko' : 'ok';
    verdictLabel.textContent = refused
      ? plural(refused, 'document à corriger', 'documents à corriger')
      : 'Aucun élément refusé';
    verdictDetail.hidden = refused === 0;
    document.body.dataset.verdict = refused ? 'ko' : 'ok';
    if (summary) {
      summary.textContent = refused
        ? plural(refused, 'document sera renvoyé', 'documents seront renvoyés') + ' au locataire pour correction.'
        : 'Tous les documents sont conformes : le dossier sera validé.';
    }
  }
  form.addEventListener('change', refresh);
  form.addEventListener('input', refresh);
  refresh();
  docs.forEach(function (doc) { doc.classList.remove('is-flipping'); });

  /* ---------- Progress rail: current document and documents already seen ---------- */
  function setCurrent(index) {
    currentIndex = index;
    docs.forEach(function (doc, i) {
      var current = i === index;
      doc.classList.toggle('is-current', current);
      linked(doc).forEach(function (item) {
        if (current) item.setAttribute('aria-current', 'step');
        else item.removeAttribute('aria-current');
      });
    });
    if (railCounter) railCounter.textContent = (index + 1) + ' / ' + docs.length;
    // Long dossiers: keep the current step in view when the rail itself scrolls. Only the rail is
    // moved (scrollIntoView would also cancel the smooth scroll of the page that is under way).
    var currentRail = document.querySelector('.rail__item[aria-current]');
    var list = currentRail && currentRail.parentElement;
    if (list && list.scrollTo && (list.scrollWidth > list.clientWidth || list.scrollHeight > list.clientHeight)) {
      var box = list.getBoundingClientRect();
      var item = currentRail.getBoundingClientRect();
      list.scrollTo({
        left: list.scrollLeft + item.left - box.left - (box.width - item.width) / 2,
        top: list.scrollTop + item.top - box.top - (box.height - item.height) / 2,
        behavior: 'smooth'
      });
    }
  }

  function markSeen(doc) {
    if (seen[doc.id]) return;
    seen[doc.id] = true;
    doc.dataset.seen = 'true';
    linked(doc).forEach(function (item) { item.dataset.seen = 'true'; });
    if (railProgress) railProgress.style.width = (Object.keys(seen).length / docs.length * 100) + '%';
  }

  function updateCurrent() {
    if (!docs.length) return;
    var line = top.getBoundingClientRect().bottom + window.innerHeight * 0.3;
    var index = 0;
    docs.forEach(function (doc, i) {
      if (doc.getBoundingClientRect().top <= line) index = i;
    });
    if (window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 4) index = docs.length - 1;
    markSeen(docs[index]);
    if (index !== currentIndex || !docs[index].classList.contains('is-current')) setCurrent(index);
  }
  var ticking = false;
  window.addEventListener('scroll', function () {
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(function () {
      ticking = false;
      updateCurrent();
    });
  }, { passive: true });
  if (docs.length) updateCurrent();

  function goTo(index) {
    if (index < 0 || index >= docs.length) return;
    docs[index].scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
  DF.goToDocument = goTo;

  document.addEventListener('keydown', function (event) {
    if ((DF.isTyping && DF.isTyping(event)) || event.ctrlKey || event.metaKey || event.altKey) return;
    if (document.querySelector('dialog[open]')) return;
    if (event.key === 'j' || event.key === 'J') {
      event.preventDefault();
      if (currentIndex >= docs.length - 1) document.getElementById('send').scrollIntoView({ behavior: 'smooth', block: 'end' });
      else goTo(currentIndex + 1);
    } else if (event.key === 'k' || event.key === 'K') {
      event.preventDefault();
      goTo(currentIndex - 1);
    }
  });

  /* ---------- Comment fields grow with their content ---------- */
  function autoGrow(textarea) {
    textarea.style.height = 'auto';
    textarea.style.height = Math.min(textarea.scrollHeight + 2, 320) + 'px';
  }
  document.querySelectorAll('.comment__input').forEach(function (textarea) {
    textarea.addEventListener('input', function () { autoGrow(textarea); });
    if (textarea.value) autoGrow(textarea);
  });

  /* ---------- PDF viewers follow the theme of the page ---------- */
  var VIEWER_VARS = {
    '--body-bg-color': '--viewer-bg',
    '--toolbar-bg-color': '--viewer-toolbar',
    '--sidebar-toolbar-bg-color': '--viewer-toolbar',
    '--sidebar-narrow-bg-color': '--viewer-bg',
    '--toolbar-border-color': '--viewer-line',
    '--main-color': '--viewer-ink',
    '--toolbar-icon-bg-color': '--viewer-ink',
    '--toolbar-icon-hover-bg-color': '--viewer-ink',
    '--toggled-btn-color': '--viewer-ink',
    '--field-color': '--viewer-ink',
    '--field-bg-color': '--viewer-field',
    '--field-border-color': '--viewer-line',
    '--dropdown-btn-bg-color': '--viewer-field',
    '--button-hover-color': '--viewer-hover',
    '--toggled-btn-bg-color': '--viewer-hover',
    '--separator-color': '--viewer-line',
    '--doorhanger-bg-color': '--viewer-toolbar',
    '--doorhanger-hover-bg-color': '--viewer-hover',
    '--doorhanger-hover-color': '--viewer-ink',
    '--doorhanger-border-color': '--viewer-line',
    '--doorhanger-separator-color': '--viewer-line'
  };

  function themeViewer(frame) {
    var doc;
    try { doc = frame.contentDocument; } catch (e) { return; }
    if (!doc || !doc.head) return;
    var styles = getComputedStyle(root);
    var css = ':root{';
    Object.keys(VIEWER_VARS).forEach(function (name) {
      var value = styles.getPropertyValue(VIEWER_VARS[name]).trim();
      if (value) css += name + ':' + value + ';';
    });
    css += '--toolbar-box-shadow:0 1px 0 var(--toolbar-border-color);}';
    css += '#openFile,#secondaryOpenFile,#editorModeButtons,#editorModeSeparator,#viewBookmark,#viewBookmarkSeparator{display:none !important;}';
    var style = doc.getElementById('df-theme') || doc.createElement('style');
    style.id = 'df-theme';
    style.textContent = css;
    doc.head.appendChild(style);
    frame.classList.add('is-ready');
  }
  var frames = Array.prototype.slice.call(document.querySelectorAll('.viewer-frame'));
  frames.forEach(function (frame) {
    frame.addEventListener('load', function () { themeViewer(frame); });
    if (frame.contentDocument && frame.contentDocument.readyState === 'complete') themeViewer(frame);
  });
  document.addEventListener('df:theme', function () {
    frames.forEach(themeViewer);
  });

  /* ---------- A document whose file cannot be loaded: say so instead of leaving an empty viewer ---------- */
  var dossierLink = document.querySelector('.dossier-actions a');
  function showLoadError(frame, reason) {
    if (frame.hidden) return;
    var missing = /Missing|404/i.test(reason || '');
    var box = document.createElement('div');
    box.className = 'viewer-empty viewer-empty--error';
    box.setAttribute('role', 'alert');
    box.innerHTML = '<svg class="icon" aria-hidden="true"><use href="/design/icons.svg#file-x"/></svg>' +
      '<p class="viewer-empty__title"></p><p class="viewer-empty__text"></p>';
    box.querySelector('.viewer-empty__title').textContent = missing
      ? 'Fichier introuvable : le document ne peut pas être affiché'
      : 'Le document n’a pas pu être affiché';
    box.querySelector('.viewer-empty__text').textContent = missing
      ? 'Ne le validez pas sans l’avoir vu : régénérez son PDF depuis la fiche du dossier.'
      : 'Rechargez la page ; si le problème persiste, relancez son PDF depuis la fiche du dossier.';
    if (dossierLink) {
      var link = document.createElement('a');
      link.className = 'btn btn--ghost btn--sm';
      link.href = dossierLink.getAttribute('href');
      link.textContent = 'Ouvrir la fiche du dossier';
      box.appendChild(link);
    }
    frame.hidden = true;
    frame.parentNode.insertBefore(box, frame.nextSibling);
  }
  function watchLoading(frame) {
    var tries = 0;
    var timer = window.setInterval(function () {
      var app;
      try { app = frame.contentWindow && frame.contentWindow.PDFViewerApplication; } catch (e) { window.clearInterval(timer); return; }
      if (app && app.pdfLoadingTask) {
        window.clearInterval(timer);
        app.pdfLoadingTask.promise.catch(function (error) {
          showLoadError(frame, (error && (error.name + ' ' + error.message)) || '');
        });
      } else if (++tries > 120) {
        window.clearInterval(timer);
      }
    }, 250);
  }
  frames.forEach(function (frame) {
    frame.addEventListener('load', function () { watchLoading(frame); });
    if (frame.contentDocument && frame.contentDocument.readyState === 'complete') watchLoading(frame);
  });

  /* ---------- Remember what was sent, so the next page can confirm it ---------- */
  var sending = false;
  ['validDecline', 'validDeclineAndClose'].forEach(function (id) {
    var button = document.getElementById(id);
    if (button) button.addEventListener('click', function () {
      // process-file.js refuses to send while a monthly amount is invalid
      window.setTimeout(function () {
        sending = !form.querySelector('.amount-error:not([hidden])');
      }, 0);
    });
  });
  window.addEventListener('pagehide', function () {
    if (!sending || !DF.store) return;
    DF.store('session', 'df:sent', JSON.stringify({
      name: document.getElementById('documents').dataset.tenantName,
      refused: docs.filter(function (doc) { return doc.dataset.state === 'ko'; }).length,
      total: docs.length,
      path: location.pathname,
      at: Date.now()
    }));
  });
})();
