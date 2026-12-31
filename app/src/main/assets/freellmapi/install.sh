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
COMPILE_CACHE_DIR="/workspace/.node-compile-cache"

step() {
    local pct="$1"
    shift
    echo "[MH] PCT:${pct} $*"
}

if [ ! -d "$ROOT" ] && [ -d /workspace/freellmapi.previous ]; then
    mv /workspace/freellmapi.previous "$ROOT"
fi

# Skip rebuilding when the exact pinned commit is already complete.
if [ -f "$ROOT/.mobile-harness-version" ] &&
   [ "$(cat "$ROOT/.mobile-harness-version")" = "$PINNED_COMMIT" ] &&
   [ -s "$ROOT/server/dist/index.js" ] &&
   [ -s "$ROOT/client/dist/index.html" ]; then
    step 100 "Already installed (${PINNED_COMMIT:0:7})"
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
        step "$RETRY_PCT" "Retrying (${attempt}/${max_attempts})…"
        sleep $((attempt * 2))
        attempt=$((attempt + 1))
    done
}
RETRY_PCT=12

# Check free storage (require at least 450 MB free before starting).
step 4 "Checking storage & Node.js…"
AVAIL_KB="$(df -Pk /workspace 2>/dev/null | awk 'NR==2{print $4}' || echo 0)"
if [ "${AVAIL_KB:-0}" -gt 0 ] && [ "$AVAIL_KB" -lt 460800 ]; then
    echo "[MH] ERROR: Low storage (${AVAIL_KB} KB free; need 450 MB+)" >&2
    exit 1
fi

NODE_BIN="$(command -v node || true)"
if [ -z "$NODE_BIN" ] && [ -x /usr/local/bin/node ]; then
    NODE_BIN=/usr/local/bin/node
    export PATH="/usr/local/bin:$PATH"
fi
if [ -z "$NODE_BIN" ]; then
    echo "[MH] ERROR: Node.js not found in runtime" >&2
    exit 1
fi
if ! "$NODE_BIN" -e "if (Number(process.versions.node.split('.')[0]) < 22) { console.error('Need Node 22+, got ' + process.version); process.exit(1); } require('node:sqlite').DatabaseSync;"; then
    echo "[MH] ERROR: Node 22+ with node:sqlite is required" >&2
    exit 1
fi

# Enable Node 24 V8 bytecode caching (shared with server boot for fast cold starts).
mkdir -p "$COMPILE_CACHE_DIR"
export NODE_COMPILE_CACHE="$COMPILE_CACHE_DIR"

download_tarball() {
    rm -f "$ARCHIVE"
    if command -v curl >/dev/null 2>&1; then
        curl -fL --http2 --retry 3 --retry-delay 1 --connect-timeout 10 \
            --speed-limit 8192 --speed-time 25 \
            -o "$ARCHIVE" "$TARBALL_URL" 2>/dev/null || \
        curl -fL --retry 3 --retry-delay 1 --connect-timeout 10 \
            --speed-limit 8192 --speed-time 25 \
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
    RETRY_PCT=12
    step 10 "Downloading FreeLLMAPI archive…"
    if retry download_tarball; then
        step 20 "Extracting source (skipping desktop/cli)…"
        # Skip desktop (Electron), cli, docs, docker, and .github during extraction to save flash I/O.
        if ! tar -xzf "$ARCHIVE" --strip-components=1 \
            --exclude='*/desktop' --exclude='*/desktop/*' \
            --exclude='*/cli' --exclude='*/cli/*' \
            --exclude='*/docs' --exclude='*/docs/*' \
            --exclude='*/docker' --exclude='*/docker/*' \
            --exclude='*/.github' --exclude='*/.github/*' \
            -C "$STAGE"; then
            tar -xzf "$ARCHIVE" --strip-components=1 -C "$STAGE"
            rm -rf "$STAGE/desktop" "$STAGE/cli" "$STAGE/docs" "$STAGE/docker" "$STAGE/.github"
        fi
        rm -f "$ARCHIVE"
        return 0
    fi
    step 16 "Fallback: shallow Git fetch…"
    rm -rf "$STAGE" "$ARCHIVE"
    git clone --filter=blob:none --no-checkout "$UPSTREAM_GIT" "$STAGE"
    git -C "$STAGE" fetch --depth=1 origin "$PINNED_COMMIT"
    git -C "$STAGE" checkout --detach FETCH_HEAD
    rm -rf "$STAGE/.git" "$STAGE/desktop" "$STAGE/cli" "$STAGE/docs" "$STAGE/docker" "$STAGE/.github"
}

