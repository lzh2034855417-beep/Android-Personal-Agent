# 免 Key 首用验收

2026-12-01 补充：开发线已执行 Android16 模拟器首用/报告路由回归，并新增无已附报告的有限本地口述，见[范围与实际结果](LOCAL_DECLARATIONS_ACCEPTANCE.md)。下方保留 10/29 的工程记录；模拟器执行不能替代普通用户或实体手机验收。

更新：2026-10-29。对应长期计划 B01；代码和测试准备不是普通用户已完成首用的证据。

## 当前行为与验收入口

| 场景 | 当前预期 | 验证依据与剩余边界 |
| --- | --- | --- |
| 无模型、无报告，首次发问 | 给出“选择报告→Level 0（基础快照）”本地入口；速度问题先做观察；不把云设置写成必需 | 双语 JVM 文案反例通过；Compose 路由用例已补，设备执行待验 |
| 无模型，已选 Level 0 | 调用本地快照分析，不调用在线服务；L0 不要求 Root | Compose 用例已补；只验证回调路由，实际采集与解释质量仍待验 |
| 无模型，已选系统报告、未选能力等级 | 调用附报告本地路径，保留附件，不要求配置模型 | Compose 用例已补；空构造快照仅作路由夹具，不是原报告解析或硬件事实成绩 |
| 单点快照询问耗电速度 | 说明需完成未充电观察，不能把单点读数写成速率 | 既有 preflight 逻辑保留；首用真人理解、操作和手机恢复仍待验 |
| 不附报告的自由闲聊 | 说明它是可选云功能，不宣称本地有通用语言模型 | 本轮只修引导，不改聊天或附件发送路由 |

仪器用例位于 `AgentChatHeaderLayoutTest`，新增方法：

- `noKeyFirstQuestionOffersTheExistingLocalEntryWithoutOpeningSettings`
- `noKeySelectedBasicSnapshotRoutesLocallyWithoutRoot`
- `noKeyImportedReportRoutesLocallyWithoutCapabilitySelection`

方法使用空 ApiSession 及惰性回调，不访问保存的聊天、密钥或真实模型。选择设备并获准运行后，可用现有 connectedDebugAndroidTest 指定这三个方法；不要把 assembleDebugAndroidTest 的编译成功当成设备运行。

## 仍需真实验收

固定候选 APK 哈希，确认无 Key／Root／Shizuku 的条件，分别记录：是否找到本地入口、是否理解基础快照的限制、是否能完成观察或导入、退到后台再回来后附件是否一致。记录来自测试者还是工具，保留问题原话。已有四台手机测试历史继续保留，不写成“从未测试”，也不替新候选背书。

本日移动设备工具返回无本地设备；未运行仪器、安装、启用远程设备或云模型。私人原包复测单独记录，不作为首用界面成绩。
