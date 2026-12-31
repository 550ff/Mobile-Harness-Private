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

# Check free storage (require at least 450 MB free before starting).
AVAIL_KB="$(df -Pk /workspace 2>/dev/null | awk 'NR==2{print $4}' || echo 0)"
if [ "${AVAIL_KB:-0}" -gt 0 ] && [ "$AVAIL_KB" -lt 460800 ]; then
    echo "[MH] ERROR: Low storage (${AVAIL_KB} KB free; need 450 MB+)" >&2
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

# Enable Node 24 V8 bytecode caching (shared with runtime server startup for faster boots).
mkdir -p "$COMPILE_CACHE_DIR"
export NODE_COMPILE_CACHE="$COMPILE_CACHE_DIR"

download_tarball() {
    rm -f "$ARCHIVE"
    if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 3 --retry-delay 2 --connect-timeout 12 \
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
        echo "[MH] Extracting source..."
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

echo "[MH] Patching workspaces & SQLite..."
cd "$STAGE"
# Remove desktop (Electron + native better-sqlite3), cli, docs, and docker BEFORE npm install.
rm -rf .git desktop cli docs docker .github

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

// 2. Strip desktop/cli workspaces and native addon references from package.json files.
const keepWorkspaces = new Set(['shared', 'server', 'client']);
const stripPkgs = ['better-sqlite3', 'electron', 'electron-builder', 'electron-updater'];
for (const pkgPath of ['package.json', 'server/package.json', 'client/package.json', 'shared/package.json']) {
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
            if (pkg[section][name]) {
                delete pkg[section][name];
                changed = true;
            }
        }
    }
    if (pkg.allowScripts) {
        for (const key of Object.keys(pkg.allowScripts)) {
            if (key.startsWith('better-sqlite3') || key.startsWith('msw') || /^electron(@|$|-)/.test(key)) {
                delete pkg.allowScripts[key];
                changed = true;
            }
        }
    }
    if (changed) {
        fs.writeFileSync(pkgPath, JSON.stringify(pkg, null, 2) + '\n');
    }
}

// 3. Clean package-lock.json: remove pruned workspaces, native addons (preserving electron-to-chromium),
//    and fixpoint-remove dangling link:true symlink targets (prevents EMISSINGTARGET).
if (fs.existsSync('package-lock.json')) {
    const lock = JSON.parse(fs.readFileSync('package-lock.json', 'utf8'));
    if (lock.packages) {
        const isRemovedWorkspacePath = (p) =>
            p === 'desktop' || p.startsWith('desktop/') ||
            p === 'cli' || p.startsWith('cli/');
        const isRemovedNativePkg = (key) =>
            key.endsWith('node_modules/better-sqlite3') ||
            /(^|\/)node_modules\/electron(\/|$)/.test(key) ||
            /(^|\/)node_modules\/electron-builder(\/|$)/.test(key) ||
            /(^|\/)node_modules\/electron-updater(\/|$)/.test(key);

        for (const key of Object.keys(lock.packages)) {
            const entry = lock.packages[key];
            const pointsToRemoved =
                entry && entry.link === true &&
                typeof entry.resolved === 'string' &&
                isRemovedWorkspacePath(entry.resolved);
            if (isRemovedWorkspacePath(key) || isRemovedNativePkg(key) || pointsToRemoved) {
                delete lock.packages[key];
            }
        }

        let droppedLinks = true;
        while (droppedLinks) {
            droppedLinks = false;
            for (const key of Object.keys(lock.packages)) {
                const entry = lock.packages[key];
                if (entry && entry.link === true &&
                    typeof entry.resolved === 'string' &&
                    !Object.prototype.hasOwnProperty.call(lock.packages, entry.resolved)) {
                    delete lock.packages[key];
                    droppedLinks = true;
                }
            }
        }

        if (lock.packages[''] && Array.isArray(lock.packages[''].workspaces)) {
            lock.packages[''].workspaces = lock.packages[''].workspaces.filter((w) => keepWorkspaces.has(w));
        }

        for (const key of Object.keys(lock.packages)) {
            const entry = lock.packages[key];
            if (!entry || typeof entry !== 'object') continue;
            for (const section of ['dependencies', 'devDependencies', 'optionalDependencies']) {
                if (!entry[section]) continue;
                for (const name of stripPkgs) {
                    if (entry[section][name]) delete entry[section][name];
                }
            }
        }
    }
    fs.writeFileSync('package-lock.json', JSON.stringify(lock, null, 2) + '\n');
}
NODE

