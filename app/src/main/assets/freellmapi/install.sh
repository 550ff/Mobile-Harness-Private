#!/usr/bin/env bash
set -Eeuo pipefail

UPSTREAM_REPO="tashfeenahmed/FreeLLMAPI"
UPSTREAM_GIT="https://github.com/${UPSTREAM_REPO}.git"
PINNED_COMMIT="ca0a2741bad71fe6ca8b4f0e09ae6b918937d2fe"
TARBALL_URL="https://codeload.github.com/${UPSTREAM_REPO}/tar.gz/${PINNED_COMMIT}"
ROOT="/workspace/freellmapi"
STAGE="/workspace/.freellmapi-installing"
ARCHIVE="/workspace/.freellmapi-src.tar.gz"
NPM_CACHE_DIR="/workspace/.npm-cache"

if [ ! -d "$ROOT" ] && [ -d /workspace/freellmapi.previous ]; then
    mv /workspace/freellmapi.previous "$ROOT"
fi

# Skip rebuilding when the exact pinned commit is already complete.
if [ -f "$ROOT/.mobile-harness-version" ] &&
   [ "$(cat "$ROOT/.mobile-harness-version")" = "$PINNED_COMMIT" ] &&
   [ -s "$ROOT/server/dist/index.js" ] &&
   [ -s "$ROOT/client/dist/index.html" ]; then
    echo "[MH] Already installed (${PINNED_COMMIT:0:7})"
    exit 0
fi

retry() {
    local attempt=1
    local max_attempts=3
    until "$@"; do
        if [ "$attempt" -ge "$max_attempts" ]; then
            echo "[MH] ERROR: Failed after $attempt attempts: $*" >&2
            return 1
        fi
        echo "[MH] Retrying ($((attempt + 1))/$max_attempts)..."
        sleep $((attempt * 2))
        attempt=$((attempt + 1))
    done
}

# Check free storage (require at least 500 MB free before starting).
AVAIL_KB="$(df -Pk /workspace 2>/dev/null | awk 'NR==2{print $4}' || echo 0)"
if [ "${AVAIL_KB:-0}" -gt 0 ] && [ "$AVAIL_KB" -lt 512000 ]; then
    echo "[MH] ERROR: Low storage (${AVAIL_KB} KB free; need 500 MB+)" >&2
    exit 1
fi

echo "[MH] Checking Node.js..."
NODE_BIN="$(command -v node || true)"
if [ -z "$NODE_BIN" ] && [ -x /usr/local/bin/node ]; then
    NODE_BIN=/usr/local/bin/node
    export PATH="/usr/local/bin:$PATH"
fi
if [ -z "$NODE_BIN" ]; then
    echo "[MH] ERROR: Node.js not found in runtime" >&2
    exit 1
fi
echo "[MH] Node $("$NODE_BIN" -v)"
if ! "$NODE_BIN" -e "if (Number(process.versions.node.split('.')[0]) < 22) { console.error('Need Node 22+, got ' + process.version); process.exit(1); } require('node:sqlite').DatabaseSync;"; then
    echo "[MH] ERROR: Node 22+ with node:sqlite is required" >&2
    exit 1
fi

download_tarball() {
    rm -f "$ARCHIVE"
    if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 3 --retry-delay 2 --connect-timeout 15 \
            --speed-limit 8192 --speed-time 30 \
            -o "$ARCHIVE" "$TARBALL_URL"
    elif command -v wget >/dev/null 2>&1; then
        wget -q --tries=3 --timeout=30 -O "$ARCHIVE" "$TARBALL_URL"
    else
        return 127
    fi
}

fetch_source() {
    rm -rf "$STAGE"
    mkdir -p "$STAGE"
    echo "[MH] Downloading FreeLLMAPI source..."
    if retry download_tarball; then
        echo "[MH] Extracting source archive..."
        tar -xzf "$ARCHIVE" --strip-components=1 -C "$STAGE"
        rm -f "$ARCHIVE"
        return 0
    fi
    echo "[MH] Fallback: shallow Git fetch..."
    rm -rf "$STAGE" "$ARCHIVE"
    git clone --filter=blob:none --no-checkout "$UPSTREAM_GIT" "$STAGE"
    git -C "$STAGE" fetch --depth=1 origin "$PINNED_COMMIT"
    git -C "$STAGE" checkout --detach FETCH_HEAD
}

fetch_source

echo "[MH] Pruning desktop/electron and patching SQLite..."
cd "$STAGE"
# Remove desktop (Electron + native better-sqlite3), docs, and docker BEFORE npm install!
rm -rf .git desktop docs docker .github

"$NODE_BIN" <<'NODE'
const fs = require('node:fs');

