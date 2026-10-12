# APA 0.3.2 证据诊断链路实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans task-by-task. 用户已确认设计并要求现在实施；沿用现有独立开发工作树，不另建重复分支。

**Goal:** 打通不可变证据、组合问题、本地结论、结构化模型校验和经审核参考资源，普通耗电聊天采用可回退的新链路。

**Architecture:** 首先适配现有生产 Snapshot，保留旧计算与明确字段来源。新链路生成带快照版本的论断目录，模型只能选择本次目录并引用事实；普通自由聊天及旧向导保留兼容接口。跨领域未知明确保留，真实模型和设备验收分别记录。

**Tech Stack:** Kotlin/JUnit、现有 Android 严格 JSON 解码器与两种服务商协议、Node 标准库参考资源生成、现有离线评测工具。

**Spec:** ../specs/2026-10-12-apa-032-ai-accuracy-design.md

## Global Constraints

- 0.3.1 正式包不变。原报告不入 Git；新证据只发送脱敏派生字段。
- 数值/区间/单位/窗口不交给模型计算。背景排行、异常线索、原因分开。
- 组合问题的所有可答子问题必须覆盖；未知域不能被耗电事实代答。
- 待审商单、非零售、苹果/华为不进入产品基准。当前有效基准为零。
- 缺 Key 使用本地；无效/旧版本/漏答/越界响应回退，网络取消不能回写。
- 不设回答字数目标；UTF-8 网络和内存预算保留。

## Review Focus

不同 UID 同名应用与共享组；非法/截断/未知窗口；否定与组合问法；合法引用但遗漏必要限制；基准方法/场景不一致及过期响应。

## Task 1：不可变证据与生产适配

Create `model/evidence/DiagnosisEvidence.kt`, `tool/evidence/PowerEvidenceAdapter.kt`; test `DiagnosisEvidenceTest.kt`，扩展 `RealK60OutputAcceptanceTest.kt`。

Interfaces: `PowerEvidenceAdapter.from(snapshot: PowerDiagnosticSnapshot): DiagnosisEvidenceBundle`；Bundle 保存 revision、时间、输入来源、类型化 subject/value/window、coverage/conflicts 和可回溯的派生输入 ID；不保存或发送原报告正文。

- [x] 先写区间、两个QQ UID、共享组、非法值、来源缺失和不可变集合的失败测试。
- [x] 实现 typed evidence/adapter，身份未知保持未知，源估算不标直接测量。
- [x] JVM 通过；原始 K60 实际运行证明 962–1006 和原 UID 保留；提交。

## Task 2：组合问题与结论目录

Create `agent/diagnosis/QuestionPlanner.kt`, `DiagnosisContract.kt`, `DiagnosisEngine.kt`; extend `PowerAnalysisPreflight`、`LocalPowerAnswerBuilder` 的后台排序能力；test `DiagnosisEngineTest.kt`。

Interfaces: `QuestionPlanner.plan(question: String): DiagnosisQuestionPlan`; `DiagnosisEngine.prepare(snapshot, question, language): DiagnosisRequest`；request 中不可变 claim/fact ID 绑定 evidence revision，render 为确定性答案。

- [x] 先写“今天速率+后台谁最多+要不要处理”、否定健康症状、连续视频/混合窗口、共享组/冲突/分身以及 unknown domain 的失败测试。
- [x] 各子问题独立处理；复用现有确定性事实计算；修复后台排序被异常线索代答，不新增后台异常阈值。
- [x] 相关测试通过，测试本地附件和在线契约事实一致；提交。

## Task 3：严格输出验证与实际聊天接入

Create `agent/diagnosis/DiagnosisAnswerValidator.kt`, `DiagnosisPayload.kt`; modify `CloudLlmProvider.kt`, `MainActivity.kt`；test `DiagnosisAnswerValidatorTest.kt` 及仪器 JSON 测试。

Interfaces: validator 从严格解码后的 map 校验 `schemaVersion/requestId/bundleRevision/sections`，逐条 claimId/factIds/requiredCaveatIds 与 request 目录匹配，全部可答子问题覆盖。`DiagnosisPayload` 生成有界完整单元 JSON；校验成功按本地内容渲染，失败回退；原自由聊天行为不变。

- [x] 先写编造引用、旧revision、缺限制、漏子问题、重复、未知字段、超过预算与零响应的失败测试。
- [x] 重用现有 Android JSON grammar，明确 JVM decoded contract 与 Android 运行验证区别；两种 API 协议仍由当前传输处理。
- [x] 在线已附报告实际传 Snapshot，而非从文本猜字段；本地接同一 engine。保留取消检查、UI generation、隐私与等级策略；清理残余400–600字要求。
- [x] 结构化失败回退本地，不向用户显示调试协议；真模型未调用标待验收；提交。

## Task 4：参考资源生成与运行时匹配

Extend `scripts/reference-audit.cjs/test.cjs`; create `agent/reference/ReferenceMatcher.kt` and an approved-only asset；test `ReferenceMatcherTest.kt`。

Interfaces: manifest v1 保存研究数量、作者与审核已启用记录；资源生成只含 ready AND enabled。matcher 消费类型化机型/系统/场景/指标/条件，返回 MATCHED/PARTIAL_MATCH/DESCRIPTIVE_ONLY/REJECTED，不产生异常阈值。

- [x] 先写零ready、品牌排除、审核失败不覆盖、混合场景不能比视频、旧系统、条件未知和电池变体反例。
- [x] 生成可追溯资源；当前零可比记录不生成假比较；产品请求可携带明确的基准可用状态和原因。
- [x] Node及JVM通过，提交；人工商业/方法核查不因开发完成自动关闭。

## Task 5：评测、复核与开发包留存

Extend offline evaluation cases/rubric and docs; cover representative typed contracts, synthetic multi-question regressions and actual K60. 扩展真实模型评测输入格式，不以固定文本/词法CLEAR判准确率。

- [x] 将新反例、允许结论、必须限制和漏答标准落入评测样例；标人工待审与真实运行分母。
- [x] 相关后全量 JVM、Debug/Release Lint、Debug/仪器 APK、Node/Python工具检查，原始K60不跳过。
- [x] 独立整体复核；阻断问题先失败后修复并复核；更新真实验收缺口与用户方案阶段状态。
- [x] 开发APK单独命名/校验值，正式版哈希核对，Git干净；不安装/发布，真机和真实模型准确率待验收。

## Remaining Design Work

知识机制与 HypothesisPlan、复杂跨轮对象指代、热/健康/资源各域更细的采样适配与冻结120基础场景保留集，按整体设计在此核心链路通过后继续推进。不得把核心交付称为整个设计所有阶段完成；若依赖真实样本/模型授权，应明确 pending 并保留可执行后续入口。
