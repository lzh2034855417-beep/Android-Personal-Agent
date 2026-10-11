# APA 0.3.2 回答准确性 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 先实现第一个可独立验收的改进：有效速率不再成为快慢判断的依据。

**Architecture:** 在独立 0.3.2 工作树维护中英双语的速率解释边界，本地系统报告、应用内观察和在线提示复用。当前没有可比历史基线，不新增基线功能，不修改计算或解析器。后续按已批准清单逐项推进。

**Tech Stack:** Kotlin、JUnit、Compose、Gradle。

**Spec:** ../../PLAN_0.3.2_OUTPUT.md

## Global Constraints

- 不改 0.3.1 工作树和安装包，不发布，不上传原始报告。
- 两版对比为 0.3.1 的现有体验与 0.3.2 的改进体验，不新增两套模式开关；可理解性和证据准确性共同验收。
- 保留原始区间、窗口及计算；没有基线不编造快慢阈值，不为缺基线强制重复观察。

## Review Focus

- 有效长窗口不代表比平时快或慢。
- 短窗口不能外推完整续航。
- 失真总量与缺窗口不能生成速率。
- 中英文本地/在线边界一致。
- 报告未提供亮屏比例时不补造使用场景。

## Task 1：共同的速率结论边界

Files: 新增 model/DrainRateInterpretation.kt；修改 AgentResponseFocusPolicy.kt、CloudLlmProvider.kt、PowerDiagnosticReport.kt、model/BatteryObservation.kt；测试 FocusedAnalysisPromptTest.kt、PowerDiagnosticReportTest.kt、BatteryObservationAnalyzerTest.kt。

- [x] 加入反例测试并观察失败：有效速率不能判断快/慢，既不能宣称正常，也不能宣称异常。
- [x] 增加双语统一说明并接入两条本地路径与 AI 提示。
- [x] 去除中文提示中“无法判断速度就补测”的歧义；仅缺实测速率时补测。
- [x] 跑相关及全量 JVM 测试、Debug/Release Lint、预览构建，记录结果：774 项测试，0 failures/errors，Lint 0 错误，预览构建成功。
- [x] 保存本地提交，明确真实模型和普通用户验收未完成。

## 后续任务

按 PLAN_0.3.2_OUTPUT.md 的 2–6 项推进；先为每项补具体实现和反例，再实施。vivo/iQOO 真实报告验收等待用户测试，不阻塞独立输出改进。

## Ledger

- 2026-10-11：独立工作树 output-032 / codex/apa-0.3.2-output 建立，基于 2468b55。桌面工作树工具不能解析实际源码提交，使用实际 Git 仓库创建。
- Ruling: 两个版本对比，不新增用户模式开关 — 用户要版本差异，开关会扩大范围。
- Ruling: 共同边界放 model 包，避免 model/BatteryObservation 反向依赖 agent 包；直接测试生产报告和提示路径，未增加仅复述常量的独立测试类。
- 审查发现有效窗口缺基线仍可能收到补测指令；新增断言先失败后修复，独立审查复核无新增发现。
