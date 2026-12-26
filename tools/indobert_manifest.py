"""Generate release metadata only for models using the Catbit v1 tokenizer and labels."""
import argparse
import hashlib
import json
from pathlib import Path

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("version", type=int)
    args = parser.parse_args()
    bundled = Path(__file__).resolve().parents[1] / "app/src/main/assets/indobert"
    if not 2 <= args.version <= 2147483647:
        parser.error("Use a new version greater than 1")
    for name in ("tokenizer.json", "labels.json"):
        if json.loads((args.directory / name).read_bytes()) != json.loads((bundled / name).read_bytes()):
            parser.error(f"Incompatible {name}. A new APK is required.")
    model = args.directory / "nanomoney.onnx"
    size = model.stat().st_size
    if not 1 <= size <= 80_000_000:
        parser.error("Invalid model size")
    info = dict(format="catbit-indobert-lite-v1", version=args.version,
                bytes=size, sha256=hashlib.sha256(model.read_bytes()).hexdigest())
    output = args.directory / "manifest.json"
    output.write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8")
    print(output)

if __name__ == "__main__":
    main()
