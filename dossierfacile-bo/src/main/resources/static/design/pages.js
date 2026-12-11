/* Behaviour shared by the inner pages: menu, confirmations, tabs, lazy panels, small helpers. */
(function () {
  'use strict';

  var DF = (window.DF = window.DF || {});
  var nativeSubmit = HTMLFormElement.prototype.submit;

  function each(root, selector, fn) {
    Array.prototype.forEach.call((root || document).querySelectorAll(selector), fn);
  }

  /* ---------- Partner logos: the CSP blocks images hosted outside dossierfacile.fr ---------- */
  each(document, 'img[data-logo]', function (img) {
    var drop = function () { img.remove(); };
    if (img.complete && img.naturalWidth === 0) drop();
    else img.addEventListener('error', drop);
  });

  /* ---------- Menu « Outils » ---------- */
  document.addEventListener('click', function (event) {
    each(document, 'details.menu[open]', function (menu) {
      if (!menu.contains(event.target)) menu.open = false;
    });
  });
  document.addEventListener('keydown', function (event) {
    if (event.key !== 'Escape') return;
    each(document, 'details.menu[open]', function (menu) {
      menu.open = false;
      menu.querySelector('summary').focus();
    });
  });

  /* ---------- A message kept for the next page load (after a reload or a redirect) ---------- */
  function remember(form) {
    if (form.dataset.done) DF.store('session', 'df:flash', JSON.stringify({ title: form.dataset.done, at: Date.now() }));
  }
  (function showRemembered() {
    var raw = DF.store('session', 'df:flash');
    if (!raw) return;
    DF.store('session', 'df:flash', null);
    try {
      var flash = JSON.parse(raw);
      if (Date.now() - flash.at < 30000) DF.toast({ tone: 'success', icon: 'circle-check', title: flash.title });
    } catch (e) { /* ignore */ }
  })();

  /* ---------- Forms: confirmation dialog, then a normal or a background submit ---------- */
  var confirmDialog = document.getElementById('confirm');
  var pending = null;

  function send(form) {
    remember(form);
    if (!form.hasAttribute('data-ajax')) {
      nativeSubmit.call(form);
      return;
    }
    form.setAttribute('aria-busy', 'true');
    each(form, 'button', function (button) { button.disabled = true; });
    fetch(form.getAttribute('action'), {
      method: 'POST',
      body: new FormData(form),
      credentials: 'same-origin',
      headers: { 'X-Requested-With': 'XMLHttpRequest' }
    }).then(function (response) {
      if (!response.ok) throw new Error('HTTP ' + response.status);
      window.location.reload();
    }).catch(function () {
      DF.store('session', 'df:flash', null);
      form.removeAttribute('aria-busy');
      each(form, 'button', function (button) { button.disabled = false; });
      DF.toast({ tone: 'warning', icon: 'triangle-alert', title: 'L’action n’a pas abouti', text: 'Rechargez la page puis réessayez.' });
    });
  }

  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!form.matches) return;
    if (!form.matches('form[data-confirm], form[data-ajax]')) {
      if (form.matches('form[data-done]')) remember(form);
      return;
    }
    event.preventDefault();
    if (!form.dataset.confirm || !confirmDialog) {
      send(form);
      return;
    }
    pending = form;
    confirmDialog.querySelector('#confirm-title').textContent = form.dataset.confirmTitle || 'Confirmer';
    confirmDialog.querySelector('[data-confirm-text]').textContent = form.dataset.confirm;
    var accept = confirmDialog.querySelector('[data-confirm-accept]');
    accept.textContent = form.dataset.confirmLabel || 'Confirmer';
    accept.className = 'btn ' + (form.dataset.confirmTone === 'danger' ? 'btn--danger' : 'btn--primary');
    confirmDialog.showModal();
  });

  document.addEventListener('click', function (event) {
    var target = event.target;
    if (target.closest('[data-confirm-accept]') && pending) {
      var form = pending;
      pending = null;
      confirmDialog.close();
      send(form);
      return;
    }

    var deleteFile = target.closest('[data-delete-file]');
    if (deleteFile) {
      var dialog = document.getElementById('delete-file');
      var image = dialog.querySelector('img');
      var fallback = dialog.querySelector('[data-no-preview]');
      dialog.querySelector('[data-file-name]').textContent = deleteFile.dataset.name || '';
      dialog.querySelector('form').setAttribute('action', '/bo/tenant/delete/file/' + deleteFile.dataset.deleteFile);
      image.hidden = false;
      fallback.hidden = true;
      image.onerror = function () { image.hidden = true; fallback.hidden = false; };
      image.src = '/files/' + deleteFile.dataset.deleteFile + '/preview';
      dialog.showModal();
      return;
    }

    var copy = target.closest('[data-copy]');
    if (copy) {
      var done = function () { DF.toast({ tone: 'success', icon: 'copy', title: 'Lien copié dans le presse-papier' }); };
      var failed = function () { DF.toast({ tone: 'warning', icon: 'triangle-alert', title: 'Impossible de copier le lien' }); };
      if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(copy.dataset.copy).then(done, failed);
      else failed();
    }
  });

  document.addEventListener('change', function (event) {
    var select = event.target.closest && event.target.closest('select[data-autosubmit]');
    if (select && select.value) {
      remember(select.form);
      nativeSubmit.call(select.form);
    }
  });

  /* Ctrl + Entrée sends the form being typed in */
  document.addEventListener('keydown', function (event) {
    if (!(event.ctrlKey || event.metaKey) || event.key !== 'Enter') return;
    var field = event.target;
    // The processing form has its own shortcut in process-file.js, which checks the amounts first
    if (field.tagName === 'TEXTAREA' && field.form && field.form.id !== 'processFileForm') {
      event.preventDefault();
      if (field.form.requestSubmit) field.form.requestSubmit();
      else nativeSubmit.call(field.form);
    }
  });

  /* ---------- Tables shown as cards on narrow screens: each cell carries its column title ---------- */
  function labelTables(root) {
    each(root, 'table.table', function (table) {
      var titles = Array.prototype.map.call(table.querySelectorAll('thead th'), function (th) {
        return th.querySelector('.sr-only') ? '' : th.textContent.trim();
      });
      each(table, 'tbody tr', function (row) {
        Array.prototype.forEach.call(row.children, function (cell, index) {
          if (index > 0 && titles[index]) cell.setAttribute('data-label', titles[index]);
          var empty = !cell.textContent.trim() && !cell.querySelector('input:not([type="hidden"]), select, button, a, svg, img');
          cell.classList.toggle('is-empty', empty);
        });
      });
    });
  }
  labelTables(document);

  /* ---------- Content fetched when it is first shown ---------- */
  function load(container) {
    if (!container || container.dataset.loaded || !container.dataset.load) return;
    container.dataset.loaded = 'true';
    fetch(container.dataset.load, { credentials: 'same-origin', headers: { 'X-Requested-With': 'XMLHttpRequest' } })
      .then(function (response) {
        if (!response.ok) throw new Error('HTTP ' + response.status);
        return response.text();
      })
      .then(function (html) {
        container.innerHTML = html;
        labelTables(container);
        each(container, '[data-load]', load);
      })
      .catch(function () {
        delete container.dataset.loaded;
        container.innerHTML = '<p class="flash flash--warn">Ce contenu est indisponible pour le moment.</p>';
      });
  }

  /* ---------- Tabs (the address keeps the open tab, as redirects point to #tenant123) ---------- */
  function hashOf(tab) { return tab.getAttribute('aria-controls').replace(/^panel-/, ''); }

  function selectTab(tab, focus) {
    var list = tab.closest('[role="tablist"]');
    each(list, '[role="tab"]', function (other) {
      var selected = other === tab;
      other.setAttribute('aria-selected', selected ? 'true' : 'false');
      other.tabIndex = selected ? 0 : -1;
      var panel = document.getElementById(other.getAttribute('aria-controls'));
      if (panel) panel.hidden = !selected;
      if (selected && panel) load(panel);
    });
    if (focus) tab.focus();
    var id = hashOf(tab);
    if (window.location.hash !== '#' + id) history.replaceState(null, '', '#' + id);
  }

  each(document, '[role="tablist"]', function (list) {
    var tabs = Array.prototype.slice.call(list.querySelectorAll('[role="tab"]'));
    if (!tabs.length) return;
    var wanted = window.location.hash ? window.location.hash.slice(1) : null;
    var initial = tabs.filter(function (tab) { return hashOf(tab) === wanted; })[0] || tabs[0];
    var hadHash = !!window.location.hash;
    tabs.forEach(function (tab) {
      tab.addEventListener('click', function () { selectTab(tab); });
      tab.addEventListener('keydown', function (event) {
        var step = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0;
        if (!step) return;
        event.preventDefault();
        selectTab(tabs[(tabs.indexOf(tab) + step + tabs.length) % tabs.length], true);
      });
    });
    selectTab(initial);
    window.addEventListener('hashchange', function () {
      var asked = window.location.hash.slice(1);
      var match = tabs.filter(function (tab) { return hashOf(tab) === asked; })[0];
      if (match && match.getAttribute('aria-selected') !== 'true') selectTab(match);
    });
    if (!hadHash) history.replaceState(null, '', window.location.pathname + window.location.search);
  });

  /* ---------- Links to a place in the same tab: scroll without changing the address (the hash names the tab) ---------- */
  document.addEventListener('click', function (event) {
    var link = event.target.closest('a[data-jump]');
    if (!link) return;
    var target = document.getElementById(link.getAttribute('href').slice(1));
    if (!target) return;
    event.preventDefault();
    target.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });

  each(document, '[data-load]:not([role="tabpanel"])', load);

  /* ---------- Bars sized from their values ---------- */
  each(document, '[data-bars]', function (group) {
    var rows = Array.prototype.slice.call(group.querySelectorAll('[data-count]'));
    var max = rows.reduce(function (top, row) { return Math.max(top, Number(row.dataset.count) || 0); }, 0);
    rows.forEach(function (row) {
      var count = Number(row.dataset.count) || 0;
      row.classList.toggle('is-zero', count === 0);
      row.style.setProperty('--w', max ? Math.round((count / max) * 100) + '%' : '0%');
    });
    var total = rows.reduce(function (sum, row) { return sum + (Number(row.dataset.count) || 0); }, 0);
    var scope = group.closest('[data-bars-scope]') || document;
    var fill = function (name, value) {
      each(scope, '[data-bars-' + name + ']', function (node) { node.textContent = value.toLocaleString('fr-FR'); });
    };
    fill('total', total);
    fill('max', max);
    fill('average', rows.length ? Math.round(total / rows.length) : 0);
  });

  /* ---------- Search results: the searched words are highlighted ---------- */
  each(document, '[data-highlight-term]', function (scope) {
    var term = (scope.dataset.highlightTerm || '').trim().toLowerCase();
    if (term.length < 2) return;
    each(scope, '[data-highlight]', function (cell) {
      var text = cell.textContent;
      var index = text.toLowerCase().indexOf(term);
      if (index === -1) return;
      var mark = document.createElement('mark');
      mark.textContent = text.slice(index, index + term.length);
      cell.textContent = '';
      cell.appendChild(document.createTextNode(text.slice(0, index)));
      cell.appendChild(mark);
      cell.appendChild(document.createTextNode(text.slice(index + term.length)));
    });
  });

  /* ---------- Refusal messages: the sub-type list follows the document type ---------- */
  var CATEGORIES = {
    IDENTIFICATION: ['FRENCH_IDENTITY_CARD', 'FRENCH_PASSPORT', 'FRENCH_RESIDENCE_PERMIT', 'DRIVERS_LICENSE', 'FRANCE_IDENTITE', 'OTHER_IDENTIFICATION'],
    RESIDENCY: ['TENANT', 'OWNER', 'GUEST_PARENTS', 'GUEST', 'GUEST_COMPANY', 'GUEST_ORGANISM', 'SHORT_TERM_RENTAL', 'OTHER_RESIDENCY'],
    PROFESSIONAL: ['CDI', 'CDI_TRIAL', 'CDD', 'ALTERNATION', 'INTERNSHIP', 'STUDENT', 'PUBLIC', 'CTT', 'RETIRED', 'UNEMPLOYED', 'INDEPENDENT', 'INTERMITTENT', 'STAY_AT_HOME_PARENT', 'NO_ACTIVITY', 'ARTIST', 'OTHER'],
    FINANCIAL: ['SALARY', 'SCHOLARSHIP', 'SOCIAL_SERVICE', 'RENT', 'PENSION', 'NO_INCOME'],
    TAX: ['MY_NAME', 'MY_PARENTS', 'LESS_THAN_YEAR', 'OTHER_TAX'],
    IDENTIFICATION_LEGAL_PERSON: ['LEGAL_PERSON'],
    GUARANTEE_PROVIDER_CERTIFICATE: ['OTHER_GUARANTEE', 'VISALE']
  };
  var category = document.querySelector('select[data-category]');
  var subCategory = document.querySelector('select[data-sub-category]');
  if (category && subCategory) {
    var everySubCategory = Array.prototype.slice.call(subCategory.options).map(function (option) {
      return { value: option.value, label: option.textContent, disabled: option.disabled };
    });
    var categoryOf = function (value) {
      return Object.keys(CATEGORIES).filter(function (key) { return CATEGORIES[key].indexOf(value) !== -1; })[0];
    };
    var refill = function () {
      var allowed = CATEGORIES[category.value];
      var current = subCategory.value;
      subCategory.textContent = '';
      everySubCategory.forEach(function (option) {
        if (allowed && categoryOf(option.value) && allowed.indexOf(option.value) === -1) return;
        var node = new Option(option.label, option.value);
        node.disabled = option.disabled;
        subCategory.appendChild(node);
      });
      var stillThere = Array.prototype.some.call(subCategory.options, function (option) { return option.value === current && !option.disabled; });
      if (stillThere) subCategory.value = current;
      else subCategory.selectedIndex = 0;
    };
    category.addEventListener('change', refill);
    subCategory.addEventListener('change', function () {
      var chosen = subCategory.value;
      var owner = categoryOf(chosen);
      if (owner && category.value !== owner) {
        category.value = owner;
        refill();
        subCategory.value = chosen;
      }
    });
  }
})();
