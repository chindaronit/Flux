(() => {
    const cards = new Map();

    function button(label, path, action) {
        const element = document.createElement('button');
        element.type = 'button';
        element.title = label;
        element.setAttribute('aria-label', label);
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        svg.setAttribute('viewBox', '0 0 24 24');
        svg.setAttribute('aria-hidden', 'true');
        const icon = document.createElementNS(svg.namespaceURI, 'path');
        icon.setAttribute('d', path);
        svg.append(icon);
        element.append(svg);
        element.addEventListener('click', action);
        return element;
    }

    function fileIcon(file, title) {
        const icon = document.createElement('span');
        icon.className = 'note-document-type';
        icon.setAttribute('aria-hidden', 'true');

        const format = file.split('.').pop();
        let label = format.toUpperCase();
        let kind = format;
        if (format === 'doc' || format === 'docx') {
            kind = 'word';
        } else if (format === 'txt') {
            // Flux stores scripts and other plain text under a generated .txt name.
            const extension = title.trim().match(/\.([a-z0-9]{1,8})$/i)?.[1]?.toLowerCase();
            if (extension && !['txt', 'text', 'log'].includes(extension)) {
                kind = 'code';
                label = extension.length <= 4 ? extension.toUpperCase() : '</>';
            }
        }
        icon.dataset.kind = kind;
        icon.dataset.label = label;
        return icon;
    }

    function createCard(link, labels) {
        const key = link.dataset.fluxDocument;
        const [token, file] = key.split('/');
        const slot = cards.size;
        const card = document.createElement('span');
        card.className = 'note-document';
        if (file.endsWith('.pdf')) card.dataset.pdf = '';
        if (/\.(docx?|odt|rtf)$/.test(file)) card.dataset.office = '';
        if (/\.docx?$/.test(file)) card.dataset.word = '';
        const header = document.createElement('span');
        header.className = 'note-document-header';
        const name = document.createElement('strong');
        name.textContent = link.textContent;
        const preview = document.createElement('span');
        preview.className = 'note-document-content';
        const footer = document.createElement('span');
        footer.className = 'note-document-pages';
        const position = document.createElement('span');
        position.setAttribute('aria-live', 'polite');
        let page = 0;
        const expand = button(labels.expand, 'M9 4H4v5 M15 4h5v5 M4 15v5h5 M20 15v5h-5', () => {
            window.location.href = 'flux-document://open/' + key + '/' + page;
        });
        expand.disabled = true;
        const previous = button(labels.previous, 'M15 6l-6 6 6 6', () => load(page - 1));
        const next = button(labels.next, 'M9 6l6 6-6 6', () => load(page + 1));
        footer.append(previous, position, next);
        footer.hidden = true;
        header.append(fileIcon(file, name.textContent), name, expand);
        card.append(header, preview, footer);
        link.replaceWith(card);

        function load(index) {
            page = index;
            expand.disabled = previous.disabled = next.disabled = true;
            card.setAttribute('aria-busy', 'true');
            window.noteDocuments.request(token, file, slot, index);
        }

        function display(index, result) {
            if (index !== page) return;
            card.setAttribute('aria-busy', 'false');
            footer.hidden = true;
            expand.disabled = Boolean(result.error);
            if (result.error) {
                const retry = document.createElement('button');
                retry.type = 'button';
                retry.textContent = labels.retry;
                retry.onclick = () => load(index);
                preview.replaceChildren(result.error, retry);
            } else if (result.document) {
                const frame = document.createElement('iframe');
                frame.title = name.textContent;
                frame.setAttribute('sandbox', '');
                frame.tabIndex = -1;
                frame.srcdoc = result.document;
                preview.replaceChildren(frame);
            } else if (result.image) {
                const image = document.createElement('img');
                image.alt = name.textContent;
                image.src = 'data:image/jpeg;base64,' + result.image;
                preview.replaceChildren(image);
                previous.disabled = index === 0;
                next.disabled = index >= result.count - 1;
                position.textContent = (index + 1) + ' / ' + result.count;
                footer.hidden = result.count <= 1;
                if (result.count > 1) {
                    image.addEventListener('click', () => { footer.hidden = !footer.hidden; });
                }
            } else {
                // Attached scripts, HTML and Markdown are always displayed as plain text.
                preview.textContent = result.text;
            }
        }

        cards.set(slot, {key, display});
        const observer = new IntersectionObserver(entries => {
            if (entries.some(entry => entry.isIntersecting)) {
                observer.disconnect();
                load(0);
            }
        }, {rootMargin: '240px'});
        observer.observe(card);
    }

    window.initializeDocuments = labels => {
        document.querySelectorAll('main a[data-flux-document]').forEach(link => createCard(link, labels));
    };
    window.showDocumentPage = (key, slot, page, result) => {
        const card = cards.get(slot);
        if (card?.key === key) card.display(page, result);
    };
})();
