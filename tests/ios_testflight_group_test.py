"""Every TestFlight upload joins "AMK RC12 Internal" and is checked there (scripts/asc_testflight_group.py), offline."""
import base64, importlib.util, json, pathlib, shutil, subprocess, tempfile, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('asc_testflight_group', ROOT / 'scripts/asc_testflight_group.py')
g = importlib.util.module_from_spec(spec); spec.loader.exec_module(g)


class FakeASC:
    """Answers the calls add_to_group makes, in order; records the POST."""
    def __init__(self, states, listed_after_post=True):
        self.states, self.listed_after_post, self.posted = list(states), listed_after_post, []

    def call(self, method, path, body=None):
        if path.startswith('/v1/apps?'):
            assert 'com.emili.amk' in path; return {'data': [{'id': 'APP'}]}
        if path.startswith('/v1/betaGroups?'):
            assert 'AMK+RC12+Internal' in path or 'AMK%20RC12%20Internal' in path; return {'data': [{'id': 'GROUP'}]}
        if path.startswith('/v1/builds?'):
            state = self.states.pop(0) if self.states else 'VALID'
            return {'data': [] if state is None else [{'id': 'BUILD', 'attributes': {'processingState': state}}]}
        if method == 'POST':
            self.posted.append((path, body)); return {}
        if path.startswith('/v1/betaGroups/GROUP/relationships/builds'):
            return {'data': [{'id': 'BUILD'}] if self.posted and self.listed_after_post else [{'id': 'OTHER'}]}
        raise AssertionError(path)


def quiet(*args, **kwargs):
    pass


class GroupFlow(unittest.TestCase):
    def test_waits_for_processing_then_adds_and_checks(self):
        fake, slept = FakeASC([None, 'PROCESSING', 'VALID']), []
        self.assertEqual(g.add_to_group(fake, '1.0.4', '60', sleep=slept.append, log=quiet), 'BUILD')
        self.assertEqual(fake.posted, [('/v1/betaGroups/GROUP/relationships/builds', {'data': [{'type': 'builds', 'id': 'BUILD'}]})])
        self.assertEqual(len(slept), 2)

    def test_fails_when_the_group_does_not_list_the_build(self):
        with self.assertRaises(ValueError):
            g.add_to_group(FakeASC(['VALID'], listed_after_post=False), '1.0.4', '60', sleep=lambda s: None, log=quiet)

    def test_fails_on_invalid_build_or_timeout(self):
        with self.assertRaises(ValueError):
            g.add_to_group(FakeASC(['INVALID']), '1.0.4', '60', sleep=lambda s: None, log=quiet)
        with self.assertRaises(ValueError):
            g.add_to_group(FakeASC(['PROCESSING'] * 10), '1.0.4', '60', wait_seconds=60, poll=30, sleep=lambda s: None, log=quiet)

    def test_upload_script_calls_it(self):
        source = (ROOT / 'scripts/ios-testflight.py').read_text(encoding='utf-8')
        upload = source.index('"--upload-app"'); call = source.index('group.add_to_group(')
        self.assertLess(upload, call)


@unittest.skipUnless(shutil.which('openssl'), 'no openssl')
class Signature(unittest.TestCase):
    def test_es256_token_verifies(self):
        with tempfile.TemporaryDirectory() as folder:
            key, pub = pathlib.Path(folder) / 'key.p8', pathlib.Path(folder) / 'pub.pem'
            subprocess.run(['openssl', 'ecparam', '-name', 'prime256v1', '-genkey', '-noout', '-out', str(key)], check=True, capture_output=True)
            subprocess.run(['openssl', 'ec', '-in', str(key), '-pubout', '-out', str(pub)], check=True, capture_output=True)
            jwt = g.token('ABCDEFGHIJ', 'issuer-id', key, now=1_800_000_000)
            header, payload, signature = jwt.split('.')
            pad = lambda s: s + '=' * (-len(s) % 4)
            self.assertEqual(json.loads(base64.urlsafe_b64decode(pad(header))), {'alg': 'ES256', 'kid': 'ABCDEFGHIJ', 'typ': 'JWT'})
            claims = json.loads(base64.urlsafe_b64decode(pad(payload)))
            self.assertEqual((claims['aud'], claims['exp'] - claims['iat']), ('appstoreconnect-v1', 1200))
            raw = base64.urlsafe_b64decode(pad(signature)); self.assertEqual(len(raw), 64)
            def integer(b):
                b = b.lstrip(b'\x00') or b'\x00'
                if b[0] & 0x80: b = b'\x00' + b
                return b'\x02' + bytes([len(b)]) + b
            body = integer(raw[:32]) + integer(raw[32:]); der = b'\x30' + bytes([len(body)]) + body
            sig = pathlib.Path(folder) / 'sig.der'; sig.write_bytes(der)
            ok = subprocess.run(['openssl', 'dgst', '-sha256', '-verify', str(pub), '-signature', str(sig)],
                                input=(header + '.' + payload).encode(), capture_output=True)
            self.assertEqual(ok.returncode, 0, ok.stdout + ok.stderr)


if __name__ == '__main__':
    unittest.main()
