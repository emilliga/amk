"""After an upload, put the build in the TestFlight group and prove it is there (App Store Connect API, stdlib only).

Owner, 12 Dec 2026: "Yes, add every build to the group". Builds 55-59 were uploaded but never added to "AMK RC12 Internal", so
TestFlight never offered them and the iPhone stayed on 1.0.2 (51). scripts/ios-testflight.py calls add_to_group() after
`altool --upload-app`. It waits for Apple to finish processing the build, adds it to the group, reads the group back, and
raises (failing the Codemagic workflow) when the build is not in it. tests/ios_testflight_group_test.py runs it offline.

    python3 scripts/asc_testflight_group.py <version> <build number>     # on the Mac runner, with ASC_* in the environment
"""
import base64, json, os, subprocess, sys, tempfile, time, urllib.parse, urllib.request
from pathlib import Path

API = "https://api.appstoreconnect.apple.com"
APP_ID = "com.emili.amk"
GROUP = "AMK RC12 Internal"


def b64url(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def der_to_raw(signature, size=32):
    """ECDSA DER (SEQUENCE of two INTEGERs, as openssl writes it) to the fixed r||s form JWT ES256 needs."""
    if signature[0] != 0x30:
        raise ValueError("not a DER signature")
    at = 2 if signature[1] < 0x80 else 2 + (signature[1] & 0x7F)
    parts = []
    for _ in range(2):
        if signature[at] != 0x02:
            raise ValueError("not a DER integer")
        length = signature[at + 1]
        value = signature[at + 2:at + 2 + length].lstrip(b"\x00")
        if len(value) > size:
            raise ValueError("integer too long")
        parts.append(value.rjust(size, b"\x00"))
        at += 2 + length
    return parts[0] + parts[1]


def token(key_id, issuer, key_path, now=None, sign=None):
    """A 20-minute App Store Connect JWT signed ES256 with the .p8 key (via openssl; no third-party modules)."""
    now = int(now if now is not None else time.time())
    header = b64url(json.dumps({"alg": "ES256", "kid": key_id, "typ": "JWT"}, separators=(",", ":")).encode())
    payload = b64url(json.dumps({"iss": issuer, "iat": now, "exp": now + 1200, "aud": "appstoreconnect-v1"}, separators=(",", ":")).encode())
    message = (header + "." + payload).encode()
    if sign is None:
        sign = lambda data: subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(key_path), "-binary"], input=data,
                                           check=True, capture_output=True).stdout
    return header + "." + payload + "." + b64url(der_to_raw(sign(message)))


class Client:
    def __init__(self, bearer, opener=None):
        self.bearer, self.opener = bearer, opener or urllib.request.urlopen

    def call(self, method, path, body=None):
        request = urllib.request.Request(API + path, method=method, data=None if body is None else json.dumps(body).encode(),
                                         headers={"Authorization": "Bearer " + self.bearer, "Content-Type": "application/json"})
        with self.opener(request) as response:
            text = response.read()
        return json.loads(text) if text else {}


def query(**params):
    return "?" + urllib.parse.urlencode(params)


def add_to_group(client, version, number, wait_seconds=1500, poll=30, sleep=time.sleep, log=print):
    """Waits for the build to be VALID, adds it to GROUP, and checks the group lists it. Returns the build id."""
    apps = client.call("GET", "/v1/apps" + query(**{"filter[bundleId]": APP_ID}))["data"]
    if not apps:
        raise ValueError(f"No App Store Connect app for {APP_ID}.")
    app = apps[0]["id"]
    groups = client.call("GET", "/v1/betaGroups" + query(**{"filter[app]": app, "filter[name]": GROUP}))["data"]
    if not groups:
        raise ValueError(f'TestFlight group "{GROUP}" not found.')
    group = groups[0]["id"]
    waited, build = 0, None
    while True:
        found = client.call("GET", "/v1/builds" + query(**{"filter[app]": app, "filter[version]": number,
                                                            "filter[preReleaseVersion.version]": version}))["data"]
        state = found[0]["attributes"].get("processingState") if found else None
        if state == "VALID":
            build = found[0]["id"]; break
        if state in ("FAILED", "INVALID"):
            raise ValueError(f"Build {version} ({number}) processing ended {state}.")
        if waited >= wait_seconds:
            raise ValueError(f"Build {version} ({number}) not processed after {wait_seconds} s (state {state}).")
        log(f"Waiting for Apple to process {version} ({number}): {state or 'not listed yet'}", flush=True)
        sleep(poll); waited += poll
    client.call("POST", f"/v1/betaGroups/{group}/relationships/builds", {"data": [{"type": "builds", "id": build}]})
    listed = client.call("GET", f"/v1/betaGroups/{group}/relationships/builds" + query(limit=200))["data"]
    if not any(item["id"] == build for item in listed):
        raise ValueError(f'Build {version} ({number}) is not in "{GROUP}" after adding it.')
    log(f'Build {version} ({number}) is in TestFlight group "{GROUP}".', flush=True)
    return build


def main(version, number):
    key_id, issuer = os.environ["ASC_KEY_ID"], os.environ["ASC_ISSUER_ID"]
    with tempfile.TemporaryDirectory(prefix="amk-asc-") as folder:
        key = Path(folder) / "key.p8"
        key.write_bytes(base64.b64decode("".join(os.environ["ASC_PRIVATE_KEY_BASE64"].split()), validate=True))
        key.chmod(0o600)
        bearer = token(key_id, issuer, key)
    add_to_group(Client(bearer), version, number)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    try:
        main(sys.argv[1], sys.argv[2])
    except (ValueError, KeyError, OSError) as error:
        print(f"TestFlight group check failed: {error}", file=sys.stderr)
        sys.exit(1)
