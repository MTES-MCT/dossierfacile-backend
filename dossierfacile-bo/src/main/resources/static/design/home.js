/* Redesigned home page: shortcut, animated figures, personal goal, tip of the day. */
(function () {
  'use strict';

  var DF = window.DF || {};
  var reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  /* Ctrl + Entrée starts the next dossier, as on the current home page */
  var next = document.getElementById('nextApplication');
  document.addEventListener('keydown', function (event) {
    if (event.ctrlKey && event.key === 'Enter' && next) {
      event.preventDefault();
      window.location = next.href;
    }
  });

  /* Figures count up once: <b data-count-to="1248">1 248</b> */
  function formatNumber(n) {
    return String(Math.round(n)).replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  }
  document.querySelectorAll('[data-count-to]').forEach(function (el) {
    var target = Number(el.dataset.countTo);
    if (!isFinite(target)) return;
    if (reducedMotion || target === 0) {
      el.textContent = formatNumber(target);
      return;
    }
    var start = performance.now();
    var duration = 700;
    (function tick(now) {
      var t = Math.min(1, (now - start) / duration);
      var eased = 1 - Math.pow(1 - t, 3);
      el.textContent = formatNumber(target * eased);
      if (t < 1) requestAnimationFrame(tick);
    })(start);
  });

  /* Personal goal of the day. Chosen by the operator, kept in this browser only. */
  document.querySelectorAll('[data-goal]').forEach(function (goal) {
    var done = Number(goal.dataset.done || 0);
    var target = Number((DF.store && DF.store('local', 'df:goal')) || goal.dataset.default || 50);
    function render(celebrate) {
      var ratio = target > 0 ? Math.min(1, done / target) : 0;
      goal.style.setProperty('--goal-ratio', ratio.toFixed(4));
      goal.style.setProperty('--goal-percent', Math.round(ratio * 100) + '%');
      goal.classList.toggle('is-reached', done >= target);
      goal.querySelectorAll('[data-goal-target]').forEach(function (el) { el.textContent = target; });
      goal.querySelectorAll('[data-goal-left]').forEach(function (el) {
        var left = target - done;
        el.textContent = left > 0 ? 'Encore ' + left + (left > 1 ? ' dossiers' : ' dossier') : 'Objectif atteint, bravo !';
      });
      goal.querySelectorAll('[data-goal-arc]').forEach(function (arc) {
        arc.setAttribute('stroke-dasharray', (ratio * 100).toFixed(2) + ' 100');
      });
      if (celebrate && done >= target && DF.confetti) DF.confetti();
    }
    goal.addEventListener('click', function (event) {
      var step = event.target.closest('[data-goal-step]');
      if (!step) return;
      target = Math.max(5, Math.min(500, target + Number(step.dataset.goalStep)));
      if (DF.store) DF.store('local', 'df:goal', String(target));
      render(false);
    });
    render(false);
  });

  /* Tip of the day: one per day, click to read another one */
  document.querySelectorAll('[data-tips]').forEach(function (list) {
    var tips = list.querySelectorAll('li');
    if (!tips.length) return;
    var now = new Date();
    var index = Math.floor((now - new Date(now.getFullYear(), 0, 0)) / 86400000) % tips.length;
    var box = list.closest('.tip') || list.parentElement;
    var count = box.querySelector('[data-tips-count]');
    function show(i) {
      index = (i + tips.length) % tips.length;
      tips.forEach(function (tip, n) { tip.hidden = n !== index; });
      if (count) count.textContent = (index + 1) + ' / ' + tips.length;
    }
    show(index);
    var more = box.querySelector('[data-tips-next]');
    if (more) more.addEventListener('click', function () { show(index + 1); });
  });
})();
