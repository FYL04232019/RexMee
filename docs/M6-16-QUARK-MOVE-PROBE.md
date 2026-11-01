# M6-16 — Quark 原生文件移动安全实验（0.6.42）

- **版本**：`0.6.42-m6-16-quark-move-probe`，versionCode 79；沿用 RexMee 固定 Release 签名与不变包名。
- **主架构**：[`LIBRARY_MEDIA_LIFECYCLE.md`](architecture/LIBRARY_MEDIA_LIFECYCLE.md)，不能把实验性移动当作已支持正式上架或下架。
- **外部资料（非官方网页接口，需实机验证）**：https://github.com/zhaocongqi/clouddrive-auto-save/blob/main/docs/quark_apis.md 和 https://github.com/imeiming/quark-drive/blob/main/scripts/quark_cli.py 。共同描述 `POST https://drive-pc.quark.cn/1/clouddrive/file/move` 与 `action_type:1, to_pdir_fid, filelist, exclude_fids`。网页接口存在随时变更可能，不代表官方授权第三方 API。

## 安全边界

只允许用户自行在现有夸克盘手工创建的两个**隔离测试目录**：

- `/Library/RexMee-Move-Test`
- `/Media/RexMee-Move-Test`

只允许移动其目录**直接包含**的、名字以 `RexMee-move-test-` 开头、扩展名为 `.txt` 且不大于 1 MiB 的普通测试文件。不会移动目录、电影、剧集或其它资源。两个目标路径均由完整读取根目录、Library/Media 以及两侧测试目录取得真实网盘 ID，不由用户输入 URL 或自由指定目标。目录不存在、重名、分页不全、文件同名或 ID 冲突则阻止 POST。不创建测试目录。

测试界面位于「整理」页，先检查测试目录，选择 Library→Media 或 Media→Library，选择合规文件后由用户再次**明确确认**才能进行一次真实 Move。提交前重新验证资源 ID 与来源／目标情况；代码不含移动重试、复制代替移动、删除、重命名或目录创建。

移动前持久化待核实记录（只含 ID、文件名、方向、时间，不记录 Cookie）；请求返回不明、失败、断网或崩溃时保留锁。仅在重新完整读取两侧测试目录，确认**来源消失、目标出现同一个文件 ID 且没有同名冲突**之后，报告“已核实”并解除锁。不能验证时只能点击「核实上次移动」（GET-only），不得继续提交第二次 Move。测试若长期未解除，不自动绕过锁定或删除文件。

## 明确非验收项

- 本次 CI **只能验证测试、编译、签名**。没有真实账户、完整网页接口回执与文件变化证据之前，**不能声称原生移动行为已经实机 PASS**。
- 由于依赖网页非公开 API，移动后文件 ID 是否保持仍未证明；如果 ID 改变，实验会进入保守“未核实”，不伪造成功。
- 0.6.42 尚无正式资源上架／下架、自动整理、批量迁移、Media 删除权限或播放器发布。
- 两侧测试文件夹属于用户明确创建的独立测试空间；不要使用已有的正式 Media 资源。后续实机验证需记录响应状态、最终文件 ID、来源／目标存在性以及未生成副本的观察结果，不记录登录 Cookie。

## 用户实机验收回报（2026-11-01）

用户在 0.6.42 测试指导之后明确反馈「测试通过」。因此将 **M6-16 隔离测试 Move 流程**登记为 **USER-REPORTED PASS**。GitHub Actions 的 CI PASS 是独立的构建与签名证据。

证据边界：当前会话没有收到移动前后目录清单、两个文件 ID 的回读、API 回执或逐步骤日志，因此不能把本回报扩展为“Move API 已在所有文件类型、正式媒体库和批量场景验证”，也不能独立断言已分别观察正向与反向每一步日志。原有测试限制与不自动删除、未知结果不重试等规则不变。

后续 0.6.43 建议：将经过验证的隔离实验与正式上架机制分开；首先设计可审核的 Library → Media 单资源上架流程，严格核实父目录、文件身份、分类与目标冲突，并将上架发布状态和物理移动确认绑定。不得把用户对 0.6.42 隔离实验的 PASS 当作批量迁移或任意文件操作的授权。