// 1. Patch SQLite driver selector so Linux PRoot uses Node's built-in node:sqlite.
const dbPath = 'server/src/db/index.ts';
const source = fs.readFileSync(dbPath, 'utf8');
const patterns = [
    ["return platform === 'android' ? nodeSqliteFactory : betterSqliteFactory;",
     "return process.env.FREEAPI_USE_NODE_SQLITE === '1' || platform === 'android' ? nodeSqliteFactory : betterSqliteFactory;"],
    ["if (platform === 'android') return nodeSqliteFactory;",
     "if (process.env.FREEAPI_USE_NODE_SQLITE === '1' || platform === 'android') return nodeSqliteFactory;"],
];
let patched = source.includes('FREEAPI_USE_NODE_SQLITE');
if (!patched) {
    for (const [from, to] of patterns) {
        if (source.includes(from)) {
            fs.writeFileSync(dbPath, source.replace(from, to));
            patched = true;
            console.log('[MH] Patched SQLite selector.');
            break;
        }
    }
}
if (!patched && source.includes('defaultDbFactory') && source.includes('nodeSqliteFactory')) {
    const fnMatch = source.match(/export function defaultDbFactory\([^)]*\)[^{]*\{/);
    if (fnMatch) {
        const idx = source.indexOf(fnMatch[0]) + fnMatch[0].length;
        const injected = source.slice(0, idx) + "\n  if (process.env.FREEAPI_USE_NODE_SQLITE === '1') return nodeSqliteFactory;\n" + source.slice(idx);
        fs.writeFileSync(dbPath, injected);
        patched = true;
        console.log('[MH] Injected node:sqlite override.');
    }
}
if (!patched) {
    throw new Error('Could not locate SQLite factory selector in server/src/db/index.ts');
}

// 2. Strip desktop/cli workspaces and all better-sqlite3 / native addon references from package.json.
const keepWorkspaces = new Set(['shared', 'server', 'client']);
for (const pkgPath of ['package.json', 'server/package.json', 'client/package.json']) {
    if (!fs.existsSync(pkgPath)) continue;
    const pkg = JSON.parse(fs.readFileSync(pkgPath, 'utf8'));
    let changed = false;
    if (Array.isArray(pkg.workspaces)) {
        const filtered = pkg.workspaces.filter((w) => keepWorkspaces.has(w));
        if (filtered.length !== pkg.workspaces.length) {
            pkg.workspaces = filtered;
            changed = true;
            console.log('[MH] Filtered workspaces to: ' + filtered.join(', '));
        }
    }
    for (const section of ['dependencies', 'devDependencies', 'optionalDependencies']) {
        if (pkg[section] && pkg[section]['better-sqlite3']) {
            delete pkg[section]['better-sqlite3'];
            changed = true;
        }
        if (pkg[section] && pkg[section]['electron']) {
            delete pkg[section]['electron'];
            changed = true;
        }
    }
    if (pkg.allowScripts) {
        for (const key of Object.keys(pkg.allowScripts)) {
            if (key.startsWith('better-sqlite3') || key.startsWith('msw') || key.startsWith('electron')) {
                delete pkg.allowScripts[key];
                changed = true;
            }
        }
    }
    if (changed) {
        fs.writeFileSync(pkgPath, JSON.stringify(pkg, null, 2) + '\n');
    }
}

// 3. Remove desktop & better-sqlite3 entries from package-lock.json so npm skips Electron completely.
if (fs.existsSync('package-lock.json')) {
    const lock = JSON.parse(fs.readFileSync('package-lock.json', 'utf8'));
    if (lock.packages) {
        for (const key of Object.keys(lock.packages)) {
            if (key === 'desktop' || key.startsWith('desktop/') ||
                key === 'cli' || key.startsWith('cli/') ||
                key.endsWith('node_modules/better-sqlite3') ||
                key.includes('node_modules/electron')) {
                delete lock.packages[key];
            }
        }
        if (lock.packages['']) {
            const rootPkg = lock.packages[''];
            if (Array.isArray(rootPkg.workspaces)) {
                rootPkg.workspaces = rootPkg.workspaces.filter((w) => keepWorkspaces.has(w));
            }
        }
        if (lock.packages['server'] && lock.packages['server'].optionalDependencies) {
            delete lock.packages['server'].optionalDependencies['better-sqlite3'];
        }
    }
    fs.writeFileSync('package-lock.json', JSON.stringify(lock, null, 2) + '\n');
    console.log('[MH] Cleaned package-lock.json');
}
NODE

# Keep cache across retries so interrupted mobile downloads reuse tarballs.
mkdir -p "$NPM_CACHE_DIR"
export NPM_CONFIG_CACHE="$NPM_CACHE_DIR"
export npm_config_ignore_scripts=true
export npm_config_fund=false
export npm_config_audit=false
export npm_config_progress=false

echo "[MH] Installing server & dashboard packages (no Electron, no native builds)..."
retry npm install \
    -w shared -w server -w client \
    --ignore-scripts \
    --prefer-offline \
    --maxsockets=2 \
    --fetch-retries=5 \
    --fetch-retry-mintimeout=2000 \
    --fetch-retry-maxtimeout=15000 \
    --fetch-timeout=60000 \
    --no-audit \
    --no-fund \
    --no-progress \
    --loglevel=notice

echo "[MH] Building FreeLLMAPI server..."
if ! NODE_OPTIONS=--max-old-space-size=1024 npm run build -w server; then
    echo "[MH] Retrying server build with 1536 MB heap..."
    NODE_OPTIONS=--max-old-space-size=1536 npm run build -w server
fi

echo "[MH] Building FreeLLMAPI dashboard..."
if ! NODE_OPTIONS=--max-old-space-size=1024 npm run build -w client; then
    echo "[MH] Ensuring esbuild ARM64 binary and retrying dashboard..."
    npm rebuild esbuild 2>/dev/null || true
    NODE_OPTIONS=--max-old-space-size=1536 npm run build -w client
fi

test -s server/dist/index.js
test -s client/dist/index.html
printf '%s\n' "$PINNED_COMMIT" > .mobile-harness-version

echo "[MH] Cleaning build caches..."
rm -rf .git desktop cli docs docker client/src "$NPM_CACHE_DIR" "$ARCHIVE"

cd /workspace
rm -rf freellmapi.previous
if [ -d "$ROOT" ]; then mv "$ROOT" freellmapi.previous; fi
if mv "$STAGE" "$ROOT"; then
    rm -rf freellmapi.previous
else
    if [ -d freellmapi.previous ]; then mv freellmapi.previous "$ROOT"; fi
    exit 1
fi
echo "[MH] FreeLLMAPI installed successfully"
