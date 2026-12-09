import argparse
import json
import os
import subprocess
from pathlib import Path

parser = argparse.ArgumentParser(description="Compare occlusion benchmarks from the repository root.")
parser.add_argument("--recording", type=Path, required=True, help="Local JFR containing the Java classpath")
parser.add_argument("--output", type=Path, default=Path("build/jfr-comparison"))
parser.add_argument("--lombok", type=Path, help="Override the Lombok jar from the Gradle cache")
actions = parser.add_subparsers(dest="action", required=True)
actions.add_parser("baseline", help="Compile the baseline and its tests from the working tree")
compile_action = actions.add_parser("compile", help="Compile candidate sources over the baseline")
compile_action.add_argument("variant")
compile_action.add_argument("sources", type=Path, nargs="*")
actions.add_parser("tests", help="Run tests").add_argument("variant")
actions.add_parser("testcompile", help="Recompile tests against a variant").add_argument("variant")
compare_action = actions.add_parser("compare", help="Benchmark baseline and candidate three times each")
compare_action.add_argument("variant")
compare_action.add_argument("modes", nargs="*", default=["mix", "320,2402", "fences", "angle"])
run_action = actions.add_parser("run", help="Run a Java class against a variant")
run_action.add_argument("variant")
run_action.add_argument("java_args", nargs=argparse.REMAINDER)
options = parser.parse_args()

root = options.output.resolve()
if not options.recording.is_file():
    parser.error(f"recording not found: {options.recording}")
raw = subprocess.check_output(
    ["jfr", "print", "--json", "--events", "jdk.InitialSystemProperty", str(options.recording)],
    encoding="utf-8", timeout=60)
classpath = next((event["values"]["value"] for event in json.loads(raw)["recording"]["events"]
                  if event["values"]["key"] == "java.class.path"), None)
if not classpath:
    parser.error("recording has no java.class.path property")
recorded = os.pathsep.join(entry for entry in classpath.split(os.pathsep) if Path(entry).is_file())
if not recorded:
    parser.error("no dependency jars from the recording exist locally")

lombok = options.lombok
if options.action in ("baseline", "compile") and lombok is None:
    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    lombok = next((gradle_home / "caches/modules-2/files-2.1/org.projectlombok/lombok")
                  .rglob("lombok-1.18.30.jar"), None)
if options.action in ("baseline", "compile") and (lombok is None or not lombok.is_file()):
    parser.error("Lombok 1.18.30 was not found in the Gradle cache. Pass --lombok with its jar path.")

baseline=root/"baseline"
test=root/"test"
resources=os.pathsep.join(["src/main/resources","src/test/resources"])
def compile_sources(name, files, cp, extra):
    files = list(files)
    if not files:
        parser.error(f"no Java sources found for {name}")
    out=root/name
    out.mkdir(parents=True, exist_ok=True)
    args=["--release","11","-encoding","UTF-8","-cp",cp,"-d",str(out),*extra,*map(str,files)]
    response=out/"javac.args"
    response.write_text("\n".join('"'+x.replace("\\","/")+'"' for x in args),encoding="utf-8")
    subprocess.run(["javac","@"+str(response)],check=True,timeout=180)
def compile_main(name, files):
    compile_sources(name, files, os.pathsep.join([str(lombok),str(baseline),recorded]),["-processorpath",str(lombok)])
def run(name,args):
    variant = root / name
    if not variant.is_dir():
        parser.error(f"compiled variant not found: {variant}")
    cp=os.pathsep.join([str(variant),str(test),str(baseline),resources,recorded])
    command=["java","-ea","-Djava.awt.headless=true","-Duser.home="+str(root.resolve()),"-cp",cp,*args]
    log=subprocess.run(command,capture_output=True,text=True,encoding="utf-8",errors="replace",timeout=180)
    if log.returncode: print(log.stdout,log.stderr,flush=True)
    log.check_returncode()
    return "\n".join(line for line in log.stdout.splitlines() if not line.startswith(("20","10:","\tat ")))
action=options.action
if action=="baseline":
    compile_main("baseline",Path("src/main/java").rglob("*.java"))
    compile_sources("test",Path("src/test/java").rglob("*.java"),os.pathsep.join([str(baseline),recorded]),["-proc:none"])
elif action=="compile":
    name=options.variant
    files=options.sources or (root/(name+"-src")).rglob("*.java")
    compile_main(name,files)
elif action=="tests":
    tests=[".".join(p.relative_to("src/test/java").with_suffix("").parts) for p in Path("src/test/java").rglob("*Test.java")]
    print(run(options.variant,["org.junit.runner.JUnitCore",*sorted(tests)]))
elif action=="testcompile":
    name=options.variant
    compile_sources("test",Path("src/test/java").rglob("*.java"),os.pathsep.join([str(root/name),str(baseline),recorded]),["-proc:none"])
elif action=="compare":
    bench="com.kierenboal.npcsnap.occlusion.CrowdRenderBenchmark"
    modes=[mode.split(",") for mode in options.modes]
    for i in range(3):
        names=["baseline",options.variant]
        for name in (names if i%2==0 else names[::-1]):
            for mode in modes:
                print(i+1,name,*mode,flush=True)
                print(run(name,[bench,*mode]),flush=True)
elif action=="run":
    print(run(options.variant,options.java_args))
