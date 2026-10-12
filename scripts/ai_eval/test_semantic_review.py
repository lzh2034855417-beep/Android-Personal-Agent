import copy
import hashlib
import unittest
import semantic_review as review


class SemanticReviewTests(unittest.TestCase):
    def run_data(self):
        return {"schemaVersion":1,"runId":"run-a","kind":"LOCAL","appVersion":"0.3.2-dev",
            "commit":"128d7e0","runDate":"2026-10-12","model":None,"promptVersion":"v1",
            "cases":[{"id":"one-zh","groupId":"report-a","split":"development","language":"zh",
                "question":"谁耗电","evidenceRevision":"abc","payloadHash":"0"*64,
                "rawResponse":None,"displayedResponse":"不能确认异常","outcome":"LOCAL"}]}
    def reviews(self):
        return [{"runId":"run-a","responseHash":hashlib.sha256("不能确认异常".encode()).hexdigest(),
            "caseId":"one-zh","stage":"displayed","reviewer":"tester","reviewDate":"2026-10-12",
            "dimensions":{k:"PASS" for k in review.DIMENSIONS},"quote":"不能确认异常","reason":"对应原始证据"}]
    def test_local_manual_pass_is_not_a_model_result(self):
        result=review.summarize(self.run_data(),self.reviews())
        self.assertEqual(1,result["casesPassed"])
        self.assertEqual("LOCAL",result["kind"])
        self.assertNotIn("accuracy",result)
    def test_missing_reviews_stay_pending_and_missing_run_never_passes(self):
        self.assertEqual(1,review.summarize(self.run_data(),[])["casesPending"])
        r=self.run_data();r["cases"][0].update(outcome="NOT_RUN",displayedResponse=None)
        with self.assertRaises(ValueError):review.summarize(r,self.reviews())
        self.assertEqual(1,review.summarize(r,[])["notRun"])
    def test_model_requires_both_raw_and_displayed_review(self):
        r=self.run_data();r.update(kind="MODEL",model="fixture-model")
        r["cases"][0].update(rawResponse="不能确认异常",outcome="MODEL")
        self.assertEqual(1,review.summarize(r,self.reviews())["casesPending"])
        rows=self.reviews();raw=copy.deepcopy(rows[0]);raw["stage"]="raw";rows.append(raw)
        self.assertEqual(1,review.summarize(r,rows)["casesPassed"])
    def test_failed_dimension_remains_failure_and_invalid_verdict_is_rejected(self):
        rows=self.reviews();rows[0]["dimensions"]["intentCoverage"]="FAIL"
        self.assertEqual(1,review.summarize(self.run_data(),rows)["casesFailed"])
        rows[0]["dimensions"]["intentCoverage"]="looks-good"
        with self.assertRaises(ValueError):review.summarize(self.run_data(),rows)
    def test_group_cannot_leak_across_splits_or_disappear(self):
        r=self.run_data();b=copy.deepcopy(r["cases"][0]);b.update(id="one-en",language="en",split="holdout");r["cases"].append(b)
        with self.assertRaises(ValueError):review.validate_run(r)
        b["split"]="development";review.validate_run(r)
        b["groupId"]=""
        with self.assertRaises(ValueError):review.validate_run(r)
    def test_pair_checks_evidence_question_language_and_prompt_not_app_version(self):
        a=self.run_data();b=copy.deepcopy(a);b.update(runId="run-b",appVersion="0.3.3-dev",commit="abcdef0")
        self.assertEqual(1,review.pair(a,b)["pairedCases"])
        for field in ("question","evidenceRevision","language","groupId"):
            bad=copy.deepcopy(b);bad["cases"][0][field]="other"
            with self.assertRaises(ValueError):review.pair(a,bad)
        b["promptVersion"]="v2"
        self.assertEqual(1,review.pair(a,b)["pairedCases"])
    def test_duplicate_unknown_review_and_fake_quote_do_not_count(self):
        for mutation in ("duplicate","unknown","quote"):
            rows=self.reviews()
            if mutation=="duplicate":rows.append(copy.deepcopy(rows[0]))
            if mutation=="unknown":rows[0]["caseId"]="unknown"
            if mutation=="quote":rows[0]["quote"]="不存在的文本"
            with self.assertRaises(ValueError):review.summarize(self.run_data(),rows)
    def test_schema_missing_model_metadata_float_version_and_empty_baseline_fail(self):
        for key,value in (("schemaVersion",1.0),("cases",[]),("runDate","tomorrow"),("commit",""),("runId","")):
            r=self.run_data();r[key]=value
            with self.assertRaises(ValueError):review.validate_run(r)
        r=self.run_data();r.update(kind="MODEL",model=None)
        with self.assertRaises(ValueError):review.validate_run(r)
    def test_old_review_cannot_pass_changed_run_or_changed_full_response(self):
        for change in ("runId","response"):
            r=self.run_data()
            if change=="runId":r["runId"]="run-b"
            else:r["cases"][0]["displayedResponse"]+="。微信每小时耗电9999mAh，立即卸载。"
            with self.assertRaises(ValueError):review.summarize(r,self.reviews())
    def test_local_outcome_cannot_be_counted_as_model_run(self):
        r=self.run_data();r.update(kind="MODEL",model="a-model")
        with self.assertRaises(ValueError):review.summarize(r,self.reviews())


if __name__=="__main__":unittest.main()
