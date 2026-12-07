/**
 * OmniOS Lightweight Native-Backed Office & Document Suite.
 *
 * Zero heavy client bundles; backed by Android Host Apache POI (.docx, .xlsx, .pptx)
 * and PdfBox / PdfRenderer (.pdf) with full read/write support in resizable DeX windows:
 * 1. Omni Docs (.docx / .doc) - Rich page editor, headings, lists, tables, real .docx save
 * 2. Omni Sheets (.xlsx / .csv) - Interactive grid, formula bar (=SUM, =AVG, =MIN, =MAX, =COUNT, =IF), multi-sheet tabs, real .xlsx save
 * 3. Omni Slides (.pptx) - Slide rail, editable 16:9 stage, add/delete slides, Presenter mode, real .pptx save
 * 4. Omni Markdown (.md) - Live split-pane Markdown editor & preview with checklist/table/code rendering
 * 5. Omni Code & Text (.txt, .json, .kt, .py, .js, .html, .css, .xml) - Line numbers, Find/Replace, Ctrl+S save
 * 6. Online Webapp Handoff - 1-click launch into Google Docs/Sheets/Slides or Office Web for advanced cloud workflows
 */
window.OmniOS = window.OmniOS || {};

OmniOS.OfficeSuite = {

    colName(idx) {
        let s = '';
        let n = idx;
        while (n >= 0) {
            s = String.fromCharCode(65 + (n % 26)) + s;
            n = Math.floor(n / 26) - 1;
        }
        return s;
    },

    parseCellRef(ref) {
        const m = /^([A-Z]+)(\d+)$/i.exec((ref || '').trim());
        if (!m) return null;
        const letters = m[1].toUpperCase();
        let col = 0;
        for (let i = 0; i < letters.length; i++) {
            col = col * 26 + (letters.charCodeAt(i) - 64);
        }
        return { col: col - 1, row: parseInt(m[2], 10) - 1 };
    },

    evaluateFormula(expr, getRawCell, depth = 0) {
        if (depth > 6) return '#LOOP!';
        const raw = String(expr || '').trim();
        if (!raw.startsWith('=')) return raw;
        const body = raw.slice(1).trim();
        if (!body) return '';

        const expandRange = (rangeStr) => {
            const parts = rangeStr.split(':');
            if (parts.length !== 2) return [];
            const a = this.parseCellRef(parts[0]);
            const b = this.parseCellRef(parts[1]);
            if (!a || !b) return [];
            const r1 = Math.min(a.row, b.row), r2 = Math.max(a.row, b.row);
            const c1 = Math.min(a.col, b.col), c2 = Math.max(a.col, b.col);
            const vals = [];
            for (let r = r1; r <= r2; r++) {
                for (let c = c1; c <= c2; c++) {
                    const v = this.evaluateFormula(getRawCell(r, c), getRawCell, depth + 1);
                    const num = parseFloat(v);
                    if (!Number.isNaN(num)) vals.push(num);
                }
            }
            return vals;
        };

        const fnMatch = /^([A-Z]+)\((.*)\)$/i.exec(body);
        if (fnMatch) {
            const fn = fnMatch[1].toUpperCase();
            const argStr = fnMatch[2].trim();
            if (fn === 'IF') {
                const args = argStr.split(',').map(s => s.trim());
                if (args.length >= 3) {
                    const condVal = this.evaluateFormula('=' + args[0], getRawCell, depth + 1);
                    const truthy = Boolean(condVal && condVal !== '0' && condVal !== 'false');
                    return this.evaluateFormula('=' + (truthy ? args[1] : args[2]), getRawCell, depth + 1);
                }
            }
            const nums = [];
            argStr.split(',').forEach(token => {
                const t = token.trim();
                if (t.includes(':')) {
                    nums.push(...expandRange(t));
                } else {
                    const ref = this.parseCellRef(t);
                    const val = ref
                        ? this.evaluateFormula(getRawCell(ref.row, ref.col), getRawCell, depth + 1)
                        : t;
                    const n = parseFloat(val);
                    if (!Number.isNaN(n)) nums.push(n);
                }
            });
            if (fn === 'SUM') return String(nums.reduce((a, b) => a + b, 0));
            if (fn === 'AVERAGE' || fn === 'AVG') return nums.length ? String(+(nums.reduce((a, b) => a + b, 0) / nums.length).toFixed(4)) : '0';
            if (fn === 'MIN') return nums.length ? String(Math.min(...nums)) : '0';
            if (fn === 'MAX') return nums.length ? String(Math.max(...nums)) : '0';
            if (fn === 'COUNT') return String(nums.length);
        }

        // Replace cell references like A1, B12 in arithmetic expressions
        const replaced = body.replace(/\b([A-Z]{1,2}\d{1,3})\b/gi, (match) => {
            const ref = this.parseCellRef(match);
            if (!ref) return '0';
            const v = this.evaluateFormula(getRawCell(ref.row, ref.col), getRawCell, depth + 1);
            const n = parseFloat(v);
            return Number.isNaN(n) ? '0' : String(n);
        });

        if (/^[0-9+\-*/().\s<>!=]+$/.test(replaced)) {
            try {
                // Safe arithmetic evaluation on numbers and operators only
                const res = Function(`"use strict"; return (${replaced});`)();
                if (typeof res === 'number' && Number.isFinite(res)) {
                    return String(Math.round(res * 10000) / 10000);
                }
                if (typeof res === 'boolean') return res ? '1' : '0';
            } catch (_) {
                return '#ERR';
            }
        }
        return body;
    },

    renderMarkdownHtml(mdText, escapeHtml) {
        const lines = String(mdText || '').split('\n');
        const out = [];
        let inCode = false;
        let inList = false;
        let inTable = false;

        const closeBlocks = () => {
            if (inList) { out.push('</ul>'); inList = false; }
            if (inTable) { out.push('</tbody></table>'); inTable = false; }
        };

        const inlineFormat = (str) => {
            return escapeHtml(str)
                .replace(/`([^`]+)`/g, '<code class="md-inline-code">$1</code>')
                .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
                .replace(/\*([^*]+)\*/g, '<em>$1</em>')
                .replace(/~~([^~]+)~~/g, '<del>$1</del>')
                .replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');
        };

        for (let i = 0; i < lines.length; i++) {
            const raw = lines[i];
            const trimmed = raw.trim();

            if (trimmed.startsWith('```')) {
                closeBlocks();
                if (!inCode) {
                    inCode = true;
                    out.push('<pre class="md-code-block"><code>');
                } else {
                    inCode = false;
                    out.push('</code></pre>');
                }
                continue;
            }
            if (inCode) {
                out.push(escapeHtml(raw) + '\n');
                continue;
            }
            if (!trimmed) {
                closeBlocks();
                continue;
            }
            if (trimmed.startsWith('|') && trimmed.endsWith('|')) {
                if (/^\|[\s\-:|]+\|$/.test(trimmed)) continue;
                if (inList) { out.push('</ul>'); inList = false; }
                const cells = trimmed.slice(1, -1).split('|').map(c => inlineFormat(c.trim()));
                if (!inTable) {
                    inTable = true;
                    out.push('<table class="office-doc-table"><thead><tr>' + cells.map(c => `<th>${c}</th>`).join('') + '</tr></thead><tbody>');
                } else {
                    out.push('<tr>' + cells.map(c => `<td>${c}</td>`).join('') + '</tr>');
                }
                continue;
            }
            if (inTable) { out.push('</tbody></table>'); inTable = false; }

            if (trimmed.startsWith('# ')) { closeBlocks(); out.push(`<h1>${inlineFormat(trimmed.slice(2))}</h1>`); continue; }
            if (trimmed.startsWith('## ')) { closeBlocks(); out.push(`<h2>${inlineFormat(trimmed.slice(3))}</h2>`); continue; }
            if (trimmed.startsWith('### ')) { closeBlocks(); out.push(`<h3>${inlineFormat(trimmed.slice(4))}</h3>`); continue; }
            if (trimmed.startsWith('> ')) { closeBlocks(); out.push(`<blockquote>${inlineFormat(trimmed.slice(2))}</blockquote>`); continue; }

            const checkMatch = /^[-*]\s+\[([ xX])\]\s+(.*)$/.exec(trimmed);
            if (checkMatch) {
                if (!inList) { out.push('<ul class="md-checklist">'); inList = true; }
                const checked = checkMatch[1].toLowerCase() === 'x' ? 'checked' : '';
                out.push(`<li><input type="checkbox" disabled ${checked}/> <span>${inlineFormat(checkMatch[2])}</span></li>`);
                continue;
            }
            if (trimmed.startsWith('- ') || trimmed.startsWith('* ')) {
                if (!inList) { out.push('<ul>'); inList = true; }
                out.push(`<li>${inlineFormat(trimmed.slice(2))}</li>`);
                continue;
            }

            closeBlocks();
            out.push(`<p>${inlineFormat(trimmed)}</p>`);
        }
        if (inCode) out.push('</code></pre>');
        closeBlocks();
        return out.join('\n');
    },

    async renderOfficeWindow(client, winId, container, appData) {
        let currentPath = (appData?.filePath || appData?.path || '').trim();
        let currentName = (appData?.fileName || appData?.name || '').trim() || (currentPath ? currentPath.split('/').pop() : '');

        if (!currentPath) {
            this.renderSuiteLauncher(client, winId, container);
            return;
        }

        container.innerHTML = `
            <div class="office-suite-root">
                <div class="office-loading-state">
                    <div class="boot-mini-spinner"></div>
                    <span>Opening ${client.escapeHtml(currentName || 'Document')}...</span>
                </div>
            </div>
        `;

        try {
            const res = await fetch(client.withAuth(`/api/files/office/preview?path=${encodeURIComponent(currentPath)}`));
            const data = await res.json();
            if (!res.ok || !data.success) {
                this.renderSuiteLauncher(client, winId, container, data.error || 'Select or create a document');
                return;
            }
            this.mountDocumentEditor(client, winId, container, data);
        } catch (err) {
            this.renderSuiteLauncher(client, winId, container, 'Unable to load document from host');
        }
    },

    async renderSuiteLauncher(client, winId, container, notice = '') {
        container.innerHTML = `
            <div class="office-suite-root">
                <div class="office-hub-header">
                    <div>
                        <div class="office-hub-title">OmniOS Office Suite</div>
                        <div class="office-hub-sub">Native Word (.docx), Sheets (.xlsx/.csv), Slides (.pptx), Markdown (.md) &amp; Code</div>
                    </div>
                    <div class="office-hub-cloud-group">
                        <button class="os-btn small" data-web-app="https://docs.google.com">Google Docs ↗</button>
                        <button class="os-btn small" data-web-app="https://sheets.google.com">Google Sheets ↗</button>
                        <button class="os-btn small" data-web-app="https://slides.google.com">Google Slides ↗</button>
                    </div>
                </div>
                ${notice ? `<div class="office-hub-notice">${client.escapeHtml(notice)}</div>` : ''}
                <div class="office-hub-create-bar">
                    <input type="text" id="office-new-name-${winId}" class="os-input office-hub-name-input" placeholder="Document name (e.g. Project_Plan)" value="Untitled" />
                    <button class="office-type-card word" data-create-type="word">
                        <span class="office-type-badge">W</span>
                        <span>New Word (.docx)</span>
                    </button>
                    <button class="office-type-card sheets" data-create-type="sheets">
                        <span class="office-type-badge">X</span>
                        <span>New Sheet (.xlsx)</span>
                    </button>
                    <button class="office-type-card slides" data-create-type="slides">
                        <span class="office-type-badge">P</span>
                        <span>New Slides (.pptx)</span>
                    </button>
                    <button class="office-type-card md" data-create-type="markdown">
                        <span class="office-type-badge">M↓</span>
                        <span>New Markdown (.md)</span>
                    </button>
                    <button class="office-type-card code" data-create-type="code">
                        <span class="office-type-badge">&lt;/&gt;</span>
                        <span>New Text (.txt)</span>
                    </button>
                </div>
                <div class="office-hub-files-title">Host Shared Documents</div>
                <div class="office-hub-files-list" id="office-hub-files-${winId}">
                    <div class="text-xs text-muted">Scanning shared folders...</div>
                </div>
            </div>
        `;

        container.querySelectorAll('[data-web-app]').forEach(btn => {
            btn.addEventListener('click', () => {
                const url = btn.getAttribute('data-web-app');
                if (url) client.openApp('browser', { url });
            });
        });

        container.querySelectorAll('[data-create-type]').forEach(btn => {
            btn.addEventListener('click', async () => {
                const docType = btn.getAttribute('data-create-type') || 'word';
                const nameInp = container.querySelector(`#office-new-name-${winId}`);
                const rawName = (nameInp?.value || 'Untitled').trim() || 'Untitled';
                btn.disabled = true;
                try {
                    const res = await fetch(client.withAuth('/api/files/office/create'), {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify({ fileName: rawName, docType })
                    });
                    const created = await res.json();
                    if (res.ok && created.success) {
                        this.mountDocumentEditor(client, winId, container, created);
                    } else {
                        this.renderSuiteLauncher(client, winId, container, created.error || 'Could not create file');
                    }
                } catch (_) {
                    this.renderSuiteLauncher(client, winId, container, 'Host connection error');
                }
            });
        });

        // Populate existing Office/MD/PDF/Text files from shared storage
        try {
            const res = await fetch(client.withAuth('/api/files/list'));
            const listing = await res.json();
            const filesEl = container.querySelector(`#office-hub-files-${winId}`);
            if (!filesEl) return;
            const officeExts = new Set(['docx', 'doc', 'xlsx', 'xls', 'csv', 'pptx', 'ppt', 'md', 'txt', 'json', 'kt', 'py', 'js', 'html', 'css', 'xml', 'pdf']);
            const items = (listing.files || []).filter(f => f.type === 'file' && officeExts.has((f.ext || '').toLowerCase()));

            if (items.length === 0) {
                filesEl.innerHTML = `<div class="office-hub-empty">No office documents in root list yet. Create a new file above or open any document from File Manager.</div>`;
                return;
            }
            filesEl.innerHTML = items.slice(0, 24).map(f => `
                <button class="office-hub-file-row" data-open-path="${client.escapeAttr(f.path)}" data-open-ext="${client.escapeAttr(f.ext || '')}">
                    <span class="office-file-ext-pill">${client.escapeHtml((f.ext || 'DOC').toUpperCase())}</span>
                    <span class="office-file-name">${client.escapeHtml(f.name)}</span>
                    <span class="office-file-size">${client.escapeHtml(f.size || '')}</span>
                </button>
            `).join('');

            filesEl.querySelectorAll('[data-open-path]').forEach(row => {
                row.addEventListener('click', () => {
                    const p = row.getAttribute('data-open-path') || '';
                    const ext = (row.getAttribute('data-open-ext') || '').toLowerCase();
                    if (ext === 'pdf') {
                        client.sendWindowAction({ action: 'open_shared_file', path: p });
                    } else {
                        this.renderOfficeWindow(client, winId, container, { filePath: p, fileName: p.split('/').pop() });
                    }
                });
            });
        } catch (_) {}
    },

    mountDocumentEditor(client, winId, container, data) {
        const docType = data.docType || 'word';
        if (docType === 'sheets') {
            this.mountSheetsEditor(client, winId, container, data);
        } else if (docType === 'slides') {
            this.mountSlidesEditor(client, winId, container, data);
        } else if (docType === 'markdown') {
            this.mountMarkdownEditor(client, winId, container, data);
        } else if (docType === 'code') {
            this.mountCodeEditor(client, winId, container, data);
        } else {
            this.mountWordEditor(client, winId, container, data);
        }
    },

    async saveToHost(client, filePath, payload, statusBtn) {
        if (statusBtn) {
            statusBtn.textContent = 'Saving...';
            statusBtn.disabled = true;
        }
        try {
            const res = await fetch(client.withAuth('/api/files/office/save'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ path: filePath, ...payload })
            });
            const out = await res.json();
            if (statusBtn) {
                statusBtn.disabled = false;
                statusBtn.textContent = out.success ? '✓ Saved' : 'Save Failed';
                setTimeout(() => {
                    if (statusBtn) statusBtn.textContent = 'Save';
                }, 1800);
            }
            return Boolean(out.success);
        } catch (_) {
            if (statusBtn) {
                statusBtn.disabled = false;
                statusBtn.textContent = 'Save Error';
            }
            return false;
        }
    },

    // ------------------------------------------------------------------------
    // 1. OMNI DOCS (.docx) RICH EDITOR
    // ------------------------------------------------------------------------
    mountWordEditor(client, winId, container, data) {
        const pages = Array.isArray(data.pages) && data.pages.length > 0 ? data.pages : ['<p>Start typing...</p>'];
        const initialHtml = pages.join('<hr class="office-page-divider"/>');
        let zoomPct = 100;

        container.innerHTML = `
            <div class="office-suite-root">
                <div class="office-toolbar">
                    <button class="office-tb-btn" id="od-hub-${winId}" title="All Documents">☰ Suite</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn" data-cmd="formatBlock" data-val="H1" title="Heading 1">H1</button>
                    <button class="office-tb-btn" data-cmd="formatBlock" data-val="H2" title="Heading 2">H2</button>
                    <button class="office-tb-btn" data-cmd="formatBlock" data-val="P" title="Paragraph">¶</button>
                    <button class="office-tb-btn" data-cmd="bold" title="Bold (Ctrl+B)"><b>B</b></button>
                    <button class="office-tb-btn" data-cmd="italic" title="Italic (Ctrl+I)"><i>I</i></button>
                    <button class="office-tb-btn" data-cmd="underline" title="Underline (Ctrl+U)"><u>U</u></button>
                    <button class="office-tb-btn" data-cmd="insertUnorderedList" title="Bullet List">• List</button>
                    <button class="office-tb-btn" id="od-table-${winId}" title="Insert Table">⊞ Table</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn" id="od-zout-${winId}">−</button>
                    <span class="office-tb-label" id="od-zoom-${winId}">100%</span>
                    <button class="office-tb-btn" id="od-zin-${winId}">+</button>
                    <div style="flex:1;"></div>
                    <span class="office-tb-meta" id="od-stats-${winId}">0 words</span>
                    <button class="office-tb-btn primary" id="od-save-${winId}" title="Save to Host (.docx)">Save</button>
                </div>
                <div class="office-doc-viewport">
                    <div class="office-doc-sheet" id="od-editor-${winId}" contenteditable="true" spellcheck="true">${initialHtml}</div>
                </div>
            </div>
        `;

        const editor = container.querySelector(`#od-editor-${winId}`);
        const statsEl = container.querySelector(`#od-stats-${winId}`);
        const zoomEl = container.querySelector(`#od-zoom-${winId}`);
        const saveBtn = container.querySelector(`#od-save-${winId}`);

        const updateWordStats = () => {
            const text = (editor?.innerText || '').trim();
            const words = text ? text.split(/\s+/).length : 0;
            if (statsEl) statsEl.textContent = `${words} words · ${text.length} chars`;
        };
        updateWordStats();
        editor?.addEventListener('input', updateWordStats);

        container.querySelector(`#od-hub-${winId}`)?.addEventListener('click', () => {
            this.renderSuiteLauncher(client, winId, container);
        });

        container.querySelectorAll('[data-cmd]').forEach(btn => {
            btn.addEventListener('click', () => {
                const cmd = btn.getAttribute('data-cmd');
                const val = btn.getAttribute('data-val') || null;
                editor?.focus();
                try { document.execCommand(cmd, false, val); } catch (_) {}
                updateWordStats();
            });
        });

        container.querySelector(`#od-table-${winId}`)?.addEventListener('click', () => {
            editor?.focus();
            const tableHtml = `<table class="office-doc-table"><tr><th>Header 1</th><th>Header 2</th><th>Header 3</th></tr><tr><td>Cell 1</td><td>Cell 2</td><td>Cell 3</td></tr></table><p><br/></p>`;
            try { document.execCommand('insertHTML', false, tableHtml); } catch (_) {}
        });

        const applyZoom = (next) => {
            zoomPct = Math.max(70, Math.min(160, next));
            if (zoomEl) zoomEl.textContent = `${zoomPct}%`;
            if (editor) editor.style.zoom = `${zoomPct / 100}`;
        };
        container.querySelector(`#od-zout-${winId}`)?.addEventListener('click', () => applyZoom(zoomPct - 10));
        container.querySelector(`#od-zin-${winId}`)?.addEventListener('click', () => applyZoom(zoomPct + 10));

        const extractStructuredBlocks = () => {
            const blocks = [];
            if (!editor) return blocks;
            editor.childNodes.forEach(node => {
                if (node.nodeType === Node.TEXT_NODE) {
                    const t = node.textContent.trim();
                    if (t) blocks.push({ tag: 'p', text: t });
                    return;
                }
                if (node.nodeType !== Node.ELEMENT_NODE) return;
                const tag = node.tagName.toLowerCase();
                if (tag === 'table') {
                    const rows = [];
                    node.querySelectorAll('tr').forEach(tr => {
                        const r = [];
                        tr.querySelectorAll('th,td').forEach(cell => r.push(cell.innerText.trim()));
                        if (r.length) rows.push(r);
                    });
                    if (rows.length) blocks.push({ tag: 'table', rows });
                } else if (tag === 'ul' || tag === 'ol') {
                    node.querySelectorAll('li').forEach(li => {
                        const t = li.innerText.trim();
                        if (t) blocks.push({ tag: 'li', text: t });
                    });
                } else {
                    const t = node.innerText.trim();
                    if (t) blocks.push({ tag: ['h1', 'h2', 'h3', 'blockquote'].includes(tag) ? tag : 'p', text: t });
                }
            });
            return blocks;
        };

        const doSave = () => {
            const blocks = extractStructuredBlocks();
            this.saveToHost(client, data.filePath, {
                blocks,
                plainText: editor?.innerText || ''
            }, saveBtn);
        };

        saveBtn?.addEventListener('click', doSave);
        editor?.addEventListener('keydown', (e) => {
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
                e.preventDefault();
                doSave();
            }
        });
    },

    // ------------------------------------------------------------------------
    // 2. OMNI SHEETS (.xlsx / .csv) SPREADSHEET & FORMULA ENGINE
    // ------------------------------------------------------------------------
    mountSheetsEditor(client, winId, container, data) {
        const rawSheets = Array.isArray(data.sheets) && data.sheets.length > 0
            ? data.sheets
            : [{ name: 'Sheet 1', columns: 8, rows: [['', '', '', '']] }];

        const sheets = rawSheets.map((s, idx) => {
            const sourceRows = Array.isArray(s.formulas) && s.formulas.length ? s.formulas : (s.rows || []);
            const rowCount = Math.max(18, sourceRows.length + 4);
            const colCount = Math.max(8, Number(s.columns || 8));
            const grid = [];
            for (let r = 0; r < rowCount; r++) {
                const srcR = sourceRows[r] || [];
                const rowArr = [];
                for (let c = 0; c < colCount; c++) {
                    rowArr.push(srcR[c] !== undefined && srcR[c] !== null ? String(srcR[c]) : '');
                }
                grid.push(rowArr);
            }
            return { name: s.name || `Sheet ${idx + 1}`, colCount, grid };
        });

        let activeSheetIdx = 0;
        let selRow = 0;
        let selCol = 0;

        container.innerHTML = `
            <div class="office-suite-root">
                <div class="office-toolbar">
                    <button class="office-tb-btn" id="os-hub-${winId}">☰ Suite</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn" id="os-add-row-${winId}">+ Row</button>
                    <button class="office-tb-btn" id="os-add-col-${winId}">+ Col</button>
                    <button class="office-tb-btn" data-ins-fn="SUM">∑ SUM</button>
                    <button class="office-tb-btn" data-ins-fn="AVERAGE">x̄ AVG</button>
                    <div style="flex:1;"></div>
                    <span class="office-tb-meta">${client.escapeHtml(data.fileName || 'Spreadsheet.xlsx')}</span>
                    <button class="office-tb-btn primary" id="os-save-${winId}">Save</button>
                </div>
                <div class="office-formula-bar">
                    <span class="office-cell-addr" id="os-addr-${winId}">A1</span>
                    <span class="office-fx-tag">fx</span>
                    <input type="text" class="office-formula-input" id="os-fx-input-${winId}" placeholder="Enter value or formula (e.g. =SUM(A1:A5), =B2*C2)" />
                </div>
                <div class="office-sheet-grid-wrap" id="os-grid-wrap-${winId}"></div>
                <div class="office-sheet-tabs" id="os-tabs-${winId}"></div>
            </div>
        `;

        const addrEl = container.querySelector(`#os-addr-${winId}`);
        const fxInput = container.querySelector(`#os-fx-input-${winId}`);
        const gridWrap = container.querySelector(`#os-grid-wrap-${winId}`);
        const tabsEl = container.querySelector(`#os-tabs-${winId}`);
        const saveBtn = container.querySelector(`#os-save-${winId}`);

        const curSheet = () => sheets[activeSheetIdx] || sheets[0];
        const getRaw = (r, c) => {
            const s = curSheet();
            return (s.grid[r] && s.grid[r][c] !== undefined) ? s.grid[r][c] : '';
        };

        const renderSheet = () => {
            const s = curSheet();
            if (!gridWrap) return;
            let html = `<table class="office-sheet-table"><thead><tr><th class="row-hdr">#</th>`;
            for (let c = 0; c < s.colCount; c++) {
                html += `<th>${this.colName(c)}</th>`;
            }
            html += `</tr></thead><tbody>`;
            for (let r = 0; r < s.grid.length; r++) {
                html += `<tr><td class="row-hdr">${r + 1}</td>`;
                for (let c = 0; c < s.colCount; c++) {
                    const raw = getRaw(r, c);
                    const disp = raw.startsWith('=') ? this.evaluateFormula(raw, getRaw) : raw;
                    const isSel = r === selRow && c === selCol;
                    const isNum = disp !== '' && !Number.isNaN(Number(disp));
                    html += `<td class="sheet-cell ${isSel ? 'selected' : ''} ${isNum ? 'num' : ''}" data-r="${r}" data-c="${c}">${client.escapeHtml(disp)}</td>`;
                }
                html += `</tr>`;
            }
            html += `</tbody></table>`;
            gridWrap.innerHTML = html;

            if (addrEl) addrEl.textContent = `${this.colName(selCol)}${selRow + 1}`;
            if (fxInput && document.activeElement !== fxInput) {
                fxInput.value = getRaw(selRow, selCol);
            }

            gridWrap.querySelectorAll('.sheet-cell').forEach(td => {
                td.addEventListener('click', () => {
                    selRow = parseInt(td.getAttribute('data-r'), 10) || 0;
                    selCol = parseInt(td.getAttribute('data-c'), 10) || 0;
                    gridWrap.querySelectorAll('.sheet-cell.selected').forEach(el => el.classList.remove('selected'));
                    td.classList.add('selected');
                    if (addrEl) addrEl.textContent = `${this.colName(selCol)}${selRow + 1}`;
                    if (fxInput) {
                        fxInput.value = getRaw(selRow, selCol);
                        fxInput.focus();
                    }
                });
            });

            if (tabsEl) {
                tabsEl.innerHTML = sheets.map((sh, idx) => `
                    <button class="office-sheet-tab ${idx === activeSheetIdx ? 'active' : ''}" data-sidx="${idx}">${client.escapeHtml(sh.name)}</button>
                `).join('') + `<button class="office-sheet-tab add" id="os-add-sheet-${winId}">+ Sheet</button>`;

                tabsEl.querySelectorAll('[data-sidx]').forEach(btn => {
                    btn.addEventListener('click', () => {
                        activeSheetIdx = parseInt(btn.getAttribute('data-sidx'), 10) || 0;
                        selRow = 0;
                        selCol = 0;
                        renderSheet();
                    });
                });
                tabsEl.querySelector(`#os-add-sheet-${winId}`)?.addEventListener('click', () => {
                    const n = sheets.length + 1;
                    const emptyGrid = Array.from({ length: 18 }, () => Array(8).fill(''));
                    sheets.push({ name: `Sheet ${n}`, colCount: 8, grid: emptyGrid });
                    activeSheetIdx = sheets.length - 1;
                    renderSheet();
                });
            }
        };

        const commitFxValue = () => {
            const s = curSheet();
            if (!s.grid[selRow]) return;
            s.grid[selRow][selCol] = fxInput?.value ?? '';
            renderSheet();
        };

        fxInput?.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') {
                e.preventDefault();
                commitFxValue();
                selRow = Math.min(curSheet().grid.length - 1, selRow + 1);
                renderSheet();
            }
        });
        fxInput?.addEventListener('blur', commitFxValue);

        container.querySelector(`#os-hub-${winId}`)?.addEventListener('click', () => {
            this.renderSuiteLauncher(client, winId, container);
        });
        container.querySelector(`#os-add-row-${winId}`)?.addEventListener('click', () => {
            const s = curSheet();
            s.grid.push(Array(s.colCount).fill(''));
            renderSheet();
        });
        container.querySelector(`#os-add-col-${winId}`)?.addEventListener('click', () => {
            const s = curSheet();
            s.colCount += 1;
            s.grid.forEach(r => r.push(''));
            renderSheet();
        });
        container.querySelectorAll('[data-ins-fn]').forEach(btn => {
            btn.addEventListener('click', () => {
                const fn = btn.getAttribute('data-ins-fn');
                if (fxInput) {
                    const colL = this.colName(selCol);
                    const endR = Math.max(1, selRow);
                    fxInput.value = `=${fn}(${colL}1:${colL}${endR})`;
                    fxInput.focus();
                }
            });
        });

        const doSave = () => {
            const payloadSheets = sheets.map(sh => ({
                name: sh.name,
                rows: sh.grid
            }));
            this.saveToHost(client, data.filePath, { sheets: payloadSheets }, saveBtn);
        };
        saveBtn?.addEventListener('click', doSave);

        renderSheet();
    },

    // ------------------------------------------------------------------------
    // 3. OMNI SLIDES (.pptx) PRESENTATION EDITOR & STAGE
    // ------------------------------------------------------------------------
    mountSlidesEditor(client, winId, container, data) {
        const slides = (Array.isArray(data.slides) && data.slides.length > 0 ? data.slides : [
            { title: data.fileName || 'Presentation', bullets: ['Click to edit slide bullet points'] }
        ]).map((s, idx) => ({
            title: s.title || `Slide ${idx + 1}`,
            bullets: Array.isArray(s.bullets) ? [...s.bullets] : [],
            imageDataUrl: s.imageDataUrl || ''
        }));

        let activeIdx = 0;
        let isPresenting = false;

        container.innerHTML = `
            <div class="office-suite-root" id="op-root-${winId}">
                <div class="office-toolbar">
                    <button class="office-tb-btn" id="op-hub-${winId}">☰ Suite</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn" id="op-add-${winId}">+ Slide</button>
                    <button class="office-tb-btn" id="op-del-${winId}">🗑 Delete</button>
                    <button class="office-tb-btn" id="op-prev-${winId}" data-curl-action="prev">◀ Prev</button>
                    <span class="office-tb-label" id="op-counter-${winId}">1 / ${slides.length}</span>
                    <button class="office-tb-btn" id="op-next-${winId}" data-curl-action="next">Next ▶</button>
                    <div style="flex:1;"></div>
                    <button class="office-tb-btn" id="op-present-${winId}">▶ Present</button>
                    <button class="office-tb-btn primary" id="op-save-${winId}">Save</button>
                </div>
                <div class="office-slides-workspace">
                    <div class="office-slides-rail" id="op-rail-${winId}"></div>
                    <div class="office-slides-stage-wrap">
                        <div class="office-slide-canvas" id="op-canvas-${winId}">
                            <input type="text" class="office-slide-title-input" id="op-title-${winId}" placeholder="Slide Title" />
                            <div class="office-slide-body-split">
                                <textarea class="office-slide-bullets-input" id="op-bullets-${winId}" placeholder="One bullet point per line..."></textarea>
                                <div class="office-slide-media-box hidden" id="op-media-${winId}"></div>
                            </div>
                            <div class="office-slide-footer-num" id="op-footnum-${winId}">1</div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        const rootEl = container.querySelector(`#op-root-${winId}`);
        const railEl = container.querySelector(`#op-rail-${winId}`);
        const counterEl = container.querySelector(`#op-counter-${winId}`);
        const titleInp = container.querySelector(`#op-title-${winId}`);
        const bulletsInp = container.querySelector(`#op-bullets-${winId}`);
        const mediaBox = container.querySelector(`#op-media-${winId}`);
        const footNum = container.querySelector(`#op-footnum-${winId}`);
        const saveBtn = container.querySelector(`#op-save-${winId}`);

        const syncCurrentEdits = () => {
            const cur = slides[activeIdx];
            if (!cur) return;
            if (titleInp) cur.title = titleInp.value.trim() || `Slide ${activeIdx + 1}`;
            if (bulletsInp) {
                cur.bullets = bulletsInp.value.split('\n').map(l => l.replace(/^[•\-*]\s*/, '').trim()).filter(Boolean);
            }
        };

        const renderSlideView = () => {
            const cur = slides[activeIdx] || slides[0];
            if (!cur) return;
            if (counterEl) counterEl.textContent = `${activeIdx + 1} / ${slides.length}`;
            if (footNum) footNum.textContent = `${activeIdx + 1}`;
            if (titleInp && document.activeElement !== titleInp) titleInp.value = cur.title;
            if (bulletsInp && document.activeElement !== bulletsInp) {
                bulletsInp.value = (cur.bullets || []).map(b => `• ${b}`).join('\n');
            }
            if (mediaBox) {
                if (cur.imageDataUrl) {
                    mediaBox.classList.remove('hidden');
                    mediaBox.innerHTML = `<img src="${cur.imageDataUrl}" alt="Slide Visual" />`;
                } else {
                    mediaBox.classList.add('hidden');
                    mediaBox.innerHTML = '';
                }
            }
            if (railEl) {
                railEl.innerHTML = slides.map((s, idx) => `
                    <button class="office-slide-thumb ${idx === activeIdx ? 'active' : ''}" data-sidx="${idx}">
                        <span class="thumb-num">${idx + 1}</span>
                        <span class="thumb-title">${client.escapeHtml(s.title || `Slide ${idx + 1}`)}</span>
                    </button>
                `).join('');
                railEl.querySelectorAll('[data-sidx]').forEach(btn => {
                    btn.addEventListener('click', () => {
                        syncCurrentEdits();
                        activeIdx = parseInt(btn.getAttribute('data-sidx'), 10) || 0;
                        renderSlideView();
                    });
                });
            }
        };

        titleInp?.addEventListener('input', () => {
            syncCurrentEdits();
            const activeThumb = railEl?.querySelector(`.office-slide-thumb[data-sidx="${activeIdx}"] .thumb-title`);
            if (activeThumb) activeThumb.textContent = slides[activeIdx].title;
        });
        bulletsInp?.addEventListener('input', syncCurrentEdits);

        container.querySelector(`#op-hub-${winId}`)?.addEventListener('click', () => {
            this.renderSuiteLauncher(client, winId, container);
        });
        container.querySelector(`#op-add-${winId}`)?.addEventListener('click', () => {
            syncCurrentEdits();
            slides.splice(activeIdx + 1, 0, {
                title: `Slide ${slides.length + 1}`,
                bullets: ['New key point'],
                imageDataUrl: ''
            });
            activeIdx += 1;
            renderSlideView();
        });
        container.querySelector(`#op-del-${winId}`)?.addEventListener('click', () => {
            if (slides.length <= 1) return;
            slides.splice(activeIdx, 1);
            activeIdx = Math.max(0, activeIdx - 1);
            renderSlideView();
        });
        container.querySelector(`#op-prev-${winId}`)?.addEventListener('click', () => {
            syncCurrentEdits();
            activeIdx = Math.max(0, activeIdx - 1);
            renderSlideView();
        });
        container.querySelector(`#op-next-${winId}`)?.addEventListener('click', () => {
            syncCurrentEdits();
            activeIdx = Math.min(slides.length - 1, activeIdx + 1);
            renderSlideView();
        });
        container.querySelector(`#op-present-${winId}`)?.addEventListener('click', () => {
            isPresenting = !isPresenting;
            rootEl?.classList.toggle('presenting', isPresenting);
            if (isPresenting && rootEl?.requestFullscreen) {
                rootEl.requestFullscreen().catch(() => {});
            } else if (!isPresenting && document.fullscreenElement) {
                document.exitFullscreen?.().catch(() => {});
            }
        });
        saveBtn?.addEventListener('click', () => {
            syncCurrentEdits();
            this.saveToHost(client, data.filePath, { slides }, saveBtn);
        });

        // Support Host Touchpad Presenter Deck Prev/Next commands
        container.__omniOfficeMediaCmd = (cmd) => {
            if (cmd === 'next_slide') {
                syncCurrentEdits();
                activeIdx = Math.min(slides.length - 1, activeIdx + 1);
                renderSlideView();
            } else if (cmd === 'prev_slide') {
                syncCurrentEdits();
                activeIdx = Math.max(0, activeIdx - 1);
                renderSlideView();
            }
        };

        renderSlideView();
    },

    // ------------------------------------------------------------------------
    // 4. OMNI MARKDOWN (.md) LIVE SPLIT EDITOR
    // ------------------------------------------------------------------------
    mountMarkdownEditor(client, winId, container, data) {
        let mode = 'split'; // 'split' | 'edit' | 'preview'
        const initialMd = data.content || `# ${data.fileName || 'Document'}\n\n`;

        container.innerHTML = `
            <div class="office-suite-root">
                <div class="office-toolbar">
                    <button class="office-tb-btn" id="om-hub-${winId}">☰ Suite</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn" data-md-snippet="**bold**"><b>B</b></button>
                    <button class="office-tb-btn" data-md-snippet="*italic*"><i>I</i></button>
                    <button class="office-tb-btn" data-md-snippet="\n## Heading\n">H2</button>
                    <button class="office-tb-btn" data-md-snippet="\n- [ ] Task item">☑ Task</button>
                    <button class="office-tb-btn" data-md-snippet="\n\`\`\`\ncode\n\`\`\`\n">&lt;/&gt;</button>
                    <button class="office-tb-btn" data-md-snippet="\n| Col 1 | Col 2 |\n| --- | --- |\n| Val 1 | Val 2 |\n">⊞ Table</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn active" data-md-view="split">Split</button>
                    <button class="office-tb-btn" data-md-view="edit">Edit</button>
                    <button class="office-tb-btn" data-md-view="preview">Preview</button>
                    <div style="flex:1;"></div>
                    <button class="office-tb-btn primary" id="om-save-${winId}">Save</button>
                </div>
                <div class="office-md-split" id="om-split-${winId}" data-view="split">
                    <textarea class="office-md-textarea" id="om-input-${winId}" spellcheck="false">${client.escapeHtml(initialMd)}</textarea>
                    <div class="office-md-preview" id="om-preview-${winId}"></div>
                </div>
            </div>
        `;

        const inputEl = container.querySelector(`#om-input-${winId}`);
        const previewEl = container.querySelector(`#om-preview-${winId}`);
        const splitEl = container.querySelector(`#om-split-${winId}`);
        const saveBtn = container.querySelector(`#om-save-${winId}`);

        const updatePreview = () => {
            if (!previewEl || !inputEl) return;
            previewEl.innerHTML = this.renderMarkdownHtml(inputEl.value, (s) => client.escapeHtml(s));
        };
        updatePreview();
        inputEl?.addEventListener('input', updatePreview);

        container.querySelector(`#om-hub-${winId}`)?.addEventListener('click', () => {
            this.renderSuiteLauncher(client, winId, container);
        });

        container.querySelectorAll('[data-md-snippet]').forEach(btn => {
            btn.addEventListener('click', () => {
                if (!inputEl) return;
                const snip = btn.getAttribute('data-md-snippet') || '';
                const start = inputEl.selectionStart || inputEl.value.length;
                const end = inputEl.selectionEnd || start;
                inputEl.value = inputEl.value.slice(0, start) + snip + inputEl.value.slice(end);
                inputEl.focus();
                updatePreview();
            });
        });

        container.querySelectorAll('[data-md-view]').forEach(btn => {
            btn.addEventListener('click', () => {
                mode = btn.getAttribute('data-md-view') || 'split';
                container.querySelectorAll('[data-md-view]').forEach(b => b.classList.toggle('active', b === btn));
                if (splitEl) splitEl.setAttribute('data-view', mode);
            });
        });

        const doSave = () => {
            this.saveToHost(client, data.filePath, { content: inputEl?.value || '' }, saveBtn);
        };
        saveBtn?.addEventListener('click', doSave);
        inputEl?.addEventListener('keydown', (e) => {
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
                e.preventDefault();
                doSave();
            }
        });
    },

    // ------------------------------------------------------------------------
    // 5. OMNI CODE & TEXT EDITOR (.txt, .json, .kt, .py, .js, .html, .css, .xml)
    // ------------------------------------------------------------------------
    mountCodeEditor(client, winId, container, data) {
        const initialCode = data.content || '';
        let wrapLines = true;
        let fontSize = 13;

        container.innerHTML = `
            <div class="office-suite-root">
                <div class="office-toolbar">
                    <button class="office-tb-btn" id="oc-hub-${winId}">☰ Suite</button>
                    <span class="office-tb-sep"></span>
                    <input type="text" class="office-find-input" id="oc-find-${winId}" placeholder="Find..." />
                    <input type="text" class="office-find-input" id="oc-repl-${winId}" placeholder="Replace..." />
                    <button class="office-tb-btn" id="oc-do-repl-${winId}">Replace All</button>
                    <span class="office-tb-sep"></span>
                    <button class="office-tb-btn" id="oc-wrap-${winId}">Wrap: ON</button>
                    <button class="office-tb-btn" id="oc-fminus-${winId}">A−</button>
                    <button class="office-tb-btn" id="oc-fplus-${winId}">A+</button>
                    <div style="flex:1;"></div>
                    <span class="office-tb-meta" id="oc-meta-${winId}">Ln 1, Col 1</span>
                    <button class="office-tb-btn primary" id="oc-save-${winId}">Save</button>
                </div>
                <div class="office-code-stage">
                    <div class="office-code-gutter" id="oc-gutter-${winId}">1</div>
                    <textarea class="office-code-textarea" id="oc-textarea-${winId}" spellcheck="false">${client.escapeHtml(initialCode)}</textarea>
                </div>
            </div>
        `;

        const textarea = container.querySelector(`#oc-textarea-${winId}`);
        const gutter = container.querySelector(`#oc-gutter-${winId}`);
        const metaEl = container.querySelector(`#oc-meta-${winId}`);
        const saveBtn = container.querySelector(`#oc-save-${winId}`);

        const syncGutterAndCursor = () => {
            if (!textarea || !gutter) return;
            const lines = textarea.value.split('\n').length;
            let nums = '';
            for (let i = 1; i <= lines; i++) nums += i + '\n';
            gutter.textContent = nums;

            const pos = textarea.selectionStart || 0;
            const upto = textarea.value.slice(0, pos).split('\n');
            const ln = upto.length;
            const col = (upto[upto.length - 1] || '').length + 1;
            if (metaEl) metaEl.textContent = `${(data.ext || 'TXT').toUpperCase()} · Ln ${ln}, Col ${col} · ${lines} lines`;
        };
        syncGutterAndCursor();

        textarea?.addEventListener('input', syncGutterAndCursor);
        textarea?.addEventListener('click', syncGutterAndCursor);
        textarea?.addEventListener('keyup', syncGutterAndCursor);
        textarea?.addEventListener('scroll', () => {
            if (gutter && textarea) gutter.scrollTop = textarea.scrollTop;
        });

        container.querySelector(`#oc-hub-${winId}`)?.addEventListener('click', () => {
            this.renderSuiteLauncher(client, winId, container);
        });

        container.querySelector(`#oc-do-repl-${winId}`)?.addEventListener('click', () => {
            const findVal = container.querySelector(`#oc-find-${winId}`)?.value || '';
            const replVal = container.querySelector(`#oc-repl-${winId}`)?.value || '';
            if (!findVal || !textarea) return;
            textarea.value = textarea.value.split(findVal).join(replVal);
            syncGutterAndCursor();
        });

        container.querySelector(`#oc-wrap-${winId}`)?.addEventListener('click', (e) => {
            wrapLines = !wrapLines;
            e.currentTarget.textContent = `Wrap: ${wrapLines ? 'ON' : 'OFF'}`;
            if (textarea) textarea.style.whiteSpace = wrapLines ? 'pre-wrap' : 'pre';
        });

        container.querySelector(`#oc-fminus-${winId}`)?.addEventListener('click', () => {
            fontSize = Math.max(10, fontSize - 1);
            if (textarea) textarea.style.fontSize = `${fontSize}px`;
            if (gutter) gutter.style.fontSize = `${fontSize}px`;
        });
        container.querySelector(`#oc-fplus-${winId}`)?.addEventListener('click', () => {
            fontSize = Math.min(22, fontSize + 1);
            if (textarea) textarea.style.fontSize = `${fontSize}px`;
            if (gutter) gutter.style.fontSize = `${fontSize}px`;
        });

        const doSave = () => {
            this.saveToHost(client, data.filePath, { content: textarea?.value || '' }, saveBtn);
        };
        saveBtn?.addEventListener('click', doSave);
        textarea?.addEventListener('keydown', (e) => {
            if (e.key === 'Tab') {
                e.preventDefault();
                const s = textarea.selectionStart;
                const end = textarea.selectionEnd;
                textarea.value = textarea.value.substring(0, s) + '    ' + textarea.value.substring(end);
                textarea.selectionStart = textarea.selectionEnd = s + 4;
                syncGutterAndCursor();
            } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
                e.preventDefault();
                doSave();
            }
        });
    }
};
