#!/usr/bin/env bash
# 从两个固定提交导出独立源码，不改动现有工作树。
# Export pinned sources without touching either worktree.
set -euo pipefail
if [[ $# -ne 3 ]]; then
    echo "Usage: bash prepare.sh SABLE_REPO RAPIER_REPO NEW_DIRECTORY" >&2
    exit 2
fi
tool=$(cd "$(dirname "$0")" && pwd)
sable=f68bc49a9b715d4e41dbd60118f59b5f1df9cb49
rapier=38e92f117590862481a53df6fc69a5d893e29186
mkdir "$3"
mkdir -p "$3/native/sable" "$3/rapier" "$3/bin"
git -C "$1" archive "$sable:common/src/main/rust" | tar -xf - -C "$3/native/sable"
git -C "$2" archive "$rapier" | tar -xf - -C "$3/rapier"
(cd "$3/rapier" && git apply --no-index "$tool/rapier-principal-axes.patch")

# 仅把锁定的 rapier3d 改成本地路径，保留原有特性和其余依赖版本。
# Override only rapier3d, preserving features and all other locked dependencies.
cd "$3/native/sable"
python3 - "$rapier" <<'PY'
from pathlib import Path
import sys

def replace_once(file, old, new):
    path = Path(file)
    text = path.read_text()
    if text.count(old) != 1:
        raise ValueError(f"Unexpected dependency in {file}")
    path.write_text(text.replace(old, new))

rev = sys.argv[1]
url = "https://github.com/ryanhcode/rapier"
replace_once("rapier/Cargo.toml", f'git = "{url}", rev = "{rev}"',
             'path = "../../../rapier/crates/rapier3d"')
replace_once("Cargo.lock", f'source = "git+{url}?rev={rev}#{rev}"\n', "")
PY
mkdir -p rapier/tests
cp "$tool/gyro_frame.rs" rapier/tests/
