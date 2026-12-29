#!/bin/sh
set -eu

project_dir=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
build_dir=${1:-"$project_dir/target"}
mkdir -p "$build_dir/wasm-resources/wasm" "$build_dir/polyglot-cache"
build_dir=$(CDPATH= cd -- "$build_dir" && pwd)

if [ -z "${BLOOD:-}" ]; then
    if [ -x "$project_dir/.toolchain/blood/blood" ]; then
        BLOOD="$project_dir/.toolchain/blood/blood"
    else
        BLOOD=$(command -v blood) || {
            echo "Blood 0.0.26 is required. Set BLOOD or see README.md." >&2
            exit 1
        }
    fi
fi

sdk_bin="$project_dir/.toolchain/wasi-sdk-32/bin"
if [ -x "$sdk_bin/clang" ]; then
    : "${BLOOD_CC:=$sdk_bin/clang}"
    : "${BLOOD_WASM_LD:=$sdk_bin/wasm-ld}"
    export BLOOD_CC BLOOD_WASM_LD
fi

export BLOOD_CPU="${BLOOD_CPU:--mno-simd128}"
export BLOOD_OFFLINE="${BLOOD_OFFLINE:-1}"

cd "$project_dir/blood"
compile() {
    "$BLOOD" --db "${BLOOD_DB:-$project_dir/.toolchain/blood-db}" build "$1" \
        --target wasm32-unknown-unknown --emit cdylib -o "$build_dir/wasm-resources/wasm/$2.wasm"
}

compile smoke.add smoke
compile mandelbrot.render_frame mandelbrot
compile ship.render_frame ship
