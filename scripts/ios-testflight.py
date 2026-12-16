"""Run on an ephemeral macOS runner. Credentials come only from GitHub secrets."""
import base64
import datetime
import hashlib
import shutil
import os
from pathlib import Path
import plistlib
import re
import secrets
import shlex
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
APP_ID = "com.emili.amk"
KEYBOARD_ID = APP_ID + ".keyboard"
REQUIRED = (
    "APPLE_TEAM_ID", "IOS_DISTRIBUTION_P12_BASE64", "IOS_DISTRIBUTION_P12_PASSWORD",
    "IOS_APP_PROFILE_BASE64", "IOS_KEYBOARD_PROFILE_BASE64", "ASC_KEY_ID",
    "ASC_ISSUER_ID", "ASC_PRIVATE_KEY_BASE64", "AMK_BUILD_NUMBER", "AMK_PHRASE_TRANSLATION_HOST",
)
MIN_IOS_SDK_MAJOR = 27


def run(*args, capture=False, env=None):
    return subprocess.run(args, check=True, capture_output=capture, env=env)


def decode(name, path):
    path.write_bytes(base64.b64decode("".join(os.environ[name].split()), validate=True))
    path.chmod(0o600)


def verify_exported_sdk(ipa):
    bundle_plists = (
        "Payload/AMK.app/Info.plist",
        "Payload/AMK.app/PlugIns/AMKKeyboard.appex/Info.plist",
    )
    with zipfile.ZipFile(ipa) as archive:
        for path in bundle_plists:
            metadata = plistlib.loads(archive.read(path))
            sdk = metadata.get("DTSDKName", "")
            version = re.fullmatch(r"iphoneos([0-9]+)(?:\.[0-9]+)*", sdk)
            if not version or int(version[1]) < MIN_IOS_SDK_MAJOR:
                raise ValueError(f"{metadata['CFBundleIdentifier']} must be built with the iOS {MIN_IOS_SDK_MAJOR} SDK or later. Found: {sdk!r}.")
            print(f"{metadata['CFBundleIdentifier']}: {sdk}, minimum iOS {metadata.get('MinimumOSVersion', 'unknown')}", flush=True)


