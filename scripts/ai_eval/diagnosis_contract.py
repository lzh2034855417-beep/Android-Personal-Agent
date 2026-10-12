"""Strict offline protocol screening. A protocol pass is not a semantic accuracy result."""
import argparse
import json
import pathlib

MAX_BYTES = 32768


def strict_json(raw):
    def pairs(items):
        result = {}
        for key, value in items:
            if key in result: raise ValueError("duplicate_key")
            result[key] = value
        return result
    def constant(_): raise ValueError("invalid_constant")
    if not isinstance(raw, str) or len(raw.encode("utf-8", errors="strict")) > MAX_BYTES:
        raise ValueError("size_or_unicode")
    return json.loads(raw, object_pairs_hook=pairs, parse_constant=constant)


def identifier(value):
    if not isinstance(value, str) or not value: return False
    try: value.encode("utf-8", errors="strict")
    except UnicodeError: return False
    return True


def strings(value):
    return isinstance(value, list) and all(identifier(v) for v in value) and len(set(value)) == len(value)


def screen(raw, request):
    if not isinstance(request, dict) or not all(identifier(request.get(k)) for k in ("requestId", "bundleRevision")):
        raise ValueError("invalid_local_binding")
    claims = request.get("claims") if isinstance(request, dict) else None
    if not isinstance(claims, list) or not claims or len(claims) > 32:
        raise ValueError("invalid_local_contract")
    for claim in claims:
        if not isinstance(claim, dict) or not all(identifier(claim.get(k)) for k in ("questionId", "claimId")):
            raise ValueError("invalid_local_claim")
        if not all(strings(claim.get(k)) for k in ("factIds", "requiredCaveatIds", "allowedNoteIds")):
            raise ValueError("invalid_local_references")
    if len({c["questionId"] for c in claims}) != len(claims) or len({c["claimId"] for c in claims}) != len(claims):
        raise ValueError("duplicate_local_claim")
    def result(status, reason):
        return {"contractScreen": status, "reason": reason, "expectedQuestions": len(claims),
                "semanticReview": "PENDING", "notice": "Local intent and fact correctness require independent review."}
    try:
        doc = strict_json(raw)
        if not isinstance(doc, dict) or set(doc) != {"schemaVersion", "requestId", "bundleRevision", "sections"}:
            return result("FAIL", "schema")
        if type(doc["schemaVersion"]) is not int or doc["schemaVersion"] != 1: return result("FAIL", "version")
        if doc["requestId"] != request.get("requestId") or doc["bundleRevision"] != request.get("bundleRevision"):
            return result("FAIL", "stale")
        rows = doc["sections"]
        if not isinstance(rows, list) or len(rows) != len(claims): return result("FAIL", "question_coverage")
        seen = set()
        for row in rows:
            if not isinstance(row, dict) or set(row) != {"questionId", "claimId", "factIds", "requiredCaveatIds", "noteIds"}:
                return result("FAIL", "section_schema")
            claim = next((c for c in claims if c["questionId"] == row["questionId"] and c["claimId"] == row["claimId"]), None)
            if claim is None or row["questionId"] in seen: return result("FAIL", "claim_reference")
            seen.add(row["questionId"])
            for field in ("factIds", "requiredCaveatIds"):
                if not strings(row[field]) or set(row[field]) != set(claim[field]): return result("FAIL", field)
            if not strings(row["noteIds"]) or not set(row["noteIds"]).issubset(claim["allowedNoteIds"]):
                return result("FAIL", "note_reference")
        return result("PASS", "contract_only")
    except (ValueError, TypeError, UnicodeError, RecursionError): return result("FAIL", "json_or_size")


def evaluate(requests, responses):
    if not isinstance(requests, dict) or not requests or not isinstance(responses, dict): raise ValueError("invalid_batch")
    missing = sorted(set(requests) - set(responses)); unknown = sorted(set(responses) - set(requests))
    results = {key: screen(responses[key], request) for key, request in requests.items() if key in responses}
    return {"expected": len(requests), "provided": len(results), "missing": len(missing), "missingIds": missing,
            "unknownIds": unknown, "contractPassed": sum(r["contractScreen"] == "PASS" for r in results.values()),
            "contractFailed": sum(r["contractScreen"] == "FAIL" for r in results.values()),
            "manualPending": len(requests), "results": results,
            "notice": "No factual accuracy score is computed. Missing runs are not successes."}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("requests", type=pathlib.Path, help="mapping case IDs to captured local contracts")
    parser.add_argument("responses", type=pathlib.Path, help="mapping case IDs to raw model JSON strings")
    args = parser.parse_args()
    requests = json.loads(args.requests.read_text(encoding="utf-8"))
    responses = json.loads(args.responses.read_text(encoding="utf-8"))
    result = evaluate(requests, responses)
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return int(bool(result["missing"] or result["unknownIds"] or result["contractFailed"]))


if __name__ == "__main__": raise SystemExit(main())
