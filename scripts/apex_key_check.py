#!/usr/bin/env python3
# Every APEX the build signs must carry the builder's own keys: the payload public key must be
# one of <keydir>/*.avbpubkey and the container certificate one of <keydir>/*.x509.pem.
# Anything else was signed with a key from the source tree, whose private half is public.
# usage: apex_key_check.py <keydir> <apksigner.jar> <java> <dir with apex files>...
# Not checked (prebuilts, signed by their makers): the CTS shim and product APEXes named
# com.google.*.
import glob, hashlib, io, os, re, subprocess, sys, tempfile, zipfile
keydir, apksigner, java, roots = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
pubs = {hashlib.sha256(open(f, "rb").read()).hexdigest() for f in glob.glob(keydir + "/*.avbpubkey")}
certs = set()
for f in glob.glob(keydir + "/*.x509.pem"):
    out = subprocess.run(["openssl", "x509", "-in", f, "-noout", "-fingerprint", "-sha256"],
                         capture_output=True, text=True, check=True).stdout
    certs.add(out.split("=")[1].strip().replace(":", "").lower())
SKIP = re.compile(r"^(com\.android\.apex\.cts\.shim|com\.google\..*)$")
total = bad = 0
for root in roots:
    for path in sorted(glob.glob(root + "/*.apex") + glob.glob(root + "/*.capex")):
        name = os.path.basename(path).rsplit(".", 1)[0]
        if SKIP.match(name):
            print("skipped (prebuilt)", name)
            continue
        total += 1
        with tempfile.TemporaryDirectory() as tmp:
            inner = path
            if path.endswith(".capex"):
                inner = os.path.join(tmp, "original.apex")
                with open(inner, "wb") as o:
                    o.write(zipfile.ZipFile(path).read("original_apex"))
            pub = hashlib.sha256(zipfile.ZipFile(inner).read("apex_pubkey")).hexdigest()
            out = subprocess.run([java, "-jar", apksigner, "verify", "--print-certs",
                                  "--min-sdk-version", "30", inner], capture_output=True, text=True).stdout
            m = re.search(r"Signer #1 certificate SHA-256 digest: (\w+)", out)
            cert = m.group(1) if m else None
        why = []
        if pub not in pubs: why.append("payload key is not ours")
        if cert not in certs: why.append("container certificate is not ours")
        if why:
            bad += 1
            print("TESTKEY", name, "; ".join(why))
print("apexes", total, "not on our keys", bad, "our payload keys", len(pubs), "our certificates", len(certs))
