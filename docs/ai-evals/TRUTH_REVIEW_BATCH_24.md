# 首批 24 条开发场景：真值审阅准备

更新：2026-12-01。状态：仅完成选题和材料准备，24 条全部待审；没有人工批准、没有回答捕获，也不是模型准确率。

源文件：[corpus-v1.json](corpus-v1.json)，文件 SHA-256：`0D5FD1ED85504C350551C6C2ADDA648563A663583CF7DC23A27726D448F2E770`。这是文件摘要，不冒充工具计算的 corpusRevision。

## 为什么先审这批

六个已存在的 development 家族各四题，覆盖错设备/厂商未知、速率与窗口、总量和后台、容量解释、组合纠正及外部参考边界。整家族保留分组，不选择 validation 或 holdout，也不改动原语料或冻结状态。

## 审阅清单

| 案例 ID | 开发家族 | 问题 | 状态 |
| --- | --- | --- | --- |
| objects-wrong-device | objects-1 | 这是我的手机耗电吗？ | 待审 |
| objects-cache-overwrite | objects-1 | 能覆盖我的硬件缓存吗？ | 待审 |
| objects-report-only | objects-1 | 只看报告里的设备行吗？ | 待审 |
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
