/* Behaviour specific to the « Verre » design: the week sparkline is drawn from the day counts. */
(function () {
  'use strict';
  var spark = document.querySelector('[data-spark]');
  if (!spark) return;
  var days = Array.prototype.slice.call(document.querySelectorAll('.week__labels li'));
  if (!days.length) return;
  var width = 400, height = 120, top = 12, usable = 96;
  var step = width / days.length;
  var counts = days.map(function (d) { return Number(d.dataset.count || 0); });
  var max = Math.max.apply(null, counts.concat([1]));
  var points = days.map(function (d, i) {
    return { x: step * i + step / 2, y: top + usable - (counts[i] / max) * usable, future: d.dataset.future === 'true' };
  });
  var done = points.filter(function (p) { return !p.future; });
  var later = points.filter(function (p) { return p.future; });
  function curve(list) {
    return list.map(function (p, i) {
      if (i === 0) return 'M' + p.x + ',' + p.y;
      var prev = list[i - 1], mid = (prev.x + p.x) / 2;
      return 'C' + mid + ',' + prev.y + ' ' + mid + ',' + p.y + ' ' + p.x + ',' + p.y;
    }).join(' ');
  }
  if (!done.length) return;
  var line = curve(done);
  var last = done[done.length - 1];
  spark.querySelector('.spark__line').setAttribute('d', line);
  spark.querySelector('.spark__area').setAttribute('d', line + ' L' + last.x + ',' + height + ' L' + done[0].x + ',' + height + ' Z');
  if (later.length) spark.querySelector('.spark__future').setAttribute('d', 'M' + last.x + ',' + last.y + ' L' + later[later.length - 1].x + ',' + last.y);
  var dot = spark.querySelector('.spark__dot');
  dot.setAttribute('cx', last.x);
  dot.setAttribute('cy', last.y);
})();

/* Waiting-time rows for managers: bar width relative to the largest group. */
(function () {
  'use strict';
  var rows = Array.prototype.slice.call(document.querySelectorAll('.insight__row[data-count]'));
  var max = Math.max.apply(null, rows.map(function (row) { return Number(row.dataset.count) || 0; }).concat([0]));
  rows.forEach(function (row) {
    row.style.setProperty('--w', (max > 0 ? Math.max(6, Math.round((Number(row.dataset.count) || 0) / max * 100)) : 0) + '%');
  });
})();
