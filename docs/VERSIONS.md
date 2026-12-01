# 版本与源码导航 / Versions and source

[文档索引](README.md) · [开发与构建](DEVELOPMENT.md) · [所有发布](https://github.com/lzh2034855417-beep/Android-Personal-Agent/releases)

更新：2026-12-01。发布标签对应固定源码，分支会继续变化；复现安装包请使用标签。

## 下载安装包

| 版本 | 状态 | 安装包与说明 | 对应源码 |
| --- | --- | --- | --- |
| 0.3.1 | 当前正式版 | [发布页](https://github.com/lzh2034855417-beep/Android-Personal-Agent/releases/tag/v0.3.1) | [v0.3.1](https://github.com/lzh2034855417-beep/Android-Personal-Agent/tree/v0.3.1) |
| 0.3.2-beta.1 | 预发布测试版 | [发布页](https://github.com/lzh2034855417-beep/Android-Personal-Agent/releases/tag/v0.3.2-beta.1) | [v0.3.2-beta.1](https://github.com/lzh2034855417-beep/Android-Personal-Agent/tree/v0.3.2-beta.1) |

下载 Assets 中的 APK；`Source code` 是源码压缩包。测试版包含：

- `APA-v0.3.2-beta.1-release.apk`：包名 `com.aegis.apa`，versionCode 8。已核对与 0.3.1 的包名和签名相同；实际覆盖升级与数据保留仍待验证。
- `APA-v0.3.2-beta.1-debug.apk`：包名 `com.aegis.apa.preview`，可与正式应用并存，数据独立。
- `SHA256SUMS.txt` 与 `candidate.json`：文件校验和构建验证快照。快照的 `published=false` 是 2026-11-30 构建时状态；测试版已于 2026-12-01 公开发布。

测试版已通过本地构建和离线检查；实机、真实模型和部分私人原报告回归仍待验证。具体范围见[发布说明](https://github.com/lzh2034855417-beep/Android-Personal-Agent/releases/tag/v0.3.2-beta.1)与[构建快照](https://github.com/lzh2034855417-beep/Android-Personal-Agent/blob/v0.3.2-beta.1/docs/releases/0.3.2-beta.1-validation.json)。不能由单份样本或离线检查推断全品牌兼容。

## 查找代码与开发记录

| 入口 | 用途 |
| --- | --- |
| `main` | 0.3.1 正式版源码基线及后续修复、使用指南和仓库维护；尚不包含完整 0.3.2 开发线 |
| [codex/apa-0.3.2-output](https://github.com/lzh2034855417-beep/Android-Personal-Agent/tree/codex/apa-0.3.2-output) | 0.3.2 开发代码与评测记录，继续开发时先核对当前提交 |
| [0.3.2 工作计划](https://github.com/lzh2034855417-beep/Android-Personal-Agent/blob/v0.3.2-beta.1/docs/PLAN_0.3.2_OUTPUT.md) | 按测试版标签固定的阶段范围与待办，不代表全部已完成 |
| [长期项目计划](https://github.com/lzh2034855417-beep/Android-Personal-Agent/blob/v0.3.2-beta.1/docs/PROJECT_PLAN_2026-10-18.md) | 后续里程碑、验收边界和暂缓项 |

`main` 的使用指南主要面向正式版；测试版的具体行为以其标签与发布说明为准。旧开发分支可能与 `main` 分叉，不能仅因名字旧就删除或合并；历史版本优先通过 Releases 和标签访问。

English: 0.3.1 remains stable; 0.3.2-beta.1 is a separate pre-release. Build from the matching tag, not the default branch. The beta release APK shares the stable app identity, while the preview APK has separate data. Device acceptance, data retention and some private original-report regressions remain pending.
