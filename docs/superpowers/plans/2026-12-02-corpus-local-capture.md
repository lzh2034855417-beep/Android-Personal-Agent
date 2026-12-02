# 开发语料到实际本地回答：首条执行链

> **For agentic workers:** Use superpowers:executing-plans task-by-task.

**Goal:** 对首批24个开发案例生成48条语言任务，通过真实 DiagnosisConversationContext 和 AttachedReportAnswerBuilder 捕获本地输出；不适配的任务明确 NOT_RUN。

**Spec:** 滚动计划 M2/C01 后续执行队列、既有 E05 捕获方向和 semantic-review.md。基线387e2de，使用已有 output-032 隔离工作区。

**Architecture:** Python仅导出development输入，绑定语料revision、应用提交和独立runId；使用有界长度前缀二进制交给JVM测试，避免Android JSON依赖。JVM只调用生产诊断/渲染器，共享已存在的JSON编码器，不复制答案。完整本地调用输入字符串、原始核心回答和实际显示回答独立保存，再由Python验证覆盖、哈希和执行计数。

首版仅支持精确的 since_full_charge 区间窗口 + baseline=null 输入模式；未知/额外字段、应用包名/设备归属/容量或参考路径未适配时 NOT_RUN。不得制造包名、身份、参考批准或健康读取；不把孤立给定数字变成真实OEM报告。合成采样锚点、来源状态和输出限制明确记录。

## 门槛

- 不读取或传入oracle，不访问模型Key/云端，不运行实际手机；kind=LOCAL、synthetic=true，不自动评价语义。
- 48条覆盖完整但只有实际执行项能为LOCAL；未运行不填答案。部分执行退出1，不叫整批通过。
- 绑定原始输入、适配后的调用输入、payloadHash、evidenceRevision、问题、语言、runId和源码；陈旧/伪造/缺失结果拒绝。
- 仅修改工具与JVM测试，不改变应用运行代码、依赖、公开标签或版本。

## 实施

- [ ] Python失败用例：oracle隔离、开发集/版本绑定、适配拒绝、部分执行与篡改结果。
- [ ] 实现导出和执行/校验入口；JVM有界读取、严格模式适配、生产回答捕获及回归。
- [ ] 运行首批实际捕获，48条中预期8条执行/40条NOT_RUN；没有语义PASS。
- [ ] 复核、相关测试和实际结果登记，再推送开发分支。

## 执行中的范围修正

首轮实际捕获已完成8 LOCAL/40 NOT_RUN。它暴露4条中文问法未分类、外推无证据断言包含待机，因此本批同时修复生产 QuestionPlanner 的有限中文问法，以及本地/摘要的待机边界；不为增加适配覆盖补造字段。已补4项行为回归，修正测试声明笔误后的实际RED为4项/3失败。

复核另发现结果只绑定外层载荷、未绑定实际诊断请求，已新增反例并校验 requestPayload 的问题和证据revision；未运行项必须没有请求且绑定原始输入摘要。合成来源可用标记、Epoch锚点及估算标志是明确记录的执行夹具默认值，不是原语料提供的测量。
