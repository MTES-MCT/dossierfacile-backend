/* Shared behaviour of the redesigned back-office pages: theme, dialogs, shortcuts, toasts. */
(function () {
  'use strict';

  /* ?design= only switches the design: it leaves the address once the page is shown */
  if (window.history.replaceState && /[?&]design=/.test(window.location.search)) {
    var cleanUrl = new URL(window.location.href);
    cleanUrl.searchParams.delete('design');
    window.history.replaceState(window.history.state, '', cleanUrl);
  }

  var root = document.documentElement;
  var DF = (window.DF = window.DF || {});
  var reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  function store(kind, key, value) {
    try {
      var storage = kind === 'session' ? sessionStorage : localStorage;
      if (value === undefined) return storage.getItem(key);
      if (value === null) storage.removeItem(key);
      else storage.setItem(key, value);
    } catch (e) {
      /* storage unavailable: the page works without it */
    }
    return null;
  }
  DF.store = store;

  /* ---------- Theme ---------- */
  function setTheme(theme) {
    root.dataset.theme = theme;
    store('local', 'fr-theme', theme);
    document.dispatchEvent(new CustomEvent('df:theme', { detail: theme }));
  }
  function toggleTheme() {
    setTheme(root.dataset.theme === 'dark' ? 'light' : 'dark');
  }

  /* ---------- Dialogs ---------- */
  function openDialog(id) {
    var dialog = document.getElementById(id);
    if (dialog && !dialog.open) dialog.showModal();
  }

  document.addEventListener('click', function (event) {
    var target = event.target;
    if (target.closest('[data-theme-toggle]')) {
      toggleTheme();
      return;
    }
    if (target.closest('#switchToOldDesign')) {
      // Same page, same parameters, in the other design
      event.preventDefault();
      var url = new URL(window.location.href);
      url.searchParams.set('design', 'ancien');
      window.location.assign(url);
      return;
    }
    var opener = target.closest('[data-dialog-open]');
    if (opener) {
      openDialog(opener.dataset.dialogOpen);
      return;
    }
    if (target.closest('[data-dialog-close]')) {
      target.closest('dialog').close();
      return;
    }
    if (target.tagName === 'DIALOG') {
      target.close(); // click on the backdrop
      return;
    }
  });

  /* ---------- Keyboard ---------- */
  function isTyping(event) {
    var el = event.target;
    if (el.isContentEditable || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT') return true;
    // A ticked checkbox keeps the focus: shortcuts must keep working right after ticking a reason
    return el.tagName === 'INPUT' && !/^(checkbox|radio|button|submit|reset|range|file|image|color)$/.test(el.type);
  }
  DF.isTyping = isTyping;

  var scrollBeforeSearch = null;

  document.addEventListener('keydown', function (event) {
    if (event.key === 'Escape') {
      if (isTyping(event) && event.target.id === 'tenant-search') {
        event.target.blur();
        // "/" may have scrolled up to the search field: give the operator their place back
        if (scrollBeforeSearch !== null) window.scrollTo({ top: scrollBeforeSearch, behavior: 'instant' });
        scrollBeforeSearch = null;
      }
      return;
    }
    if (isTyping(event) || event.ctrlKey || event.metaKey || event.altKey) return;
    if (document.querySelector('dialog[open]') && event.key !== '?') return;
    if (event.key === '/') {
      var search = document.getElementById('tenant-search');
      if (search) {
        event.preventDefault();
        scrollBeforeSearch = window.scrollY;
        search.focus();
        search.select();
      }
    } else if (event.key === '?') {
      var help = document.getElementById('shortcuts');
      if (help && help.open) help.close();
      else openDialog('shortcuts');
    } else if (event.key === 't' || event.key === 'T') {
      toggleTheme();
    }
  });

  /* ---------- Toasts ---------- */
  DF.toast = function (options) {
    var region = document.getElementById('toasts');
    if (!region) return;
    var toast = document.createElement('div');
    toast.className = 'toast toast--' + (options.tone || 'info');
    var icon = document.createElement('span');
    icon.className = 'toast__icon';
    icon.innerHTML = '<svg class="icon" aria-hidden="true"><use href="/design/icons.svg#' + (options.icon || 'circle-check') + '"/></svg>';
    var body = document.createElement('div');
    body.className = 'toast__body';
    var title = document.createElement('p');
    title.className = 'toast__title';
    title.textContent = options.title;
    body.appendChild(title);
    if (options.text) {
      var text = document.createElement('p');
      text.className = 'toast__text';
      text.textContent = options.text;
      body.appendChild(text);
    }
    toast.appendChild(icon);
    toast.appendChild(body);
    region.appendChild(toast);
    window.setTimeout(function () {
      toast.classList.add('is-leaving');
      window.setTimeout(function () { toast.remove(); }, 400);
    }, options.duration || 4200);
  };

  /* ---------- Confetti (small, short, never loops) ---------- */
  DF.confetti = function (originX, originY) {
    if (reducedMotion) return;
    var canvas = document.createElement('canvas');
    canvas.className = 'confetti';
    canvas.width = window.innerWidth;
    canvas.height = window.innerHeight;
    document.body.appendChild(canvas);
    var ctx = canvas.getContext('2d');
    var styles = getComputedStyle(root);
    var colors = ['--confetti-1', '--confetti-2', '--confetti-3', '--confetti-4'].map(function (name) {
      return styles.getPropertyValue(name).trim() || '#000091';
    });
    var x0 = originX === undefined ? canvas.width / 2 : originX;
    var y0 = originY === undefined ? canvas.height / 3 : originY;
    var pieces = [];
    for (var i = 0; i < 90; i++) {
      var angle = Math.random() * Math.PI * 2;
      var speed = 4 + Math.random() * 9;
      pieces.push({
        x: x0, y: y0,
        vx: Math.cos(angle) * speed,
        vy: Math.sin(angle) * speed - 5,
        size: 5 + Math.random() * 6,
        rotation: Math.random() * Math.PI,
        spin: (Math.random() - 0.5) * 0.4,
        color: colors[i % colors.length],
        round: Math.random() < 0.3
      });
    }
    var start = performance.now();
    (function frame(now) {
      var elapsed = now - start;
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      pieces.forEach(function (p) {
        p.vy += 0.28;
        p.vx *= 0.99;
        p.x += p.vx;
        p.y += p.vy;
        p.rotation += p.spin;
        ctx.save();
        ctx.globalAlpha = Math.max(0, 1 - elapsed / 1800);
        ctx.translate(p.x, p.y);
        ctx.rotate(p.rotation);
        ctx.fillStyle = p.color;
        if (p.round) {
          ctx.beginPath();
          ctx.arc(0, 0, p.size / 2, 0, Math.PI * 2);
          ctx.fill();
        } else {
          ctx.fillRect(-p.size / 2, -p.size / 4, p.size, p.size / 2);
        }
        ctx.restore();
      });
      if (elapsed < 1800) requestAnimationFrame(frame);
      else canvas.remove();
    })(start);
  };

  /* ---------- Feedback after a dossier was sent (written by dossier.js when the page leaves) ---------- */
  var MILESTONES = [10, 25, 50, 75, 100, 150, 200];
  function ordinal(n) {
    return n === 1 ? '1er' : n + 'e';
  }
  function celebrateLastSent() {
    var raw = store('session', 'df:sent');
    if (!raw) return;
    store('session', 'df:sent', null);
    var sent;
    try { sent = JSON.parse(raw); } catch (e) { return; }
    if (!sent || Date.now() - sent.at > 60000) return;
    // Back on the same page: the server refused the send (amount conflict or error)
    if (sent.path === location.pathname || document.getElementById('monthly-sum-conflict')) return;
    var today = Number(document.body.dataset.today || 0);
    var count = today > 0 ? ' · ' + ordinal(today) + ' dossier du jour' : '';
    if (sent.refused > 0) {
      DF.toast({
        tone: 'warning', icon: 'send',
        title: 'Dossier de ' + sent.name + ' renvoyé au locataire',
        text: sent.refused + (sent.refused > 1 ? ' documents à corriger' : ' document à corriger') + count
      });
    } else {
      DF.toast({
        tone: 'success', icon: 'circle-check',
        title: 'Dossier de ' + sent.name + ' validé',
        text: 'Merci pour ce locataire' + count
      });
    }
    if (MILESTONES.indexOf(today) !== -1) {
      window.setTimeout(function () {
        DF.confetti();
        DF.toast({
          tone: 'party', icon: 'party-popper', duration: 6000,
          title: today + ' dossiers aujourd’hui !',
          text: 'Beau travail. Une petite pause est bien méritée.'
        });
      }, 500);
    }
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', celebrateLastSent);
  else celebrateLastSent();
})();
