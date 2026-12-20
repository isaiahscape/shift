"""Checks every iroh P2P add-on zip in a folder against app/src/main/assets/iroh.properties."""
import hashlib
import pathlib
import sys
import zipfile

ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64")

root = pathlib.Path(__file__).resolve().parents[2]
lines = (root / "app/src/main/assets/iroh.properties").read_text(encoding="utf-8").splitlines()
want = dict(line.split("=", 1) for line in lines if line and not line.startswith("#"))

for abi in ABIS:
    pack = pathlib.Path(sys.argv[1]) / f"Shift-Iroh-{want['version']}_{abi}.zip"
    expected = {"libiroh_ffi.so": want[f"engine.{abi}"]}
    with zipfile.ZipFile(pack) as files:
        assert sorted(files.namelist()) == sorted(expected), f"{pack.name} holds {files.namelist()}"
        for name, line in expected.items():
            data = files.read(name)
            found = f"{len(data)} {hashlib.sha256(data).hexdigest()}"
            assert found == line, f"{name} in {pack.name}: {found}, expected {line}"
    size = pack.stat().st_size / 1e6
    assert abs(size - int(want[f"download.{abi}"])) < 1.5, f"{pack.name} is {size:.1f} MB"
    print(f"{pack.name}: {size:.1f} MB, as the app expects")
