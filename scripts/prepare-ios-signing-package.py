"""Preflight downloaded Apple credentials and build an encrypted local PKCS#12.

Usage: python scripts/prepare-ios-signing-package.py <private-folder> <downloads-folder>
Requires cryptography. Inputs and generated credentials must remain outside Git.
This preflight checks the embedded profile plist; macOS security cms decodes it
again in ios-testflight.py before signing. Never prints private material.
"""
import datetime
import pathlib
import plistlib
import secrets
import shutil
import sys

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

TEAM = "NWAFDV5P22"
BUNDLES = {
    "com.emili.amk": "AMK_App_Store_2026.mobileprovision",
    "com.emili.amk.keyboard": "AMK_Keyboard_App_Store_2026.mobileprovision",
}


def main():
    folder = pathlib.Path(sys.argv[1]).resolve()
    source = pathlib.Path(sys.argv[2]).resolve()
    root = pathlib.Path(__file__).resolve().parents[1]
    if folder == root or root in folder.parents:
        raise ValueError("Keep signing material outside the repository")
    now = datetime.datetime.now(datetime.timezone.utc)
    cert_bytes = (source / "distribution.cer").read_bytes()
    cert = x509.load_der_x509_certificate(cert_bytes)
    key = serialization.load_pem_private_key(
        (folder / "ios-distribution.key.pem").read_bytes(),
        password=(folder / "ios-distribution-key.pwd").read_bytes(),
    )
    if key.public_key().public_numbers() != cert.public_key().public_numbers():
        raise ValueError("Certificate does not match the existing signing key")
    if not cert.not_valid_before_utc <= now < cert.not_valid_after_utc:
        raise ValueError("Distribution certificate is not currently valid")
    if [a.value for a in cert.subject.get_attributes_for_oid(NameOID.ORGANIZATIONAL_UNIT_NAME)] != [TEAM]:
        raise ValueError("Unexpected certificate team")
    if ExtendedKeyUsageOID.CODE_SIGNING not in cert.extensions.get_extension_for_class(x509.ExtendedKeyUsage).value:
        raise ValueError("Certificate is not for code signing")
    profiles = []
    for bundle, name in BUNDLES.items():
        data = (source / name).read_bytes()
        start = data.index(b"<?xml")
        end = data.index(b"</plist>", start) + len(b"</plist>")
        profile = plistlib.loads(data[start:end])
        entitlements = profile["Entitlements"]
        if profile["TeamIdentifier"] != [TEAM] or entitlements.get("application-identifier") != TEAM + "." + bundle:
            raise ValueError("Unexpected profile team or bundle: " + name)
        if profile["ExpirationDate"] <= now.replace(tzinfo=None):
            raise ValueError("Expired profile: " + name)
        if "ProvisionedDevices" in profile or profile.get("ProvisionsAllDevices") or entitlements.get("get-task-allow"):
            raise ValueError("Profile is not App Store distribution: " + name)
        if cert_bytes not in profile["DeveloperCertificates"]:
            raise ValueError("Profile does not contain the approved certificate: " + name)
        profiles.append((name, data))
        print("Validated", bundle, profile["Name"], profile["UUID"])
    password_path = folder / "ios-distribution-p12.pwd"
    password = password_path.read_bytes() if password_path.exists() else secrets.token_urlsafe(40).encode()
    p12 = pkcs12.serialize_key_and_certificates(
        b"AMK Distribution", key, cert, None, serialization.BestAvailableEncryption(password)
    )
    loaded_key, loaded_cert, _ = pkcs12.load_key_and_certificates(p12, password)
    if loaded_cert.fingerprint(hashes.SHA256()) != cert.fingerprint(hashes.SHA256()) or loaded_key.public_key().public_numbers() != key.public_key().public_numbers():
        raise ValueError("PKCS#12 round trip failed")
    password_path.write_bytes(password)
    (folder / "ios-distribution.p12").write_bytes(p12)
    for name, data in profiles:
        (folder / name).write_bytes(data)
    if (source / "distribution.cer").resolve() != (folder / "distribution.cer").resolve():
        shutil.copyfile(source / "distribution.cer", folder / "distribution.cer")
    print("Certificate/key match and encrypted PKCS#12 round trip passed.")
    print("Signing package saved privately outside Git. Nothing uploaded.")


if __name__ == "__main__":
    main()