def main():
    missing = [name for name in REQUIRED if not os.environ.get(name)]
    if missing:
        raise ValueError("Configure missing repository secrets/input: " + ", ".join(missing))
    number = os.environ["AMK_BUILD_NUMBER"]
    if not re.fullmatch(r"[1-9][0-9]{0,8}", number) or int(number) < 13:
        raise ValueError("Use a new integer build number of at least 13.")
    if sys.platform != "darwin":
        raise ValueError("This script runs on the GitHub macOS runner, not Windows.")
    sdk = run("xcrun", "--sdk", "iphoneos", "--show-sdk-version", capture=True).stdout.decode().strip()
    if not re.fullmatch(r"[0-9]+(?:\.[0-9]+)*", sdk) or int(sdk.split(".")[0]) < MIN_IOS_SDK_MAJOR:
        raise ValueError(f"Select an Xcode with the iOS {MIN_IOS_SDK_MAJOR} SDK or later. Found iOS SDK {sdk!r}.")
    if not re.fullmatch(r"[A-Z0-9]{10}", os.environ["APPLE_TEAM_ID"]):
        raise ValueError("APPLE_TEAM_ID must be the 10-character Apple team ID.")
    if not re.fullmatch(r"[A-Z0-9]{10}", os.environ["ASC_KEY_ID"]):
        raise ValueError("ASC_KEY_ID must be the 10-character API key ID.")
    phrase_host = os.environ["AMK_PHRASE_TRANSLATION_HOST"]
    if len(phrase_host) > 253 or not re.fullmatch(r"(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+run\.app", phrase_host):
        raise ValueError("AMK_PHRASE_TRANSLATION_HOST must be a Cloud Run hostname.")
    os.chdir(ROOT)
    team = os.environ["APPLE_TEAM_ID"]
    project = ROOT / "ios/AMK.xcodeproj/project.pbxproj"
    original = project.read_bytes()
    old_keychains = shlex.split(run("security", "list-keychains", "-d", "user", capture=True).stdout.decode())
    installed_profiles = []
    keychain_created = False
    with tempfile.TemporaryDirectory(prefix="amk-sign-", dir=os.environ.get("RUNNER_TEMP")) as tmp:
        temp = Path(tmp)
        keychain = str(temp / "signing.keychain-db")
        password = secrets.token_urlsafe(32)
        try:
            cert = temp / "distribution.p12"
            decode("IOS_DISTRIBUTION_P12_BASE64", cert)
            run("security", "create-keychain", "-p", password, keychain, capture=True)
            keychain_created = True
            run("security", "set-keychain-settings", "-lut", "21600", keychain)
            run("security", "unlock-keychain", "-p", password, keychain, capture=True)
            run("security", "import", str(cert), "-P", os.environ["IOS_DISTRIBUTION_P12_PASSWORD"],
                "-A", "-t", "cert", "-f", "pkcs12", "-k", keychain, capture=True)
            run("security", "set-key-partition-list", "-S", "apple-tool:,apple:,codesign:",
                "-k", password, keychain, capture=True)
            run("security", "list-keychains", "-d", "user", "-s", keychain, *old_keychains)
            profiles = {}
            profile_dir = Path.home() / "Library/MobileDevice/Provisioning Profiles"
            profile_dir.mkdir(parents=True, exist_ok=True)
            for bundle, secret_name in [(APP_ID, "IOS_APP_PROFILE_BASE64"),
                                        (KEYBOARD_ID, "IOS_KEYBOARD_PROFILE_BASE64")]:
                source = temp / (bundle + ".mobileprovision")
                decode(secret_name, source)
                profile = plistlib.loads(run("security", "cms", "-D", "-i", str(source), capture=True).stdout)
                entitlements = profile["Entitlements"]
                if profile["TeamIdentifier"] != [team]:
                    raise ValueError("Provisioning profile team does not match APPLE_TEAM_ID.")
                prefixes = profile.get("ApplicationIdentifierPrefix", [team])
                if entitlements.get("application-identifier") not in [p + "." + bundle for p in prefixes]:
                    raise ValueError("Provisioning profile must match " + bundle)
                if "ProvisionedDevices" in profile or profile.get("ProvisionsAllDevices") or entitlements.get("get-task-allow"):
                    raise ValueError("Use App Store distribution profiles, not development/ad hoc/enterprise profiles.")
                if profile["ExpirationDate"] <= datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None):
                    raise ValueError("Provisioning profile has expired.")
                uuid = profile["UUID"]
                if not re.fullmatch(r"[0-9A-Fa-f-]{36}", uuid):
                    raise ValueError("Invalid provisioning profile UUID.")
                target = profile_dir / (uuid + ".mobileprovision")
                if target.exists():
                    raise ValueError("Expected a clean ephemeral runner; a profile already exists.")
                target.write_bytes(source.read_bytes())
                installed_profiles.append(target)
                profiles[bundle] = uuid

            # Set per-target profiles only in this disposable checkout. Never commit signing configuration.
            pattern = r'(buildSettings = \{)([^{}]*)(\}; name = Release;)'
            configured = set()

            def signing(match):
                settings = match[2]
                bundle = re.search(r'PRODUCT_BUNDLE_IDENTIFIER = "([^"]+)";', settings)
                if not bundle or bundle[1] not in profiles:
                    return match[0]
                configured.add(bundle[1])
                settings = re.sub(r'CODE_SIGN_STYLE = "Automatic";', 'CODE_SIGN_STYLE = "Manual";', settings)
                settings += (f'DEVELOPMENT_TEAM = "{team}";CODE_SIGN_IDENTITY = "Apple Distribution";'
                             f'PROVISIONING_PROFILE_SPECIFIER = "{profiles[bundle[1]]}";')
                return match[1] + settings + match[3]

            updated = re.sub(pattern, signing, original.decode())
            if configured != set(profiles):
                raise ValueError("Could not configure both app and extension Release targets.")
            project.write_text(updated)
            export_options = temp / "ExportOptions.plist"
            export_options.write_bytes(plistlib.dumps({
                "method": "app-store-connect", "signingStyle": "manual", "teamID": team,
                "provisioningProfiles": profiles, "signingCertificate": "Apple Distribution",
                "manageAppVersionAndBuildNumber": False,
            }))
            archive = temp / "AMK.xcarchive"
            export = temp / "export"
            run("xcodebuild", "-version")
            run("xcodebuild", "-project", "ios/AMK.xcodeproj", "-scheme", "AMK",
                "-configuration", "Release", "-destination", "generic/platform=iOS",
                "-archivePath", str(archive), "CURRENT_PROJECT_VERSION=" + number,
                "AMK_PHRASE_TRANSLATION_HOST=" + phrase_host, "archive")
            run("xcodebuild", "-exportArchive", "-archivePath", str(archive),
                "-exportOptionsPlist", str(export_options), "-exportPath", str(export))
            ipas = list(export.glob("*.ipa"))
            if len(ipas) != 1:
                raise ValueError("Expected one signed IPA after export.")
            verify_exported_sdk(ipas[0])
            artifacts = ROOT / "build/testflight"
            artifacts.mkdir(parents=True, exist_ok=True)
            version = plistlib.loads((ROOT / "ios/App/Info.plist").read_bytes())["CFBundleShortVersionString"]
            installer = artifacts / ("AMK-" + version + "-" + number + ".ipa")
            shutil.copyfile(ipas[0], installer)
            digest = hashlib.sha256(installer.read_bytes()).hexdigest()
            (artifacts / "SHA256SUMS.txt").write_text(digest + "  " + installer.name + "\n")
            print("Signed artifact:", installer.name, installer.stat().st_size, "bytes; SHA-256", digest)
            keydir = temp / "private_keys"
            keydir.mkdir(mode=0o700)
            decode("ASC_PRIVATE_KEY_BASE64", keydir / ("AuthKey_" + os.environ["ASC_KEY_ID"] + ".p8"))
            env = dict(os.environ, API_PRIVATE_KEYS_DIR=str(keydir))
            run("xcrun", "altool", "--validate-app", "-f", str(ipas[0]), "-t", "ios",
                "--apiKey", os.environ["ASC_KEY_ID"], "--apiIssuer", os.environ["ASC_ISSUER_ID"], env=env)
            run("xcrun", "altool", "--upload-app", "-f", str(ipas[0]), "-t", "ios",
                "--apiKey", os.environ["ASC_KEY_ID"], "--apiIssuer", os.environ["ASC_ISSUER_ID"], env=env)
            print("Upload accepted; no App Review submission was made.", flush=True)
            # Owner, 12 Dec 2026: every build goes to "AMK RC12 Internal", checked through the API (asc_testflight_group.py).
            import importlib.util
            spec = importlib.util.spec_from_file_location("asc_testflight_group", ROOT / "scripts/asc_testflight_group.py")
            group = importlib.util.module_from_spec(spec); spec.loader.exec_module(group)
            bearer = group.token(os.environ["ASC_KEY_ID"], os.environ["ASC_ISSUER_ID"], keydir / ("AuthKey_" + os.environ["ASC_KEY_ID"] + ".p8"))
            group.add_to_group(group.Client(bearer), version, number)
        finally:
            project.write_bytes(original)
            for path in installed_profiles:
                path.unlink(missing_ok=True)
            if keychain_created:
                subprocess.run(["security", "list-keychains", "-d", "user", "-s", *old_keychains], check=False, capture_output=True)
                subprocess.run(["security", "delete-keychain", keychain], check=False, capture_output=True)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError:
        # Do not print command arguments: security commands contain passwords.
        print("An Apple tool failed; inspect the preceding tool output. Credentials were cleaned up.", file=sys.stderr)
        sys.exit(1)
    except ValueError as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
