
        /* =========================================================
           CONFIGURATION — STRICTLY LOCKED TO GENZ-KEYBOARD REPO
           ========================================================= */
        const REPO_OWNER = 'sufiyan-sabeel';
        const REPO_NAME  = 'genZ-keyboard';
        const GITHUB_API = `https://api.github.com/repos/${REPO_OWNER}/${REPO_NAME}`;
        const REPO_WEB   = `https://github.com/${REPO_OWNER}/${REPO_NAME}`;

        // Global state for live releases & installer
        let liveReleases = [];
        let currentReleaseIndex = 0;
        let latestApkUrl = `${REPO_WEB}/releases`;
        /** Релиз для шапки и модального окна: стабильный, если он есть. Бета сюда не попадает. */
        let heroRelease = null;

        /* =========================================================
           TOAST & CLIPBOARD HELPERS (No alert() used anywhere)
           ========================================================= */
        function showToast(message, type = 'info') {
            const container = document.getElementById('toastContainer');
            const toast = document.createElement('div');
            const colors = {
                info: 'bg-zinc-900/95 border-violet-500/40 text-white',
                success: 'bg-emerald-950/95 border-emerald-400/50 text-emerald-100',
                warn: 'bg-amber-950/95 border-amber-400/50 text-amber-100'
            };
            toast.className = `pointer-events-auto px-4 py-3 rounded-2xl border backdrop-blur-md shadow-2xl text-xs font-semibold flex items-center gap-2 transition-all duration-300 translate-y-[-10px] opacity-0 ${colors[type] || colors.info}`;
            toast.innerHTML = `<span class="w-2 h-2 rounded-full ${type === 'success' ? 'bg-emerald-400' : type === 'warn' ? 'bg-amber-400' : 'bg-violet-400'}"></span><span>${escapeHtml(message)}</span>`;
            container.appendChild(toast);

            requestAnimationFrame(() => {
                toast.classList.remove('translate-y-[-10px]', 'opacity-0');
            });

            setTimeout(() => {
                toast.classList.add('opacity-0', 'translate-y-[-10px]');
                setTimeout(() => toast.remove(), 350);
            }, 3200);
        }

        function escapeHtml(str) {
            return String(str || '')
                .replace(/&/g, '&amp;')
                .replace(/</g, '&lt;')
                .replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;');
        }

        // Clipboard helper using document.execCommand('copy') for iFrame compatibility
        function copyText(text, successMsg = 'Copied to clipboard!') {
            try {
                const ta = document.createElement('textarea');
                ta.value = text;
                ta.style.position = 'fixed';
                ta.style.opacity = '0';
                document.body.appendChild(ta);
                ta.focus();
                ta.select();
                document.execCommand('copy');
                document.body.removeChild(ta);
                showToast(successMsg, 'success');
            } catch (err) {
                showToast('Unable to copy automatically.', 'warn');
            }
        }

        function formatRelativeTime(isoDate) {
            if (!isoDate) return 'recently';
            const diffSec = Math.floor((Date.now() - new Date(isoDate).getTime()) / 1000);
            if (diffSec < 60) return `${diffSec}s ago`;
            const diffMin = Math.floor(diffSec / 60);
            if (diffMin < 60) return `${diffMin}m ago`;
            const diffHr = Math.floor(diffMin / 60);
            if (diffHr < 24) return `${diffHr}h ago`;
            const diffDay = Math.floor(diffHr / 24);
            if (diffDay < 30) return `${diffDay}d ago`;
            return new Date(isoDate).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
        }

        function formatBytes(bytes) {
            if (!bytes || isNaN(bytes)) return 'Size on GitHub';
            if (bytes < 1024) return `${bytes} B`;
            if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
            return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
        }

        /* =========================================================
           1. LIVE GITHUB REPOSITORY HEALTH & RELEASES ENGINE
           ========================================================= */
        const CACHE_KEY = 'genz-site-github-cache-v2';
        const CACHE_TTL_MS = 5 * 60 * 1000;

        /** Кэш на 5 минут: не дёргаем GitHub на каждый скролл и не упираемся в лимит 60/час. */
        function readCache() {
            try {
                const raw = sessionStorage.getItem(CACHE_KEY);
                if (!raw) return null;
                const data = JSON.parse(raw);
                if (!data || !data.at || Date.now() - data.at > CACHE_TTL_MS) return null;
                data.at = new Date(data.at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
                return data;
            } catch (e) {
                return null;
            }
        }

        function writeCache(payload) {
            try {
                sessionStorage.setItem(CACHE_KEY, JSON.stringify({ ...payload, at: Date.now() }));
            } catch (e) { /* приватный режим — просто не кэшируем */ }
        }

        /** Единая точка применения живых данных. */
        function applyRepoData(repo, releases, commits, languages, tags) {
            const score = healthScore(repo, releases, tags);
            updateHealthRing(score, repo, commits, tags, releases);
            renderLanguagesBar(languages);
            renderRecentCommits(commits);
            processLiveReleases(releases, tags);
        }

        /**
         * Прозрачная оценка «здоровья» репозитория: считается из реальных полей GitHub,
         * без «базовых 60» и без подгонки под красивую цифру. Нет поля — нет балла.
         */
        function healthScore(repo, releases, tags) {
            let score = 0;
            let weight = 0;

            const days = repo.pushed_at ? (Date.now() - new Date(repo.pushed_at).getTime()) / 86400000 : null;
            weight += 30;
            if (days !== null) score += days <= 14 ? 30 : days <= 45 ? 20 : days <= 180 ? 10 : 4;

            weight += 20;
            if (repo.license && repo.license.spdx_id) score += 20;

            // Поле приходит из API как false; отсутствие поля — это «не знаем», а не «здоров»
            weight += 20;
            if (repo.archived === false && repo.disabled === false) score += 20;

            weight += 15;
            if ((releases || []).length > 0) score += 15;

            weight += 15;
            if (repo.description) score += 15;

            return weight === 0 ? 0 : Math.round((score / weight) * 100);
        }

        async function fetchLiveRepoHealth(manualTrigger = false) {
            const spinner = document.getElementById('refreshSpinner');
            const topStatus = document.getElementById('topSyncStatus');
            if (spinner) spinner.classList.add('animate-spin');
            if (topStatus) topStatus.textContent = 'Reading sufiyan-sabeel/genZ-keyboard from GitHub...';

            const startTime = performance.now();
            try {
                const [repoRes, releasesRes, commitsRes, langsRes, tagsRes] = await Promise.all([
                    fetch(GITHUB_API, { headers: { Accept: 'application/vnd.github+json' } }),
                    fetch(`${GITHUB_API}/releases?per_page=10`, { headers: { Accept: 'application/vnd.github+json' } }),
                    fetch(`${GITHUB_API}/commits?per_page=8`, { headers: { Accept: 'application/vnd.github+json' } }),
                    fetch(`${GITHUB_API}/languages`, { headers: { Accept: 'application/vnd.github+json' } }),
                    fetch(`${GITHUB_API}/tags?per_page=10`, { headers: { Accept: 'application/vnd.github+json' } })
                ]);

                const latency = Math.round(performance.now() - startTime);
                const latencyEl = document.getElementById('healthLatency');
                if (latencyEl) latencyEl.textContent = `API latency: ${latency}ms`;

                if (repoRes.status === 403 || repoRes.status === 429) {
                    const reset = repoRes.headers.get('x-ratelimit-reset');
                    const when = reset ? new Date(Number(reset) * 1000).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : 'later';
                    throw new Error(`GitHub rate limit reached. Resets around ${when}.`);
                }
                if (!repoRes.ok) throw new Error(`GitHub API returned HTTP ${repoRes.status}`);

                const repo = await repoRes.json();
                const releases = releasesRes.ok ? await releasesRes.json() : [];
                const commits = commitsRes.ok ? await commitsRes.json() : [];
                const languages = langsRes.ok ? await langsRes.json() : {};
                const tags = tagsRes.ok ? await tagsRes.json() : [];

                writeCache({ repo, releases, commits, languages, tags });
                applyRepoData(repo, releases, commits, languages, tags);

                const nowStr = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
                const checked = document.getElementById('healthLastChecked');
                if (checked) checked.textContent = `Synced at ${nowStr}`;
                if (topStatus) topStatus.textContent = `Live · ${nowStr} (${latency}ms)`;
                if (manualTrigger) showToast('Live data reloaded from GitHub', 'success');
            } catch (error) {
                console.warn('GitHub fetch failed:', error && error.message ? error.message : error);
                showUnavailable(error && error.message ? error.message : 'GitHub API unavailable');
                if (manualTrigger) showToast('GitHub data unavailable — nothing is shown rather than an invented version', 'warn');
            } finally {
                if (spinner) spinner.classList.remove('animate-spin');
            }
        }

        function updateHealthRing(score, repo, commits, tags, releases) {
            const circumference = 640.88;
            const offset = circumference - (score / 100) * circumference;
            const circle = document.getElementById('healthProgressCircle');
            if (circle) circle.style.strokeDashoffset = offset;

            document.getElementById('healthScoreBig').textContent = `${score}%`;
            document.getElementById('heroWidgetHealthScore').textContent = `${score}%`;
            document.getElementById('healthStatusLabel').textContent = score >= 90 ? 'EXCELLENT HEALTH' : score >= 75 ? 'HEALTHY REPO' : 'ACTIVE REPO';

            document.getElementById('metricStars').textContent = repo.stargazers_count ?? 0;
            document.getElementById('heroStarBadge').textContent = `★ ${repo.stargazers_count ?? 0}`;
            document.getElementById('metricForks').textContent = repo.forks_count ?? 0;
            document.getElementById('metricIssues').textContent = repo.open_issues_count ?? 0;
            document.getElementById('metricTags').textContent = releases.length > 0 ? releases.length : tags.length;
            document.getElementById('metricLastPush').textContent = formatRelativeTime(repo.pushed_at);
            document.getElementById('heroWidgetBranch').textContent = `branch: ${repo.default_branch || 'main'}`;
            document.getElementById('heroWidgetUpdated').textContent = `Pushed ${formatRelativeTime(repo.pushed_at)}`;
            document.getElementById('heroWidgetCommitCount').textContent = `${commits.length}+ recent`;

            // Update Health Diagnostic Pills
            const licenseName = repo.license && repo.license.spdx_id ? repo.license.spdx_id : 'not declared';
            const sizeMb = repo.size ? `${(repo.size / 1024).toFixed(1)} MB` : 'unknown';
            document.getElementById('healthChecksRow').innerHTML = `
                <span class="px-3.5 py-1.5 rounded-full bg-emerald-500/15 border border-emerald-400/30 text-emerald-300 font-mono">✓ License: ${escapeHtml(licenseName)}</span>
                <span class="px-3.5 py-1.5 rounded-full bg-violet-500/15 border border-violet-400/30 text-violet-200 font-mono">Branch: ${escapeHtml(repo.default_branch || 'main')}</span>
                <span class="px-3.5 py-1.5 rounded-full bg-cyan-500/15 border border-cyan-400/30 text-cyan-200 font-mono">Open Issues: ${repo.open_issues_count ?? 0}</span>
                <span class="px-3.5 py-1.5 rounded-full bg-white/5 border border-white/10 text-zinc-300 font-mono">Repo Size: ${sizeMb}</span>
            `;
        }

        function renderLanguagesBar(languages) {
            const entries = Object.entries(languages);
            const bar = document.getElementById('langBar');
            const summary = document.getElementById('langSummaryText');
            const primaryBadge = document.getElementById('repoLangPrimary');

            if (!entries.length) {
                // Нет данных — так и говорим. Раньше здесь были выдуманные 94% / 6%.
                summary.textContent = 'Language statistics unavailable';
                bar.textContent = '';
                if (primaryBadge) primaryBadge.textContent = '—';
                return;
            }

            const total = entries.reduce((sum, [, val]) => sum + val, 0);
            const palette = ['#8b5cf6', '#38bdf8', '#86efac', '#f472b6', '#fbbf24'];
            bar.innerHTML = '';

            const summaryParts = [];
            entries.slice(0, 4).forEach(([lang, bytes], idx) => {
                const pct = ((bytes / total) * 100).toFixed(1);
                const seg = document.createElement('div');
                seg.style.width = `${pct}%`;
                seg.style.backgroundColor = palette[idx % palette.length];
                seg.title = `${lang}: ${pct}%`;
                bar.appendChild(seg);
                if (idx < 2) summaryParts.push(`${lang} ${pct}%`);
            });

            primaryBadge.textContent = entries[0][0];
            summary.textContent = summaryParts.join(' · ');
        }

        function renderRecentCommits(commits) {
            const list = document.getElementById('recentCommitsList');
            if (!commits || !commits.length) {
                list.innerHTML = `<div class="text-xs text-zinc-400">No recent commit data returned.</div>`;
                return;
            }

            list.innerHTML = commits.slice(0, 4).map(c => {
                const sha = (c.sha || '').slice(0, 7);
                const msg = (c.commit?.message || 'Commit update').split('\n')[0];
                const dateStr = formatRelativeTime(c.commit?.author?.date);
                const url = c.html_url || `${REPO_WEB}/commits`;
                return `
                    <a href="${escapeHtml(url)}" target="_blank" rel="noopener noreferrer"
                       class="block rounded-xl bg-black/45 hover:bg-white/5 border border-white/5 p-3 transition">
                        <div class="flex items-center justify-between gap-2">
                            <span class="text-xs font-semibold text-zinc-100 truncate">${escapeHtml(msg)}</span>
                            <span class="shrink-0 font-mono text-[10px] px-2 py-0.5 rounded bg-violet-500/20 text-violet-300">${escapeHtml(sha)}</span>
                        </div>
                        <div class="mt-1 text-[10px] text-zinc-500 font-mono flex justify-between">
                            <span>${escapeHtml(c.commit?.author?.name || REPO_OWNER)}</span>
                            <span>${escapeHtml(dateStr)}</span>
                        </div>
                    </a>
                `;
            }).join('');
        }

        /**
         * Разбор релизов GitHub. Только реальные данные:
         * - стабильные (не draft, не prerelease) и беты (prerelease) разделяются;
         * - у каждого ассета берётся настоящее имя, размер и ссылка;
         * - архитектура определяется по имени файла, а не выдумывается;
         * - если APK в релизе нет, так и пишется.
         */
        function detectArch(name) {
            const n = String(name || '').toLowerCase();
            if (n.includes('arm64') || n.includes('aarch64')) return 'ARM64-v8a';
            if (n.includes('armeabi-v7a') || n.includes('armv7') || n.includes('-v7a')) return 'ARMv7';
            if (n.includes('universal')) return 'Universal';
            if (n.includes('x86_64') || n.includes('x86')) return 'x86';
            return 'Unknown';
        }

        function describeAssets(release) {
            return (release.assets || [])
                .filter(a => String(a.name || '').toLowerCase().endsWith('.apk'))
                .map(a => ({
                    name: a.name,
                    url: a.browser_download_url,
                    size: formatBytes(a.size),
                    bytes: a.size || 0,
                    downloads: a.download_count || 0,
                    arch: detectArch(a.name)
                }));
        }

        function processLiveReleases(releases, tags) {
            const list = (releases || []).filter(r => !r.draft);
            if (!list.length) {
                liveReleases = [];
                showUnavailable('No published releases yet');
                return;
            }

            liveReleases = list.map(rel => {
                const assets = describeAssets(rel);
                const preferred = assets.find(a => a.arch === 'ARM64-v8a') || assets[0] || null;
                return {
                    tag: rel.tag_name || '',
                    name: rel.name || rel.tag_name || '',
                    channel: rel.prerelease ? 'BETA' : 'STABLE',
                    prerelease: !!rel.prerelease,
                    date: rel.published_at ? formatRelativeTime(rel.published_at) : 'unpublished date',
                    body: (rel.body || '').replace(/[#*`>]/g, '').trim(),
                    htmlUrl: rel.html_url || `${REPO_WEB}/releases`,
                    apkUrl: preferred ? preferred.url : (rel.html_url || `${REPO_WEB}/releases`),
                    apkName: preferred ? preferred.name : 'No APK attached to this release',
                    apkSize: preferred ? preferred.size : 'see GitHub',
                    downloads: assets.reduce((sum, a) => sum + a.downloads, 0),
                    allApks: assets
                };
            });

            // Стабильный релиз — первый без метки beta; бета не подменяет его в шапке.
            const stable = liveReleases.find(r => !r.prerelease) || null;
            const beta = liveReleases.find(r => r.prerelease) || null;
            heroRelease = stable || liveReleases[0];

            currentReleaseIndex = 0;
            updateReleaseUI();
            updateInstallerModalData(heroRelease);
            renderChannelSummary(stable, beta);
        }

        /** Явная строка «стабильный / бета» — чтобы debug-сборка никогда не выдавалась за стабильную. */
        function renderChannelSummary(stable, beta) {
            const wrap = document.getElementById('channelSummary');
            if (!wrap) return;
            wrap.textContent = '';
            const add = (label, rel, cls) => {
                const el = document.createElement('div');
                el.className = `flex-1 min-w-[220px] rounded-2xl border px-4 py-3 ${cls}`;
                const t = document.createElement('div');
                t.className = 'text-[10px] uppercase tracking-widest font-bold';
                t.textContent = label;
                const v = document.createElement('div');
                v.className = 'text-sm font-mono mt-1';
                v.textContent = rel ? `${rel.tag}${rel.allApks.length ? ' · ' + rel.allApks.length + ' APK' : ' · no APK'}` : 'none published';
                el.appendChild(t);
                el.appendChild(v);
                if (rel) {
                    const a = document.createElement('a');
                    a.href = rel.htmlUrl;
                    a.target = '_blank';
                    a.rel = 'noopener noreferrer';
                    a.className = 'text-[11px] underline opacity-80';
                    a.textContent = 'release page';
                    el.appendChild(a);
                }
                wrap.appendChild(el);
            };
            add('Latest stable', stable, 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200');
            add('Latest beta', beta, 'bg-amber-500/10 border-amber-400/30 text-amber-200');
        }

        function updateReleaseUI() {
            const rel = liveReleases[currentReleaseIndex];
            if (!rel) return;

            // Update Hero & Footer Version Badges from newest release (index 0)
            const newest = heroRelease || liveReleases[0];
            const heroBadge = document.getElementById('heroVersionBadge');
            if (heroBadge) heroBadge.textContent = `${newest.prerelease ? 'Beta' : 'Stable'}: ${newest.tag}`;
            const pill = document.getElementById('heroApkPillTag');
            if (pill) pill.textContent = newest.tag;
            const footer = document.getElementById('footerReleaseTag');
            if (footer) footer.textContent = newest.tag;

            // Cycle pastel card colors for the rotated deck
            const deckColors = ['#9cf2df', '#c4b5fd', '#bae6fd', '#fde68a'];
            const cardEl = document.getElementById('activeReleaseCard');
            cardEl.style.backgroundColor = deckColors[currentReleaseIndex % deckColors.length];

            const channelBadge = document.getElementById('relBadgeChannel');
            if (channelBadge) channelBadge.textContent = rel.prerelease ? 'BETA / TESTING' : 'STABLE RELEASE';
            document.getElementById('relTitle').textContent = rel.name;
            document.getElementById('relCounter').textContent = `${currentReleaseIndex + 1} / ${liveReleases.length}`;
            document.getElementById('relMeta').innerHTML = `
                <span>Tag: <strong class="font-mono">${escapeHtml(rel.tag)}</strong></span>
                <span>·</span>
                <span>${escapeHtml(rel.date)}</span>
                ${rel.downloads > 0 ? `<span>·</span><span>${rel.downloads} downloads</span>` : ''}
            `;
            document.getElementById('relNotes').textContent = rel.body;
            document.getElementById('relApkSize').textContent = `${rel.apkName} · ${rel.apkSize}`;

            const dlLink = document.getElementById('relDownloadLink');
            dlLink.href = rel.apkUrl;
        }

        function updateInstallerModalData(latest) {
            if (!latest) return;
            latestApkUrl = latest.apkUrl;
            document.getElementById('modalApkFilename').textContent = latest.apkName;
            document.getElementById('modalApkVersion').textContent = latest.tag;
            document.getElementById('modalApkSize').textContent = `Size: ${latest.apkSize}`;
            document.getElementById('modalDirectDownloadBtn').href = latest.apkUrl;

            // If multiple APK assets exist (e.g. standard & fdroid), show quick download links
            const extraWrap = document.getElementById('modalExtraAssets');
            if (latest.allApks && latest.allApks.length > 1) {
                extraWrap.classList.remove('hidden');
                extraWrap.innerHTML = `<div class="text-[10px] uppercase tracking-wider text-zinc-500 font-bold">All APK Flavours in ${escapeHtml(latest.tag)}</div>` +
                    latest.allApks.map(a => `
                        <a href="${escapeHtml(a.browser_download_url)}" target="_blank" rel="noopener noreferrer"
                           class="flex items-center justify-between px-3 py-2 rounded-xl bg-white/5 hover:bg-white/10 text-xs transition">
                            <span class="font-mono text-zinc-200 truncate mr-2">${escapeHtml(a.name)}</span>
                            <span class="shrink-0 text-emerald-400 font-bold">${formatBytes(a.size)} ↓</span>
                        </a>
                    `).join('');
            } else {
                extraWrap.classList.add('hidden');
            }
        }

        /**
         * GitHub недоступен. Показываем честное состояние «нет данных» вместо выдуманных цифр:
         * ни звёзд, ни процентов здоровья, ни языков, ни релизов. Ссылки ведут на сам GitHub.
         */
        function showUnavailable(reason) {
            const note = reason || 'GitHub API is unavailable';

            const setText = (id, value) => {
                const el = document.getElementById(id);
                if (el) el.textContent = value;
            };
            const setUnavailable = (id) => setText(id, '—');

            ['metricStars', 'metricForks', 'metricIssues', 'metricTags'].forEach(setUnavailable);
            setText('heroStarBadge', '★ —');
            setText('heroWidgetHealthScore', '—');
            setText('healthScoreBig', '—');
            setText('healthStatusLabel', 'DATA UNAVAILABLE');
            setText('metricLastPush', '—');
            setText('heroWidgetUpdated', 'Live data unavailable');
            setText('heroWidgetCommitCount', '—');
            setText('topSyncStatus', 'Offline · GitHub API unavailable');
            setText('healthLastChecked', 'Live data unavailable — see the note below');
            setText('healthLatency', 'API latency: —');
            setText('langSummaryText', 'Language statistics unavailable');
            setText('repoLangPrimary', '—');

            const circle = document.getElementById('healthProgressCircle');
            if (circle) circle.style.strokeDashoffset = 640.88;

            const checks = document.getElementById('healthChecksRow');
            if (checks) {
                checks.textContent = '';
                const span = document.createElement('span');
                span.className = 'px-3.5 py-1.5 rounded-full bg-amber-500/15 border border-amber-400/30 text-amber-200 font-mono';
                span.textContent = note;
                checks.appendChild(span);
            }

            const bar = document.getElementById('langBar');
            if (bar) bar.textContent = '';

            const commits = document.getElementById('recentCommitsList');
            if (commits) {
                commits.textContent = '';
                const p = document.createElement('div');
                p.className = 'text-xs text-zinc-400';
                p.textContent = 'Commit history unavailable. Open the repository to see it on GitHub.';
                commits.appendChild(p);
            }

            // Релизы не выдумываем: показываем состояние и ссылку на страницу релизов.
            liveReleases = [];
            const relTitle = document.getElementById('relTitle');
            if (relTitle) relTitle.textContent = 'Release data unavailable';
            const relMeta = document.getElementById('relMeta');
            if (relMeta) relMeta.textContent = 'Open GitHub Releases to see the real list';
            const relNotes = document.getElementById('relNotes');
            if (relNotes) relNotes.textContent = 'The site could not read the release list from GitHub just now. Nothing is shown rather than an invented version.';
            const relApkSize = document.getElementById('relApkSize');
            if (relApkSize) relApkSize.textContent = 'No APK information available';
            const relDownload = document.getElementById('relDownloadLink');
            if (relDownload) {
                relDownload.href = REPO_WEB + '/releases';
                relDownload.textContent = 'Open GitHub Releases';
            }
            const badge = document.getElementById('relBadgeChannel');
            if (badge) badge.textContent = 'UNAVAILABLE';
        }

        /* =========================================================
           2. INTERACTIVE 3D ANDROID KEYBOARD SANDBOX
           ========================================================= */
        let sandboxText = 'no cap this keyboard is pure vibes ✨';
        let isShiftOn = false;

        const emojiTriggers = {
            lol: 'lol 😂',
            vibes: 'vibes ✨',
            fire: 'fire 🔥',
            goat: 'goat 🐐',
            cap: 'no cap 🧢',
            lit: 'lit 🔥',
            slay: 'slay 💅',
            bruh: 'bruh 💀',
            real: 'fr 💯'
        };

        const sandboxThemes = {
            expressive: {
                surface: 'bg-[#161523] border-violet-500/30',
                key: 'bg-[#26243a] text-white hover:bg-[#32304d]',
                accent: 'bg-violet-500 text-white',
                fnKey: 'bg-violet-500/25 text-violet-200'
            },
            violetStorm: {
                surface: 'bg-gradient-to-b from-[#1a0b2e] to-[#08050d] border-purple-500/50 shadow-inner shadow-purple-500/20',
                key: 'bg-[#110c1c]/90 text-purple-100 border border-purple-500/25 hover:bg-purple-900/40',
                accent: 'bg-purple-500 text-white shadow-md shadow-purple-500/40',
                fnKey: 'bg-purple-950/80 text-purple-300 border border-purple-500/30'
            },
            liquidGlass: {
                surface: 'bg-gradient-to-br from-sky-900/45 via-indigo-900/45 to-fuchsia-900/45 backdrop-blur-xl border-white/25',
                key: 'bg-white/15 text-white border border-white/20 hover:bg-white/25',
                accent: 'bg-sky-400 text-slate-950',
                fnKey: 'bg-white/25 text-white'
            },
            neon: {
                surface: 'bg-[#05050a] border-cyan-400/50 shadow-inner shadow-cyan-500/20',
                key: 'bg-[#0c0d16] text-cyan-200 border border-cyan-400/30 hover:border-fuchsia-400',
                accent: 'bg-fuchsia-500 text-white shadow-md shadow-fuchsia-500/40',
                fnKey: 'bg-cyan-500/20 text-cyan-300 border border-cyan-400/40'
            },
            amoled: {
                surface: 'bg-black border-zinc-800',
                key: 'bg-[#121214] text-zinc-100 hover:bg-zinc-800',
                accent: 'bg-white text-black',
                fnKey: 'bg-zinc-900 text-zinc-300'
            }
        };

        let activeSandboxThemeKey = 'expressive';

        function renderSandboxKeyboard() {
            const surface = document.getElementById('sandboxKeyboardSurface');
            const container = document.getElementById('kbRowsContainer');
            const t = sandboxThemes[activeSandboxThemeKey];

            surface.className = `rounded-3xl p-2.5 transition-all duration-300 border ${t.surface}`;

            const rows = [
                ['q','w','e','r','t','y','u','i','o','p'],
                ['a','s','d','f','g','h','j','k','l'],
                ['SHIFT','z','x','c','v','b','n','m','BACK']
            ];

            let html = '';
            rows.forEach((row, rIdx) => {
                const pad = rIdx === 1 ? 'px-3' : '';
                html += `<div class="flex gap-1 justify-center ${pad}">`;
                row.forEach(k => {
                    if (k === 'SHIFT') {
                        html += `<button type="button" data-key="SHIFT" class="kb-key flex-[1.4] py-2.5 rounded-xl font-bold ${isShiftOn ? t.accent : t.fnKey}">⇧</button>`;
                    } else if (k === 'BACK') {
                        html += `<button type="button" data-key="BACK" class="kb-key flex-[1.4] py-2.5 rounded-xl font-bold ${t.fnKey}">⌫</button>`;
                    } else {
                        const display = isShiftOn ? k.toUpperCase() : k;
                        html += `<button type="button" data-key="${display}" class="kb-key flex-1 py-2.5 rounded-xl ${t.key}">${display}</button>`;
                    }
                });
                html += `</div>`;
            });

            // Bottom Spacebar Row
            html += `
                <div class="flex gap-1.5 justify-center pt-0.5">
                    <button type="button" data-key="EMOJI" class="kb-key flex-[1.5] py-2.5 rounded-xl font-bold ${t.fnKey}">😊</button>
                    <button type="button" data-key="SPACE" class="kb-key flex-[5] py-2.5 rounded-xl text-[11px] font-medium ${t.key}">GenZ · English</button>
                    <button type="button" data-key="ENTER" class="kb-key flex-[1.8] py-2.5 rounded-xl font-bold ${t.accent}">↵</button>
                </div>
            `;

            container.innerHTML = html;

            // Bind clicks on generated keys
            container.querySelectorAll('[data-key]').forEach(btn => {
                btn.addEventListener('click', () => handleSandboxKey(btn.getAttribute('data-key')));
            });
        }

        function handleSandboxKey(key) {
            if (key === 'SHIFT') {
                isShiftOn = !isShiftOn;
                renderSandboxKeyboard();
                return;
            }
            if (key === 'BACK') {
                // Properly handle surrogate pairs (emojis) when deleting
                const chars = Array.from(sandboxText);
                chars.pop();
                sandboxText = chars.join('');
            } else if (key === 'SPACE') {
                sandboxText += ' ';
            } else if (key === 'ENTER') {
                sandboxText += ' ⚡ ';
            } else if (key === 'EMOJI') {
                const emojis = ['🔥', '✨', '💀', '💯', '🚀', '💜'];
                sandboxText += emojis[Math.floor(Math.random() * emojis.length)];
            } else {
                sandboxText += key;
                if (isShiftOn) {
                    isShiftOn = false;
                    renderSandboxKeyboard();
                }
            }
            updateSandboxDisplay();
        }

        function updateSandboxDisplay() {
            const out = document.getElementById('sandboxOutput');
            const count = document.getElementById('sandboxCharCount');
            out.innerHTML = `${escapeHtml(sandboxText)}<span class="inline-block w-0.5 h-4 bg-violet-400 align-middle ml-0.5 animate-pulse"></span>`;
            count.textContent = `${Array.from(sandboxText).length} chars`;

            // Dynamic Smart Emoji Suggestion matching last typed word
            const lastWord = sandboxText.trim().split(/\s+/).pop()?.toLowerCase() || '';
            const bar = document.getElementById('suggestionBar');
            const suggestions = [];
            if (emojiTriggers[lastWord]) {
                suggestions.push(emojiTriggers[lastWord] + ' ');
            }
            ['vibes ✨ ', 'fire 🔥 ', 'lol 😂 ', 'no cap 🧢 ', 'goat 🐐 '].forEach(s => {
                if (!suggestions.includes(s)) suggestions.push(s);
            });

            bar.innerHTML = suggestions.slice(0, 4).map((chip, idx) => `
                <button type="button" class="suggestion-chip shrink-0 px-2.5 py-1 rounded-full text-[11px] font-semibold cursor-pointer transition ${idx === 0 && emojiTriggers[lastWord] ? 'bg-lime-300 text-slate-950 font-bold' : 'bg-white/10 text-zinc-200 hover:bg-white/20'}" data-insert="${escapeHtml(chip)}">
                    ${escapeHtml(chip.trim())}
                </button>
            `).join('');

            bar.querySelectorAll('.suggestion-chip').forEach(btn => {
                btn.addEventListener('click', () => {
                    const insertVal = btn.getAttribute('data-insert');
                    if (emojiTriggers[lastWord] && insertVal.startsWith(emojiTriggers[lastWord])) {
                        // Replace last trigger word with emoji-enhanced chip
                        const words = sandboxText.trimEnd().split(' ');
                        words.pop();
                        sandboxText = (words.length ? words.join(' ') + ' ' : '') + insertVal;
                    } else {
                        sandboxText += (sandboxText.endsWith(' ') || !sandboxText ? '' : ' ') + insertVal;
                    }
                    updateSandboxDisplay();
                });
            });
        }

        /* =========================================================
           3. STACKED COLORFUL THEME CARDS (10 Anime + 9 Core Styles)
           ========================================================= */
        const animeThemesData = [
            { name: 'Violet Storm', desc: 'Violet lightning in the dark · Near-black keys, luminous purple glow.', bg: '#7c3aed', text: '#ffffff', contrast: 'WCAG 14.1:1', swatches: ['#0b0914', '#8b5cf6', '#e9d5ff'] },
            { name: 'Ink Demon', desc: 'Ink demon on warm washi paper · Paper keys with ink-brown accent.', bg: '#f5efe6', text: '#1c1917', contrast: 'WCAG 15.2:1', swatches: ['#f5efe6', '#573b26', '#1c1917'] },
            { name: 'Sage of the Leaf', desc: 'White-haired sage in leaf shadow · Bone keys with ember orange accent.', bg: '#d9f99d', text: '#141414', contrast: 'WCAG 13.8:1', swatches: ['#f2efe9', '#ea580c', '#1f2937'] },
            { name: 'Crimson Split', desc: 'Split face over alarm red · Dark keys with hard crimson accent.', bg: '#fda4af', text: '#18181b', contrast: 'WCAG 13.5:1', swatches: ['#110a0c', '#e11d48', '#ffe4e6'] },
            { name: 'Flame Dance', desc: 'Blade and fire on cream · Pale keys with blazing flame gold.', bg: '#fef08a', text: '#18181b', contrast: 'WCAG 14.0:1', swatches: ['#faf5e8', '#d97706', '#292524'] },
            { name: 'Straw Hat Sky', desc: 'Straw hat against summer sky · Bright keys with brick red accent.', bg: '#7dd3fc', text: '#0f172a', contrast: 'WCAG 13.2:1', swatches: ['#f0f9ff', '#dc2626', '#0c4a6e'] },
            { name: 'Two Halves', desc: 'Warm orange against cool teal · Dark keys with vibrant orange accent.', bg: '#99f6e4', text: '#0f172a', contrast: 'WCAG 13.6:1', swatches: ['#0d181a', '#f97316', '#2dd4bf'] },
            { name: 'Never Give Up', desc: 'Grey manga page, heavy ink · Paper keys with sharp black accent.', bg: '#e4e4e7', text: '#09090b', contrast: 'WCAG 16.0:1', swatches: ['#f4f4f5', '#18181b', '#71717a'] },
            { name: 'Ego', desc: 'Newsprint collage aesthetic · Paper keys with crisp slate accent.', bg: '#c4b5fd', text: '#1e1b4b', contrast: 'WCAG 13.9:1', swatches: ['#f8fafc', '#475569', '#0f172a'] },
            { name: 'Red Rose', desc: 'Rain, crows, one red rose · Monochrome keys with a single red accent.', bg: '#fecdd3', text: '#18181b', contrast: 'WCAG 14.7:1', swatches: ['#121212', '#e11d48', '#f4f4f5'] }
        ];

        const coreStylesData = [
            { name: 'Material 3 Expressive', desc: 'Signature GenZ brand violet with springy key feedback & dynamic pill keys.', bg: '#c4b5fd', text: '#0f172a', contrast: 'Default Style', swatches: ['#181625', '#8b5cf6', '#ddd6fe'] },
            { name: 'Material You', desc: 'Automatically pulls tonal palettes straight from your Android wallpaper.', bg: '#d9f99d', text: '#0f172a', contrast: 'Dynamic Color', swatches: ['#1a1c19', '#a3e635', '#ecfccb'] },
            { name: 'Liquid Glass', desc: 'Translucent glass keys floating smoothly over blurred custom backgrounds.', bg: '#7dd3fc', text: '#0f172a', contrast: 'Glassmorphism', swatches: ['#0c192c', '#38bdf8', '#ffffff'] },
            { name: 'Neon', desc: 'High-contrast cyber glow edges designed for late-night typing.', bg: '#f0abfc', text: '#0f172a', contrast: 'Cyber Glow', swatches: ['#05050a', '#d946ef', '#22d3ee'] },
            { name: 'Nothing', desc: 'Ultra-clean monochrome dot-matrix minimalism inspired by Nothing OS.', bg: '#ffffff', text: '#09090b', contrast: 'Minimalist', swatches: ['#09090b', '#ef4444', '#ffffff'] },
            { name: 'Samsung One UI', desc: 'Familiar ergonomic spacing & clean One UI key geometry.', bg: '#bae6fd', text: '#0f172a', contrast: 'Ergonomic', swatches: ['#121417', '#3b82f6', '#e2e8f0'] },
            { name: 'Neumorphism', desc: 'Soft tactile extruded keys with subtle dual light/dark shadows.', bg: '#e2e8f0', text: '#0f172a', contrast: 'Soft 3D', swatches: ['#e2e8f0', '#94a3b8', '#ffffff'] },
            { name: 'Minecraft', desc: 'Blocky pixel-inspired geometry with playful tactile key pops.', bg: '#86efac', text: '#052e16', contrast: 'Pixel Art', swatches: ['#3f2e21', '#22c55e', '#a16207'] },
            { name: 'Classic', desc: 'Timeless clean Android keyboard layout built for pure typing speed.', bg: '#fde68a', text: '#1c1917', contrast: 'Speed Focused', swatches: ['#1f2937', '#6366f1', '#f9fafb'] }
        ];

        function renderColorfulStack(items) {
            const stack = document.getElementById('colorfulCardStack');
            stack.innerHTML = items.map((item, idx) => `
                <button type="button" data-stack-idx="${idx}"
                        class="theme-stack-card w-full text-left px-6 py-5 rounded-[1.5rem] flex items-center justify-between gap-4 cursor-pointer"
                        style="background:${item.bg}; color:${item.text};">
                    <div>
                        <div class="text-lg sm:text-xl font-black tracking-tight">${escapeHtml(item.name)}</div>
                        <div class="text-xs opacity-75 font-medium mt-0.5 line-clamp-1">${escapeHtml(item.desc)}</div>
                    </div>
                    <span class="shrink-0 px-3 py-1 rounded-full text-[11px] font-bold bg-black/10">Preview</span>
                </button>
            `).join('');

            stack.querySelectorAll('[data-stack-idx]').forEach(btn => {
                btn.addEventListener('click', () => {
                    const item = items[Number(btn.getAttribute('data-stack-idx'))];
                    updateSelectedThemeDetail(item);
                });
            });

            updateSelectedThemeDetail(items[0]);
        }

        function updateSelectedThemeDetail(item) {
            document.getElementById('detailThemeName').textContent = item.name;
            document.getElementById('detailThemeContrast').textContent = item.contrast;
            document.getElementById('detailThemeDesc').textContent = item.desc;
            document.getElementById('detailThemeSwatches').innerHTML = item.swatches.map(hex =>
                `<span class="w-6 h-6 rounded-full border border-white/25 shadow-sm" style="background:${hex}" title="${hex}"></span>`
            ).join('');
        }

        /* =========================================================
           4. KINETIC FOCUS SECTION & LIGHT MODE STYLE SWITCHER
           ========================================================= */
        const kineticData = [
            { icon: '🛡️', badge: '0 bytes uploaded', sub: 'Keystrokes stay inside your keyboard process via Android InputConnection. No analytics, no ads, and android:allowBackup="false".' },
            { icon: '🌍', badge: '138 built-in layouts', sub: 'Type seamlessly in English, Hindi, Marathi, Bengali, Tamil, Telugu, Urdu, Arabic, Japanese, Korean Hangul, CJK, and dozens more.' },
            { icon: '📦', badge: 'MIT · Reproducible', sub: 'Prepared for official F-Droid inclusion with zero proprietary Google ML Kit blobs, JDK 17 reproducible builds, and transparent PRIVACY.md.' },
            { icon: '⚡', badge: 'Rhino JS Engine', sub: 'Customize panels, rearrange keys in the built-in Layout Editor, or hook into keyboard events using JavaScript plugins.' }
        ];
        let kineticIndex = 0;

        function setKineticFocus(idx) {
            kineticIndex = idx;
            const d = kineticData[idx];
            document.getElementById('kineticBadgeIcon').textContent = d.icon;
            document.getElementById('kineticBadgeText').textContent = d.badge;
            document.getElementById('kineticSubtext').textContent = d.sub;

            document.querySelectorAll('.kinetic-item').forEach((el, i) => {
                if (i === idx) {
                    el.className = 'kinetic-item block mx-auto text-3xl sm:text-5xl md:text-6xl font-black tracking-tight transition-all duration-300 cursor-pointer text-gradient-kinetic scale-105';
                } else {
                    el.className = 'kinetic-item block mx-auto text-3xl sm:text-5xl md:text-6xl font-black tracking-tight transition-all duration-300 cursor-pointer text-zinc-700 hover:text-zinc-500';
                }
            });
        }

        const lightModes = [
            {
                title: 'Material 3 Expressive',
                desc: 'Adapts dynamically to your Android wallpaper colours with Material You, or rocks the signature GenZ brand violet. Tune keyboard height, corner radius, haptics, and key shadows down to the pixel.',
                bullets: ['Auto / Light / Dark / AMOLED', 'One-Handed Mode', 'Custom Photo Background'],
                gradient: 'from-indigo-950 via-violet-900 to-fuchsia-900',
                tag: '9 Built-in Design Systems',
                cards: [
                    { t: 'Liquid Glass', s: 'Blur & dim sliders' },
                    { t: 'Nothing OS', s: 'Minimal dot matrix' },
                    { t: 'Minecraft', s: 'Blocky pixel vibe' }
                ]
            },
            {
                title: 'Anime Artwork Engine',
                desc: 'Ten curated anime themes built as real JSON skin definitions with bundled illustrations. Dominant vivid hues are sampled automatically and verified for WCAG 13:1 body readability.',
                bullets: ['10 Bundled Artworks', 'WCAG 13:1 Contrast', '2048px Background Cache'],
                gradient: 'from-rose-950 via-purple-950 to-slate-950',
                tag: 'app/src/main/assets/anime',
                cards: [
                    { t: 'Violet Storm', s: 'Purple lightning' },
                    { t: 'Ink Demon', s: 'Washi paper ink' },
                    { t: 'Crimson Split', s: 'Hard crimson dark' }
                ]
            },
            {
                title: 'Hardened Local Privacy',
                desc: 'Zero keystroke logging, zero telemetry, zero ads. Password fields run in reduced mode with no learning, clipboard history stays app-private, and AI proofreading is 100% optional with your own API key.',
                bullets: ['No Google ML Kit', 'allowBackup="false"', 'Offline Dictionaries'],
                gradient: 'from-emerald-950 via-teal-900 to-slate-950',
                tag: 'PRIVACY.md Audited',
                cards: [
                    { t: 'Zero Tracking', s: 'No analytics SDKs' },
                    { t: 'Local Storage', s: 'SharedPreferences' },
                    { t: 'Bring Your Key', s: 'Gemini / Claude / Groq' }
                ]
            },
            {
                title: 'Rhino JS Plugin Engine',
                desc: 'Go beyond ordinary keyboards with a full JavaScript plugin engine powered by Mozilla Rhino plus an integrated visual layout editor for custom keys, panels, and shortcuts.',
                bullets: ['Custom Panels', 'Layout Editor', 'Text Shortcuts'],
                gradient: 'from-sky-950 via-indigo-950 to-zinc-950',
                tag: 'PLUGINS.md Powered',
                cards: [
                    { t: 'Custom Keys', s: 'Scriptable triggers' },
                    { t: '4 Emoji Sets', s: 'Twemoji & OpenMoji' },
                    { t: 'Swipe Glide', s: 'Fast gesture typing' }
                ]
            }
        ];

        function setLightStyleMode(idx) {
            const m = lightModes[idx];
            document.getElementById('lightStyleTitle').textContent = m.title;
            document.getElementById('lightStyleDesc').textContent = m.desc;
            document.getElementById('lightStyleBullets').innerHTML = m.bullets.map(b =>
                `<span class="px-3 py-1.5 rounded-xl bg-slate-100 text-slate-800 text-xs font-bold">${escapeHtml(b)}</span>`
            ).join('');

            const visual = document.getElementById('lightStyleVisual');
            visual.className = `rounded-[2rem] p-6 sm:p-8 min-h-[290px] sm:min-h-[330px] flex flex-col justify-between transition-all duration-500 bg-gradient-to-br ${m.gradient} text-white shadow-xl relative overflow-hidden`;
            document.getElementById('lightVisualTag').textContent = m.tag;
            document.getElementById('lightVisualContent').innerHTML = m.cards.map(c => `
                <div class="rounded-2xl bg-white/10 backdrop-blur-md p-3.5 border border-white/15">
                    <div class="text-xs font-bold">${escapeHtml(c.t)}</div>
                    <div class="text-[11px] text-white/70 mt-1">${escapeHtml(c.s)}</div>
                </div>
            `).join('');

            document.querySelectorAll('.style-mode-btn').forEach((btn, i) => {
                if (i === idx) {
                    btn.className = 'style-mode-btn w-12 h-12 rounded-full bg-lime-300 text-slate-950 flex items-center justify-center text-xl shadow-md transition-transform hover:scale-110 cursor-pointer ring-4 ring-lime-200';
                } else {
                    btn.className = 'style-mode-btn w-12 h-12 rounded-full bg-slate-100 text-slate-700 flex items-center justify-center text-xl transition-transform hover:scale-110 cursor-pointer';
                }
            });
        }

        /* =========================================================
           5. INSTALLER MODAL CONTROLS
           ========================================================= */
        function openInstallerModal() {
            const modal = document.getElementById('installerModal');
            modal.classList.remove('hidden');
            modal.classList.add('flex');
            document.body.style.overflow = 'hidden';
        }

        function closeInstallerModal() {
            const modal = document.getElementById('installerModal');
            modal.classList.add('hidden');
            modal.classList.remove('flex');
            document.body.style.overflow = '';
        }

        /* =========================================================
           WebGL-ГАРД: без WebGL страница остаётся целой и без анимаций
           ========================================================= */
        const REDUCED_MOTION = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

        function webglAvailable() {
            try {
                const c = document.createElement('canvas');
                return !!(window.WebGLRenderingContext && (c.getContext('webgl') || c.getContext('experimental-webgl')));
            } catch (e) {
                return false;
            }
        }

        /** Если WebGL недоступен — показываем статичную подпись вместо пустого прямоугольника. */
        function noWebglNotice(container, label) {
            if (!container) return;
            container.textContent = '';
            const box = document.createElement('div');
            box.className = 'w-full h-full flex items-center justify-center text-center text-xs text-zinc-400 px-4';
            box.textContent = label || '3D preview is unavailable in this browser. Everything else on the page still works.';
            container.appendChild(box);
        }

        /* =========================================================
           6. THREE.JS 3D SCENES (Hero Floating Orbs + Health Core)
           ========================================================= */
        function initHeroThreeScene() {
            const container = document.getElementById('heroThreeContainer');
            if (!container) return;
            if (typeof THREE === 'undefined' || !webglAvailable()) {
                noWebglNotice(container);
                return;
            }

            const scene = new THREE.Scene();
            const camera = new THREE.PerspectiveCamera(45, container.clientWidth / container.clientHeight, 0.1, 100);
            camera.position.z = 11;

            const renderer = new THREE.WebGLRenderer({ alpha: true, antialias: true, powerPreference: 'low-power' });
            // На телефоне плотность пикселей ограничиваем: 2 — уже предел для плавности
            renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
            renderer.setSize(container.clientWidth, container.clientHeight);
            container.appendChild(renderer.domElement);

            // Soft Studio Pastel Lighting
            const ambient = new THREE.AmbientLight(0xffffff, 0.9);
            scene.add(ambient);

            const dirLight1 = new THREE.DirectionalLight(0xc4b5fd, 1.4);
            dirLight1.position.set(6, 8, 6);
            scene.add(dirLight1);

            const dirLight2 = new THREE.DirectionalLight(0x7dd3fc, 1.1);
            dirLight2.position.set(-7, -4, 5);
            scene.add(dirLight2);

            // Create Floating 3D Pastel Blobs & Glossy 3D Keycaps (Matching 0:00 reference)
            const shapes = [];
            const matSpecs = [
                { color: 0xa78bfa, roughness: 0.18, metalness: 0.15 },
                { color: 0x7dd3fc, roughness: 0.15, metalness: 0.2 },
                { color: 0xf0abfc, roughness: 0.2, metalness: 0.15 },
                { color: 0xffffff, roughness: 0.12, metalness: 0.1 }
            ];

            const positions = [
                [-5.2, 2.3, -1.5],
                [5.4, 2.0, -1.2],
                [-4.6, -2.0, 0.5],
                [4.8, -1.8, 0.4],
                [0.2, 3.2, -3.0],
                [-2.4, 2.6, -2.2],
                [2.8, 2.5, -2.4]
            ];

            positions.forEach((pos, i) => {
                const spec = matSpecs[i % matSpecs.length];
                const mat = new THREE.MeshStandardMaterial({
                    color: spec.color,
                    roughness: spec.roughness,
                    metalness: spec.metalness,
                    transparent: true,
                    opacity: 0.85
                });

                let geo;
                if (i % 3 === 0) {
                    // Glossy 3D Keycap-like rounded cube / bevel feel
                    geo = new THREE.BoxGeometry(1.1, 1.1, 0.55);
                } else if (i % 3 === 1) {
                    // Smooth 3D Pastel Orb
                    geo = new THREE.SphereGeometry(0.75, 32, 32);
                } else {
                    // 3D Torus Ring
                    geo = new THREE.TorusGeometry(0.65, 0.22, 20, 48);
                }

                const mesh = new THREE.Mesh(geo, mat);
                mesh.position.set(pos[0], pos[1], pos[2]);
                mesh.userData = {
                    baseY: pos[1],
                    speed: 0.5 + (i * 0.12),
                    rotSpeedX: 0.004 + (i * 0.001),
                    rotSpeedY: 0.006 + (i * 0.001)
                };
                scene.add(mesh);
                shapes.push(mesh);
            });

            let pointerX = 0, pointerY = 0;
            window.addEventListener('mousemove', (e) => {
                pointerX = (e.clientX / window.innerWidth - 0.5) * 1.4;
                pointerY = (e.clientY / window.innerHeight - 0.5) * 1.0;
            });

            function resizeHero() {
                if (!container.clientWidth || !container.clientHeight) return;
                camera.aspect = container.clientWidth / container.clientHeight;
                camera.updateProjectionMatrix();
                renderer.setSize(container.clientWidth, container.clientHeight);
            }
            window.addEventListener('resize', resizeHero);

            const clock = new THREE.Clock();
            let heroFrames = 0;
            function animateHero() {
                requestAnimationFrame(animateHero);
                if (document.hidden) return;              // вкладка не видна — кадры не считаем
                if (REDUCED_MOTION && heroFrames > 1) return;   // reduced-motion: один кадр и стоп
                heroFrames++;
                const t = clock.getElapsedTime();

                camera.position.x += (pointerX - camera.position.x) * 0.04;
                camera.position.y += (-pointerY - camera.position.y) * 0.04;
                camera.lookAt(0, 0, 0);

                shapes.forEach((m, idx) => {
                    m.position.y = m.userData.baseY + Math.sin(t * m.userData.speed + idx) * 0.35;
                    m.rotation.x += m.userData.rotSpeedX;
                    m.rotation.y += m.userData.rotSpeedY;
                });

                renderer.render(scene, camera);
            }
            animateHero();
        }

        function initHealthOrbThreeScene() {
            const container = document.getElementById('healthOrbThreeContainer');
            if (!container) return;
            if (typeof THREE === 'undefined' || !webglAvailable()) {
                noWebglNotice(container);
                return;
            }

            const scene = new THREE.Scene();
            const camera = new THREE.PerspectiveCamera(45, container.clientWidth / container.clientHeight, 0.1, 100);
            camera.position.z = 5.4;

            const renderer = new THREE.WebGLRenderer({ alpha: true, antialias: true, powerPreference: 'low-power' });
            // На телефоне плотность пикселей ограничиваем: 2 — уже предел для плавности
            renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
            renderer.setSize(container.clientWidth, container.clientHeight);
            container.appendChild(renderer.domElement);

            // Glowing Studio Lights
            scene.add(new THREE.AmbientLight(0xffffff, 0.55));
            const pLight1 = new THREE.PointLight(0x8b5cf6, 2.8, 20);
            pLight1.position.set(4, 3, 4);
            scene.add(pLight1);

            const pLight2 = new THREE.PointLight(0x38bdf8, 2.5, 20);
            pLight2.position.set(-4, -3, 4);
            scene.add(pLight2);

            const group = new THREE.Group();
            scene.add(group);

            // Faceted Core Icosahedron
            const coreGeo = new THREE.IcosahedronGeometry(1.35, 1);
            const coreMat = new THREE.MeshStandardMaterial({
                color: 0x8b5cf6,
                emissive: 0x3b0764,
                roughness: 0.2,
                metalness: 0.65,
                flatShading: true
            });
            const coreMesh = new THREE.Mesh(coreGeo, coreMat);
            group.add(coreMesh);

            // Wireframe Energy Shell
            const wireGeo = new THREE.IcosahedronGeometry(1.52, 1);
            const wireMat = new THREE.MeshBasicMaterial({
                color: 0x7dd3fc,
                wireframe: true,
                transparent: true,
                opacity: 0.35
            });
            group.add(new THREE.Mesh(wireGeo, wireMat));

            // Orbital Ring 1 (Emerald Health Ring)
            const ring1 = new THREE.Mesh(
                new THREE.TorusGeometry(2.05, 0.045, 16, 80),
                new THREE.MeshStandardMaterial({ color: 0x86efac, emissive: 0x10b981, roughness: 0.2 })
            );
            ring1.rotation.x = Math.PI / 2.6;
            group.add(ring1);

            // Orbital Ring 2 (Lavender Ring)
            const ring2 = new THREE.Mesh(
                new THREE.TorusGeometry(2.35, 0.03, 16, 80),
                new THREE.MeshStandardMaterial({ color: 0xc4b5fd, emissive: 0x7c3aed, roughness: 0.25 })
            );
            ring2.rotation.x = -Math.PI / 3;
            ring2.rotation.y = Math.PI / 5;
            group.add(ring2);

            // Interactive Drag-to-Rotate (Mouse & Touch)
            let isDragging = false;
            let prevX = 0, prevY = 0;

            const startDrag = (x, y) => { isDragging = true; prevX = x; prevY = y; };
            const moveDrag = (x, y) => {
                if (!isDragging) return;
                const dx = x - prevX;
                const dy = y - prevY;
                group.rotation.y += dx * 0.01;
                group.rotation.x += dy * 0.01;
                prevX = x;
                prevY = y;
            };
            const endDrag = () => { isDragging = false; };

            container.addEventListener('mousedown', e => startDrag(e.clientX, e.clientY));
            window.addEventListener('mousemove', e => moveDrag(e.clientX, e.clientY));
            window.addEventListener('mouseup', endDrag);

            container.addEventListener('touchstart', e => {
                if (e.touches[0]) startDrag(e.touches[0].clientX, e.touches[0].clientY);
            }, { passive: true });
            container.addEventListener('touchmove', e => {
                if (e.touches[0]) moveDrag(e.touches[0].clientX, e.touches[0].clientY);
            }, { passive: true });
            container.addEventListener('touchend', endDrag);

            window.addEventListener('resize', () => {
                if (!container.clientWidth || !container.clientHeight) return;
                camera.aspect = container.clientWidth / container.clientHeight;
                camera.updateProjectionMatrix();
                renderer.setSize(container.clientWidth, container.clientHeight);
            });

            function animateOrb() {
                requestAnimationFrame(animateOrb);
                if (document.hidden) return;
                if (REDUCED_MOTION) return;
                if (!isDragging) {
                    group.rotation.y += 0.006;
                    group.rotation.x += 0.002;
                }
                ring1.rotation.z += 0.01;
                ring2.rotation.z -= 0.008;
                renderer.render(scene, camera);
            }
            animateOrb();
        }

        /* =========================================================
           7. 3D PHONE TILT EFFECT & SCROLL REVEAL OBSERVER
           ========================================================= */
        function initPhoneTilt() {
            const stage = document.getElementById('phoneTiltStage');
            const phone = document.getElementById('interactivePhone3D');
            if (!stage || !phone) return;

            stage.addEventListener('mousemove', (e) => {
                const rect = stage.getBoundingClientRect();
                const x = (e.clientX - rect.left) / rect.width - 0.5;
                const y = (e.clientY - rect.top) / rect.height - 0.5;
                phone.style.transform = `rotateY(${x * 16}deg) rotateX(${-y * 12}deg)`;
            });

            stage.addEventListener('mouseleave', () => {
                phone.style.transform = 'rotateY(0deg) rotateX(0deg)';
            });
        }

        function initScrollReveal() {
            const observer = new IntersectionObserver((entries) => {
                entries.forEach(entry => {
                    if (entry.isIntersecting) {
                        entry.target.classList.add('visible');
                    }
                });
            }, { threshold: 0.1 });

            document.querySelectorAll('.reveal-up').forEach(el => observer.observe(el));
        }

        /* =========================================================
           WINDOW ONLOAD BOOTSTRAP (Required for Three.js & Live Sync)
           ========================================================= */
        window.onload = function () {
            // 1. Start Three.js interactive 3D canvases
            initHeroThreeScene();
            initHealthOrbThreeScene();

            // 2. Initialize Interactive Sandbox Keyboard
            renderSandboxKeyboard();
            updateSandboxDisplay();
            initPhoneTilt();
            initScrollReveal();

            // Sandbox Theme Switcher Buttons
            document.querySelectorAll('.sandbox-theme-btn').forEach(btn => {
                btn.addEventListener('click', () => {
                    activeSandboxThemeKey = btn.getAttribute('data-sandbox-theme');
                    document.querySelectorAll('.sandbox-theme-btn').forEach(b => {
                        b.className = 'sandbox-theme-btn px-4 py-2 rounded-full text-xs font-bold bg-white/10 hover:bg-white/15 text-zinc-200 transition cursor-pointer';
                    });
                    btn.className = 'sandbox-theme-btn px-4 py-2 rounded-full text-xs font-bold bg-violet-500 text-white shadow-lg shadow-violet-500/30 transition cursor-pointer';
                    renderSandboxKeyboard();
                });
            });

            document.getElementById('clearSandboxBtn').addEventListener('click', () => {
                sandboxText = '';
                updateSandboxDisplay();
            });

            // 3. Initialize Colorful Theme Stack (10 Anime Themes default)
            renderColorfulStack(animeThemesData);
            const tabAnime = document.getElementById('tabAnimeThemes');
            const tabCore = document.getElementById('tabCoreStyles');
            tabAnime.addEventListener('click', () => {
                tabAnime.className = 'px-5 py-2.5 rounded-full text-xs sm:text-sm font-bold bg-violet-500 text-white transition cursor-pointer';
                tabCore.className = 'px-5 py-2.5 rounded-full text-xs sm:text-sm font-bold text-zinc-400 hover:text-white transition cursor-pointer';
                renderColorfulStack(animeThemesData);
            });
            tabCore.addEventListener('click', () => {
                tabCore.className = 'px-5 py-2.5 rounded-full text-xs sm:text-sm font-bold bg-violet-500 text-white transition cursor-pointer';
                tabAnime.className = 'px-5 py-2.5 rounded-full text-xs sm:text-sm font-bold text-zinc-400 hover:text-white transition cursor-pointer';
                renderColorfulStack(coreStylesData);
            });

            // 4. Kinetic Focus Click & Auto-Cycle
            document.querySelectorAll('.kinetic-item').forEach(btn => {
                btn.addEventListener('click', () => setKineticFocus(Number(btn.getAttribute('data-kinetic-idx'))));
            });
            setInterval(() => {
                setKineticFocus((kineticIndex + 1) % kineticData.length);
            }, 4200);

            // 5. Light Mode Style Switcher
            document.querySelectorAll('.style-mode-btn').forEach(btn => {
                btn.addEventListener('click', () => setLightStyleMode(Number(btn.getAttribute('data-style-mode'))));
            });

            // 6. Release Deck Navigation
            document.getElementById('prevReleaseBtn').addEventListener('click', () => {
                if (!liveReleases.length) return;
                currentReleaseIndex = (currentReleaseIndex - 1 + liveReleases.length) % liveReleases.length;
                updateReleaseUI();
            });
            document.getElementById('nextReleaseBtn').addEventListener('click', () => {
                if (!liveReleases.length) return;
                currentReleaseIndex = (currentReleaseIndex + 1) % liveReleases.length;
                updateReleaseUI();
            });

            // 7. Installer Modal & Refresh Actions
            document.getElementById('refreshAllBtn').addEventListener('click', () => fetchLiveRepoHealth(true));
            document.getElementById('modalCopyApkUrlBtn').addEventListener('click', () => {
                copyText(latestApkUrl, 'Direct APK link copied!');
            });
            document.getElementById('installerModal').addEventListener('click', (e) => {
                if (e.target.id === 'installerModal') closeInstallerModal();
            });

            // 8. Fetch Live Repo Health & Releases immediately + auto-refresh every 90s
            fetchLiveRepoHealth(false);
            setInterval(() => fetchLiveRepoHealth(false), 90000);
        };
    