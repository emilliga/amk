"""Prepare a local encrypted private key and public Apple Distribution CSR.

Usage: python scripts/prepare-ios-signing-request.py <owner-private-signing-folder>
Requires cryptography. Never writes keys to the repository or prints passwords.
Creating an Apple certificate from this CSR is a separate account action.
"""
import pathlib,secrets,sys
from cryptography import x509
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID
folder=pathlib.Path(sys.argv[1]).resolve();root=pathlib.Path(__file__).resolve().parents[1]
if folder==root or root in folder.parents:raise ValueError('Keep signing material outside the repository')
folder.mkdir(parents=True,exist_ok=True)
private=folder/'ios-distribution.key.pem';password_file=folder/'ios-distribution-key.pwd';request=folder/'ios-distribution.csr'
if private.exists():
    key=serialization.load_pem_private_key(private.read_bytes(),password=password_file.read_bytes())
else:
    key=rsa.generate_private_key(public_exponent=65537,key_size=2048)
    password=secrets.token_urlsafe(40).encode()
    password_file.write_bytes(password)
    private.write_bytes(key.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.BestAvailableEncryption(password)))
csr=x509.CertificateSigningRequestBuilder().subject_name(x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,'AMK Distribution')])).sign(key,hashes.SHA256())
assert csr.is_signature_valid
request.write_bytes(csr.public_bytes(serialization.Encoding.PEM))
print('Public certificate request prepared:',request)
print('Encrypted private key remains in the owner-private signing folder. No Apple credential has been issued.')
