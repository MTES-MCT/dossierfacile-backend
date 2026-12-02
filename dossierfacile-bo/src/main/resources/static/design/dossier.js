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

  /* ---------- Height of the sticky header, used to size the viewers ---------- */
  function measure() {
    root.style.setProperty('--top-h', top.offsetHeight + 'px');
  }
  measure();
  if ('ResizeObserver' in window) new ResizeObserver(measure).observe(top);
  window.addEventListener('resize', measure);

  /* ---------- Main menu: hidden while reading down, back as soon as the operator scrolls up ---------- */
  var nav = document.querySelector('.appnav');
  var onPurposeUntil = 0;
  function scrollingOnPurpose() {
    // Jumps to a document (rail, J/K) scroll smoothly: they must not bring the menu back
    onPurposeUntil = Date.now() + 1000;
  }
  if (nav) {
    var navStyle = getComputedStyle(nav);
    var peekTop = parseFloat(navStyle.marginTop) || 0;
    var navBottom = 0;
    var navShown = true;
    var lastY = window.scrollY;
    var travel = 0;
    root.classList.add('peek-nav');
    root.style.setProperty('--peek-top', peekTop + 'px');

    var measureNav = function () {
      navBottom = peekTop + nav.offsetHeight + (parseFloat(getComputedStyle(nav).marginBottom) || 0);
      if (navShown) root.style.setProperty('--nav-offset', navBottom + 'px');
    };
    var showNav = function (shown) {
      if (shown === navShown) return;
      navShown = shown;
      root.classList.toggle('nav-hidden', !shown);
      root.style.setProperty('--nav-offset', shown ? navBottom + 'px' : '0px');
    };
    measureNav();
    window.addEventListener('resize', measureNav);

    var navTicking = false;
    window.addEventListener('scroll', function () {
      if (navTicking) return;
      navTicking = true;
      requestAnimationFrame(function () {
        navTicking = false;
        var y = window.scrollY;
        var delta = y - lastY;
        lastY = y;
        root.classList.toggle('nav-floating', y > navBottom);
        if (y <= navBottom) { travel = 0; showNav(true); return; }
        if (Date.now() < onPurposeUntil) { travel = 0; if (delta > 0) showNav(false); return; }
        // A few pixels in the same direction are enough, but a trembling trackpad is not
        travel = (delta > 0) === (travel > 0) ? travel + delta : delta;
        if (travel > 12) showNav(false);
        else if (travel < -6) showNav(true);
      });
    }, { passive: true });
    document.addEventListener('click', function (event) {
      var link = event.target.closest && event.target.closest('a[href^="#"]');
      if (link) scrollingOnPurpose();
    });
  }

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
    scrollingOnPurpose();
    docs[index].scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
  DF.goToDocument = goTo;

  document.addEventListener('keydown', function (event) {
    if ((DF.isTyping && DF.isTyping(event)) || event.ctrlKey || event.metaKey || event.altKey) return;
    if (document.querySelector('dialog[open]')) return;
    if (event.key === 'j' || event.key === 'J') {
      event.preventDefault();
      if (currentIndex >= docs.length - 1) scrollingOnPurpose();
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
      at: Date.now()
    }));
  });
})();
