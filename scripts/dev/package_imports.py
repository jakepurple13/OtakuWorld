#!/usr/bin/env python3
"""Usage: package_imports.py <root> <comma-separated target packages> [--skip-dir <dir>]...

Lists imports of com.programmersbox.kmpuiviews[.presentation].<pkg>.* where <pkg> is a target
package, from .kt files in non-test source sets whose own package segment is not a target.
<root> and --skip-dir are paths relative to the repo root (or absolute).
Prints '<count> <import> <- <importing pkg/file>' lines, then 'TOTAL <n>'."""
import argparse
import collections
import os
import re

ap = argparse.ArgumentParser()
ap.add_argument('root')
ap.add_argument('pkgs')
ap.add_argument('--skip-dir', action='append', default=[])
a = ap.parse_args()

repo = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))


def absp(p):
    return p if os.path.isabs(p) else os.path.join(repo, p)


root = absp(a.root)
targets = set(a.pkgs.split(','))
skips = [os.path.abspath(absp(d)) for d in a.skip_dir]
imp = re.compile(r'^import (com\.programmersbox\.kmpuiviews\.(?:presentation\.)?([a-z0-9_]+)\.[\w.]+)', re.M)
hits = collections.defaultdict(list)
for dp, dns, fs in os.walk(root):
    dns[:] = [d for d in dns if d not in ('build', '.gradle')
              and os.path.abspath(os.path.join(dp, d)) not in skips]
    if any(part.endswith('Test') for part in os.path.relpath(dp, root).split(os.sep)):
        continue
    for f in fs:
        if not f.endswith('.kt'):
            continue
        p = os.path.join(dp, f)
        m = re.search(r'com/programmersbox/kmpuiviews/(presentation/)?([^/]+)', p)
        src = m.group(2) if m else '?'
        if src.endswith('.kt'):
            src = '(root)'
        if src in targets:
            continue
        with open(p, errors='ignore') as fh:
            for full, t in imp.findall(fh.read()):
                if t in targets:
                    hits[full].append(src + '/' + f)
for k, v in sorted(hits.items(), key=lambda x: -len(x[1])):
    print(len(v), k, '<-', ', '.join(sorted(set(v)))[:160])
print('TOTAL', sum(len(v) for v in hits.values()))
