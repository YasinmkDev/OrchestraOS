#!/usr/bin/env python3
"""Minimal Maven dependency resolver for the manual APK pipeline.

Walks POMs from Google Maven + Maven Central starting at seed artifacts,
using the Firebase BoM's dependencyManagement as the global version map.
Downloads each artifact (aar/jar) into an output dir and prints the list.
Not a Gradle replacement — just enough for firebase-ai + appcheck.
"""
import os
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
GOOGLE = "https://dl.google.com/dl/android/maven2"
CENTRAL = "https://repo1.maven.org/maven2"
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)


def repo_for(group):
    if group.startswith(("com.google.", "androidx.", "com.android.")):
        return GOOGLE
    return CENTRAL


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "orchestra-resolver/1.0"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def pom_url(g, a, v):
    return f"{repo_for(g)}/{g.replace('.', '/')}/{a}/{v}/{a}-{v}.pom"


def artifact_url(g, a, v, ext):
    return f"{repo_for(g)}/{g.replace('.', '/')}/{a}/{v}/{a}-{v}.{ext}"


def text(el, path):
    n = el.find(path, NS)
    return n.text.strip() if n is not None and n.text else None


def parse_pom(data):
    root = ET.fromstring(data)
    props = {}
    pel = root.find("m:properties", NS)
    if pel is not None:
        for child in pel:
            props[child.tag.split("}")[-1]] = (child.text or "").strip()
    parent = root.find("m:parent", NS)
    parent_gav = None
    if parent is not None:
        parent_gav = (text(parent, "m:groupId"), text(parent, "m:artifactId"), text(parent, "m:version"))
    props.setdefault("project.version", text(root, "m:version") or (parent_gav[2] if parent_gav else ""))
    props.setdefault("project.groupId", text(root, "m:groupId") or (parent_gav[0] if parent_gav else ""))

    def sub(val):
        if val is None:
            return None
        return re.sub(r"\$\{([^}]+)\}", lambda m: props.get(m.group(1), m.group(0)), val)

    dep_mgmt = {}
    dm = root.find("m:dependencyManagement/m:dependencies", NS)
    if dm is not None:
        for d in dm.findall("m:dependency", NS):
            g, a = sub(text(d, "m:groupId")), sub(text(d, "m:artifactId"))
            v, t = sub(text(d, "m:version")), text(d, "m:type") or "jar"
            if g and a and v:
                dep_mgmt[(g, a)] = (v, t)
    deps = []
    dl = root.find("m:dependencies", NS)
    if dl is not None:
        for d in dl.findall("m:dependency", NS):
            g, a = sub(text(d, "m:groupId")), sub(text(d, "m:artifactId"))
            v = sub(text(d, "m:version"))
            scope = text(d, "m:scope") or "compile"
            optional = (text(d, "m:optional") or "false") == "true"
            t = text(d, "m:type") or "jar"
            if g and a:
                deps.append((g, a, v, scope, optional, t))
    return parent_gav, dep_mgmt, deps, sub


# --- BoM as global version map -------------------------------------------
bom_data = fetch(pom_url("com.google.firebase", "firebase-bom", "35.2.0"))
_, bom_mgmt, _, _ = parse_pom(bom_data)
VERSIONS = {k: v for k, (v, _t) in bom_mgmt.items()}
print(f"BoM 35.2.0 manages {len(VERSIONS)} artifacts", file=sys.stderr)

SEEDS = [
    ("com.google.firebase", "firebase-ai"),
    ("com.google.firebase", "firebase-appcheck"),
    ("com.google.firebase", "firebase-appcheck-debug"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-play-services"),
]
VERSIONS[("org.jetbrains.kotlinx", "kotlinx-coroutines-play-services")] = "1.9.0"
SKIP_GROUPS = {"com.google.firebase"}  # only skip specific artifacts below
SKIP = {
    ("com.google.firebase", "firebase-appcheck-playintegrity"),
    ("com.google.android.gms", "play-services-measurement"),
    ("com.google.android.gms", "play-services-measurement-api"),
    ("com.google.android.gms", "play-services-measurement-sdk"),
    ("com.google.android.gms", "play-services-measurement-impl"),
    ("com.google.android.gms", "play-services-measurement-sdk-api"),
    ("com.google.android.gms", "play-services-measurement-base"),
    ("com.google.firebase", "firebase-analytics"),
    ("com.google.firebase", "firebase-analytics-ktx"),
}

seen = {}
queue = list(SEEDS)
resolved_order = []
while queue:
    g, a = queue.pop(0)
    if (g, a) in seen or (g, a) in SKIP:
        continue
    v = VERSIONS.get((g, a))
    if not v:
        print(f"!! no version known for {g}:{a} — skipped", file=sys.stderr)
        continue
    seen[(g, a)] = v
    try:
        data = fetch(pom_url(g, a, v))
    except Exception as e:
        print(f"!! POM fetch failed {g}:{a}:{v}: {e}", file=sys.stderr)
        continue
    parent_gav, dep_mgmt, deps, _sub = parse_pom(data)
    for (dg, da), (dv, _dt) in dep_mgmt.items():
        VERSIONS.setdefault((dg, da), dv)
    if parent_gav and parent_gav[2]:
        try:
            pdata = fetch(pom_url(*parent_gav))
            _, p_mgmt, _, _ = parse_pom(pdata)
            for (dg, da), (dv, _dt) in p_mgmt.items():
                VERSIONS.setdefault((dg, da), dv)
        except Exception:
            pass
    packaging = "jar"
    resolved_order.append((g, a, v))
    for (dg, da, dv, scope, optional, dtype) in deps:
        if optional or scope in ("test", "provided", "import", "system"):
            continue
        if dv:
            VERSIONS.setdefault((dg, da), dv)
        if (dg, da) not in seen and (dg, da) not in SKIP:
            queue.append((dg, da))

# --- download artifacts ----------------------------------------------------
for (g, a, v) in resolved_order:
    # type from BoM mgmt if present (aar vs jar)
    _bv, btype = bom_mgmt.get((g, a), (v, "jar"))
    exts = []
    if btype == "aar":
        exts = ["aar"]
    else:
        exts = ["jar", "aar"]
    done = False
    for ext in exts:
        dest = os.path.join(OUT, f"{a}-{v}.{ext}")
        if os.path.exists(dest):
            done = True
            break
        try:
            blob = fetch(artifact_url(g, a, v, ext))
            with open(dest, "wb") as f:
                f.write(blob)
            print(f"OK {g}:{a}:{v} ({ext}, {len(blob)} bytes)")
            done = True
            break
        except Exception:
            continue
    if not done:
        print(f"!! artifact download failed {g}:{a}:{v}", file=sys.stderr)
print(f"resolved {len(resolved_order)} artifacts")
