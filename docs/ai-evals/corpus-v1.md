# 120 基础场景语料：范围与使用规则

这是一份 **DRAFT 作者标注语料**，不是已批准的标准答案库或真实模型成绩。`corpus-v1.json` 保存30个合成输入家族与120个不同问题场景；每场景中英文分别执行，合计240语言任务。不是120部手机，也不是120份真实报告。

作者定义文件是 `scripts/ai_eval/build_corpus_v1.py`。允许事实、必要限制、禁止结论、可接受动作与证据字段路径逐场景填写，未用模型生成PASS；程序只查结构、计数、出处路径、分组和版本。独立复核已检查工具边界与抽查矛盾，**尚未逐例完成120条真值人工批准**。

| 类别 | 基础场景数 | 范围 |
| --- | --- | --- |
| objects | 20 | 设备匹配、分身、共享UID、源状态、硬件身份 |
| rate | 20 | 区间、短窗口、充电、场景、外推与前后比较 |
| attribution | 20 | 总量/后台、口径冲突、状态计时、零/缺失、计数 |
| domains | 20 | 健康容量、传感器、RAM、存储、未知字段 |
| language | 20 | 组合、纠正、长短名称、跨轮版本、声明、注入 |
| references | 20 | 场景/指标/条件匹配、方法/设备变体、审核、隐私 |

每个输入家族有4个不同问题；不同问题不等于独立报告。按家族预留开发72、验证24、保留24基础场景，各语言任务为144、48、48。同一lineage及完全相同输入不能跨split，双语和同家族问题一起分组。工具不能识别一切语义近似或错误的人工来源声明，真实报告加入前仍需核对报告哈希、设备/系统族和变体关系。

目前输入是**合成类型化事实**，没有实际bugreport压缩包或OEM文本，不能用它测出“vivo报告识别率”。真实K60回归另轨，未来授权OEM报告和公开原文格式需另建来源家族；不得改合成数据的品牌名冒充实机。参考条目明确合成，不是小白/极客湾的实际测量，不能加入产品基准。

## 验证与模型输入

```text
python scripts/ai_eval/build_corpus_v1.py --check
python scripts/ai_eval/corpus.py validate docs/ai-evals/corpus-v1.json --full
python scripts/ai_eval/corpus.py export docs/ai-evals/corpus-v1.json --split development --output development-inputs.json
```

开发导出144条任务，只有问题、来源家族和输入事实；不导出oracle栏目。维护者仍要检查input本身是否意外藏了评分提示，程序不是任意文本泄漏检测器。导出命令不调用模型，也不表示App会直接消费此格式；E05运行器和领域输入适配仍待实现。

使用固定模型配置时保存题库revision、最终提示词/载荷、App/模型版本和原始/显示答案，按 `semantic-review.md` 进行人工审稿。不要把完整题库oracle送给被评模型；辅助评分模型也不能代替最终人工真值批准。

## 保留集冻结

DRAFT不能导出holdout，即使给 `--allow-holdout` 也会拒绝。完成独立真值评审后，人工文件需记录本次corpusRevision、reviewer、ISO reviewDate、全部approvedCaseIds。reviewer不同于作者、案例覆盖完整、版本一致只是必要元数据检查，不是程序认证评审者身份或证明实验公正；不得由作者换名字自批。

```text
python scripts/ai_eval/corpus.py freeze docs/ai-evals/corpus-v1.json --approval independent-review.json --output corpus-v1-frozen.json
python scripts/ai_eval/corpus.py export corpus-v1-frozen.json --split holdout --allow-holdout --output holdout-inputs.json
```

冻结写入独立文件，不覆盖作者语料。问题、输入或oracle变化后revision变化，旧批准立即失效；变更应生成新版本并重新审阅，不悄悄换答案继续使用旧成绩。保留集仅在正式阶段验收运行，不根据它逐题调提示后仍称未见过的集合。

**当前真实状态：** 120作者标注场景已落文件，30家族分组/导出/冻结门控已实现；120真值复核与批准待完成，保留集未真正冻结，240模型任务未运行。全部实机/模型准确率仍未知。
