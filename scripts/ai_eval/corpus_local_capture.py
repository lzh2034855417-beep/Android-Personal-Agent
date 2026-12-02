"""Offline bridge to the production local renderer. No semantic grading or provider calls."""
import argparse
from datetime import datetime, timezone, timedelta
import hashlib
import json
import math
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import uuid
import xml.etree.ElementTree as ET
import corpus
from semantic_review import require, valid_date, validate_run

ADAPTER = "synthetic-window-v1"
FIXTURE_DEFAULTS = {"sampledAt": "1970-01-01T00:00:00Z", "collectionDurationMillis": 0,
                    "batterystatsStatus": "AVAILABLE", "usesActualDrain": False, "inputSource": None}

def adapt_window(source):
    if not isinstance(source, dict) or set(source) != {"window", "baseline"} or source["baseline"] is not None:
        return None
    window = source["window"]
    keys = {"kind", "durationHours", "capacityMah", "drainLowerMah", "drainUpperMah"}
    if not isinstance(window, dict) or set(window) != keys or window["kind"] != "since_full_charge":
        return None
    values = [window[k] for k in ("durationHours", "capacityMah", "drainLowerMah", "drainUpperMah")]
    if any(type(v) not in (int, float) for v in values): return None
    try: hours, capacity, lower, upper = map(float, values)
    except (ValueError, OverflowError): return None
    if not all(map(math.isfinite, (hours, capacity, lower, upper))): return None
    millis = hours * 3600000
    if not math.isfinite(millis) or not 0 < millis < 2**63 or not millis.is_integer(): return None
    if capacity <= 0 or lower <= 0 or upper < lower: return None
    return [int(millis), capacity, lower, upper]

def canonical(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)

def build_manifest(data, batch, run_id, commit, app_version, run_date):
    corpus.validate(data)
    require(batch.get("after", {}).get("corpusRevision") == corpus.revision(data), "review batch revision is stale")
    ids = [c.get("caseId") for c in batch.get("cases", [])]
    require(ids and all(isinstance(i, str) for i in ids) and len(ids) == len(set(ids)), "invalid batch case IDs")
    families = {f["id"]: f for f in data["families"]}
    cases = {c["id"]: c for c in data["cases"]}
    require(set(ids) <= set(cases), "unknown batch case")
    require(all(families[cases[i]["familyId"]]["split"] == "development" for i in ids), "only development cases can execute")
    require(re.fullmatch(r"[0-9a-f]{40}", commit) and run_id and app_version and valid_date(run_date), "invalid capture identity")
    exported = corpus.export(data, "development")
    tasks = []
    for task in exported["tasks"]:
        if task["caseId"] not in ids: continue
        source = canonical(task["input"])
        window = adapt_window(task["input"])
        tasks.append({"id": task["id"], "caseId": task["caseId"], "familyId": task["familyId"],
                      "groupId": families[task["familyId"]]["lineage"], "split": "development",
                      "language": task["language"], "question": task["question"], "inputJson": source,
                      "window": window, "notRunReason": "" if window else "No adapter for this exact input schema; no identity, package, health or reference fields synthesized."})
    require(len(tasks) == len(ids) * 2 and len(tasks) <= 512, "invalid task coverage")
    return {"schemaVersion": 1, "kind": "LOCAL", "synthetic": True, "runId": run_id, "commit": commit,
            "appVersion": app_version, "runDate": run_date, "promptVersion": ADAPTER,
            "corpusRevision": corpus.revision(data), "tasks": tasks}

def write_wire(manifest, path):
    with Path(path).open("wb") as stream:
        def string(value):
            raw = value.encode("utf-8")
            require(len(raw) <= 65536, "wire field too large")
            stream.write(struct.pack(">i", len(raw))); stream.write(raw)
        string("APA-CORPUS-LOCAL-1")
        for key in ("runId", "commit", "appVersion", "runDate", "corpusRevision"): string(manifest[key])
        stream.write(struct.pack(">i", len(manifest["tasks"])))
        for task in manifest["tasks"]:
            for key in ("id", "groupId", "language", "question", "inputJson", "notRunReason"): string(task[key])
            stream.write(struct.pack(">?", task["window"] is not None))
            if task["window"] is not None: stream.write(struct.pack(">qddd", *task["window"]))

