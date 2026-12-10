#!/bin/sh
# Sourced by the CI test scripts. Preserve command failure without a pipe,
# and keep successful stdout separate for callers that parse adb output.
record_required_adb() (
    log=$1
    shift
    capture=$(mktemp -d) || exit 1
    trap 'rm -f -- "$capture/stdout" "$capture/stderr"; rmdir -- "$capture"' 0
    if adb "$@" > "$capture/stdout" 2> "$capture/stderr"; then
        cat "$capture/stdout"
        cat "$capture/stderr" >&2
    else
        status=$?
        {
            printf '\nadb %s (exit %s)\n' "${1:-command}" "$status"
            cat "$capture/stdout" "$capture/stderr"
        } >> "$log"
        cat "$capture/stdout" "$capture/stderr" >&2
        exit "$status"
    fi
)
