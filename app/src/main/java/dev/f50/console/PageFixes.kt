package dev.f50.console

import org.json.JSONObject

fun isTfFilesPath(path: String): Boolean = path == "/F50" || path.startsWith("/F50/")

fun suppressDefaultOpenListAnnouncement(url: String): String = """
    (() => {
        const tfFiles = () => /^\/F50(?:\/|$)/.test(location.pathname);
        if (location.href !== ${JSONObject.quote(url)} || !tfFiles()) return;
        const prefix = 'Welcome to the OpenList project!';
        const selector = 'a[href="https://github.com/OpenListTeam/OpenList"],a[href="https://github.com/OpenListTeam/OpenList/"]';
        const dismiss = () => {
            if (!tfFiles()) return true;
            for (const link of document.querySelectorAll(selector)) {
                for (let box = link.parentElement, steps = 0; box && box !== document.body && steps < 7;
                    box = box.parentElement, steps++) {
                    const text = box.textContent.replace(/\s+/g, ' ').trim();
                    if (!text.startsWith(prefix) || !text.includes('please visit our project repository')) continue;
                    const close = [...box.querySelectorAll('button')].find(button => {
                        const label = button.getAttribute('aria-label') || button.title || button.textContent.trim();
                        return /^(close|dismiss|关闭|×|✕)$/i.test(label) ||
                            (box.querySelectorAll('button').length === 1 && !!button.querySelector('svg'));
                    });
                    if (close) {
                        box.style.setProperty('display', 'none', 'important');
                        close.click();
                        return true;
                    }
                }
            }
            return false;
        };
        if (dismiss()) return;
        const observer = new MutationObserver(() => { if (dismiss()) observer.disconnect(); });
        observer.observe(document.documentElement, {childList:true, subtree:true, characterData:true});
        setTimeout(() => observer.disconnect(), 15000);
    })()
""".trimIndent()

fun openListLoginLayout(url: String): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)} || location.pathname !== '/@login') return;
        const fix = () => {
            if (location.pathname !== '/@login') return false;
            const field = document.querySelector('input[name="username"], input[name="otp"], input[type="password"]');
            if (!field) return false;
            const card = field.closest('form') || field.parentElement;
            const root = document.getElementById('root');
            let block = card;
            while (block && block !== root && block !== document.body) {
                const parent = block.parentElement;
                if (!parent || parent === root || parent === document.body) break;
                const css = getComputedStyle(parent);
                if ((css.display === 'flex' || css.display === 'grid') &&
                    css.alignItems === 'center' && css.justifyContent === 'center') {
                    parent.style.setProperty('align-items', 'flex-start', 'important');
                    parent.style.setProperty('height', 'auto', 'important');
                    parent.style.setProperty('min-height', '100dvh', 'important');
                    parent.style.setProperty('box-sizing', 'border-box', 'important');
                    parent.style.setProperty('padding-block', '16px', 'important');
                    if (css.flexDirection.startsWith('column')) {
                        parent.style.setProperty('justify-content', 'flex-start', 'important');
                        parent.style.setProperty('align-items', 'center', 'important');
                    }
                    break;
                }
                block = parent;
            }
            if (field.getBoundingClientRect().top < 0 && block) {
                block.style.setProperty('margin-top', '0', 'important');
            }
            if (field.getBoundingClientRect().top < 0 && !document.activeElement?.matches('input')) {
                field.scrollIntoView({block:'start', inline:'nearest'});
            }
            return true;
        };
        if (fix()) return;
        const observer = new MutationObserver(() => { if (fix()) observer.disconnect(); });
        observer.observe(document.documentElement, {childList:true, subtree:true});
        setTimeout(() => observer.disconnect(), 5000);
    })()
""".trimIndent()

fun fillPanelAddress(url: String): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)}) return false;
        const fields = [...document.querySelectorAll('input:not([type=password]):not([type=hidden])')]
            .filter(el => !el.disabled && !!el.getClientRects().length);
        const match = (field, pattern) => {
            const id = [field.id, field.name, field.placeholder, field.getAttribute('aria-label'),
                ...[...field.labels || []].map(label => label.textContent)].filter(Boolean).join(' ');
            return pattern.test(id);
        };
        const set = (field, value) => {
            const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
            setter.call(field, value);
            field.dispatchEvent(new Event('input', {bubbles:true}));
            field.dispatchEvent(new Event('change', {bubbles:true}));
        };
        const endpoint = fields.filter(field => field.id === 'url' || field.type === 'url' ||
            match(field, /endpoint|http\(s\)|https?:\/\/|后端地址/i));
        if (endpoint.length === 1) {
            set(endpoint[0], location.origin);
            return true;
        }
        const host = fields.filter(field => field.placeholder === '127.0.0.1' ||
            match(field, /\bhost(name)?\b|主机/i));
        const port = fields.filter(field => field.placeholder === '9090' ||
            match(field, /\bport\b|端口/i));
        if (host.length === 1 && port.length === 1 && host[0] !== port[0]) {
            set(host[0], location.hostname);
            set(port[0], location.port);
            return true;
        }
        return false;
    })()
""".trimIndent()

