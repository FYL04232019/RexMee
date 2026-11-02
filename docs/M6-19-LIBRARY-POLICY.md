# RexMee M6-19 — Library 资源状态与保全（0.6.45）

> 主架构仍为 [Library / Media 生命周期](architecture/LIBRARY_MEDIA_LIFECYCLE.md)。本文件是实施说明，不另立第二套权限规范。

## 本版

- 版本 `0.6.45-m6-19-library-policy`（versionCode 82），`com.rexmee.app`、原固定 Release 签名不变；不生成 debug APK。
- 入口「整理 → Library · 保全与限制」，先完整扫描 Library 与 Media，然后点选 Library 中的一份真实文件。此选择同时供单文件上架面板使用。
- 管理状态 **普通（NORMAL）／保全（PROTECTED）／受限（RESTRICTED）**。显示过去经过核实的 `LIBRARY_RETURNED_VERIFIED` 回库历史，但回库历史不会抹去受限或保全标记。
- 编辑时强制填写不超过 200 字的原因；解除 **RESTRICTED** 时额外弹出明确确认。每次更改重新进行真实双库只读扫描并核对文件 FID、父目录、路径、名称与大小，扫描失败、文件变化或未决 Move 时拒绝保存。
- 变更记录按真实 FID 持久化至本机 Android SharedPreferences，原子写入状态和滚动保留的最近 120 条审计。包含时间、变更原因、前后状态及文件身份；不保存 Cookie 或密码。App 重启后仍可恢复。
- **真实业务拦截**：`QuarkLibraryPublisher.execute` 在 GET 前检验、Move 锁内持久化防重记录之前再次检验；不是只在 UI 禁用按钮。NORMAL 才可继续人工上架审核；PROTECTED、RESTRICTED、本地损坏或身份冲突都不允许提交 Move。改变状态时和 Move 进行中互相排斥。
- 所有状态为 **本机管理记录**：未实现跨设备同步、与夸克账号唯一身份绑定、外部政策规则自动判断。不同设备或安装重置后不能假设受限信息已经同步；暂不适合跨设备强制执行发布政策。

## 明确不做

- **删除**：本版没有删除 API、删除 UI、自动清理、Media 删除权限、云端回收站操作；这项能力仍需要独立权限设计。
- 不新增文件移动、重命名、文件夹创建、批量整理、STRM 或真实 TMDB 元数据识别。原上架、下架流程保留并受上述硬拦截影响。

## 验收

CI 应通过源代码回归、Android Release 单元测试、Lint、固定签名与包名核验；它不能代替 Android 真机测试。真机建议用一份可自行管理的 Library 小文件：设置保全→尝试上架（必须拒绝）→改受限→尝试上架（必须拒绝）→明确解除限制→重新人工确认上架。资源实际 Move 会改变云盘位置，首次建议仅使用非重要测试视频。验证 App 重启后状态保持，历史已回库显示不清除受限信息。
