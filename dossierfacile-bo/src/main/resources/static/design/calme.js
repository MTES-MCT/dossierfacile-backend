/* Behaviour specific to the « Calme » design: waiting-time bars for managers. */
(function () {
  'use strict';
  var rows = Array.prototype.slice.call(document.querySelectorAll('.insight__row[data-count]'));
  var max = Math.max.apply(null, rows.map(function (row) { return Number(row.dataset.count) || 0; }).concat([0]));
  rows.forEach(function (row) {
    row.style.setProperty('--w', (max > 0 ? Math.max(6, Math.round((Number(row.dataset.count) || 0) / max * 100)) : 0) + '%');
  });
})();