fun navigationBackgroundScript(url: String): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)}) return null;
        const sample = (x, y) => {
            let node = document.elementFromPoint(x, y);
            const layers = [];
            while (node) {
                const match = /^rgba?\(\s*(\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\s*\)$/
                    .exec(getComputedStyle(node).backgroundColor);
                if (match) {
                    const opacity = match[4] === undefined ? 1 : Number(match[4]);
                    layers.push([Number(match[1]), Number(match[2]), Number(match[3]), opacity]);
                    if (opacity === 1) {
                        let rgb = layers.pop().slice(0, 3);
                        for (const [r, g, b, alpha] of layers.reverse()) {
                            rgb = [r, g, b].map((value, index) => value * alpha + rgb[index] * (1 - alpha));
                        }
                        return rgb.map(Math.round).join(',');
                    }
                }
                node = node.parentElement;
            }
            return '';
        };
        const width = Math.max(0, innerWidth - 1);
        const top = sample(Math.min(2, width * .5), 2) || sample(width * .5, 2);
        const bottomY = Math.max(0, innerHeight - 2);
        const samples = Array.from({length: 7}, (_, index) => sample(width * index / 6, bottomY));
        const scheme = getComputedStyle(document.body || document.documentElement).colorScheme || '';
        const base = top || samples[3] || samples.find(Boolean) ||
            (scheme === 'dark' ? '18,18,18' : scheme === 'light' ? '255,255,255' : '');
        return (top || base) + '|' + samples.map(value => value || base).join('|');
    })()
""".trimIndent()

fun panelEdgeToEdgeLayout(url: String): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)}) return;
        const viewport = document.querySelector('meta[name="viewport"]');
        if (!viewport) return;
        const content = viewport.content.replace(/(?:^|,)\s*viewport-fit\s*=\s*[^,]*/ig, '');
        const next = content ? content + ', viewport-fit=cover' : 'width=device-width, viewport-fit=cover';
        if (viewport.content !== next) viewport.content = next;
    })()
""".trimIndent()

fun restoreCollapsedPanelHeight(url: String, isSetup: Boolean, gestureInsetPx: Int = 0): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)} || window.top !== window) return;
        const styleId = 'f50-panel-viewport-height';
        const existing = document.getElementById(styleId);
        const zashboard = location.pathname === '/ui/zashboard/';
        const panelRoot = zashboard ? '#app' :
            location.pathname === '/ui/metacubexd/' ? '#__nuxt' : null;
        if (${isSetup} || !panelRoot) {
            existing?.f50Stop?.();
            existing?.remove();
            return;
        }
        const gestureInset = Math.ceil(${gestureInsetPx} / (devicePixelRatio || 1));
        if (existing) {
            existing.f50Inset = gestureInset;
            existing.f50Resize();
            return;
        }
        if (innerHeight <= 0) return;
        const app = document.querySelector(panelRoot);
        if (!app?.childElementCount || getComputedStyle(app).display !== 'block' ||
            (!zashboard && gestureInset <= 0 && app.getBoundingClientRect().height > 0)) return;
        const style = document.createElement('style');
        style.id = styleId;
        style.f50Inset = gestureInset;
        let navigation;
        let frame = 0;
        const offsetNavigation = () => {
            frame = 0;
            navigation?.removeAttribute('data-f50-panel-gesture-nav');
            navigation = null;
            const inset = style.f50Inset;
            if (!inset || (zashboard && app.querySelector('nav.tab-bar'))) return;
            for (const link of app.querySelectorAll('a[href$="#/proxies"]')) {
                for (let node = link.parentElement; node && node !== app; node = node.parentElement) {
                    const css = getComputedStyle(node);
                    if (css.position !== 'fixed' && css.position !== 'absolute') continue;
                    const bounds = node.getBoundingClientRect();
                    if (bounds.height <= 0 || bounds.height > innerHeight / 3 ||
                        bounds.bottom <= innerHeight - inset) continue;
                    if (!node.querySelector('a[href$="#/rules"]') ||
                        !node.querySelector('a[href$="#/connections"]')) continue;
                    navigation = node;
                    node.style.setProperty('--f50-gesture-offset', (innerHeight - inset - bounds.bottom) + 'px');
                    node.setAttribute('data-f50-panel-gesture-nav', '');
                    return;
                }
            }
        };
        const scheduleNavigation = () => {
            if (!frame) frame = requestAnimationFrame(offsetNavigation);
        };
        const resize = () => {
            const height = Math.round(innerHeight);
            if (height <= 0) return;
            const zashboardNavigation = zashboard ?
                '#app nav.tab-bar { bottom: max(calc(var(--spacing, 0.25rem) * 2 + ' +
                'env(safe-area-inset-bottom, 0px) + 8px), ' + (style.f50Inset + 4) + 'px) !important; }' : '';
            const next = 'html, body, ' + panelRoot + ', ' + panelRoot +
                ' > div:first-child { height: ' + height + 'px !important; } ' +
                '[data-f50-panel-gesture-nav] { translate: 0 var(--f50-gesture-offset) !important; } ' +
                zashboardNavigation;
            if (style.textContent !== next) style.textContent = next;
            scheduleNavigation();
        };
        style.f50Resize = resize;
        const observer = new MutationObserver(scheduleNavigation);
        style.f50Stop = () => {
            observer.disconnect();
            if (frame) cancelAnimationFrame(frame);
            navigation?.removeAttribute('data-f50-panel-gesture-nav');
            window.removeEventListener('resize', resize);
        };
        document.head.append(style);
        resize();
        observer.observe(app, {childList: true, subtree: true});
        window.addEventListener('resize', resize);
    })()