def verify_result(manifest, result):
    validate_run(result)
    for key, value in manifest.items():
        if key != "tasks": require(result.get(key) == value, f"capture {key} mismatch")
    rows = {r["id"]: r for r in result["cases"]}
    require(set(rows) == {t["id"] for t in manifest["tasks"]}, "capture coverage mismatch")
    executed = 0
    for task in manifest["tasks"]:
        row = rows[task["id"]]
        for key in ("groupId", "split", "language", "question", "notRunReason"):
            require(row.get(key) == task[key], f"task {key} mismatch")
        payload = row.get("finalPayload")
        require(isinstance(payload, str) and hashlib.sha256(payload.encode()).hexdigest() == row["payloadHash"], "payload changed")
        body = json.loads(payload)
        require(body.get("adapter") == ADAPTER and body.get("sourceInput") == task["inputJson"] and
                body.get("window") == task["window"] and body.get("question") == task["question"] and
                body.get("language") == task["language"] and body.get("fixtureDefaults") == FIXTURE_DEFAULTS,
                "local invocation differs from input")
        if task["window"] is None:
            require(row["outcome"] == "NOT_RUN" and row.get("rawResponse") is None and row.get("displayedResponse") is None, "unrun task has output")
            require(body.get("requestPayload") is None and row["evidenceRevision"] == "unrun:"+hashlib.sha256(task["inputJson"].encode()).hexdigest(), "unrun request binding mismatch")
        else:
            require(row["outcome"] == "LOCAL" and isinstance(row.get("rawResponse"), str) and row["rawResponse"].strip(), "local answer missing")
            require(re.fullmatch(r"[0-9a-f]{64}", row["evidenceRevision"]), "invalid evidence revision")
            request_text = body.get("requestPayload")
            require(isinstance(request_text, str) and request_text.strip(), "missing recorded request")
            request = json.loads(request_text)
            require(isinstance(request, dict) and request.get("schemaVersion") == 1 and request.get("requestId") and
                    request.get("bundleRevision") == row["evidenceRevision"] and request.get("question") == task["question"],
                    "recorded request differs from execution identity")
            executed += 1
    result.update(captureStatus="COMPLETE" if executed == len(rows) else "PARTIAL", executedTasks=executed,
                  notRunTasks=len(rows)-executed, semanticStatus="PENDING")
    return result

def run_capture(repo, data, batch, output, run_date):
    repo, output = Path(repo).resolve(), Path(output).resolve()
    require(not output.exists(), "output already exists")
    git = ["git", "-c", f"safe.directory={repo.as_posix()}"]
    commit = subprocess.check_output(git+["rev-parse", "HEAD"], cwd=repo, text=True).strip()
    dirty = subprocess.check_output(git+["status", "--porcelain", "--", "app", "scripts/ai_eval", "docs/ai-evals/corpus-v1.json"], cwd=repo, text=True)
    require(not dirty.strip(), "commit capture code and corpus before running")
    build = (repo/"app/build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'val apaVersionName = "([^"]+)"', build)
    require(version is not None, "cannot read application version")
    manifest = build_manifest(data, batch, "corpus-local-"+uuid.uuid4().hex, commit, version[1]+"-preview", run_date)
    work = repo/"local-testing"; work.mkdir(exist_ok=True)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="corpus-local-", dir=work) as directory:
        source, receipt = Path(directory)/"input.bin", Path(directory)/"receipt.json"
        write_wire(manifest, source)
        env = dict(os.environ, APA_CORPUS_CAPTURE_INPUT=str(source), APA_CORPUS_CAPTURE_OUTPUT=str(receipt))
        command = ["cmd.exe", "/d", "/c", "gradlew.bat"] if os.name == "nt" else ["bash", str(repo/"gradlew")]
        command += ["testDebugUnitTest", "--tests", "com.aegis.apa.CorpusLocalCaptureTest", "--rerun", "--offline",
                    "--no-daemon", "--no-configuration-cache", "--console=plain", "-Papa.signingProperties=missing-ci-signing.properties"]
        log = output.with_suffix(".gradle.log")
        with log.open("w", encoding="utf-8") as stream:
            completed = subprocess.run(command, cwd=repo, env=env, stdout=stream, stderr=subprocess.STDOUT, timeout=600)
        require(completed.returncode == 0, "local JVM capture failed; see adjacent Gradle log")
        junit = ET.parse(repo/"app/build/test-results/testDebugUnitTest/TEST-com.aegis.apa.CorpusLocalCaptureTest.xml").getroot()
        require({k:int(junit.get(k,"-1")) for k in ("tests","failures","errors","skipped")} ==
                {"tests":4,"failures":0,"errors":0,"skipped":0}, "capture test was not fully executed")
        require(receipt.is_file(), "fresh capture receipt missing")
        result = verify_result(manifest, corpus.load(receipt))
        output.write_text(json.dumps(result, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    return result

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--corpus", type=Path, default=Path("docs/ai-evals/corpus-v1.json"))
    parser.add_argument("--batch", type=Path, default=Path("docs/ai-evals/reviews/2026-12-02-batch-24-model-review.json"))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--run-date", default=datetime.now(timezone(timedelta(hours=8))).date().isoformat())
    args = parser.parse_args()
    try:
        result = run_capture(Path(__file__).resolve().parents[2], corpus.load(args.corpus), corpus.load(args.batch), args.output, args.run_date)
        print(json.dumps({k:result[k] for k in ("runId","captureStatus","executedTasks","notRunTasks","semanticStatus")}))
        return 0 if result["captureStatus"] == "COMPLETE" else 1
    except (ValueError, OSError, ET.ParseError, subprocess.SubprocessError) as error:
        print(json.dumps({"error":str(error)})); return 2

if __name__ == "__main__": raise SystemExit(main())
