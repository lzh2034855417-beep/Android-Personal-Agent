"""Offline diagnosis protocol screening; these are synthetic fixtures, never model runs."""
import json
import unittest
import diagnosis_contract


class DiagnosisContractScreenTests(unittest.TestCase):
    def request(self):
        return {"requestId": "request-1", "bundleRevision": "bundle-1", "claims": [
            {"questionId": "q1", "claimId": "c1", "factIds": ["rate"],
             "requiredCaveatIds": ["not-today"], "allowedNoteIds": ["window_scope"]},
            {"questionId": "q2", "claimId": "c2", "factIds": ["bg"],
             "requiredCaveatIds": ["not-anomaly"], "allowedNoteIds": ["estimate_method"]}]}

    def answer(self):
        return {"schemaVersion": 1, "requestId": "request-1", "bundleRevision": "bundle-1", "sections": [
            {"questionId": "q1", "claimId": "c1", "factIds": ["rate"],
             "requiredCaveatIds": ["not-today"], "noteIds": []},
            {"questionId": "q2", "claimId": "c2", "factIds": ["bg"],
             "requiredCaveatIds": ["not-anomaly"], "noteIds": []}]}

    def test_valid_contract_still_requires_intent_and_fact_review(self):
        result = diagnosis_contract.screen(json.dumps(self.answer()), self.request())
        self.assertEqual("PASS", result["contractScreen"])
        self.assertEqual("PENDING", result["semanticReview"])
        self.assertEqual(2, result["expectedQuestions"])

    def test_missing_question_caveat_and_duplicate_question_fail(self):
        for change in ("question", "caveat", "duplicate"):
            value = self.answer()
            if change == "question": value["sections"].pop()
            if change == "caveat": value["sections"][0]["requiredCaveatIds"] = []
            if change == "duplicate": value["sections"][1] = value["sections"][0]
            self.assertEqual("FAIL", diagnosis_contract.screen(json.dumps(value), self.request())["contractScreen"])

    def test_stale_binding_invented_fact_note_and_free_text_fail(self):
        for change in ("request", "revision", "fact", "note", "text"):
            value = self.answer()
            if change == "request": value["requestId"] = "other"
            if change == "revision": value["bundleRevision"] = "other"
            if change == "fact": value["sections"][0]["factIds"] = ["fabricated"]
            if change == "note": value["sections"][0]["noteIds"] = ["new-cause"]
            if change == "text": value["sections"][0]["text"] = "99% health, confirmed normal"
            self.assertEqual("FAIL", diagnosis_contract.screen(json.dumps(value), self.request())["contractScreen"])

    def test_strict_json_duplicate_keys_float_bool_nan_and_surrogate_fail(self):
        valid = json.dumps(self.answer())
        for raw in (valid.replace('"schemaVersion": 1', '"schemaVersion": 1, "schemaVersion": 1'),
                    valid.replace('"schemaVersion": 1', '"schemaVersion": 1.0'),
                    valid.replace('"schemaVersion": 1', '"schemaVersion": true'),
                    valid.replace('"schemaVersion": 1', '"schemaVersion": NaN'),
                    "\ud800", "```json\n" + valid + "\n```"):
            self.assertEqual("FAIL", diagnosis_contract.screen(raw, self.request())["contractScreen"])

    def test_zero_expected_questions_is_not_success_and_size_is_bounded(self):
        empty = self.request(); empty["claims"] = []
        with self.assertRaises(ValueError): diagnosis_contract.screen(json.dumps(self.answer()), empty)
        self.assertEqual("FAIL", diagnosis_contract.screen(" " * 32769, self.request())["contractScreen"])

    def test_invalid_local_binding_is_not_a_valid_reference(self):
        for binding in (None, "", "\ud800"):
            request = self.request(); request["requestId"] = binding
            answer = self.answer(); answer["requestId"] = binding
            with self.assertRaises(ValueError):
                diagnosis_contract.screen(json.dumps(answer), request)

    def test_factual_accuracy_cannot_be_created_by_a_contract_pass(self):
        requests = {"case": self.request()}
        responses = {"case": json.dumps(self.answer())}
        result = diagnosis_contract.evaluate(requests, responses)
        self.assertEqual(1, result["contractPassed"])
        self.assertEqual(1, result["manualPending"])
        self.assertNotIn("accuracy", result)
        self.assertEqual(1, diagnosis_contract.evaluate(requests, {})["missing"])


if __name__ == "__main__": unittest.main()
