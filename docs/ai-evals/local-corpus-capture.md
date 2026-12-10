# 开发场景的实际本地回答捕获

这个入口调用应用生产代码中的 `DiagnosisConversationContext` 和 `AttachedReportAnswerBuilder`，保存核心回答与实际显示回答。输入是公开合成字段，不是 OEM 原报告；没有手机采集、模型服务调用或自动语义评分。

## 首版范围

首批24个开发案例生成48条中英文任务。当前仅适配精确的 `since_full_charge` 区间窗口与 `baseline=null` 模式，预计8条实际执行。其他40条明确 NOT_RUN，分别缺少设备归属、应用映射、容量或参考路径的完整适配。额外充电/场景/基线字段也会拒绝适配，不能为了增加覆盖率丢掉限制。

执行夹具使用固定 Epoch 采样锚点、0ms采集耗时、AVAILABLE数据可用标记和保守估算标志；这些是公开记录的测试默认值，不是语料提供的测量或真实Android读取。包名、设备身份、硬件/参考字段均不补造。`inputSource=null`，不伪装成真实 Bug Report。

## 运行

在源码根目录，配置既有 JDK/SDK 后执行（不需要 Key）：

```text
python -B scripts/ai_eval/corpus_local_capture.py --output local-testing/corpus-local/capture.json
```

代码与语料须先提交；输出文件不得已存在。工具仅向JVM传入开发输入，不传oracle；按家族lineage分组，不把双语或同源改写当独立样本。完整调用输入字符串及其SHA-256、实际证据revision、问题、语言、源码和运行ID均绑定。

退出码：0=全部请求任务实际捕获，1=部分任务未适配，2=执行/元数据/覆盖/哈希等失败。退出0也不表示回答正确；首版预期退出1、8 LOCAL和40 NOT_RUN。不能把NOT_RUN填成空泛答案或算通过。

`LOCAL` 表示实际执行本地渲染器，`synthetic=true` 表示证据是合成夹具；它不是模型准确率，也不是手机界面或报告解析成绩。完整原始核心/显示回答供后续按 [语义审阅规则](semantic-review.md)核对。所有语义结果先保持 PENDING。

## 2026-12-02 实际执行

已完成两次实际捕获：[修复前](captures/window-before.json)、[修复后](captures/window-after.json)、[输入对齐与差异](captures/window-comparison.json)。每次48条任务中8条LOCAL、40条NOT_RUN；48条语义结果均待审，不叫整批通过。两个捕获的源码提交分别写在文件内。

首轮暴露四条中文问法落入通用回答、外推擅自断言包含待机。有限中文分类及外推边界修复后，同输入复测四条中文均给出窗口数值，满电外推保留83.3–100.0小时条件区间并说明未知场景/待机占比。8条已执行回答中5条显示文本变化，不把变化数量当准确率或人工验收。

本轮新增请求绑定校验：LOCAL必须保留与问题及证据revision一致的实际诊断请求；NOT_RUN没有请求，且绑定原始输入摘要。缺失、过期、缺项、跳过执行器或篡改结果均拒绝。

2026-12-10归档复核：上述修复源码为 `28b749e`，测试实际执行于12/02。[云端两项任务](https://github.com/lzh2034855417-beep/Android-Personal-Agent/actions/runs/46813130478)均成功，Android16仪器108项/105通过/3条条件跳过/零失败。本地全量943项/938通过/5跳过（4私人原包、1未配置的可选捕获入口），Python52项通过，两种Lint零错误。实际捕获另行配置执行器，4项执行器测试全部执行且无跳过。[完整校验记录](../releases/0.3.2-beta.2-dev-corpus-validation.json)保留两个不同分母；没有把40条NOT_RUN当通过。12/10仅重新读取报告和核对记录，未重跑Android或实体手机验收。
