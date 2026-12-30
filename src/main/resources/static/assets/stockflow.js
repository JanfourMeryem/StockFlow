
// Migrate preferences stored by earlier releases before the UI reads them on DOMContentLoaded.
try {
    for (const preference of ['theme', 'sidebar-collapsed']) {
        const legacyKey = 'uemf-' + preference;
        const savedValue = localStorage.getItem(legacyKey);
        if (savedValue !== null) {
            const currentKey = 'stockflow-' + preference;
            if (localStorage.getItem(currentKey) === null) {
                localStorage.setItem(currentKey, savedValue);
            }
            localStorage.removeItem(legacyKey);
        }
    }
    if (localStorage.getItem('stockflow-theme') === 'dark') document.documentElement.dataset.bsTheme = 'dark';
} catch {
    // Storage may be disabled. Other controls can still work for this visit.
}

document.addEventListener('DOMContentLoaded', () => {
    const sidebar = document.getElementById('stockflow-sidebar');
    if (!sidebar) return;
    const mobileToggle = document.getElementById('sidebar-mobile-toggle');
    const collapse = document.getElementById('sidebar-collapse-btn');
    const page = document.querySelector('.app-main');
    const scrim = document.querySelector('.sidebar-scrim');
    const mobile = matchMedia('(max-width: 991.98px)');

    function syncMenu() {
        const open = mobile.matches && document.body.classList.contains('sidebar-mobile-open');
        sidebar.inert = mobile.matches && !open;
        page.inert = open;
        scrim.hidden = !open;
        mobileToggle.setAttribute('aria-expanded', String(open));
        const collapsed = document.body.classList.contains('sidebar-collapsed');
        collapse.setAttribute('aria-expanded', String(!collapsed));
        collapse.setAttribute('aria-label', collapsed ? 'Développer le menu' : 'Réduire le menu');
        if (open) sidebar.querySelector('button[data-sidebar-close]').focus();
    }

    function closeMenu(restoreFocus = true) {
        if (!document.body.classList.contains('sidebar-mobile-open')) return;
        document.body.classList.remove('sidebar-mobile-open');
        syncMenu();
        if (restoreFocus) mobileToggle.focus();
    }

    document.addEventListener('click', event => {
        if (event.target.closest('#sidebar-mobile-toggle, #sidebar-collapse-btn')) syncMenu();
        if (event.target.closest('[data-sidebar-close]')) closeMenu();
    });
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && !document.querySelector('dialog[open]')) closeMenu();
        if (event.key !== 'Tab' || !mobile.matches || sidebar.inert) return;
        const controls = [...sidebar.querySelectorAll('a[href], button:not([disabled])')]
            .filter(control => control.getClientRects().length);
        const first = controls[0];
        const last = controls.at(-1);
        if (event.shiftKey && document.activeElement === first) {
            event.preventDefault();
            last?.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
            event.preventDefault();
            first?.focus();
        }
    });
    mobile.addEventListener('change', () => { closeMenu(false); syncMenu(); });
    syncMenu();
    // The bundled sidebar code restores the saved desktop state on the same event.
    requestAnimationFrame(() => { if (!mobile.matches) syncMenu(); });

    const theme = document.getElementById('theme-toggle-btn');
    function syncTheme() {
        const dark = document.documentElement.dataset.bsTheme === 'dark';
        theme?.setAttribute('aria-pressed', String(dark));
        theme?.setAttribute('title', dark ? 'Activer le thème clair' : 'Activer le thème sombre');
    }
    document.addEventListener('stockflow:theme-changed', syncTheme);
    syncTheme();

    const dialog = document.getElementById('confirm-action');
    let pending;
    let confirmed;
    document.addEventListener('submit', event => {
        const form = event.target;
        if (form === confirmed) return;
        const status = event.submitter?.value;
        const archive = form.matches('[data-confirm-delete]');
        const cancel = status === 'cancelled' || form.querySelector('#decision')?.value === 'cancel';
        if (!archive && !cancel) return;
        event.preventDefault();
        pending = { form, submitter: event.submitter };
        const action = cancel ? 'Annuler' : (event.submitter?.textContent.trim() || 'Supprimer');
        document.getElementById('confirm-message').textContent = cancel
            ? 'Confirmez-vous l’annulation ?'
            : 'Confirmez-vous cette action ?';
        dialog.querySelector('[data-confirm-action-submit]').textContent = cancel ? 'Confirmer l’annulation' : action;
        dialog.returnValue = '';
        dialog.showModal();
    });
    dialog.addEventListener('close', () => {
        if (!pending) return;
        const {form, submitter} = pending;
        pending = null;
        if (dialog.returnValue === 'confirm') {
            confirmed = form;
            form.requestSubmit(submitter || undefined);
            confirmed = null;
        } else {
            submitter?.focus();
        }
    });
});

