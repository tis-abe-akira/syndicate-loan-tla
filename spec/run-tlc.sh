#!/usr/bin/env bash
# TLC 実行スクリプト。
#   ./spec/run-tlc.sh --setup-only          tla2tools.jar を取得してキャッシュする
#   ./spec/run-tlc.sh <Config>              spec/<Config>.cfg で検査する
#
# <Config> は「モジュール名_ケース名」とする(例: Formation_Fixed)。
# 先頭の「_」より前をモジュール名とみなし、spec/<モジュール名>.tla を検査する。
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TLA_VERSION="${TLA_VERSION:-v1.8.0}"
CACHE_DIR="${SCRIPT_DIR}/.cache"
STATES_DIR="${SCRIPT_DIR}/states"
JAR_PATH="${CACHE_DIR}/tla2tools-${TLA_VERSION}.jar"
JAR_URL="https://github.com/tlaplus/tlaplus/releases/download/${TLA_VERSION}/tla2tools.jar"

verify_jar() {
    [[ -s "$1" ]] && unzip -tq "$1" >/dev/null 2>&1
}

ensure_jar() {
    mkdir -p "${CACHE_DIR}"
    if verify_jar "${JAR_PATH}"; then
        return 0
    fi
    local tmp_file="${JAR_PATH}.tmp.$$"
    echo "Downloading tla2tools.jar (${TLA_VERSION})..."
    curl -fsSL --retry 3 --retry-delay 1 -o "${tmp_file}" "${JAR_URL}"
    if ! verify_jar "${tmp_file}"; then
        echo "Error: downloaded file is not a valid jar" >&2
        rm -f "${tmp_file}"
        return 1
    fi
    mv -f "${tmp_file}" "${JAR_PATH}"
}

run_config() {
    local config="$1"
    local module="${config%%_*}"
    local tla_file="${SCRIPT_DIR}/${module}.tla"
    local cfg_file="${SCRIPT_DIR}/${config}.cfg"
    [[ -f "${tla_file}" ]] || { echo "Error: ${tla_file} not found" >&2; return 2; }
    [[ -f "${cfg_file}" ]] || { echo "Error: ${cfg_file} not found" >&2; return 2; }

    local meta="${STATES_DIR}/${config}"
    rm -rf "${meta}" && mkdir -p "${meta}"
    echo "=== TLC: ${module}.tla with ${config}.cfg"
    java -XX:+UseParallelGC -cp "${JAR_PATH}" tlc2.TLC \
        -deadlock \
        -noGenerateSpecTE \
        -workers auto \
        -cleanup \
        -metadir "${meta}" \
        -config "${cfg_file}" \
        "${tla_file}"
}

if [[ $# -eq 0 ]]; then
    echo "Usage: $0 --setup-only | <Config> [<Config> ...]" >&2
    exit 2
fi
if [[ "$1" == "--setup-only" ]]; then
    ensure_jar
    exit 0
fi
ensure_jar
rc=0
for config in "$@"; do
    run_config "${config}" || rc=$?
done
exit "${rc}"