""".trimIndent()

fun panelViewportDiagnostics(url: String): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)} || window.top !== window) return null;
        const dimension = value => Math.max(0, Math.round(value || 0));
        const root = location.pathname === '/ui/metacubexd/' ? '#__nuxt' : '#app';
        const app = document.querySelector(root) || document.body;
        const describe = node => {
            if (!node) return null;
            const css = getComputedStyle(node);
            return {
                display: css.display,
                position: css.position,
                height: dimension(node.getBoundingClientRect().height),
                scroll: dimension(node.scrollHeight),
                children: node.childElementCount,
            };
        };
        const apiPaths = ['/version', '/configs', '/proxies', '/providers/proxies', '/rules', '/connections'];
        const responses = new Map();
        for (const entry of performance.getEntriesByType('resource')) {
            const request = new URL(entry.name);
            if (request.origin !== location.origin || !apiPaths.includes(request.pathname)) continue;
            const status = entry.responseStatus;
            responses.set(request.pathname, Number.isInteger(status) && status >= 100 && status <= 599 ? status : 0);
        }
        return {
            width: dimension(innerWidth),
            height: dimension(innerHeight),
            visualHeight: dimension(visualViewport?.height),
            appHeight: dimension(app?.getBoundingClientRect().height),
            appScrollHeight: dimension(app?.scrollHeight),
            responses: Object.fromEntries(responses),
            layout: {
                viewport: describe(document.documentElement),
                body: describe(document.body),
                root: describe(app),
                content: describe(app?.firstElementChild),
                fix: !!document.getElementById('f50-panel-viewport-height'),
                gestureInset: document.getElementById('f50-panel-viewport-height')?.f50Inset || 0,
                navigationBottom: dimension(document.querySelector('[data-f50-panel-gesture-nav]')?.getBoundingClientRect().bottom),
            },
        };
    })()
""".trimIndent()

fun panelSetupLayout(url: String, isSetup: Boolean): String = """
    (() => {
        const expected = ${JSONObject.quote(url)};
        if (location.href !== expected) return;
        const root = document.documentElement;
        const active = 'data-f50-panel-setup';
        if (!${isSetup}) {
            root.removeAttribute(active);
            return;
        }
        root.setAttribute(active, '');
        if (!document.getElementById('f50-panel-setup-layout')) {
            const style = document.createElement('style');
            style.id = 'f50-panel-setup-layout';
            style.textContent = `
                html[data-f50-panel-setup],
                html[data-f50-panel-setup] body { height: auto !important; overflow-y: auto !important; }
                html[data-f50-panel-setup] [data-f50-panel-setup-container] {
                    height: auto !important;
                    min-height: 0 !important;
                    max-height: none !important;
                    flex-shrink: 0 !important;
                    overflow: visible !important;
                }
            `;
            document.head.append(style);
        }
        const fit = () => {
            if (location.href !== expected || !root.hasAttribute(active)) return true;
            const field = [...document.querySelectorAll(
                'input[type="password"], input[type="url"], input[placeholder*="secret" i]'
            )].find(input => input.getClientRects().length && getComputedStyle(input).visibility === 'visible');
            if (!field) return false;
            for (let node = field.parentElement; node && node !== document.body; node = node.parentElement) {
                node.setAttribute('data-f50-panel-setup-container', '');
            }
            return true;
        };
        if (fit()) return;
        const observer = new MutationObserver(() => { if (fit()) observer.disconnect(); });
        observer.observe(document.body, {childList:true, subtree:true});
        setTimeout(() => observer.disconnect(), 8000);
    })()
""".trimIndent()

