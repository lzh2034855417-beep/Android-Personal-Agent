# 真实报告的一键本地验收

本工具运行实际报告提取／诊断类，核对三个已知样本的关键字段，并捕获当前附报告 Agent 分支的八类问题×两种语言。它不启动 Android UI、不刷新传感器、不访问 Key，也不调用真实模型。

在 Git 忽略的 `local-testing/reports.json` 写本机配置，路径可相对配置文件：

```json
{"schemaVersion":1,"reports":{"k60":"C:/private/k60.zip","xiaomi15":"C:/private/xiaomi15.zip","iqoo":"C:/private/iqoo.zip"}}
```

在项目根目录执行（使用已安装 Python 和可用 JDK；脚本尝试既有 Android Studio JBR）：

```powershell
python scripts/oem_acceptance.py --manifest local-testing/reports.json
```

每轮生成独立目录 `local-testing/oem-acceptance/<runId>/`：

- `summary.json`：代码提交、工作区是否有未提交改动、样本／捕获哈希、运行状态。
- `k60.json`、`xiaomi15.json`、`iqoo.json`：解析摘要、问题、实际本地分支、正文、引用和限制。
- `answer-review.md`：供审阅的 48 个回答，全部初始 PENDING。
- `gradle.log`：本机失败诊断日志，不公开提交。

缺文件、替换输入、用例失败、缺捕获、旧 runId 或跳过均不显示批次通过。成功状态为 `PARSER_PASS_ANSWERS_PENDING`，只代表固定样本字段契约通过和回答捕获完整，不能当语义、模型、界面或跨品牌准确率。

期望值来自此前核对过的原始样本和 TESTING 记录。新报告不能随意替换同名配置后更新期待；先人工核对身份、窗口、数值、字段状态，再审查修改用例。当前 iQOO 包名截断是显式已知限制。

捕获会包含报告中的应用包名／UID及本地回答，按私人数据处理。原报告、配置和输出都保留本机；`local-testing/` 不入 Git。审阅结论须绑定 runId、样本和完整输出哈希，不能沿用旧批准。人工、独立模型、作者自审分别标记。

2026-10-26：MainActivity 与用例共用 AttachedReportAnswerBuilder。领域回答标为 DOMAIN_LOCAL，旧捕获 LEGACY_LOCAL_FALLBACK 仍可识别；这两种都不是模型调用。总耗电排行只在未指定应用的总耗电问题附加。硬件字段来自同一报告快照，不使用当前设备缓存；截断和未知必须在正文说明。
