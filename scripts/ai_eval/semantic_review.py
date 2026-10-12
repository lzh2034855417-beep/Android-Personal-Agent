"""Offline capture validation and explicit human review accounting; does not call models."""
import argparse
import hashlib
import json
import pathlib
import re
from datetime import date

DIMENSIONS=("factFidelity","intentCoverage","limitations","actionAppropriateness")
KINDS={"LOCAL","SIMULATED","MODEL"}
SPLITS={"development","validation","holdout"}


def text(value):
    if not isinstance(value,str) or not value.strip():return False
    try:value.encode("utf-8",errors="strict")
    except UnicodeError:return False
    return True


def valid_date(value):
    try:return text(value) and date.fromisoformat(value).isoformat()==value
    except (ValueError,TypeError):return False


def require(ok,message):
    if not ok:raise ValueError(message)


def validate_run(run):
    require(isinstance(run,dict),"run must be an object")
    require(type(run.get("schemaVersion")) is int and run["schemaVersion"]==1,"invalid schema version")
    require(run.get("kind") in KINDS,"invalid run kind")
    for key in ("runId","appVersion","commit","promptVersion"):require(text(run.get(key)),f"missing {key}")
    require(valid_date(run.get("runDate")),"invalid run date")
    require(run["kind"]!="MODEL" or text(run.get("model")),"real model identifier required")
    rows=run.get("cases");require(isinstance(rows,list) and 0<len(rows)<=10000,"empty/oversized cases")
    ids=set();groups={}
    for row in rows:
        require(isinstance(row,dict),"invalid case")
        for key in ("id","groupId","question","evidenceRevision"):require(text(row.get(key)),f"invalid case {key}")
        require(row["id"] not in ids,"duplicate case id");ids.add(row["id"])
        require(row.get("split") in SPLITS and row.get("language") in {"zh","en"},"invalid split/language")
        require(groups.setdefault(row["groupId"],row["split"])==row["split"],"same-source split leakage")
        require(isinstance(row.get("payloadHash"),str) and re.fullmatch(r"[0-9a-f]{64}",row["payloadHash"]),"invalid payload hash")
        outcome=row.get("outcome")
        require(outcome in {"MODEL","LOCAL","FALLBACK","NOT_RUN"},"invalid outcome")
        if run["kind"]=="LOCAL":require(outcome in {"LOCAL","NOT_RUN"},"local capture cannot claim model output")
        if run["kind"]=="MODEL":require(outcome in {"MODEL","FALLBACK","NOT_RUN"},"model capture cannot count local output")
        if outcome=="MODEL":require(run["kind"]!="LOCAL" and text(row.get("rawResponse")),"missing raw response")
        if outcome=="FALLBACK":require(run["kind"]!="LOCAL" and text(row.get("rawResponse")),"missing fallback raw response")
        if outcome=="NOT_RUN":require(row.get("rawResponse") is None and row.get("displayedResponse") is None,"unrun case has output")
        else:require(text(row.get("displayedResponse")),"missing displayed response")
    return run


def summarize(run,reviews):
    validate_run(run);require(isinstance(reviews,list),"reviews must be a list")
    cases={c["id"]:c for c in run["cases"]};judgments={}
    for row in reviews:
        require(isinstance(row,dict) and row.get("caseId") in cases,"unknown review case")
        case=cases[row["caseId"]];stage=row.get("stage")
        require(stage in {"raw","displayed"},"invalid review stage")
        key=(case["id"],stage);require(key not in judgments,"duplicate review stage")
        response=case.get("rawResponse" if stage=="raw" else "displayedResponse")
        require(text(response),"cannot review an absent response")
        require(row.get("runId")==run["runId"],"review belongs to another run")
        require(row.get("responseHash")==hashlib.sha256(response.encode("utf-8")).hexdigest(),"reviewed response changed")
        require(text(row.get("reviewer")) and valid_date(row.get("reviewDate")),"missing reviewer/date")
        require(text(row.get("quote")) and row["quote"] in response,"quote does not occur in reviewed output")
        require(text(row.get("reason")),"review reason required")
        dimensions=row.get("dimensions")
        require(isinstance(dimensions,dict) and set(dimensions)==set(DIMENSIONS),"incomplete dimensions")
        require(all(v in {"PASS","FAIL","PENDING"} for v in dimensions.values()),"invalid dimension verdict")
        judgments[key]="FAIL" if "FAIL" in dimensions.values() else "PENDING" if "PENDING" in dimensions.values() else "PASS"
    results=[]
    for case in cases.values():
        stages=["displayed"]+(["raw"] if case["outcome"] in {"MODEL","FALLBACK"} else [])
        grades=[judgments.get((case["id"],stage),"PENDING") for stage in stages]
        verdict="FAIL" if "FAIL" in grades else "PASS" if all(g=="PASS" for g in grades) and case["outcome"]!="NOT_RUN" else "PENDING"
        results.append({"caseId":case["id"],"groupId":case["groupId"],"split":case["split"],"verdict":verdict})
    return {"runId":run["runId"],"kind":run["kind"],"expectedCases":len(cases),
        "notRun":sum(c["outcome"]=="NOT_RUN" for c in cases.values()),
        "casesPassed":sum(r["verdict"]=="PASS" for r in results),"casesFailed":sum(r["verdict"]=="FAIL" for r in results),
        "casesPending":sum(r["verdict"]=="PENDING" for r in results),"results":results,
        "notice":"Explicit human judgments only; LOCAL/SIMULATED results are not real model accuracy. No automatic semantic score."}


def pair(a,b):
    validate_run(a);validate_run(b)
    require(a["kind"]==b["kind"] and a.get("model")==b.get("model"),"incompatible kind/model")
    left={c["id"]:c for c in a["cases"]};right={c["id"]:c for c in b["cases"]}
    require(set(left)==set(right),"case coverage differs")
    for key in left:
        require(all(left[key][field]==right[key][field] for field in ("groupId","split","language","question","evidenceRevision")),"pair input differs")
    return {"leftRun":a["runId"],"rightRun":b["runId"],"pairedCases":len(left),
        "notice":"Input alignment only; app/prompt/payload differences are treatments, not proof of improvement."}


def load(path):
    def pairs(rows):
        result={}
        for key,value in rows:
            require(key not in result,"duplicate JSON key");result[key]=value
        return result
    def invalid(_):raise ValueError("nonfinite JSON")
    require(path.stat().st_size<=16*1024*1024,"input too large")
    return json.loads(path.read_text(encoding="utf-8"),object_pairs_hook=pairs,parse_constant=invalid)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode",choices=("validate","review","pair"));parser.add_argument("run",type=pathlib.Path)
    parser.add_argument("other",type=pathlib.Path,nargs="?")
    args=parser.parse_args()
    try:
        run=load(args.run)
        if args.mode=="validate":
            validate_run(run);result={"validated":True,"runId":run["runId"],"caseCount":len(run["cases"]),"kind":run["kind"]}
        else:
            require(args.other is not None,"second input required")
            result=summarize(run,load(args.other)) if args.mode=="review" else pair(run,load(args.other))
        print(json.dumps(result,ensure_ascii=False,indent=2))
        return int(args.mode=="review" and (result["casesFailed"] or result["casesPending"]))
    except (OSError,ValueError,TypeError,UnicodeError,RecursionError) as error:
        print(json.dumps({"error":str(error)},ensure_ascii=False));return 2


if __name__=="__main__":raise SystemExit(main())