document.addEventListener('DOMContentLoaded', () => {
    const tableNode = document.getElementById('articles-table');
    if (!tableNode || !window.jQuery?.fn.DataTable) {
        return;
    }
    const category = document.getElementById('filter-category');
    const supplier = document.getElementById('filter-supplier');
    const status = document.getElementById('filter-status');
    const low = document.getElementById('filter-low-stock');
    const initial = new URLSearchParams(window.location.search);
    category.value = initial.get('category_id') || '';
    supplier.value = initial.get('supplier_id') || '';
    status.value = initial.get('status') || '';
    low.checked = initial.get('low_stock') === '1';
    const tableElement = window.jQuery(tableNode);
    const loadError = document.getElementById('catalogue-load-error');
    tableElement.on('processing.dt', (_event, _settings, loading) => {
        tableNode.setAttribute('aria-busy', String(loading));
    });
    tableElement.on('xhr.dt', (_event, _settings, data) => {
        loadError.hidden = data !== null;
        return true;
    });
    const table = tableElement.DataTable({
        processing: true,
        serverSide: true,
        order: [[1, 'asc']],
        ajax: {
            url: tableNode.dataset.source,
            data(query) {
                query.category_id = category.value;
                query.supplier_id = supplier.value;
                query.status = status.value;
                query.low_stock = low.checked ? 1 : 0;
                document.querySelectorAll('[data-catalog-export]').forEach(link => {
                    const url = new URL(link.href);
                    url.search = new URLSearchParams({
                        search: query.search.value,
                        lowStock: String(low.checked)
                    });
                    if (status.value) url.searchParams.set('status', status.value);
                    if (category.value) url.searchParams.set('categoryId', category.value);
                    if (supplier.value) url.searchParams.set('supplierId', supplier.value);
                    link.href = url;
                });
            }
        },
        columns: [
            { data: 'code' },
            { data: 'designation_link' },
            { data: 'category_name' },
            { data: 'brand' },
            { data: 'stock_badge', orderable: false },
            { data: 'status_badge', orderable: false },
            { data: 'actions', orderable: false, searchable: false }
        ],
        language: {
            search: 'Rechercher',
            lengthMenu: '_MENU_ articles par page',
            info: '_START_ à _END_ sur _TOTAL_ articles',
            infoEmpty: 'Aucun article',
            infoFiltered: '(sur _MAX_ articles)',
            emptyTable: 'Aucun article disponible',
            zeroRecords: 'Aucun résultat',
            processing: 'Chargement…',
            aria: { orderable: ' : activer pour trier', orderableReverse: ' : activer pour inverser le tri' },
            paginate: { first: 'Premier', last: 'Dernier', next: 'Suivant', previous: 'Précédent' }
        }
    });
    const scroll = tableNode.parentElement;
    scroll.classList.add('table-scroll');
    scroll.setAttribute('role', 'region');
    scroll.setAttribute('tabindex', '0');
    scroll.setAttribute('aria-label', 'Tableau des articles');
    document.getElementById('catalogue-retry').addEventListener('click', () => table.ajax.reload());
    [category, supplier, status, low].forEach(input => input.addEventListener('change', () => table.ajax.reload()));
    document.getElementById('filter-reset').addEventListener('click', () => {
        [category, supplier, status].forEach(input => input.value = '');
        low.checked = false;
        table.search('').draw();
    });
});