# Faster npm install: 8 concurrent sockets, skip lifecycle scripts, keep cache on retry.
# Keep optional dependencies enabled so Vite/Rolldown, esbuild, and lightningcss install
# their linux-arm64 bindings (better-sqlite3 and electron are already stripped above).
mkdir -p "$NPM_CACHE_DIR"
export NPM_CONFIG_CACHE="$NPM_CACHE_DIR"
unset npm_config_omit NPM_CONFIG_OMIT || true
export npm_config_ignore_scripts=true
export npm_config_fund=false
export npm_config_audit=false
export npm_config_progress=false

npm_install_cmd() {
    npm install \
        -w shared -w server -w client \
        --ignore-scripts \
        --include=optional \
        --prefer-offline \
        --maxsockets=8 \
        --fetch-retries=4 \
        --fetch-retry-mintimeout=1500 \
        --fetch-retry-maxtimeout=10000 \
        --fetch-timeout=45000 \
        --no-audit \
        --no-fund \
        --no-progress \
        --loglevel=warn
}

echo "[MH] Installing packages (fast parallel mode)..."
if ! retry npm_install_cmd; then
    echo "[MH] Lockfile failed; regenerating package-lock.json..."
    rm -f package-lock.json
    retry npm_install_cmd
fi

# Ensure esbuild ARM64 binary works for Vite if scripts were skipped.
ESBUILD_BIN="$(command -v esbuild || true)"
if [ -z "$ESBUILD_BIN" ] && [ -d node_modules/esbuild ]; then
    node -e "try{require('esbuild')}catch(e){process.exit(1)}" 2>/dev/null || npm rebuild esbuild >/dev/null 2>&1 || true
fi

# Ensure Rolldown (Vite 8) loads either its ARM64 glibc binding or its WASM fallback.
ensure_rolldown_binding() {
    [ -d node_modules/rolldown ] || return 0
    if "$NODE_BIN" -e "import('rolldown').then(()=>process.exit(0)).catch(()=>process.exit(1))" >/dev/null 2>&1; then
        return 0
    fi
    local rd_ver
    rd_ver="$("$NODE_BIN" -p "require('./node_modules/rolldown/package.json').version" 2>/dev/null || true)"
    [ -n "$rd_ver" ] || return 0
    echo "[MH] Restoring Rolldown ARM64 binding (v${rd_ver})..."
    npm install --no-save --no-package-lock --ignore-scripts --include=optional \
        --no-audit --no-fund --no-progress --loglevel=warn \
        "@rolldown/binding-linux-arm64-gnu@${rd_ver}" || true
    if "$NODE_BIN" -e "import('rolldown').then(()=>process.exit(0)).catch(()=>process.exit(1))" >/dev/null 2>&1; then
        return 0
    fi
    echo "[MH] Trying Rolldown WASM fallback (v${rd_ver})..."
    npm install --no-save --no-package-lock --ignore-scripts --include=optional \
        --no-audit --no-fund --no-progress --loglevel=warn \
        "@rolldown/binding-wasm32-wasi@${rd_ver}" || true
    if ! "$NODE_BIN" -e "import('rolldown').then(()=>process.exit(0)).catch(()=>process.exit(1))" >/dev/null 2>&1; then
        if NAPI_RS_FORCE_WASI=1 "$NODE_BIN" -e "import('rolldown').then(()=>process.exit(0)).catch(()=>process.exit(1))" >/dev/null 2>&1; then
            export NAPI_RS_FORCE_WASI=1
        fi
    fi
}

echo "[MH] Building server (skipLibCheck)..."
TSC_BIN="./node_modules/typescript/bin/tsc"
if [ -f "$TSC_BIN" ] && [ -f server/tsconfig.json ]; then
    if ! NODE_OPTIONS="--no-warnings --max-old-space-size=1024" "$NODE_BIN" "$TSC_BIN" --skipLibCheck -p server/tsconfig.json; then
        echo "[MH] Fallback server build..."
        NODE_OPTIONS="--no-warnings --max-old-space-size=1536" npm run build -w server
    fi
else
    NODE_OPTIONS="--no-warnings --max-old-space-size=1024" npm run build -w server
fi

ensure_rolldown_binding

echo "[MH] Building dashboard (fast Vite bundle)..."
VITE_BIN="./node_modules/vite/bin/vite.js"
if [ -f "$VITE_BIN" ]; then
    if ! (cd client && NODE_OPTIONS="--no-warnings --max-old-space-size=1024" "$NODE_BIN" "../$VITE_BIN" build); then
        echo "[MH] Retrying dashboard build with binding recovery..."
        npm rebuild esbuild 2>/dev/null || true
        ensure_rolldown_binding
        NODE_OPTIONS="--no-warnings --max-old-space-size=1536" npm run build -w client
    fi
else
    NODE_OPTIONS="--no-warnings --max-old-space-size=1024" npm run build -w client
fi

test -s server/dist/index.js
test -s client/dist/index.html
printf '%s\n' "$PINNED_COMMIT" > .mobile-harness-version

echo "[MH] Pruning temporary caches..."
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
