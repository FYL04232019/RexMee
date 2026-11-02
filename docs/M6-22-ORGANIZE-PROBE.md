# RexMee M6-22 — 真实整理接口的隔离验证（0.6.48）

> 主架构沿用 [Library / Media 生命周期](architecture/LIBRARY_MEDIA_LIFECYCLE.md)，不另建资源权限规范。

## 本版的具体能力

- 复用 Library 文件的 TMDB 人工绑定，生成标准电影文件夹与文件名预览；保留原始 release／画质／编码／音轨等文件名后缀，不凭空制造媒体技术元数据。人工选择已有 Media 分类父目录后，优先使用 TMDB 英文原名或从原文件名核对的英文标题；无可靠英文名称时拒绝建议新建 Media 目录。结合已扫描的真实目录 ID，提示需不需要 Rename／Create Folder、目标目录是否存在以及同名冲突。
- **生产文件的命名和目录规划仅是只读预览，绝不以此触发 Rename、Create Folder 或自动 Move**。只有原有的独立人工上架按钮可触发既有真实 Move，且保持原有完整核验。
- 新增实验面板，用户需手工先建立 `/Library/RexMee-Organize-Test`；只准在其下创建固定子目录 `RexMee-Organize-Probe`，或对唯一的 `RexMee-organize-test-original.txt` ↔ `RexMee-organize-test-renamed.txt` 进行重命名。测试文件必须为不大于 1 MiB 的普通文件。
- 使用非官方夸克 PC 网页接口 `POST /1/clouddrive/file`（Create Folder）及 `POST /1/clouddrive/file/rename`（Rename）。在发 POST 前分别做只读位置和冲突核验，要求人工二次确认，并同步写入持久防重记录。每种动作只发一次 POST，不盲目重试。
- POST 后重新通过真实 GET 核验：新建目录要有唯一的新目录 FID；重命名必须同一文件 FID／大小、旧名称消失且新名称唯一。未知状态保留跨重启防重锁，提供 GET-only 核实按钮。
- 与原 Move 实验、正式上架、下架回库及 Library 状态写入互斥；无删除、复制、批量整理、自动发布或播放器输出。
- `0.6.48-m6-22-organize-probe`（versionCode 85），固定 `com.rexmee.app`、应用名 RexMee、固定 Release 签名和 CI 门禁；不输出 Debug APK。

## 严格限制及下一阶段依赖

Create Folder／Rename 的接口约定来自第三方公开实现，**尚未由 RexMee 在用户真实夸克账号上验收**。因此暂不能开放生产资源实际 Rename／Create Folder，也不能声称已完成「整理后上架」闭环。这个版本的意义是隔离验证新增写入接口和文件 ID 保持规则；验证成功后才能设计生产级的单资源整理事务、失败恢复和上架联动。

## 真机测试

1. 手工在夸克网盘的 Library 内创建 `RexMee-Organize-Test`；测试父目录下可选地上传一个小于 1 MiB 的 `RexMee-organize-test-original.txt`。
2. 在 App「整理 → Create Folder / Rename · 隔离测试」点击检查，确认只能看到上述测试环境，不能选择任意生产文件。
3. 点击创建测试子目录，二次确认后检查真的生成 `RexMee-Organize-Probe`，第二次检查不应允许重复新建。
4. 点击重命名测试文件，确认文件名切换为 `RexMee-organize-test-renamed.txt` 且 FID／大小未变；再检查后允许一次反向更名。
5. 断网／异常响应时应显示待核实状态，重启后只能点击「只读核实」，不得再发相同 POST，也不得绕过锁进行 Move。
6. 选择正常 Library 电影并绑定 TMDB，选择现有 Media 父目录，核对完整整理预览、同名冲突和是否需要建目录；实际网盘电影文件不应变化。
7. 校验原有扫描／人工上架／下架及保全受限行为没有被破坏。CI 通过不等于真机通过。
