# 运行捕获、人工语义评审和配对

`scripts/ai_eval/semantic_review.py` 完全离线，不请求模型，不读取密钥。它检查捕获元数据及人工记录的绑定和分母；人工填写 PASS 不构成程序证明。必须结合原证据、问题、原始与显示答案独立审阅。

## 捕获格式

根字段：schemaVersion=1、runId、kind（LOCAL/SIMULATED/MODEL）、appVersion、commit、ISO runDate、model（MODEL 必需）、promptVersion、非空 cases。

每例：id、groupId、split（development/validation/holdout）、language（zh/en）、question、evidenceRevision、payloadHash（完整最终载荷的 SHA256）、rawResponse、displayedResponse、outcome（MODEL/LOCAL/FALLBACK/NOT_RUN）。模型回复和最终显示分别保存，不能用显示内容覆盖原始响应。MODEL 运行只允许 MODEL/FALLBACK/NOT_RUN，不得把本地结果放进模型分母。LOCAL 运行只允许 LOCAL/NOT_RUN。

另保存最终系统提示词、实际载荷/消息、能力等级、来源类型、模型生成配置与报告分组依据。同一次报告的语言、改写和反事实共用 groupId，不跨 split；groupId 不是每个问题随机生成的新ID。

原始私人报告、路径、通信内容和API Key不进公开库。公开合成捕获可留Git，授权实机与云运行捕获在用户认可的位置本地保存，先脱敏、确认范围再分享。不能因需要评分默认上传原报告。

## 人工记录

审稿文件为列表。每条记录必须包含 runId、caseId、stage（raw/displayed）、responseHash（对应完整答案 UTF-8 SHA256）、reviewer、ISO reviewDate、dimensions、quote、reason。dimensions 必须完整包含 factFidelity、intentCoverage、limitations、actionAppropriateness，每项为 PASS/FAIL/PENDING。

quote 必须在被审答案中真实出现；reason 说明对应的报告/观察证据和判断，不只写“感觉正确”。引文仅用于追溯，不能证明整篇正确；必须审阅完整输出。答案或运行变化后重新审稿，不能复用旧PASS。原始阶段或显示阶段缺评审，整个模型案例仍 PENDING；任一维度 FAIL 则 FAIL；未运行永远不能 PASS。

命令：

```text
python scripts/ai_eval/semantic_review.py validate captured-run.json
python scripts/ai_eval/semantic_review.py review captured-run.json human-reviews.json
python scripts/ai_eval/semantic_review.py pair run-a.json run-b.json
```

review 有失败或待审返回1；错误输入返回2；完整人工通过返回0，含义仅是这份人工记录的统计。工具不生成自动语义准确率。pair 校验同一模型、类型、分组、语言、问题和证据版本；App/提示词/载荷可以不同，正是对照的变化。相同输入不证明改进，仍需人工结果和生成配置可比。当前没有真实云模型成绩。

## 可复现本地基线

`DiagnosisBaselineExportTest` 运行真正的本地 DiagnosisEngine 和 DiagnosisPayload，对12个问题对保存24条语言记录；它们来自一份公开合成 Snapshot、同一 development group，不能算24个独立报告，也不能算120基础场景。

设置 `APA_BASELINE_EXPORT` 为本地输出绝对路径，`APA_BASELINE_COMMIT` 为这次捕获所对应的干净源码HEAD，再运行对应JVM测试。保存commit、APK/源码版本及该文件哈希。每条载荷包含运行随机 requestId，payloadHash绑定本次原文；不能拿不同运行的载荷哈希混用。未指定导出环境变量时测试仍执行管线验证，但不写捕获文件。

示例 PowerShell：

```powershell
$env:APA_BASELINE_COMMIT = git rev-parse HEAD
$env:APA_BASELINE_EXPORT = 'C:/Users/ROG/Documents/APA/local-diagnosis-baseline.json'
./gradlew.bat testDebugUnitTest --tests com.aegis.apa.DiagnosisBaselineExportTest --offline --no-daemon --console=plain
```

捕获完成仍需人工审核；不能自动生成PASS记录。全部待审以空列表 `[]` 汇总，案例总数应保留24、casesPending=24。
