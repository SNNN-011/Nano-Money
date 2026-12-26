"""Read-only APK checks. Supply the trusted release certificate SHA-256 for a signed APK."""
import argparse
import hashlib
import json
import re
import struct
import subprocess
import sys
import zipfile
from pathlib import Path


def check(ok, message):
    if not ok:
        sys.exit("FAIL: " + message)


def run(tool, *args):
    result = subprocess.run([str(tool), *map(str, args)], capture_output=True)
    return result.returncode, (result.stdout + result.stderr).decode("utf-8", "replace")


def check_elf(name, data):
    check(data[:6] == b"\x7fELF\x02\x01", "Expected ELF64 LE " + name)
    offset, = struct.unpack_from("<Q", data, 32)
    step, count = struct.unpack_from("<HH", data, 54)
    loads = []
    for i in range(count):
        kind, _, file_off, vaddr, _, _, _, align = struct.unpack_from("<IIQQQQQQ", data, offset + i * step)
        if kind == 1:
            loads.append(align)
            check(align >= 16384 and (file_off - vaddr) % 16384 == 0, "ELF alignment " + name)
    check(loads, "Missing PT_LOAD " + name)
    print(name, "min PT_LOAD", min(loads))


parser = argparse.ArgumentParser()
parser.add_argument("apk", type=Path)
parser.add_argument("--build-tools", type=Path, required=True)
sign = parser.add_mutually_exclusive_group(required=True)
sign.add_argument("--unsigned", action="store_true")
sign.add_argument("--certificate", help="Expected public signing certificate SHA-256")
args = parser.parse_args()
check(args.apk.is_file(), "APK not found")
bt = args.build_tools
windows = sys.platform.startswith("win")
exe = ".exe" if windows else ""
code, _ = run(bt / ("zipalign" + exe), "-c", "-P", "16", "4", args.apk)
check(code == 0, "ZIP alignment")
code, summary = run(bt / ("aapt" + exe), "dump", "badging", args.apk)
check(code == 0, "aapt")
package = "com.aistudio.pencatatkeuangan.nnomny"
check(("package: name='" + package + "'") in summary, "Wrong application ID")
check("application-debuggable" not in summary, "Debuggable")
check("native-code: 'arm64-v8a'" in summary, "ABI")
check("sdkVersion:'26'" in summary and "targetSdkVersion:'36'" in summary, "SDK")
check(not any(name in summary for name in ["permission.AD_ID", "ACCESS_ADSERVICES_", "BIND_GET_INSTALL_REFERRER_SERVICE"]), "Ad permission")
check("android.permission.CAMERA" not in summary, "Unexpected production camera permission")
print(summary.splitlines()[0].split("platformBuildVersionName")[0])
firebase = json.loads(Path("app/google-services.json").read_text(encoding="utf-8-sig"))
check(firebase["project_info"]["project_id"] == "nano-money-a44b0", "Firebase project mismatch")
allowed = {key["current_key"].encode() for c in firebase["client"] if c["client_info"]["android_client_info"]["package_name"] == package for key in c.get("api_key", [])}
check(allowed, "Missing registered production Firebase app")
web_clients = {client["client_id"].encode() for c in firebase["client"]
               if c["client_info"]["android_client_info"]["package_name"] == package
               for client in c.get("oauth_client", []) if client["client_type"] == 3}
check(web_clients, "Missing production web client")
keys = set()
web_config_verified = False
patterns = [rb"sk-[a-zA-Z0-9_-]{28,}", rb"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----", rb"(?i)(?:DEEPSEEK|OPENAI_COMPAT|GEMINI)_API_KEY", rb"nano-money-staging\.", rb"project-9e61ee1c-c3c3-4ade-b9e"]
legacy = "versionCode='4'" in summary or "versionCode='3'" in summary or "versionCode='2'" in summary
site = b"https://snnn-011.github.io/nano-money-site/" if legacy else b"https://catbit.yasin-anr.my.id/"
urls = [site + b"privasi/", site + b"hapus-akun/"]
found = set()
libs = set()
with zipfile.ZipFile(args.apk) as z:
    check("assets/third-party-notices.txt" in z.namelist(), "Missing software notices")
    notices = z.read("assets/third-party-notices.txt")
    for title in [b"SQLCipher", b"Apache License", b"Fraunces", b"OpenMP", b"ONNX Runtime"]:
        check(title in notices, "Incomplete software notices")
    for name in z.namelist():
        check(not name.lower().endswith((".jks", ".keystore", ".pem", ".env", ".p12", "google-services.json")), "Sensitive file type")
        data = z.read(name)
        if name.endswith(".so"):
            check(name.startswith("lib/arm64-v8a/"), "Unexpected ABI")
            check_elf(name, data)
            libs.add(Path(name).name)
        for sample in [data, data.replace(b"\x00", b"")] if name.endswith((".arsc", ".xml")) else [data]:
            for pattern in patterns:
                check(not re.search(pattern, sample), "Forbidden identifier or credential pattern in " + name)
            if name == "resources.arsc" and any(client in sample for client in web_clients):
                web_config_verified = True
            keys.update(re.findall(rb"AIza[A-Za-z0-9_-]{35}", sample))
            found.update(url for url in urls if url in sample)
    check({"libonnxruntime.so", "libonnxruntime4j_jni.so", "libsqlcipher.so"}.issubset(libs), "Missing native engine")
check(web_config_verified, "Web OAuth resource missing from shrunk APK")
check(keys and keys.issubset(allowed), "Unexpected Google key, investigate without printing values")
check(len(found) == len(urls), "Required public URLs missing")
signer = bt / ("apksigner.bat" if windows else "apksigner")
check(signer.exists(), "Missing apksigner")
status, result = run(signer, "verify", "--print-certs", args.apk)
if args.unsigned:
    check(status != 0 and ("DOES NOT VERIFY" in result or "No signatures" in result),
          "apksigner could not confirm unsigned APK")
    check(b"APK Sig Block 42" not in args.apk.read_bytes(), "Unexpected signing block")
    print("UNSIGNED DIAGNOSTIC ONLY. Do not distribute.")
else:
    certs = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)", result)
    expected = args.certificate.replace(":", "").lower()
    check(status == 0 and len(certs) == 1 and certs[0].lower() == expected, "Invalid signature or untrusted certificate")
    check("android debug" not in result.lower(), "Debug certificate")
    check(expected not in {
        "f91184678105c3a6fb3d084106de7551134b1dbadb9c9514fe4fd188ed622492",
        "d6c37a9f52bbd878d8e9eb1d592ea8bdb5108da4ba19ba970dc71e6b7e6c0c71",
    }, "Known debug certificate")
print("OK", len(libs), "native libraries. APK SHA-256", hashlib.sha256(args.apk.read_bytes()).hexdigest())
