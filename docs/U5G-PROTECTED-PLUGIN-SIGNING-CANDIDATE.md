# U5g 正式插件签名入口候选

状态：下一版开发候选，尚未配置或使用生产插件私钥，尚未发布正式插件更新。APK 仍为 0.7.57；在实际发布条件落实前不为此准备阶段单独递增 APK 版本。

## 具体变更

复用 `.github/workflows/m6-107d-u4d-publish-public-feed.yml`，保留原来的 publish-feed 默认行为。在已有 validate-public-files job 中增加 prepare-plugin 手动模式，不新增工作流或 job。只有 workflow_dispatch 且 ref 为 main 且 mode 为 prepare-plugin 时，才能执行独立插件凭据签名步骤。PR 和普通 push 不进入签名步骤；prepare-plugin 模式不会运行公开 feed publisher。

`run-protected-plugin-release.py` 消费主线审核后的请求：

```json
{
  "schemaVersion": 1,
  "pluginId": "org.rexmee.tmdb",
  "sourcePath": "RexMee/publisher-inputs/TMDB/1.2.0/unsigned.zip",
  "sourceSha256": "REVIEWED_UNSIGNED_ZIP_SHA256",
  "catalogSha256": "REVIEWED_CURRENT_CATALOG_SHA256",
  "sequence": 1
}
```

示例仅说明格式，不能直接执行；实际 sequence、版本、哈希和插件内容必须来自审核后的真实输入。请求位于 `RexMee/publisher-requests/TMDB.json`，手动执行另传请求原始字节 SHA-256。请求与源码均不含私钥或口令。

入口先在无凭据步骤校验请求、路径、输入哈希、目录和序号。签名步骤再将已有独立 P-256 PEM 密钥仅写入 runner 临时 0700 目录/0600 文件，用 U5e 校验原发布者并签署，接 U5f 生成发布变更包；退出后清理临时密钥。异常只报告类别，不打印底层输入或 OpenSSL 错误。

唯一上传物是指定的 release.zip 和公开摘要 release-result.json，保留 7 天。不上传 unsigned.zip、请求目录、私钥或口令。产物仍为 PREPARED_NOT_PUBLISHED，必须审核后通过正常 PR 更新插件、目录和发布序号，才由原发布流程签署目录并发布。没有自动写仓库的额外权限。

## 需要落实的配置与身份条件

| 配置 | 用途 | 当前状态 |
|---|---|---|
| REXMEE_PLUGIN_PUBLISHER_KEY_BASE64 | 已有插件发布者的独立 P-256 PEM，Base64 编码存放于仓库 Actions Secret | 未确认存在，未写入 |
| REXMEE_PLUGIN_KEY_PASSPHRASE | 加密 PEM 的口令，独立 Actions Secret；未加密 PEM 可为空 | 未确认存在，未写入 |
| 真实 unsigned.zip 与发布请求 | 审核后的同身份新版本与精确基线 | 未创建正式插件升级请求 |

必须由发布方通过受保护渠道配置；不把私钥或口令发到聊天，不提交源码，不使用 APK 签名私钥替代。当前 GitHub 连接不支持 Secrets 管理，浏览器此前登录请求已取消，本候选不会再次尝试登录或自行设置凭据。

该入口只处理原密钥仍可用的同身份升级。WasmDemo/StreamIntelligence 的历史临时密钥不可用；TMDB 仅有离线加密备份要求，未证明备份存在。不能把本入口误称为密钥恢复；新密钥与新身份必须使用另行审核的恢复迁移，不能静默换钥。

## 测试与发布条件

沿用现有 JVM 入口调用 Python 真实临时签名测试：含加密 PEM 解密签名、目录变更包产出、无私钥输出、缺失/错误密钥、请求哈希变化和输入变化拒绝；现有 U5f 签名、目录、升级回退测试继续运行。CI policy selftest 覆盖手动主线限制被移除和准备模式误发布的失败案例。

预期本 PR：1 次完整 Android 验证 + 1 次轻量 feed 校验；不在 PR 使用生产凭据。正常 publish-feed 路径和现有 APK 签名保持不变。将来真实 prepare-plugin 执行使用已有轻量 job，不运行 Android 构建；实际时长需记录。

本候选尚不应合并并宣称下一版交付：含工具路径的合并会按现有策略触发 APK Release。待正式密钥可用性/恢复方案明确、真实目标插件和升级内容确定后，完成下一版整体变更，才按完整 CI、原签名构建及实机验收交付。当前候选测试通过不能代替生产签名或在线更新验收。
