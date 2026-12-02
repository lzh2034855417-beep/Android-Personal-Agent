import copy
import hashlib
import json
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
from unittest import mock
import corpus
import corpus_local_capture as capture


class LocalCaptureTests(unittest.TestCase):
    def data(self):
        return {"schemaVersion": 1, "status": "DRAFT", "synthetic": True,
                "families": [{"id": "rate-a", "lineage": "source-a", "split": "development",
                              "input": {"window": {"kind": "since_full_charge", "durationHours": 2,
                                                   "capacityMah": 5000, "drainLowerMah": 100,
                                                   "drainUpperMah": 120}, "baseline": None}}],
                "cases": [{"id": "rate-question", "category": "rate", "familyId": "rate-a",
                           "questions": {"zh": "每小时多少", "en": "What is the hourly drain?"},
                           "oracle": {"allowedClaims": ["PRIVATE_ORACLE"], "requiredCaveats": ["Limit"],
                                      "forbiddenClaims": ["Invent"], "acceptableActions": ["Observe"],
                                      "evidencePaths": ["window"]}}]}

    def manifest(self, data=None):
        data = data or self.data()
        batch = {"after": {"corpusRevision": corpus.revision(data)},
                 "cases": [{"caseId": c["id"]} for c in data["cases"]]}
        return capture.build_manifest(data, batch, "run-a", "a" * 40, "0.3.2-dev", "2026-12-02")

    def test_development_inputs_preserve_groups_without_oracle(self):
        manifest = self.manifest()
        self.assertEqual(2, len(manifest["tasks"]))
        self.assertEqual({"zh", "en"}, {t["language"] for t in manifest["tasks"]})
        self.assertEqual({"source-a"}, {t["groupId"] for t in manifest["tasks"]})
        self.assertNotIn("PRIVATE_ORACLE", json.dumps(manifest))
        self.assertFalse(corpus.has_oracle(manifest))

    def test_stale_batch_or_non_development_selection_is_rejected(self):
        data = self.data()
        with self.assertRaises(ValueError):
            capture.build_manifest(data, {"after": {"corpusRevision": "old"}, "cases": [{"caseId": "rate-question"}]},
                                   "run-a", "a" * 40, "dev", "2026-12-02")
        data["families"][0]["split"] = "validation"
        with self.assertRaises(ValueError):
            self.manifest(data)

    def test_adapter_retains_interval_and_refuses_dropped_conditions(self):
        source = self.data()["families"][0]["input"]
        self.assertEqual([7200000, 5000.0, 100.0, 120.0], capture.adapt_window(source))
        for change in ("charging", "scene", "baseline", "invalid"):
            changed = copy.deepcopy(source)
            if change == "baseline": changed["baseline"] = {"hours": 10}
            elif change == "invalid": changed["window"]["drainUpperMah"] = 90
            else: changed["window"][change] = True
            self.assertIsNone(capture.adapt_window(changed), change)

    def result(self, manifest):
        rows = []
        for task in manifest["tasks"]:
            revision = "e" * 64 if task["window"] else "unrun:"+hashlib.sha256(task["inputJson"].encode()).hexdigest()
            request = json.dumps({"schemaVersion":1,"requestId":"request-a","bundleRevision":revision,
                                  "question":task["question"]}) if task["window"] else None
            payload = json.dumps({"adapter": capture.ADAPTER, "question": task["question"],
                                  "language": task["language"], "sourceInput": task["inputJson"],
                                  "window": task["window"], "requestPayload": request,
                                  "fixtureDefaults": capture.FIXTURE_DEFAULTS}, ensure_ascii=False)
            rows.append({"id": task["id"], "groupId": task["groupId"], "split": "development",
                         "language": task["language"], "question": task["question"],
                         "evidenceRevision": revision, "payloadHash": hashlib.sha256(payload.encode()).hexdigest(),
                         "finalPayload": payload, "rawResponse": "core" if task["window"] else None,
                         "displayedResponse": "display" if task["window"] else None,
                         "outcome": "LOCAL" if task["window"] else "NOT_RUN",
                         "notRunReason": task["notRunReason"]})
        return {**{k: v for k, v in manifest.items() if k != "tasks"}, "cases": rows}

    def test_result_identity_payload_and_unrun_outputs_are_checked(self):
        manifest = self.manifest()
        self.assertEqual(2, len(manifest["tasks"]))
        original = self.result(manifest)
        for change in ("question", "hash", "missing", "run", "input", "defaults", "request-null", "request-question", "request-revision"):
            result = copy.deepcopy(original)
            if change == "question": result["cases"][0]["question"] = "other"
            if change == "hash": result["cases"][0]["payloadHash"] = "0" * 64
            if change == "missing": result["cases"].pop()
            if change == "run": result["runId"] = "old-run"
            if change in ("input", "defaults", "request-null", "request-question", "request-revision"):
                payload = json.loads(result["cases"][0]["finalPayload"])
                if change == "input": payload["sourceInput"] = "{}"
                elif change == "defaults": payload["fixtureDefaults"]["usesActualDrain"] = True
                elif change == "request-null": payload["requestPayload"] = None
                else:
                    request = json.loads(payload["requestPayload"])
                    request["question" if change=="request-question" else "bundleRevision"] = "wrong"
                    payload["requestPayload"] = json.dumps(request)
                text = json.dumps(payload)
                result["cases"][0].update(finalPayload=text, payloadHash=hashlib.sha256(text.encode()).hexdigest())
            with self.subTest(change=change), self.assertRaises(ValueError):
                capture.verify_result(manifest, result)

    def test_partial_capture_keeps_unrun_separate_from_semantic_pass(self):
        data = self.data()
        data["families"][0]["input"]["baseline"] = {"unknown": True}
        manifest = self.manifest(data)
        self.assertEqual(2, len(manifest["tasks"]))
        result = self.result(manifest)
        checked = capture.verify_result(manifest, result)
        self.assertEqual("PARTIAL", checked["captureStatus"])
        self.assertEqual(0, checked["executedTasks"])
        self.assertEqual(2, checked["notRunTasks"])
        self.assertEqual("PENDING", checked["semanticStatus"])
        result["cases"][0]["displayedResponse"] = "invented"
        with self.assertRaises(ValueError): capture.verify_result(manifest, result)

    def test_capture_requires_fresh_receipt_and_no_skipped_executor(self):
        for failure in ("missing", "old-run", "skipped"):
            with self.subTest(failure=failure), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                (root/"app").mkdir(); (root/"app/build.gradle.kts").write_text('val apaVersionName = "dev"')
                data = self.data()
                batch = {"after": {"corpusRevision": corpus.revision(data)}, "cases": [{"caseId": "rate-question"}]}
                manifests = []
                def wire(manifest, path):
                    manifests.append(manifest); Path(path).write_bytes(b"test")
                def executor(command, **kwargs):
                    junit = root/"app/build/test-results/testDebugUnitTest/TEST-com.aegis.apa.CorpusLocalCaptureTest.xml"
                    junit.parent.mkdir(parents=True)
                    junit.write_text('<testsuite tests="4" failures="0" errors="0" skipped="%s" />' % (1 if failure=="skipped" else 0))
                    if failure != "missing":
                        result = self.result(manifests[0])
                        if failure == "old-run": result["runId"] = "old"
                        Path(kwargs["env"]["APA_CORPUS_CAPTURE_OUTPUT"]).write_text(json.dumps(result), encoding="utf-8")
                    return SimpleNamespace(returncode=0)
                with mock.patch.object(capture.subprocess, "check_output", side_effect=["a"*40, ""]), \
                     mock.patch.object(capture, "write_wire", side_effect=wire), \
                     mock.patch.object(capture.subprocess, "run", side_effect=executor), self.assertRaises(ValueError):
                    capture.run_capture(root, data, batch, root/"capture.json", "2026-12-02")
