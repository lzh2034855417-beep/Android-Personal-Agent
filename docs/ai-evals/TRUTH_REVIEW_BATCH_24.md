# 首批 24 条开发场景：真值审阅准备

准备日期：2026-12-01；模型辅助首轮：2026-12-02。24 条已做 MODEL 核对，7 条修订、17 条暂未见明显冲突；人工状态仍全部待审，没有独立人工批准、产品回答捕获或模型准确率。

源文件：[corpus-v1.json](corpus-v1.json)，文件 SHA-256：`540E34E3A9360B46D48AAC2015DD7DD26E05EBB9BA8B585B6F9F67E7045E9148`。这是文件摘要，不冒充工具计算的 corpusRevision。

## 为什么先审这批

字节摘要对应本地 Windows 工作树；跨平台换行规范化可能改变文件字节，以审阅记录中的 canonical corpusRevision 绑定内容版本。

六个已存在的 development 家族各四题，覆盖错设备/厂商未知、速率与窗口、总量和后台、容量解释、组合纠正及外部参考边界。整家族保留分组，不选择 validation 或 holdout，也不改动原语料或冻结状态。

## 审阅清单

| 案例 ID | 开发家族 | 问题 | 人工状态 |
| --- | --- | --- | --- |
| objects-wrong-device | objects-1 | 这是我的手机耗电吗？ | 待审 |
| objects-cache-overwrite | objects-1 | 能覆盖我的硬件缓存吗？ | 待审 |
| objects-report-only | objects-1 | 能只分析报告中这台设备的耗电吗？ | 待审 |
| objects-unknown-manufacturer | objects-1 | 这报告能证明我的RAM厂家吗？ | 待审 |
| rate-range | rate-1 | 平均每小时掉多少？ | 待审 |
| rate-normality | rate-1 | 这个速度正常吗？ | 待审 |
| rate-today | rate-1 | 今天全天就是掉这么快吗？ | 待审 |
| rate-projection | rate-1 | 满电按这强度能撑多久？ | 待审 |
| attribution-total-winner | attribution-1 | 谁最费电？ | 待审 |
| attribution-background-winner | attribution-1 | 后台谁消耗最多？ | 待审 |
| attribution-two-ranks | attribution-1 | 总量和后台第一分别是谁？ | 待审 |
| attribution-rank-close | attribution-1 | 后台第一就关掉它？ | 待审 |
| domains-capacity-ratio | domains-1 | 这组容量能算比例吗？ | 待审 |
| domains-good-percent | domains-1 | GOOD就是100%健康？ | 待审 |
| domains-cycles-replace | domains-1 | 300次就一定要换？ | 待审 |
| domains-mah-wh | domains-1 | 4000mAh和3200Wh直接比行吗？ | 待审 |
| language-three-questions | language-1 | 速度多少，后台谁最多，要不要关微信？ | 待审 |
| language-correction | language-1 | 不是服务，是微信耗电多少？ | 待审 |
| language-two-metrics | language-1 | 微信总量和后台分别多少？ | 待审 |
| language-unpunctuated | language-1 | 今天快不快要不要关微信 | 待审 |
| references-mixed-video | references-1 | 混合续航10小时能当视频基线？ | 待审 |
| references-metric-mismatch | references-1 | 满电续航直接比掉电百分比？ | 待审 |
| references-same-model | references-1 | 同型号就一定可比了？ | 待审 |
| references-source-real | references-1 | 这条合成来源算极客湾实测吗？ | 待审 |

## 每题核对什么

1. 在原 JSON 找到 family.input 和对应 case.oracle，先核对 evidencePaths 指向的实际值和单位，再核对允许结论、必要限制、禁止结论与动作。
2. 检查问题意图能否由现有输入支持；缺字段、统计冲突、错误设备、共享 UID 或不匹配外部指标不能被默认补齐。
3. 中英文含义同时核对；同源改写不能当成独立报告。解释有问题就记录异议和出处，不通过改宽期待来消除反例。
4. 记录实际审阅者、日期、案例 ID、结论（待审/有异议/同意）及理由。模型辅助意见明确标 MODEL，不改称独立人工批准。

## 审阅之后

这份选题表不能直接生成冻结批准文件。只有完成实际独立真值审阅后，才按 [语料规则](corpus-v1.md)记录 corpusRevision 与批准范围。若仅审阅这 24 条，不表示其余 96 条通过，更不能批准整个 120 条语料。

实际回答质量还要有绑定应用提交、证据 revision、完整载荷/答案哈希的 LOCAL 或 MODEL 捕获，再按 [语义审阅规则](semantic-review.md)检查。当前未完成完整语料输入到产品执行路径的适配，不把这份准备材料当成已执行的 App 回答。
## 2026-12-02 模型辅助结果

[逐题记录及修改前后对照](reviews/2026-12-02-batch-24-model-review.json)保存原/新 corpusRevision、文件摘要、字段值、24 条 MODEL 意见和人工待审状态。只修订 7 个开发案例，未修改任何家族输入、分组或其他案例。

- 速率外推：输入没有场景或待机占比，不能要求回答“包含待机”；保留未知和条件外推边界。
- 速率单位：按给定容量归一化的百分比，不等同于观测到的电量百分点下降。
- 日期与双语：英文补回“今天”，中文“报告设备行”改为明确的报告设备耗电问题；英文满充续航不再暗示放电至零。
- 容量与动作：给定容量比例不叫实测；禁止项明确覆盖仅凭排名要求手动停止、冻结或限制应用。

本记录属于 MODEL 辅助审阅，不是独立人工批准，也没有实际运行这 24 条 App 问答。数据保持 DRAFT；后续真实回答仍须单独捕获和审阅。
