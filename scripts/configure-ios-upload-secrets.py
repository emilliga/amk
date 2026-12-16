"""Store approved iOS signing credentials as encrypted AMK repository secrets.

Usage: python scripts/configure-ios-upload-secrets.py <private-folder> <key-id>
       <issuer-id> [--upload]
Default is local preflight only. Requires cryptography and PyNaCl. Never prints
credential values or writes them into the repository. Obtain owner authorization
before --upload: GitHub Actions will receive persistent signing/upload access.
"""
import argparse
import base64
import json
from pathlib import Path
import re
import subprocess
import urllib.error
import urllib.request
import uuid

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.serialization import pkcs12
from nacl import encoding, public

REPOSITORY = "emilliga/adaptive-multilingual-keyboard"
ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("key_id")
    parser.add_argument("issuer_id")
    parser.add_argument("--upload", action="store_true")
    args = parser.parse_args()
    folder = args.folder.resolve()
    if folder == ROOT or ROOT in folder.parents:
        raise ValueError("Credentials must be outside the repository")
    if not re.fullmatch(r"[A-Z0-9]{10}", args.key_id):
        raise ValueError("Invalid Apple key identifier")
    uuid.UUID(args.issuer_id)
    api_key = (folder / ("AuthKey_" + args.key_id + ".p8")).read_bytes()
    private_key = serialization.load_pem_private_key(api_key, password=None)
    if not isinstance(private_key, ec.EllipticCurvePrivateKey) or not isinstance(private_key.curve, ec.SECP256R1):
        raise ValueError("Expected an Apple P-256 API signing key")
    password = (folder / "ios-distribution-p12.pwd").read_bytes()
    p12 = (folder / "ios-distribution.p12").read_bytes()
    key, cert, _ = pkcs12.load_key_and_certificates(p12, password)
    if not key or not cert:
        raise ValueError("Missing signing key/certificate in PKCS#12")
    encode = lambda data: base64.b64encode(data).decode("ascii")
    values = {
        "APPLE_TEAM_ID": "NWAFDV5P22",
        "IOS_DISTRIBUTION_P12_BASE64": encode(p12),
        "IOS_DISTRIBUTION_P12_PASSWORD": password.decode("ascii"),
        "IOS_APP_PROFILE_BASE64": encode((folder / "AMK_App_Store_2026.mobileprovision").read_bytes()),
        "IOS_KEYBOARD_PROFILE_BASE64": encode((folder / "AMK_Keyboard_App_Store_2026.mobileprovision").read_bytes()),
        "ASC_KEY_ID": args.key_id,
        "ASC_ISSUER_ID": args.issuer_id,
        "ASC_PRIVATE_KEY_BASE64": encode(api_key),
    }
    if any(len(value.encode()) > 48000 for value in values.values()):
        raise ValueError("Signing secret exceeds GitHub's secret size limit")
    print("Local preflight passed for", len(values), "signing/upload secrets.")
    if not args.upload:
        print("No network access or secret upload requested.")
        return
    result = subprocess.run(
        ["git", "credential", "fill"], cwd=ROOT, input="protocol=https\nhost=github.com\n\n",
        capture_output=True, text=True, check=True,
    )
    credential = dict(line.split("=", 1) for line in result.stdout.splitlines() if "=" in line)
    token = credential.get("password")
    if not token:
        raise ValueError("Configured GitHub credential is unavailable")

    def api(path, method="GET", data=None):
        body = json.dumps(data).encode() if data is not None else None
        request = urllib.request.Request(
            "https://api.github.com/repos/" + REPOSITORY + path, method=method, data=body,
            headers={"Authorization": "Bearer " + token, "Accept": "application/vnd.github+json",
                     "Content-Type": "application/json", "User-Agent": "AMK-signing-setup"},
        )
        with urllib.request.urlopen(request, timeout=45) as response:
            return json.loads(response.read() or "null")

    repository = api("")
    if repository["full_name"] != REPOSITORY or not repository["private"]:
        raise ValueError("Signing secrets require the authorized private AMK repository")
    key_info = api("/actions/secrets/public-key")
    box = public.SealedBox(public.PublicKey(key_info["key"], encoding.Base64Encoder()))
    for name, value in values.items():
        encrypted = encode(box.encrypt(value.encode()))
        api("/actions/secrets/" + name, "PUT", {"encrypted_value": encrypted, "key_id": key_info["key_id"]})
        print("Stored encrypted secret:", name)
    present = {item["name"] for item in api("/actions/secrets")["secrets"]}
    if not set(values) <= present:
        raise ValueError("Secret name verification failed")
    print("All eight secret names verified. Values remain concealed.")


if __name__ == "__main__":
    try:
        main()
    except urllib.error.HTTPError as error:
        raise SystemExit("GitHub secret configuration failed with HTTP " + str(error.code))
