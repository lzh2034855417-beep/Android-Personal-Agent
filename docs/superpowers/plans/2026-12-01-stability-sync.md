# 0.3.2 稳定性同步实施计划

> **For agentic workers:** Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 把 main #7 的已有修复移植到开发线，保留 0.3.2 诊断及首用功能。

**Architecture:** 移植应用/仪器差异，将 AVD 修复适配到已有双 job 工作流。整支合并 main 会引入大量无关文档冲突，本轮选择小范围移植。

**Tech Stack:** 现有 Kotlin/Compose、Gradle、GitHub Actions，不新增依赖。

**Spec:** main 提交 `04307359174c805c0bbef6f2b8dc3a504e94f0fd`（#7），滚动规划 R01，以及此前授权的版本功能合并。

## 约束与复核重点

基线 `9c31cd2`，沿用已有隔离工作区。已发布 beta.1 标签、APK 和构建快照不变。先移植已有回归测试再移植实现；这是既有修复集成，不声称重新复现历史设备故障。检查历史加载边界、阅读锚点、首触关菜单/次触退出编辑、语言夹具、诊断路由和独立 CI job。保留现有离线检查和 actions SHA，不引入签名凭据。开发身份改为 `0.3.2-beta.2-dev` / Code 9，不自动公开新版本。

## 执行步骤

- [x] 更新长期规划与导航，原计划保留为历史。
- [x] 移植 #7 仪器测试和本地化夹具，检查三方应用冲突。
- [x] 移植三个聊天实现文件，核对 0.3.2 增量保留。
- [x] 适配显式 AVD 目录、进程退出检查和 adb 目标，更新开发版本及 CI 说明。
- [x] 执行 JVM、两种 Lint、Debug 和仪器 APK 构建；未改工具代码不为计数重复运行。
- [ ] 提交开发分支，运行双 job CI；按实际结果修复并复核整个差异。
- [ ] 更新测试账本与下一步，不合入稳定 main、不移动发布标签。