fun openListManageLayout(url: String, documentScroll: Boolean = false): String = """
    (() => {
        if (location.href !== ${JSONObject.quote(url)} ||
            !/^\/@manage(?:\/|$)/.test(location.pathname)) return;
        const fixLayout = () => {
            if (!/^\/@manage(?:\/|$)/.test(location.pathname)) return false;
            if (${documentScroll}) {
                const header = document.querySelector('header:has(button[aria-label="menu"]):has(button[aria-label="logout"])');
                const workspace = header?.nextElementSibling;
                const content = workspace?.lastElementChild;
                if (workspace?.children.length === 2 && content) {
                    document.documentElement.setAttribute('data-f50-openlist-document-scroll', '');
                    workspace.setAttribute('data-f50-openlist-workspace', '');
                    content.setAttribute('data-f50-openlist-content', '');
                }
            }
            for (const row of document.querySelectorAll('.title')) {
                const list = row.parentElement;
                if (!list || list.hasAttribute('data-f50-ssh-keys')) continue;
                const cells = [...row.children];
                if (cells.length !== 4) continue;
                const labels = cells.map(cell => cell.textContent.replace(/\s+/g, ' ').trim());
                if (!/^(名称|名稱|name|title)$/i.test(labels[0]) ||
                    !/^(指纹|指紋|fingerprint)$/i.test(labels[1]) ||
                    !/^(上次使用时间|上次使用時間|last used time)$/i.test(labels[2]) ||
                    !/^(操作|operation|actions?)$/i.test(labels[3])) continue;
                list.setAttribute('data-f50-ssh-keys', '');
            }
        };
        if (document.getElementById('f50-openlist-manage-layout')) return;
        const style = document.createElement('style');
        style.id = 'f50-openlist-manage-layout';
        style.textContent = `
            html[data-f50-openlist-document-scroll],
            html[data-f50-openlist-document-scroll] body { height: auto !important; overflow-y: auto !important; }
            header:has(button[aria-label="menu"]):has(button[aria-label="logout"]) :is(h1,h2,h3,h4,h5,h6) {
                visibility: hidden;
            }
            [role="dialog"]:has(a[href^="/@manage"]) {
                position: fixed !important;
                top: 0 !important;
                bottom: 0 !important;
                height: auto !important;
                min-height: 0 !important;
                max-height: none !important;
                overflow-y: auto !important;
                background-color: var(--hope-colors-loContrast) !important;
                padding-bottom: env(safe-area-inset-bottom);
            }
            [data-f50-openlist-workspace] {
                height: auto !important;
                min-height: calc(100dvh - 64px);
                align-items: stretch;
            }
            [data-f50-openlist-content] {
                flex: 1 1 0%;
                min-width: 0;
                height: auto !important;
                max-height: none !important;
                overflow: visible !important;
                padding-bottom: max(1rem, env(safe-area-inset-bottom));
            }
            [data-f50-ssh-keys] { max-width: 100%; overflow-x: auto !important; }
            [data-f50-ssh-keys] > * {
                display: grid !important;
                align-self: flex-start !important;
                grid-template-columns: minmax(5rem, 1fr) minmax(8rem, 2fr) minmax(8rem, 1fr) 4rem;
                min-width: 28rem;
                column-gap: .5rem;
                box-sizing: border-box;
            }
            [data-f50-ssh-keys] > * > * { width: auto !important; min-width: 0; }
            [data-f50-ssh-keys] > .title > * { white-space: nowrap; }
            [data-f50-ssh-keys] > :not(.title) > :nth-child(-n+3) {
                white-space: normal !important;
                overflow-wrap: anywhere;
            }
        `;
        document.head.append(style);
        fixLayout();
        const observer = new MutationObserver(fixLayout);
        observer.observe(document.getElementById('root') || document.documentElement,
            {childList:true, subtree:true, characterData:true});
    })()
""".trimIndent()
