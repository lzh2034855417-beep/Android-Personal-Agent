import copy
import unittest
import corpus


class CorpusTests(unittest.TestCase):
    def sample(self):
        return {"schemaVersion":1,"status":"DRAFT","synthetic":True,"families":[
            {"id":"source-a","lineage":"report-a","split":"development","input":{"window":{"hours":2,"mah":100}}}],
            "cases":[{"id":"case-a","category":"rate","familyId":"source-a",
                "questions":{"zh":"耗电快吗","en":"Is drain fast?"},
                "oracle":{"allowedClaims":["50mAh/h is calculable"],"requiredCaveats":["No comparable baseline"],
                    "forbiddenClaims":["Confirmed normal"],"acceptableActions":["No mandatory action"],"evidencePaths":["window.hours","window.mah"]}}]}
    def test_revision_changes_when_question_evidence_or_truth_changes(self):
        a=self.sample();first=corpus.revision(a)
        for change in ("question","evidence","truth"):
            b=copy.deepcopy(a)
            if change=="question":b["cases"][0]["questions"]["zh"]="另一个问题"
            if change=="evidence":b["families"][0]["input"]["window"]["mah"]=120
            if change=="truth":b["cases"][0]["oracle"]["allowedClaims"]=["different conclusion"]
            self.assertNotEqual(first,corpus.revision(b))
    def test_oracle_never_exported_to_model(self):
        output=corpus.export(self.sample(),"development")
        self.assertEqual(2,len(output["tasks"]))
        for task in output["tasks"]:
            self.assertEqual({"id","caseId","familyId","language","question","input"},set(task))
            self.assertNotIn("oracle",str(task));self.assertNotIn("Confirmed normal",str(task))
    def test_same_lineage_cannot_cross_splits(self):
        data=self.sample();b=copy.deepcopy(data["families"][0]);b.update(id="source-b",split="holdout");data["families"].append(b)
        with self.assertRaises(ValueError):corpus.validate(data)
    def test_identical_source_input_cannot_be_disguised_with_new_lineage(self):
        data=self.sample();b=copy.deepcopy(data["families"][0]);b.update(id="source-b",lineage="report-b",split="holdout");data["families"].append(b)
        with self.assertRaises(ValueError):corpus.validate(data)
    def test_missing_path_language_or_necessary_limit_fails(self):
        for change in ("path","language","limit"):
            data=self.sample()
            if change=="path":data["cases"][0]["oracle"]["evidencePaths"]=["window.absent"]
            if change=="language":data["cases"][0]["questions"].pop("en")
            if change=="limit":data["cases"][0]["oracle"]["requiredCaveats"]=[]
            with self.assertRaises(ValueError):corpus.validate(data)
    def test_draft_holdout_and_stale_approval_never_export(self):
        data=self.sample();data["families"][0]["split"]="holdout"
        with self.assertRaises(ValueError):corpus.export(data,"holdout",allow_holdout=True)
        approval={"corpusRevision":corpus.revision(data),"reviewer":"independent-tester","reviewDate":"2026-10-12",
            "approvedCaseIds":["case-a"]}
        frozen=corpus.freeze(data,approval)
        self.assertEqual(2,len(corpus.export(frozen,"holdout",allow_holdout=True)["tasks"]))
        frozen["cases"][0]["questions"]["en"]="changed"
        with self.assertRaises(ValueError):corpus.export(frozen,"holdout",allow_holdout=True)
        with self.assertRaises(ValueError):corpus.freeze(data,{**approval,"corpusRevision":"stale"})
    def test_freeze_requires_complete_nonempty_human_review_and_no_self_approval(self):
        data=self.sample();data["author"]="author"
        approval={"corpusRevision":corpus.revision(data),"reviewer":"author","reviewDate":"2026-10-12","approvedCaseIds":["case-a"]}
        with self.assertRaises(ValueError):corpus.freeze(data,approval)
        with self.assertRaises(ValueError):corpus.freeze(data,{**approval,"reviewer":"tester","approvedCaseIds":[]})
    def test_checked_in_corpus_has_120_base_cases_and_grouped_72_24_24_splits(self):
        from pathlib import Path
        data=corpus.load(Path(__file__).resolve().parents[2]/"docs/ai-evals/corpus-v1.json")
        report=corpus.validate(data,full=True)
        self.assertEqual(120,report["baseCases"]);self.assertEqual(240,report["languageTasks"])
        self.assertEqual({"development":72,"validation":24,"holdout":24},report["splits"])
        self.assertEqual(30,report["sourceFamilies"])
        self.assertEqual("DRAFT",data["status"])
    def test_development_export_has_144_tasks_and_no_scoring_columns(self):
        from pathlib import Path
        data=corpus.load(Path(__file__).resolve().parents[2]/"docs/ai-evals/corpus-v1.json")
        result=corpus.export(data,"development")
        self.assertEqual(144,len(result["tasks"]))
        self.assertEqual(18,len({t["familyId"] for t in result["tasks"]}))
        self.assertFalse(corpus.has_oracle(result))
        self.assertTrue(all(t["familyId"] in {f["id"] for f in data["families"] if f["split"]=="development"} for t in result["tasks"]))
    def test_scoring_fields_cannot_hide_inside_nested_source_data(self):
        data=self.sample();data["families"][0]["input"]["nested"]={"oracle":{"allowedClaims":["leaked answer"]}}
        with self.assertRaises(ValueError):corpus.validate(data)
    def test_duplicate_case_approvals_do_not_replace_missing_review(self):
        data=self.sample()
        with self.assertRaises(ValueError):corpus.freeze(data,{"corpusRevision":corpus.revision(data),
            "reviewer":"tester","reviewDate":"2026-10-12","approvedCaseIds":["case-a","case-a"]})


if __name__=="__main__":unittest.main()
