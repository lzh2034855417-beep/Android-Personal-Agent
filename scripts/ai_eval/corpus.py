"""Versioned synthetic scenario validation, grouped split export and human-review freeze."""
import argparse
import copy
import hashlib
import json
import pathlib
from collections import Counter
from semantic_review import load, require, text, valid_date

CATEGORIES={"objects","rate","attribution","domains","language","references"}
SPLITS={"development","validation","holdout"}
ORACLE_KEYS={"allowedClaims","requiredCaveats","forbiddenClaims","acceptableActions","evidencePaths"}


def digest(value):
    return hashlib.sha256(json.dumps(value,ensure_ascii=False,sort_keys=True,separators=(",",":"),allow_nan=False).encode("utf-8")).hexdigest()


def revision(data):
    return digest({k:v for k,v in data.items() if k not in {"status","freeze"}})


def evidence_exists(source,path):
    try:
        for part in path.split("."):
            source=source[int(part)] if isinstance(source,list) else source[part]
        return True  # Explicit null is still evidence of absence, not a missing path.
    except (KeyError,IndexError,ValueError,TypeError):return False


def has_oracle(value):
    if isinstance(value,dict):return bool(set(value)&ORACLE_KEYS) or "oracle" in value or any(has_oracle(v) for v in value.values())
    if isinstance(value,list):return any(map(has_oracle,value))
    return False


def validate(data,full=False):
    require(isinstance(data,dict),"corpus must be an object")
    require(type(data.get("schemaVersion")) is int and data["schemaVersion"]==1,"invalid schema version")
    require(data.get("status") in {"DRAFT","FROZEN"} and data.get("synthetic") is True,"invalid corpus state/type")
    families=data.get("families");cases=data.get("cases")
    require(isinstance(families,list) and 0<len(families)<=10000,"invalid families")
    require(isinstance(cases,list) and 0<len(cases)<=10000,"invalid cases")
    by_id={};lineages={};input_splits={}
    for family in families:
        require(isinstance(family,dict) and text(family.get("id")) and text(family.get("lineage")),"invalid family identity")
        require(family["id"] not in by_id,"duplicate family")
        require(family.get("split") in SPLITS,"invalid split")
        source=family.get("input");require(isinstance(source,dict) and source and not has_oracle(source),"invalid/scoring input")
        require(lineages.setdefault(family["lineage"],family["split"])==family["split"],"lineage split leakage")
        require(input_splits.setdefault(digest(source),family["split"])==family["split"],"identical input split leakage")
        by_id[family["id"]]=family
    ids=set();categories=Counter();splits=Counter();used=set()
    for case in cases:
        require(isinstance(case,dict) and text(case.get("id")) and case["id"] not in ids,"invalid/duplicate case")
        require(case.get("category") in CATEGORIES and case.get("familyId") in by_id,"invalid category/family")
        ids.add(case["id"]);categories[case["category"]]+=1;used.add(case["familyId"])
        questions=case.get("questions")
        require(isinstance(questions,dict) and set(questions)=={"zh","en"} and all(map(text,questions.values())),"missing question language")
        oracle=case.get("oracle")
        require(isinstance(oracle,dict) and set(oracle)==ORACLE_KEYS,"invalid oracle schema")
        for key in ORACLE_KEYS:
            require(isinstance(oracle[key],list) and oracle[key] and all(map(text,oracle[key])) and len(set(oracle[key]))==len(oracle[key]),f"invalid oracle {key}")
        family=by_id[case["familyId"]];splits[family["split"]]+=1
        require(all(evidence_exists(family["input"],p) for p in oracle["evidencePaths"]),"oracle points outside its evidence")
    require(used==set(by_id),"unused source family")
    if full:
        require(len(cases)==120 and categories==Counter({k:20 for k in CATEGORIES}),"expected six categories x 20")
        require(splits==Counter(development=72,validation=24,holdout=24),"expected grouped 72/24/24")
    if data["status"]=="FROZEN":
        approval=data.get("freeze");require(isinstance(approval,dict),"missing freeze record")
        validate_approval(data,approval)
    return {"baseCases":len(cases),"languageTasks":len(cases)*2,"sourceFamilies":len(families),
        "categories":dict(sorted(categories.items())),"splits":dict(sorted(splits.items())),
        "status":data["status"],"corpusRevision":revision(data),
        "notice":"Authored synthetic cases, not model runs, real-device coverage or approved truth unless independently reviewed."}


def validate_approval(data,approval):
    require(approval.get("corpusRevision")==revision(data),"stale corpus approval")
    require(text(approval.get("reviewer")) and approval["reviewer"]!=data.get("author"),"independent named reviewer required")
    require(valid_date(approval.get("reviewDate")),"invalid review date")
    ids=approval.get("approvedCaseIds")
    require(isinstance(ids,list) and all(map(text,ids)) and len(ids)==len(set(ids)) and set(ids)=={c["id"] for c in data["cases"]},"incomplete case review")


def freeze(data,approval):
    validate(data);require(isinstance(approval,dict),"review record required");validate_approval(data,approval)
    result=copy.deepcopy(data);result.update(status="FROZEN",freeze=copy.deepcopy(approval));validate(result);return result


def export(data,split,allow_holdout=False):
    validate(data);require(split in SPLITS,"invalid export split")
    if split=="holdout":require(allow_holdout and data["status"]=="FROZEN","holdout requires explicit reviewed freeze")
    families={f["id"]:f for f in data["families"]};tasks=[]
    for case in data["cases"]:
        family=families[case["familyId"]]
        if family["split"]!=split:continue
        for language in ("zh","en"):
            tasks.append({"id":case["id"]+"-"+language,"caseId":case["id"],"familyId":family["id"],
                "language":language,"question":case["questions"][language],"input":copy.deepcopy(family["input"])})
    require(tasks,"requested split is empty")
    return {"schemaVersion":1,"corpusRevision":revision(data),"status":data["status"],"split":split,
        "synthetic":True,"tasks":tasks,"notice":"No scoring oracle supplied to the model; no calls were executed."}


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("mode",choices=("validate","export","freeze"))
    parser.add_argument("corpus",type=pathlib.Path);parser.add_argument("--split",choices=sorted(SPLITS),default="development")
    parser.add_argument("--allow-holdout",action="store_true");parser.add_argument("--full",action="store_true")
    parser.add_argument("--approval",type=pathlib.Path);parser.add_argument("--output",type=pathlib.Path)
    args=parser.parse_args()
    try:
        data=load(args.corpus)
        if args.mode=="validate":result=validate(data,args.full)
        elif args.mode=="export":result=export(data,args.split,args.allow_holdout)
        else:
            require(args.approval is not None,"approval file required");result=freeze(data,load(args.approval))
        encoded=json.dumps(result,ensure_ascii=False,indent=2,allow_nan=False)
        if args.output:
            require(args.output.resolve()!=args.corpus.resolve(),"never overwrite source corpus")
            args.output.write_text(encoded+"\n",encoding="utf-8")
            print(json.dumps({"output":str(args.output),"mode":args.mode},ensure_ascii=False))
        else:print(encoded)
        return 0
    except (ValueError,TypeError,OSError,UnicodeError,RecursionError) as error:
        print(json.dumps({"error":str(error)},ensure_ascii=False));return 2


if __name__=="__main__":raise SystemExit(main())
