#!/bin/sh
# Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
# Java decodes arguments and file names before main, independently of file.encoding.
set -eu
if [ "$(locale charmap 2>/dev/null)" != UTF-8 ] && [ "$(LC_ALL=C.UTF-8 locale charmap 2>/dev/null)" = UTF-8 ]; then
    export LC_ALL=C.UTF-8
fi
launcher=$(readlink -f -- "$0")
exec "$(dirname -- "$launcher")/../lib/yuphy" "$@"
