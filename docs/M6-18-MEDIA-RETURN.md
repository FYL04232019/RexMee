# RexMee M6-18 · Media 下架回库（0.6.44）

本阶段沿用 [Library / Media 生命周期唯一架构文件](architecture/LIBRARY_MEDIA_LIFECYCLE.md)。

**目标**：只允许 RexMee 本机有已确认发布记录的单个 Media 视频，经过明确选择和人工确认后真正 `Move` 回既有 Library 目录。0.6.43 正式视频上架尚无用户实机验收结果；本阶段 **CI PASS 不等于夸克账号实测 PASS**。

## 操作

1. 「整理」→「扫描 Library / Media」，两库完整扫描才显示可下架项。
2. 「下架回库」仅列出本机状态 `MEDIA_PUBLISHED_VERIFIED` 且在 Media 实际存在、文件 ID／路径吻合的记录。普通 Media 文件不被自动视为本机发布的对象。
3. 选择一个视频，手动选择真实现有 Library 目录（可选 /Library 根，或者已存在子目录），填写下架原因并确认。由于旧版未记录原 Library 全部信息，**不猜测原目录**。
4. 操作之前完整回读来源和目标祖先目录及分页，检查 FID、名称和目标冲突。在同一本机事务先写入 `MEDIA_REVOKED_PENDING_RETURN`（立即撤销本机发布资格）以及未决操作，再发一次 `POST /1/clouddrive/file/move`。
5. 只有来源消失且 Library 目标出现**同一 FID** 且无同名冲突，才写入 `LIBRARY_RETURNED_VERIFIED` 审计记录并清除发布／未决项。任何超时、断网、异步状态不明、返回异常均禁止自动再次 POST，可用「核实未决回库（只读）」重新 GET 检查。

**严格不实现**：删除、复制、重命名、创建目录、批量迁移、自动重上架；Library 不交给播放器，Media 没有删除功能。现阶段没有正式播放器和 STRM 索引，不能声称下架使第三方播放器已经缓存的直接访问链接失效。

## 验收

- CI：静态回归、Android Release unit tests、lint、Release APK 固定签名与包名校验。
- 真实夸克端：需要先以单个非重要视频确认 0.6.43 正式上架，再在 0.6.44 选择该文件下架，观察 Media 源消失、Library 目标出现同一 FID，无第二副本。未知结果只读恢复并保留防重锁。避免使用重要视频资源测试。
