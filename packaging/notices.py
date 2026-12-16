"""Collect notices from the exact Cargo sources used for the Linux build."""
import json
from pathlib import Path
import subprocess

metadata = subprocess.check_output([
    "cargo", "metadata", "--locked", "--offline", "--format-version", "1",
    "--manifest-path", "desktop/Cargo.toml",
    "--filter-platform", "x86_64-unknown-linux-gnu",
])
print("hypremote | Linux | third-party notices\n")
print("Material Symbols — Google, Apache-2.0. See desktop/icons/LICENSE.")
for package in json.loads(metadata)["packages"]:
    if package["source"] is None:
        continue
    root = Path(package["manifest_path"]).parent
    print("\n" + "=" * 70)
    print(package["name"], package["version"], package["license"])
    print(package["repository"] or "")
    files = sorted(p for p in root.iterdir() if p.is_file() and
                   p.name.upper().startswith(("LICENSE", "COPYING", "NOTICE")))
    if not files:
        if package["license"] in {"MIT OR Apache-2.0", "Apache-2.0 OR MIT"}:
            print("Apache-2.0 text in desktop/icons/LICENSE")
            continue
        raise RuntimeError(f"Check license of {package['name']}")
    for path in files:
        print("\n" + path.name + "\n")
        print(path.read_text(encoding="utf-8", errors="replace"))
