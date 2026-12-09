import argparse
import re
import statistics
from pathlib import Path

parser = argparse.ArgumentParser(description="Summarize repeated baseline and candidate benchmark results.")
parser.add_argument("input", type=Path, help="Text output from jfr-compare.py compare")
parser.add_argument("--candidate", default="final", help="Candidate variant label in the log")
options = parser.parse_args()
if not options.input.is_file():
    parser.error(f"benchmark log not found: {options.input}")
if options.candidate == "baseline":
    parser.error("candidate label must differ from baseline")
header_pattern = re.compile(r"\d+ (baseline|" + re.escape(options.candidate) + r") (.+)")
kind=None; category=None; labels={}
for line in options.input.read_text(encoding="utf-8-sig",errors="replace").splitlines():
    header=header_pattern.fullmatch(line)
    if header:
        kind,category=header.groups()
        condition=""
        continue
    if not kind: continue
    if line.startswith("Large="): condition=line
    if line.startswith("Occluders:"): condition=line
    count=r"(\d+\.\d+)/(\d+\.\d+)/(\d+\.\d+)"
    if line.startswith("Fences "):
        mode=line.split()[1]
        for pos, metric in enumerate(["collect","mask"]):
            values=re.findall(count,line)
            if len(values)>pos:
                labels.setdefault((category,mode,metric),{}).setdefault(kind,[]).append(tuple(map(float,values[pos])))
    elif line.startswith(("crowded ","overlap ","sparse ")):
        mode=" ".join(line.split()[:2])
        values=re.findall(count,line)
        for pos,metric in enumerate(("total","mask")):
            if len(values)>pos:
                labels.setdefault((category,condition,mode,metric),{}).setdefault(kind,[]).append(tuple(map(float,values[pos])))
        cpu=re.search(r"CPU/frame (\d+\.\d+)",line)
        if cpu: labels.setdefault((category,condition,mode,"cpu"),{}).setdefault(kind,[]).append((float(cpu[1]),))
    elif line.startswith("Terrain ") and category == "angle":
        values=re.search(r"(\d+\.\d+)/(\d+\.\d+)",line)
        if values: labels.setdefault((category,condition,"Terrain collect"),{}).setdefault(kind,[]).append(tuple(map(float,values.groups())))
matched = False
for key, rows in labels.items():
    if set(rows) != {"baseline", options.candidate}:
        continue
    matched = True
    baseline, candidate = rows["baseline"], rows[options.candidate]
    before = tuple(map(statistics.median, zip(*baseline)))
    after = tuple(map(statistics.median, zip(*candidate)))
    changes = [round(100 * (new / old - 1), 1) if old else None for old, new in zip(before, after)]
    print(key, len(baseline), len(candidate), before, after, changes)
if not matched:
    parser.error(f"no matching baseline and {options.candidate} benchmark rows")
