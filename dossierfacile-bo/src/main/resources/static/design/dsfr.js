/* Behaviour specific to the « DSFR » design. */
(function () {
  'use strict';

  /* DSFR icons instead of the shared ones (same ids, see dsfr/icons.svg) */
  document.querySelectorAll('use[href^="/design/icons.svg#"]').forEach(function (use) {
    use.setAttribute('href', use.getAttribute('href').replace('/design/icons.svg', '/design/dsfr/icons.svg'));
  });

  /* The goal of the day fills the eight segments of a DSFR stepper */
  document.querySelectorAll('[data-goal]').forEach(function (goal) {
    var steps = goal.querySelector('.fr-stepper__steps');
    function render() {
      var ratio = Number(goal.style.getPropertyValue('--goal-ratio') || 0);
      steps.setAttribute('data-fr-current-step', String(ratio > 0 ? Math.max(1, Math.floor(ratio * 8)) : 0));
    }
    new MutationObserver(render).observe(goal, { attributes: true, attributeFilter: ['style'] });
    render();
  });

  /* Waiting-time rows for managers: bar width relative to the largest group */
  var rows = Array.prototype.slice.call(document.querySelectorAll('.insight__row[data-count]'));
  var max = Math.max.apply(null, rows.map(function (row) { return Number(row.dataset.count) || 0; }).concat([0]));
  rows.forEach(function (row) {
    row.style.setProperty('--w', (max > 0 ? Math.max(4, Math.round((Number(row.dataset.count) || 0) / max * 100)) : 0) + '%');
  });
})();
