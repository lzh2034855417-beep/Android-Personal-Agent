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
