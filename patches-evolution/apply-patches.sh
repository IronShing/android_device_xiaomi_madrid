#!/bin/bash
# Apply the madrid patches to repos that are not forked. Run from the root of the Evolution X (cnb) tree.
# A directory name is the repo path with "/" written as "_". *.patch files are applied as commits
# (git am), madrid.diff files as working-tree changes (git apply).
set -e
TOP=$(pwd)
DIR=$(dirname "$(readlink -f "$0")")
for p in "$DIR"/*/; do
    repo_dir=$(basename "$p" | tr '_' '/')
    echo "== $repo_dir"
    if ls "$p"/*.patch >/dev/null 2>&1; then (cd "$TOP/$repo_dir" && git am -3 "$p"/*.patch); fi
    if [ -f "$p/madrid.diff" ]; then (cd "$TOP/$repo_dir" && git apply --index "$p/madrid.diff"); fi
done
