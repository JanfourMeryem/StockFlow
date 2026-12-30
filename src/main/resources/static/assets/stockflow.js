
// Migrate preferences stored by earlier releases before the UI reads them on DOMContentLoaded.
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
    const table = window.jQuery(tableNode).DataTable({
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
            zeroRecords: 'Aucun résultat',
            processing: 'Chargement…',
            paginate: { first: 'Premier', last: 'Dernier', next: 'Suivant', previous: 'Précédent' }
        }
    });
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
    const container = button.closest('[data-lines]').querySelector('[data-line-items]');
    if (button.hasAttribute('data-add-line')) {
        if (container.children.length >= 100) return;
        const clone = container.firstElementChild.cloneNode(true);
        clone.querySelector('[data-article]').value = '';
        clone.querySelector('[data-quantity]').value = '1';
        container.append(clone);
        clone.querySelector('select').focus();
    } else if (container.children.length > 1) {
        button.closest('[data-line]').remove();
    }
    Array.from(container.children).forEach((line, index) => {
        line.querySelector('[data-article]').name = 'items[' + index + '].articleId';
        line.querySelector('[data-quantity]').name = 'items[' + index + '].quantity';
    });
});

document.addEventListener('submit', async event => {
    const form = event.target;
    if (form.matches('[data-confirm-delete]') && !window.confirm('Confirmer la suppression ?')) {
        event.preventDefault();
    }
    if (!form.matches('[data-multipart]')) return;
    event.preventDefault();
    const button = form.querySelector('button');
    const error = form.querySelector('[data-upload-error]');
    const body = new FormData(form);
    button.disabled = true;
    error.textContent = '';
    try {
        const response = await fetch(form.action, {
            method: 'POST', body, headers: { 'X-XSRF-TOKEN': body.get('_csrf') }
        });
        if (response.redirected) {
            window.location.assign(response.url);
            return;
        }
        const page = new DOMParser().parseFromString(await response.text(), 'text/html');
        const content = page.querySelector('.app-content-inner');
        if (!response.ok || !content) {
            throw new Error(page.querySelector('main li')?.textContent || 'Le fichier n’a pas pu être envoyé.');
        }
        document.querySelector('.app-content-inner').replaceChildren(...content.childNodes);
    } catch (failure) {
        error.textContent = failure.message;
    } finally {
        button.disabled = false;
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
});