document.addEventListener('click', event => {
    if (event.target.closest('[data-back]')) {
        history.back();
        return;
    }
    const button = event.target.closest('[data-add-line], [data-remove-line]');
    if (!button) return;
    const group = button.closest('[data-lines]');
    const container = group.querySelector('[data-line-items]');
    if (button.hasAttribute('data-add-line')) {
        if (container.children.length >= 100) return;
        const clone = container.firstElementChild.cloneNode(true);
        clone.querySelector('[data-article]').value = '';
        clone.querySelector('[data-quantity]').value = '1';
        container.append(clone);
        clone.querySelector('select').focus();
    } else if (container.children.length > 1) {
        const line = button.closest('[data-line]');
        const nextLine = line.nextElementSibling || line.previousElementSibling;
        line.remove();
        nextLine.querySelector('[data-article]').focus();
    }
    Array.from(container.children).forEach((line, index) => {
        line.querySelector('[data-article]').name = 'items[' + index + '].articleId';
        line.querySelector('[data-quantity]').name = 'items[' + index + '].quantity';
        line.querySelector('[data-remove-line]').disabled = container.children.length === 1;
    });
    group.querySelector('[data-add-line]').toggleAttribute('disabled', container.children.length >= 100);
});

document.addEventListener('submit', async event => {
    const form = event.target;
    if (!form.matches('[data-multipart]')) return;
    event.preventDefault();
    const button = form.querySelector('button');
    const error = form.querySelector('[data-upload-error]');
    const status = form.querySelector('[data-upload-status]');
    const body = new FormData(form);
    button.disabled = true;
    form.setAttribute('aria-busy', 'true');
    if (status) status.textContent = 'Envoi en cours…';
    error.textContent = '';
    try {
        const response = await fetch(form.action, {
            method: 'POST', body, headers: { 'X-XSRF-TOKEN': body.get('_csrf') }
        });
        if (response.redirected && new URL(response.url).pathname !== window.location.pathname) {
            window.location.assign(response.url);
            return;
        }
        const page = new DOMParser().parseFromString(await response.text(), 'text/html');
        const content = page.querySelector('.app-content-inner');
        if (!response.ok || !content) {
            throw new Error(page.querySelector('main li')?.textContent || 'Le fichier n’a pas pu être envoyé.');
        }
        document.querySelector('.app-content-inner').replaceChildren(...content.childNodes);
        document.querySelector('[data-import-result], .app-content-inner > [role="status"]')?.focus();
    } catch (failure) {
        error.textContent = failure instanceof TypeError ? 'La connexion a été interrompue. Réessayez.' : failure.message;
        error.focus();
    } finally {
        button.disabled = false;
        form.removeAttribute('aria-busy');
        if (status) status.textContent = '';
    }
});

document.addEventListener('DOMContentLoaded', () => {
    if (!window.Chart) return;
    const movements = document.getElementById('movementsChart');
    if (movements) {
        const points = Array.from(document.querySelectorAll('[data-movement-point]'), node => node.dataset);
        new window.Chart(movements, {
            type: 'bar',
            data: {
                labels: points.map(point => point.month),
                datasets: [
                    { label: 'Entrées', data: points.map(point => Number(point.entries)), backgroundColor: '#198754' },
                    { label: 'Sorties', data: points.map(point => Number(point.exits)), backgroundColor: '#dc3545' }
                ]
            },
            options: { scales: { y: { beginAtZero: true, ticks: { precision: 0 } } } }
        });
    }
    const requests = document.getElementById('requestsStatusChart');
    if (requests) {
        const counts = requests.dataset;
        new window.Chart(requests, {
            type: 'doughnut',
            data: {
                labels: ['En attente', 'Validées', 'Refusées', 'Annulées'],
                datasets: [{ data: [counts.pending, counts.completed, counts.rejected, counts.cancelled].map(Number),
                    backgroundColor: ['#ffc107', '#198754', '#dc3545', '#6c757d'] }]
            }
        });
    }
    function themeCharts() {
        const colors = getComputedStyle(document.documentElement);
        const tone = colors.getPropertyValue('--sf-muted').trim();
        const border = colors.getPropertyValue('--sf-border').trim();
        for (const canvas of [movements, requests]) {
            if (!canvas) continue;
            const chart = window.Chart.getChart(canvas);
            chart.options.plugins.legend.labels.color = tone;
            for (const axis of ['x', 'y']) {
                const scale = chart.options.scales?.[axis];
                if (!scale) continue;
                scale.ticks.color = tone;
                scale.grid.color = border;
            }
            chart.update('none');
        }
    }
    document.addEventListener('stockflow:theme-changed', themeCharts);
    themeCharts();
});
