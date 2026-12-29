import glob, re, subprocess, sys, os
fwk = sys.argv[1]; roots = sys.argv[2:]   # each: <dir containing priv-app and etc/permissions>
levels = {}
for m in re.finditer(r'<permission\s([^>]*)>', open(fwk).read(), re.S):
    a = m.group(1)
    n = re.search(r'android:name="([^"]+)"', a); l = re.search(r'android:protectionLevel="([^"]+)"', a)
    if n: levels[n.group(1)] = l.group(1) if l else "normal"
total = bad = 0
for root in roots:
    xml = "".join(open(f, errors="replace").read() for f in glob.glob(root + "/etc/permissions/*.xml"))
    for apk in sorted(glob.glob(root + "/priv-app/*/*.apk")):
        out = subprocess.run(["aapt2", "dump", "permissions", apk], capture_output=True, text=True).stdout
        pkg = re.search(r"package: (\S+)", out).group(1)
        asked = set(re.findall(r"uses-permission(?:-sdk-23)?: name='([^']+)'", out))
        allowed = set()
        for block in re.findall(r'<privapp-permissions\s+package="%s"\s*>(.*?)</privapp-permissions>' % re.escape(pkg), xml, re.S):
            allowed.update(re.findall(r'<(?:deny-)?permission\s+name="([^"]+)"', block))
        miss = sorted(p for p in asked if {"privileged", "system"} & set(levels.get(p, "").split("|")) and p not in allowed)
        total += 1
        if miss: bad += 1; print("MISSING", os.path.relpath(apk, root), pkg, " ".join(miss))
    print("checked", root)
print("apps", total, "with missing", bad, "framework perms known", len(levels))
