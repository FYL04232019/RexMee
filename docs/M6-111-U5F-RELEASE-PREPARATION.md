# RexMee 0.7.57 — M6-111 / U5f 已签名包与发布目录衔接

前置：用户已确认 0.7.56 实机通过。本版基于 U5e，完成不依赖正式私钥的目录准备部分；正式插件签名托管尚未核实，不能称为官方自动发布全部完成。

## 实现

`RexMee/tools/prepare-extension-release.py` 接收已签名的同发布者升级包，以及独立审核记录中的包 SHA-256、旧目录 SHA-256 和当前 feed sequence。工具重新验证旧包与新包的 P-256 签名、完整清单与载荷，要求身份相同、版本递增，检查仓库三份目录一致及所有当前分发包与目录匹配。

复用既有 `build-u4a-catalog.py` 和 `build-u4c-online-feed.py`，生成一个供审核的 ZIP 变更包：新插件、同步后的仓库/APK/JVM 三份目录、递增一次的 feed sequence、旧包历史副本，以及带基线/新文件哈希的 `release-review.json`。输出必须位于仓库外，不覆盖已有输出；失败不修改源码或生产插件。完整包重新验签，不信任 U5e 报告或 ZIP 自报身份作为授权。

报告明确为 `PREPARED_NOT_PUBLISHED`。它不是目录签名、公开发布或实机通过证明。输出不得直接盲目解压到主线：先对比报告中的 baseFiles 与 absentBaseFiles，审核 files 中的变更及能力/权限变化，再纳入普通 PR。源文件在审核后发生变化须重新准备。

## 使用

在发布方持有已经签名的候选包时执行，不需要私钥：

```sh
python3 RexMee/tools/prepare-extension-release.py --repo /reviewed/checkout --package /staging/TMDB.rxp --expected-package-sha256 REVIEWED_PACKAGE_SHA256 --expected-catalog-sha256 REVIEWED_CATALOG_SHA256 --expected-sequence REVIEWED_SEQUENCE --output /staging/release.zip
```

现有原始归档锁明确保护的当前 WasmDemo/StreamIntelligence 不通过此工具替换，须先独立审核历史归档迁移；不删除原校验、不冒充密钥连续性。正式工作流、原 APK 证书、插件协议和线上插件字节不变。

## 验证与剩余工作

- Python 实际临时 P-256 签名测试覆盖三份目录与 feed 生成、旧版本归档、错误基线/序号/哈希、错误发布者、同版本、篡改签名载荷、历史冲突、不可变归档、序号耗尽与输出不覆盖。
- 既有 `PublisherSigningU5dTest` 调用上述测试和真实命令行准备器，并将 ZIP 内的升级包交给生产 Android Inspector/Store 实际安装、启用、升级和回退。沿用现有 JVM CI，无新增工作流。
- 需要完整 PR CI 和原签名 Release，实机验收独立进行。本版没有新的 App 操作入口；覆盖安装验证既有插件、夸克、元数据和配置保持正常。
- 未完成：正式插件私钥托管/恢复、真实正式插件升级内容、生产目录签署与匿名发布、App 从正式在线目录发现新插件并实机升级回退。临时测试密钥和候选 ZIP 不进入正式分发。

App 版本 0.7.57 / code 194。U5 仍未整体完成。
