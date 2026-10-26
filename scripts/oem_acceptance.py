"""Offline, explicit local OEM acceptance. Private reports never enter the repository."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import uuid
import xml.etree.ElementTree as ET

CASES = ('k60', 'xiaomi15', 'iqoo')
XML_NAME = 'TEST-com.aegis.apa.RealOemReportAcceptanceTest.xml'


def load_manifest(path):
    path = Path(path).resolve()
    data = json.loads(path.read_text(encoding='utf-8-sig'))
    reports = data.get('reports') if isinstance(data, dict) else None
    if not isinstance(data, dict) or data.get('schemaVersion') != 1 or not isinstance(reports, dict) or set(reports) != set(CASES):
        raise ValueError('Manifest must contain schemaVersion 1 and exactly three reports: k60, xiaomi15, iqoo')
    result = {}
    for key in CASES:
        if not isinstance(reports[key], str) or not reports[key].strip():
            raise ValueError(f'missing report path: {key}')
        report = Path(reports[key]).expanduser()
        if not report.is_absolute():
            report = path.parent / report
        report = report.resolve()
        if not report.is_file():
            raise ValueError(f'missing report file: {key}')
        result[key] = report
    if len(set(result.values())) != 3:
        raise ValueError('The three reports must be distinct files')
    return result


def read_junit(directory):
    path = Path(directory) / XML_NAME
    if not path.is_file():
        raise ValueError('Missing OEM JUnit result')
    root = ET.parse(path).getroot()
    counts = {key: int(root.get(key, '-1')) for key in ('tests', 'failures', 'errors', 'skipped')}
    if counts != {'tests': 3, 'failures': 0, 'errors': 0, 'skipped': 0}:
        raise ValueError(f'All three OEM tests must be executed successfully: {counts}')
    return counts


def validate_capture(row, sample_id, run_id, sample_hash):
    expected = {'schemaVersion': 1, 'sampleId': sample_id, 'runId': run_id,
                'sampleSha256': sample_hash, 'kind': 'LOCAL'}
    if not isinstance(row, dict) or any(row.get(key) != value for key, value in expected.items()):
        raise ValueError('Capture run, sample hash, identity or kind mismatch')
    answers = row.get('answers')
    if not isinstance(answers, list) or len(answers) != 16:
        raise ValueError('Expected sixteen captured local answers per report')
    ids = []
    expected_ids = {f'q{i}-{language}' for i in range(1, 9) for language in ('ZH_CN', 'EN')}
    for answer in answers:
        if not isinstance(answer, dict) or not isinstance(answer.get('id'), str) or not answer['id']:
            raise ValueError('Invalid answer ID')
        ids.append(answer['id'])
        if answer['id'] not in expected_ids or answer.get('language') != answer['id'].split('-', 1)[1]:
            raise ValueError('Unexpected question or language coverage')
        if answer.get('route') not in ('STRUCTURED_LOCAL', 'DOMAIN_LOCAL', 'LEGACY_LOCAL_FALLBACK'):
            raise ValueError('Invalid local answer route')
        for field in ('question', 'coreResponse'):
            if not isinstance(answer.get(field), str) or not answer[field].strip():
                raise ValueError(f'Missing captured {field}')
        if not isinstance(answer.get('displayedResponse'), str) or not answer['displayedResponse'].strip():
            raise ValueError('Empty local answer')
        if answer.get('review') != 'PENDING':
            raise ValueError('Automatic capture must not approve its own answers')
        if answer.get('responseSha256') != hashlib.sha256(answer['displayedResponse'].encode('utf-8')).hexdigest():
            raise ValueError('Captured response hash mismatch')
    if len(set(ids)) != 16 or set(ids) != expected_ids:
        raise ValueError('Duplicate or incomplete captured answers')


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def run(manifest, java_home=None):
    repo = Path(__file__).resolve().parents[1]
    reports = load_manifest(manifest)  # No run directory or PASS artifact on invalid input.
    run_id = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ-') + uuid.uuid4().hex[:8]
    output = repo / 'local-testing' / 'oem-acceptance' / run_id
    output.mkdir(parents=True)
    env = os.environ.copy()
    env.update({'APA_OEM_ACCEPTANCE_DIR': str(output), 'APA_OEM_ACCEPTANCE_RUN_ID': run_id})
    for key, report in reports.items():
        env[f'APA_OEM_{key.upper()}_REPORT'] = str(report)
    if java_home:
        env['JAVA_HOME'] = str(Path(java_home).resolve())
    elif not env.get('JAVA_HOME'):
        candidate = Path(os.environ.get('ProgramFiles', 'C:/Program Files')) / 'Android/Android Studio/jbr'
        if candidate.is_dir():
            env['JAVA_HOME'] = str(candidate)
    git = ['git', '-c', f'safe.directory={repo.as_posix()}', '-C', str(repo)]
    revision = subprocess.check_output(git + ['rev-parse', 'HEAD'], text=True).strip()
    dirty = bool(subprocess.check_output(git + ['status', '--porcelain'], text=True).strip())
    hashes = {key: sha256(path) for key, path in reports.items()}
    summary = {'schemaVersion': 1, 'runId': run_id, 'commit': revision, 'workingTreeDirty': dirty,
               'inputSha256': hashes, 'status': 'FAILED', 'answerReview': 'PENDING',
               'scope': 'Offline parser facts and local attached-report answers; no UI or model execution'}
    command = (['cmd.exe', '/d', '/c', 'gradlew.bat'] if os.name == 'nt'
               else [str(repo / 'gradlew')])
    command += ['testDebugUnitTest', '--tests', 'com.aegis.apa.RealOemReportAcceptanceTest',
                '--rerun', '--offline', '--console=plain']
    try:
        with (output / 'gradle.log').open('w', encoding='utf-8') as log:
            completed = subprocess.run(command, cwd=repo, env=env, stdout=log, stderr=subprocess.STDOUT)
        if completed.returncode:
            raise ValueError('Gradle OEM acceptance failed; inspect the private gradle.log')
        summary['junit'] = read_junit(repo / 'app/build/test-results/testDebugUnitTest')
        captures = []
        for key in CASES:
            path = output / f'{key}.json'
            row = json.loads(path.read_text(encoding='utf-8'))
            validate_capture(row, key, run_id, hashes[key])
            if sha256(reports[key]) != hashes[key]:
                raise ValueError('Input report changed during acceptance')
            captures.append(row)
        lines = ['# Private LOCAL answer review', '', f'Run: {run_id}', f'Commit: {revision}',
                 f'Working tree dirty: {dirty}', '',
                 'Parser checks passed. All 48 answers remain PENDING semantic review.',
                 'These are local attached-report computations, not UI or cloud-model results.', '']
        for row in captures:
            lines += [f"## {row['sampleId']}", '', f"Input SHA-256: {row['sampleSha256']}", '']
            for answer in row['answers']:
                lines += [f"### {answer['id']}: {answer['question']}", '',
                          f"Route: {answer.get('route')}; review: PENDING", '',
                          answer['displayedResponse'], '']
        (output / 'answer-review.md').write_text('\n'.join(lines), encoding='utf-8')
        summary.update(status='PARSER_PASS_ANSWERS_PENDING', capturedAnswers=48,
                       captureSha256={key: sha256(output / f'{key}.json') for key in CASES})
    except (ValueError, OSError, ET.ParseError, json.JSONDecodeError) as error:
        summary['error'] = str(error)
    (output / 'summary.json').write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding='utf-8')
    print(f"{summary['status']}: {output}")
    return 0 if summary['status'] == 'PARSER_PASS_ANSWERS_PENDING' else 1


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest', required=True, type=Path)
    parser.add_argument('--java-home')
    arguments = parser.parse_args()
    try:
        sys.exit(run(arguments.manifest, arguments.java_home))
    except (ValueError, OSError, json.JSONDecodeError) as error:
        print(f'FAILED: {error}', file=sys.stderr)
        sys.exit(1)
