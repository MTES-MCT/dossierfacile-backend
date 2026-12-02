/* Behaviour specific to the « bento » design. */
(function () {
  'use strict';

  /* Queue card (managers): each bar is as long as its share of the waiting dossiers */
  var rows = Array.prototype.slice.call(document.querySelectorAll('.insight__row[data-count]'));
  var max = rows.reduce(function (highest, row) {
    return Math.max(highest, Number(row.dataset.count) || 0);
  }, 0);
  rows.forEach(function (row) {
    var count = Number(row.dataset.count) || 0;
    row.style.setProperty('--w', (max > 0 ? Math.max(6, Math.round(count / max * 100)) : 0) + '%');
  });

  /* Dossier header: a chip that had to be shortened still gives its full text on hover */
  document.querySelectorAll('.fact').forEach(function (fact) {
    var label = fact.querySelector('.fact__label');
    var value = fact.querySelector('.fact__value');
    if (label && value) fact.title = label.textContent.trim() + ' : ' + value.textContent.trim();
  });
})();