fetch_source

step 28 "Patching workspaces & built-in SQLite…"
cd "$STAGE"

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
    }
}
if (!patched) {
    throw new Error('Could not locate SQLite factory selector in server/src/db/index.ts');
}

// 2. Strip desktop/cli workspaces and native addons (preserving electron-to-chromium & esbuild).
const keepWorkspaces = new Set(['shared', 'server', 'client']);
const stripPkgs = [
    'better-sqlite3',
    'electron',
    'electron-builder',
    '@electron/rebuild',
    'msw',
    'node-gyp',
    'fsevents',
    'utf-8-validate',
    'bufferutil',
];

for (const pkgPath of ['package.json', 'shared/package.json', 'server/package.json', 'client/package.json']) {
    if (!fs.existsSync(pkgPath)) continue;
    const pkg = JSON.parse(fs.readFileSync(pkgPath, 'utf8'));
    let changed = false;
    if (Array.isArray(pkg.workspaces)) {
        const filtered = pkg.workspaces.filter((w) => keepWorkspaces.has(w));
        if (filtered.length !== pkg.workspaces.length) {
            pkg.workspaces = filtered;
            changed = true;
        }
    }
    for (const section of ['dependencies', 'devDependencies', 'optionalDependencies']) {
        if (!pkg[section]) continue;
        for (const name of stripPkgs) {
            if (Object.prototype.hasOwnProperty.call(pkg[section], name)) {
                delete pkg[section][name];
                changed = true;
            }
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
        fs.writeFileSync(pkgPath, JSON.stringify(pkg) + '\n');
    }
}

// 3. Clean package-lock.json compactly: drop pruned workspaces, native addons (keep electron-to-chromium),
//    and fixpoint-remove dangling link:true symlink targets (prevents EMISSINGTARGET).
if (fs.existsSync('package-lock.json')) {
    const lock = JSON.parse(fs.readFileSync('package-lock.json', 'utf8'));
    if (lock.packages) {
        const isRemovedWorkspacePath = (p) =>
            typeof p === 'string' && (
                p === 'desktop' || p.startsWith('desktop/') ||
                p === 'cli' || p.startsWith('cli/')
            );
        const nativeRe = /(?:^|\/)node_modules\/(?:better-sqlite3|electron|electron-builder|@electron\/|msw|node-gyp|fsevents|utf-8-validate|bufferutil)(?:\/|$)/;
        const isRemovedNativePkg = (k) => nativeRe.test(k);

        for (const key of Object.keys(lock.packages)) {
            const entry = lock.packages[key];
            const pointsToRemoved = entry && entry.link && isRemovedWorkspacePath(entry.resolved);
            if (isRemovedWorkspacePath(key) || isRemovedNativePkg(key) || pointsToRemoved) {
                delete lock.packages[key];
            }
        }

        let droppedLinks = true;
        while (droppedLinks) {
            droppedLinks = false;
            for (const key of Object.keys(lock.packages)) {
                const entry = lock.packages[key];
                if (entry && entry.link && typeof entry.resolved === 'string' &&
                    !Object.prototype.hasOwnProperty.call(lock.packages, entry.resolved)) {
                    delete lock.packages[key];
                    droppedLinks = true;
                }
            }
        }

        if (lock.packages[''] && Array.isArray(lock.packages[''].workspaces)) {
            lock.packages[''].workspaces = lock.packages[''].workspaces.filter((w) => keepWorkspaces.has(w));
        }

        for (const entry of Object.values(lock.packages)) {
            if (!entry || typeof entry !== 'object') continue;
            for (const section of ['dependencies', 'devDependencies', 'optionalDependencies']) {
                if (!entry[section]) continue;
                for (const name of stripPkgs) {
                    if (Object.prototype.hasOwnProperty.call(entry[section], name)) {
                        delete entry[section][name];
                    }
                }
            }
        }
    }
    fs.writeFileSync('package-lock.json', JSON.stringify(lock) + '\n');
}
NODE

# Faster npm install: 12 concurrent sockets, skip optional/scripts/audit/fund, reuse cache on retry.
mkdir -p "$NPM_CACHE_DIR"
export NPM_CONFIG_CACHE="$NPM_CACHE_DIR"
export npm_config_ignore_scripts=true
export npm_config_fund=false
export npm_config_audit=false
export npm_config_progress=false
export npm_config_update_notifier=false

npm_install_cmd() {
    npm install \
        -w shared -w server -w client \
        --ignore-scripts \
        --omit=optional \
        --prefer-offline \
        --maxsockets=12 \
        --fetch-retries=4 \
        --fetch-retry-mintimeout=1200 \
        --fetch-retry-maxtimeout=8000 \
        --fetch-timeout=40000 \
        --no-audit \
        --no-fund \
        --no-progress \
        --loglevel=warn
}

RETRY_PCT=44
step 38 "Installing packages (12x parallel)…"
if ! retry npm_install_cmd; then
    step 52 "Lockfile mismatch; regenerating…"
    rm -f package-lock.json
    retry npm_install_cmd
fi

# Verify esbuild ARM64 binary before Vite runs (only rebuilds if scripts-skip omitted binary).
if [ -d node_modules/esbuild ]; then
    "$NODE_BIN" -e "try{require('esbuild')}catch(e){process.exit(1)}" 2>/dev/null || npm rebuild esbuild >/dev/null 2>&1 || true
fi

build_server() {
    local heap="$1"
    local tsc_bin="./node_modules/typescript/bin/tsc"
    if [ -f "$tsc_bin" ] && [ -f server/tsconfig.json ]; then
        NODE_OPTIONS="--no-warnings --max-old-space-size=${heap}" "$NODE_BIN" "$tsc_bin" --skipLibCheck -p server/tsconfig.json && return 0
    fi
    NODE_OPTIONS="--no-warnings --max-old-space-size=1280" npm run build -w server
}

build_client() {
    local heap="$1"
    local vite_bin="./node_modules/vite/bin/vite.js"
    if [ -f "$vite_bin" ]; then
        (cd client && NODE_OPTIONS="--no-warnings --max-old-space-size=${heap}" "$NODE_BIN" "../$vite_bin" build) && return 0
        npm rebuild esbuild >/dev/null 2>&1 || true
    fi
    NODE_OPTIONS="--no-warnings --max-old-space-size=1280" npm run build -w client
}

# Build server + dashboard in parallel when enough RAM is free (saves ~35-45% on multi-core ARM64).
MEM_AVAIL_KB="$(awk '/MemAvailable:/{print $2}' /proc/meminfo 2>/dev/null || echo 0)"
if [ "${MEM_AVAIL_KB:-0}" -ge 2200000 ]; then
    step 72 "Building server & UI in parallel…"
    build_server 768 &
    PID_SRV=$!
    build_client 768 &
    PID_CLI=$!
    SRV_OK=0
    CLI_OK=0
    wait "$PID_SRV" || SRV_OK=$?
    wait "$PID_CLI" || CLI_OK=$?
    if [ "$SRV_OK" -ne 0 ]; then
        step 82 "Retrying server build…"
        build_server 1280
    fi
    if [ "$CLI_OK" -ne 0 ]; then
        step 86 "Retrying dashboard build…"
        build_client 1280
    fi
else
    step 72 "Building server (skipLibCheck)…"
    build_server 1024
    step 84 "Building dashboard (Vite)…"
    build_client 1024
fi

test -s server/dist/index.js
test -s client/dist/index.html
printf '%s\n' "$PINNED_COMMIT" > .mobile-harness-version

step 95 "Cleaning temporary caches…"
rm -rf .git desktop cli docs docker .github client/src "$NPM_CACHE_DIR" "$ARCHIVE"

cd /workspace
rm -rf freellmapi.previous
if [ -d "$ROOT" ]; then mv "$ROOT" freellmapi.previous; fi
if mv "$STAGE" "$ROOT"; then
    rm -rf freellmapi.previous
else
    if [ -d freellmapi.previous ]; then mv freellmapi.previous "$ROOT"; fi
    exit 1
fi
step 100 "FreeLLMAPI ready"
