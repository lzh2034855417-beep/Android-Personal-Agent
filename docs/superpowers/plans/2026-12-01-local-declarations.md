# R03 无报告本地口述接入实施计划

> **For agentic workers:** Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 继续已授权的 B03/Q04，让无已附系统报告、无在线模型的路径处理有限充电/场景声明。

**Architecture:** 复用 UserDeclarationParser 和 DiagnosisConversationContext 的会话序列、报告/观察绑定；增加本地 pending/commit，而不创建假报告。共用口述说明和观察作废逻辑。UI 仅将明确声明送到本地回调；普通问题保持现有路由。

**Spec:** PROJECT_PLAN_2026-12-01.md R03、2026-10-12-user-declarations-plan.md 的剩余路径。基线 c337e8d，已有隔离工作区 output-032。

## 约束

不扩大有限解析规则，不解释任意闲聊，不新增云请求或隐式上传。仅 OBSERVATION+YES 作废当前匹配观察；NOW、UNKNOWN、REPORT 不作废。撤回不恢复无效测量。报告/观察替换、清空和取消阻止迟到状态提交。只恢复已有测量失效标记，不持久化声明或从历史聊天推断声明。保持 beta.2-dev / Code9 开发身份，本轮不创建公开 Release。

## 执行

- [x] 写 MainSession 本地路径失败用例，实际确认失败。
- [x] 复用上下文、格式化和提交逻辑，接入无报告 UI 回调。
- [x] 补取消、报告/观察换代、清空及原观察结束的边界测试；补真实 Send 路由用例。
- [x] 定向后全量 JVM/Lint/预览与仪器包构建；独立复核，执行云端界面测试。
- [x] 将真实结果、限制和下一队列写回规划及测试账本，提交开发线。

## 执行结果

源码 44c785e。本地最终全任务 1m57s 成功，935 JVM：931 通过、4 私人原包跳过；两种 Lint 各 0 错误/40 警告；预览与仪器 APK 构建成功。初轮测试夹具未解除 conversationLoading，相关失败不作为行为 RED；修正夹具后禁用入口实际 14 项/8 失败，再恢复实现，全量通过。

独立复核发现 showChat 新参数影响旧尾随 lambda 的编译，已恢复旧参数绑定，完整构建及云端运行验证通过；后续只读复核无新增问题。回调拒绝时保留草稿，未影响附报告/在线路由。

云端 run 46621953283 两项 job 成功；Python46、Node20。Android16 仪器 XML 实际为 108 项/105 通过/3 条条件跳过/0 失败错误；4 项新 Send 用例均实际执行通过。未安装实体手机、读取缺失 OEM 原包、请求真实模型或发布新 Releases。
