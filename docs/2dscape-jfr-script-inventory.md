# JFR Script Inventory and Storage Recommendation

## Scope

I found 14 Python scripts directly under `build/`. I inspected their source and the generated folders under `build/jfr-review-validation` and `build/perf-validation`; I did not run the scripts or change any existing script, recording, or generated result.

Most of these are not JFR parsers. `jfr-compare.py` and `perf-validation.py` read the `jdk.InitialSystemProperty` event from a recording to recover the JVM classpath, then compile or run Java validation and benchmarks. `jfr-compare-summary.py` summarizes benchmark text output. The candidate scripts generate source variants for one occlusion optimization investigation.

## Keep and store as reusable tooling

| Script | Recommendation | What it does / caveat |
| --- | --- | --- |
| [`jfr-compare.py`](../build/jfr-compare.py) | Keep in the shared JFR tools folder. | Main harness for baseline compilation, candidate compilation, tests, and repeated baseline/candidate benchmarks. It currently hardcodes the `20261205*` recording path, the Lombok 1.18.30 cache path, and `build/jfr-review-validation`; make those configurable when it is next maintained. |
| [`jfr-compare-summary.py`](../build/jfr-compare-summary.py) | Keep if the repeated benchmark output format will continue to be used. | Reads `final.txt` and reports medians and percentage differences between baseline and final results. Give it an input-file argument instead of assuming `build/jfr-review-validation/final.txt`. |
| [`perf-validation.py`](../build/perf-validation.py) | Preserve for now, then consolidate or remove after comparing its needed modes with `jfr-compare.py`. | General compile/test/benchmark runner. It overlaps the compare harness in classpath recovery, compilation, and benchmark execution, but has its own mode handling and output directory. Keeping both indefinitely would duplicate maintenance. |

## Optional, machine-specific helper

| Script | Recommendation | What it does / caveat |
| --- | --- | --- |
| [`jfr-affinity.py`](../build/jfr-affinity.py) | Keep only if controlled Windows CPU-affinity runs are a recurring practice; otherwise remove. | Pins the process to logical processors 2–5, then runs `jfr-compare.py`. This is tied to Windows and a particular machine setup, so it should not be part of the portable core tools. |

## Looks temporary; remove from the reusable set

These scripts are narrow candidate generators for the current occlusion-mask investigation. They write into `build/jfr-review-validation`, depend on specific source text or generated variant directories, and use literal source replacements. Several must be run in sequence, so they are fragile as general-purpose tooling. Keep the benchmark findings in the JFR review documents; retain these generators only if someone still needs to reproduce the candidate experiment.

| Script | Why it looks session-specific |
| --- | --- |
| [`jfr-candidates.py`](../build/jfr-candidates.py) | Creates the initial `raster-src` and `projection-src` variants by rewriting two named Java classes. Other candidate generators depend on these outputs. |
| [`jfr-bounds-candidate.py`](../build/jfr-bounds-candidate.py) | Makes a bounds-check variant from current or previously generated collector source; one branch assumes `projection-src` already exists. |
| [`jfr-scan-candidate.py`](../build/jfr-scan-candidate.py) | Rewrites the raster variant's triangle scan calculations and emits `scan-src`; depends on `raster-src`. |
| [`jfr-cell-candidate.py`](../build/jfr-cell-candidate.py) | Adds a cell-coverage change to `scan-src`; depends on the preceding scan experiment. |
| [`jfr-row-candidate.py`](../build/jfr-row-candidate.py) | Generates a row/cell coverage caching experiment from the current mask source. |
| [`jfr-worker-candidate.py`](../build/jfr-worker-candidate.py) | Builds a worker/snapshot candidate and supporting region-copy code; also modifies the generated raster variant. |
| [`jfr-held-candidate.py`](../build/jfr-held-candidate.py) | Adds a test hook and creates two worker-hold variants plus a dedicated JFR park test. This is a targeted concurrency experiment. |
| [`jfr-lean.py`](../build/jfr-lean.py) | Derives a narrower benchmark class from `CrowdRenderBenchmark` to isolate collection and mask costs. |
| [`jfr-stable-candidate.py`](../build/jfr-stable-candidate.py) | Creates a model-geometry caching candidate from `geometry-src` and writes `stable-src`. |
| [`jfr-reuse-candidate.py`](../build/jfr-reuse-candidate.py) | Creates a further reuse/cache candidate from `stable-src`; chained to the earlier geometry experiment. |

## Suggested layout

Store durable scripts outside `build/`, since `build/` is generated and may be cleaned. A repository-root `jfr/` directory can hold the reusable tools and session files together:

```text
jfr/
  README.md
  scripts/                 # retained comparison and summary tools
  sessions/<session>/      # 2dscape.jfr, generated files, logs, and summaries
```

Direct profiling recordings and generated validation output to `jfr/sessions/<timestamp-or-id>/`. Keep session binaries and generated artifacts out of version control (for example, with an ignore rule for `jfr/sessions/`), while retaining the scripts and README. Update retained scripts' paths or accept explicit recording/output paths when moving them.

## Recommendation summary

Keep `jfr-compare.py` and `jfr-compare-summary.py` as the core reusable tools; preserve `perf-validation.py` until its unique modes are either consolidated or shown to be unnecessary. Treat `jfr-affinity.py` as optional. The ten candidate/experiment generators look temporary and are reasonable removal candidates once the associated experiment results are captured in the review notes.

