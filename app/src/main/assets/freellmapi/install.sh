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
    echo "[MH] The pinned FreeLLMAPI build is already installed; skipping rebuild"
    exit 0
fi

retry() {
    local attempt=1
    local max_attempts=3
    until "$@"; do
        if [ "$attempt" -ge "$max_attempts" ]; then
            echo "[MH] ERROR: Command failed after $attempt attempts: $*" >&2
            return 1
        fi
        echo "[MH] Network/dependency step failed; retrying ($((attempt + 1))/$max_attempts)…"
        sleep $((attempt * 2))
        attempt=$((attempt + 1))
    done
}

# Check free storage (warn below 900 MB, fail below 450 MB).
AVAIL_KB="$(df -Pk /workspace 2>/dev/null | awk 'NR==2{print $4}' || echo 0)"
if [ "${AVAIL_KB:-0}" -gt 0 ] && [ "$AVAIL_KB" -lt 460800 ]; then
    echo "[MH] ERROR: Not enough free storage to install FreeLLMAPI (need at least 450 MB free)." >&2
    exit 1
fi

echo "[MH] Checking Node.js and built-in SQLite"
NODE_BIN="$(command -v node || true)"
if [ -z "$NODE_BIN" ] && [ -x /usr/local/bin/node ]; then
    NODE_BIN=/usr/local/bin/node
    export PATH="/usr/local/bin:$PATH"
fi
if [ -z "$NODE_BIN" ]; then
    echo "[MH] ERROR: Node.js is not installed inside the Linux runtime." >&2
    exit 1
fi
echo "[MH] Using Node.js $("$NODE_BIN" -v)"
if ! "$NODE_BIN" -e "if (Number(process.versions.node.split('.')[0]) < 22) { console.error('Node 22+ is required, found ' + process.version); process.exit(1); } require('node:sqlite').DatabaseSync;"; then
    echo "[MH] ERROR: Node.js 22+ with built-in node:sqlite is required for embedded FreeLLMAPI." >&2
    exit 1
fi

download_tarball() {
    rm -f "$ARCHIVE"
    if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 3 --retry-delay 2 --connect-timeout 15 \
            --speed-limit 10240 --speed-time 25 \
            -o "$ARCHIVE" "$TARBALL_URL"
    elif command -v wget >/dev/null 2>&1; then
        wget -q --tries=3 --timeout=25 -O "$ARCHIVE" "$TARBALL_URL"
    else
        return 127
    fi
}

fetch_source() {
    rm -rf "$STAGE"
    mkdir -p "$STAGE"
    echo "[MH] Downloading FreeLLMAPI source archive (fast path)"
    if retry download_tarball; then
        tar -xzf "$ARCHIVE" --strip-components=1 -C "$STAGE"
        rm -f "$ARCHIVE"
        return 0
    fi
    echo "[MH] Archive download unavailable; falling back to shallow Git fetch"
    rm -rf "$STAGE" "$ARCHIVE"
    git clone --filter=blob:none --no-checkout "$UPSTREAM_GIT" "$STAGE"
    git -C "$STAGE" fetch --depth=1 origin "$PINNED_COMMIT"
    git -C "$STAGE" checkout --detach FETCH_HEAD
}

fetch_source

echo "[MH] Applying PRoot SQLite compatibility patch"
cd "$STAGE"
"$NODE_BIN" <<'NODE'
const fs = require('node:fs');

const dbPath = 'server/src/db/index.ts';
const source = fs.readFileSync(dbPath, 'utf8');
const upstream = "return platform === 'android' ? nodeSqliteFactory : betterSqliteFactory;";
const patched = "return process.env.FREEAPI_USE_NODE_SQLITE === '1' || platform === 'android' ? nodeSqliteFactory : betterSqliteFactory;";
if (source.includes(patched)) {
    console.log('[MH] SQLite override already present.');
} else if (source.includes(upstream)) {
    fs.writeFileSync(dbPath, source.replace(upstream, patched));
    console.log('[MH] Patched SQLite driver selector for PRoot.');
} else if (source.includes('nodeSqliteFactory') && source.includes('defaultDbFactory')) {
    console.log('[MH] Upstream already handles node:sqlite fallback; no patch needed.');
} else {
    throw new Error('FreeLLMAPI SQLite selector changed; refusing an unsafe compatibility patch.');
}

for (const pkgPath of ['server/package.json', 'package.json']) {
    if (!fs.existsSync(pkgPath)) continue;
    const pkg = JSON.parse(fs.readFileSync(pkgPath, 'utf8'));
    let changed = false;
    if (pkg.optionalDependencies && pkg.optionalDependencies['better-sqlite3']) {
        delete pkg.optionalDependencies['better-sqlite3'];
        changed = true;
    }
    if (pkg.allowScripts) {
        for (const key of Object.keys(pkg.allowScripts)) {
            if (key.startsWith('better-sqlite3')) {
                delete pkg.allowScripts[key];
                changed = true;
            }
        }
    }
    if (changed) {
        fs.writeFileSync(pkgPath, JSON.stringify(pkg, null, 2) + String.fromCharCode(10));
    }
}
NODE

# Keep cache during retries so interrupted installs reuse downloaded tarballs.
mkdir -p "$NPM_CACHE_DIR"
export NPM_CONFIG_CACHE="$NPM_CACHE_DIR"

echo "[MH] Installing ARM64 dependencies (skipping native better-sqlite3)"
retry npm install \
    --prefer-offline \
    --maxsockets=6 \
    --fetch-retries=5 \
    --fetch-retry-mintimeout=2000 \
    --fetch-retry-maxtimeout=15000 \
    --fetch-timeout=60000 \
    --no-audit \
    --no-fund \
    --no-progress

echo "[MH] Building FreeLLMAPI server"
if ! NODE_OPTIONS=--max-old-space-size=1024 npm run build -w server; then
    echo "[MH] Retrying server build with higher heap limit…"
    NODE_OPTIONS=--max-old-space-size=1536 npm run build -w server
fi

echo "[MH] Building FreeLLMAPI web dashboard"
if ! NODE_OPTIONS=--max-old-space-size=1024 npm run build -w client; then
    echo "[MH] Retrying dashboard build with higher heap limit…"
    NODE_OPTIONS=--max-old-space-size=1536 npm run build -w client
fi

test -s server/dist/index.js
test -s client/dist/index.html
printf '%s\n' "$PINNED_COMMIT" > .mobile-harness-version

echo "[MH] Cleaning package cache and unused source files"
rm -rf .git desktop docs "$NPM_CACHE_DIR" "$ARCHIVE"
cd /workspace
rm -rf freellmapi.previous
if [ -d "$ROOT" ]; then mv "$ROOT" freellmapi.previous; fi
if mv "$STAGE" "$ROOT"; then
    rm -rf freellmapi.previous
else
    if [ -d freellmapi.previous ]; then mv freellmapi.previous "$ROOT"; fi
    exit 1
fi
echo "[MH] FreeLLMAPI installation complete"
