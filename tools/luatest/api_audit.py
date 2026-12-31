"""Audit every love.* reference in the shipped Lua against LoveApiCatalog (LÖVE 12)."""
import os, re, sys
root = sys.argv[1]
cat = open(os.path.join(root, "app/src/normal/java/org/love2d/android/LoveApiCatalog.java"), encoding="utf-8").read()
cat = cat[cat.index("SUGGESTIONS = {"):]
cat = cat[:cat.index("};")]
catalog = set(re.findall(r'"(love\.[\w.]+)"', cat))
mods = set()
for c in catalog:
    parts = c.split(".")
    for i in range(1, len(parts)):
        mods.add(".".join(parts[:i]))
used = {}
for dp, dn, fn in os.walk(os.path.join(root, "app/src/normal/assets")):
    for f in fn:
        if not f.endswith(".lua"):
            continue
        p = os.path.join(dp, f)
        for n, line in enumerate(open(p, encoding="utf-8", errors="replace"), 1):
            if line.lstrip().startswith("--"):
                continue
            # "old_name or love.x.y" lines are compatibility fallbacks, not API use
            if re.search(r"\bor\s+love\.", line):
                line = re.sub(r"\blove\.[\w.]+\s+or\s+", "", line)
            for m in re.finditer(r"\blove\.([\w.]+)", line):
                name = "love." + m.group(1).rstrip(".")
                used.setdefault(name, []).append((os.path.relpath(p, root), n, line.strip()[:90]))
bad = {k: v for k, v in used.items() if k not in catalog and k not in mods}
print("catalog entries:", len(catalog), " distinct love.* used:", len(used))
for k in sorted(bad):
    print("MISSING", k)
    for f, n, l in bad[k][:3]:
        print("   ", f + ":" + str(n), "|", l)
print("api audit:", "OK" if not bad else "%d unknown" % len(bad))
