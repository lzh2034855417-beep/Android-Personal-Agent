import json
import hashlib
from pathlib import Path
import tempfile
import unittest

import oem_acceptance as acceptance


class AcceptanceRunnerTests(unittest.TestCase):
    def capture(self, run='r'):
        return {'schemaVersion': 1, 'sampleId': 'k60', 'runId': run,
                'sampleSha256': 'a' * 64, 'kind': 'LOCAL', 'answers': [
                    {'id': f'q{i}-{language}', 'language': language, 'question': 'question',
                     'route': 'STRUCTURED_LOCAL', 'coreResponse': 'answer',
                     'displayedResponse': 'answer', 'review': 'PENDING',
                     'responseSha256': hashlib.sha256(b'answer').hexdigest()}
                    for i in range(1, 9) for language in ('ZH_CN', 'EN')]}

    def test_manifest_requires_all_three_existing_distinct_files(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            manifest = root / 'reports.json'
            manifest.write_text(json.dumps({'schemaVersion': 1, 'reports': {}}), encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'three'):
                acceptance.load_manifest(manifest)
            reports = {key: f'{key}.zip' for key in acceptance.CASES}
            manifest.write_text(json.dumps({'schemaVersion': 1, 'reports': reports}), encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'missing'):
                acceptance.load_manifest(manifest)
            for name in reports.values():
                (root / name).write_bytes(b'fixture')
            self.assertEqual(set(acceptance.CASES), set(acceptance.load_manifest(manifest)))
            reports['iqoo'] = reports['k60']
            manifest.write_text(json.dumps({'schemaVersion': 1, 'reports': reports}), encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'distinct'):
                acceptance.load_manifest(manifest)

    def test_skipped_or_missing_junit_results_cannot_pass(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with self.assertRaisesRegex(ValueError, 'JUnit'):
                acceptance.read_junit(root)
            path = root / acceptance.XML_NAME
            path.write_text('<testsuite tests="3" failures="0" errors="0" skipped="1"/>')
            with self.assertRaisesRegex(ValueError, 'executed'):
                acceptance.read_junit(root)
            path.write_text('<testsuite tests="3" failures="1" errors="0" skipped="0"/>')
            with self.assertRaisesRegex(ValueError, 'executed'):
                acceptance.read_junit(root)

    def test_capture_must_match_run_sample_hash_and_sixteen_local_answers(self):
        row = self.capture('run-1')
        acceptance.validate_capture(row, 'k60', 'run-1', 'a' * 64)
        for field, value in [('runId', 'old-run'), ('sampleSha256', 'b' * 64),
                             ('kind', 'MODEL'), ('answers', [])]:
            with self.subTest(field=field), self.assertRaises(ValueError):
                acceptance.validate_capture({**row, field: value}, 'k60', 'run-1', 'a' * 64)

    def test_capture_rejects_duplicate_empty_or_preapproved_answers(self):
        row = self.capture()
        for bad in [dict(row['answers'][0]),
                    {'id': 'bad', 'displayedResponse': '', 'review': 'PENDING'},
                    {'id': 'bad', 'displayedResponse': 'answer', 'review': 'APPROVED'}]:
            broken = {**row, 'answers': row['answers'][:15] + [bad]}
            with self.assertRaises(ValueError):
                acceptance.validate_capture(broken, 'k60', 'r', 'a' * 64)

    def test_capture_requires_question_language_coverage_and_response_integrity(self):
        for field, value in [('id', 'q9-EN'), ('language', 'EN'), ('question', ''),
                             ('route', 'MODEL'), ('coreResponse', ''), ('responseSha256', '0' * 64)]:
            row = self.capture()
            row['answers'][0][field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                acceptance.validate_capture(row, 'k60', 'r', 'a' * 64)

    def test_domain_local_capture_is_valid_without_pretending_to_be_model_output(self):
        row = self.capture()
        row['answers'][0]['route'] = 'DOMAIN_LOCAL'
        acceptance.validate_capture(row, 'k60', 'r', 'a' * 64)


if __name__ == '__main__':
    unittest.main()
