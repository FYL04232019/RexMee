# RexMee 0.7.49 — M6-107C / U4c 在线签名目录与实时版本发现

> 当前状态：开发候选。CI、正式原证书签名、匿名公开站点读取、设备实机均尚未验收；不能将其写成已上线的在线更新。
>
> 设备基线：0.7.47 U4a 用户已通过；0.7.48 U4b 自动化与原证书发布已通过，尚无用户实机确认。0.7.49 versionCode 186。

## 目标与源边界

RexMee 原始代码仓库 FYL04232019/RexMee 是 private。不能假设 raw.githubusercontent.com 对任何用户开放，不能把联网下载到的 JSON 当成安装授权，不能要求用户持有 GitHub token 或私人签名密钥。不能复用另一项目的公开仓库来偷偷分发 RexMee 包。

本版建立独立公开只读发布表面（目标位置为 https://fyl04232019.github.io/RexMee/ ，**地址是否实际可用必须另行验证**）：只公开 feed/catalog-v1.json、feed/catalog-v1.sig、原有八个 plugins/{sites,drives,metadata,samples}/PascalCase.rxp，和一个最小 index.html。源码、签名密钥、Token、私有构建物不公开。GitHub Pages 对私有源仓库的可用性取决于账号计划及 Pages 项目配置，不能把源码完成或 Pages workflow success 直接等同于公开可访问。

## 信任模型

1. 当前原始 APK 固定证书指纹 B1:48:43:35:DF:90:2D:83:AB:84:F1:87:97:98:E8:2F:9F:BE:9B:3F:B7:F7:5B:0B:B5:2D:CC:1F:92:08:AE:7B。App 在设备端从已安装 APK 的 PackageManager signingInfo 提取当前证书，重新 SHA-256 验证匹配，使用该证书的 public key 作为**官方目录授权信任根**；从不从网络接受可信根或公钥的自我声明。
2. CI 在有原始 APK 专用密钥的 protected main workflow 内读取同一个已有 PKCS12，并验证指纹之后，使用 SHA256withRSA 或 SHA256withECDSA 对 canonical JSON 原始字节生成独立 detached signature。私钥不提交源码、不进入 APK、公开 Pages 或 Actions 文本日志。**这不是对插件自身扩展发布者身份的替代**：所有扩展包仍需原 Store 的独立 P-256 签名、能力和身份检查。
3. 官方 JSON envelope：schemaVersion=1、channel=rexmee-plugin-feed-v1、sequence(正整数)、catalog(当前经真实 ZIP manifest/hash 构建的 catalog-v1.json)。签名覆盖整个 envelope 字节，包含所有插件 sha256、版本、权限、发布者指纹和路径。
4. 索引最多 96 KiB，原插件大小受记录的 size 限制，所有 HTTPS 仅读域名 fyl04232019.github.io 的 /RexMee/feed/* 和 /RexMee/plugins/* 白名单路径；不允许 30x 跨域重定向、用户信息、额外端口、query 参数、路径穿越或自定义下载源。
5. 受信 sequence 单调递增；App 保留最高已验签 sequence 与相应 SHA256，拒绝较小 sequence 以及相同 sequence 不同内容。离线可复核原已验签缓存，不能把离线缓存说成新获取的最新版。
6. 新在线版本必须按在线索引下载且与其 hash 完全一致，再由原 U2 安装器验证；下载失败不能悄悄改装 APK 较旧版本。只有当在线索引所列字节**恰好也是当前 APK 内同一签名包**时才允许离线回退。既有本地 SAF 安装、插件回退、启停、Cookie、TMDB Token、云端数据保持不变。

## 开发与发布

- Python 构建器 RexMee/tests/build-u4c-online-feed.py，受 plugins/feed-channel.json 控制 sequence，读取 plugins/catalog-v1.json，逐包检查大小和 SHA256，只复制目录里的原有发布文件。初始 sequence=1。
- Java signer RexMee/tools/RexMeePluginFeedSigner.java 只调用 GitHub Actions 现有保护密钥。任何证书指纹不匹配直接中止。
- .github/workflows/m6-107c-u4c-publish-feed.yml 先做纯目录校验，再在主线独立 job 使用 Pages artifact 上传并部署**公开只读**站点。部署需 GitHub Pages 已启用，且账户允许 private repository 的 Pages；不修改 RexMee 源码仓库可见性。
- Android TrustedOnlinePluginFeed、InstalledRexMeeCatalogTrust、VerifiedOnlineCatalogCache、VerifiedOnlineCatalogInstaller 以及 MainActivity 原插件目录/更新/确认操作。这些都不引入云盘写入权限，不修改用户行为或云端覆盖策略。
- JVM 测试覆盖 EC/RSA 目录验签、错误签名、签名后篡改、旧 sequence/同序列变更、在线新版本对 APK 旧版的升级识别、真实 P-256 媒体插件原安装器校验、恶意 URL 拒绝及零安装前副作用。
- 原插件目录仍可以在没有公共域名的情况下直接使用，联网失败时清楚说明当前显示已验证的内置或缓存目录。

## 必需验收，不能替代

- GitHub PR/全部历史 Python + U4c JVM + Lint + Release compile PASS。
- 固定原证书 apksigner 验证、APK-only Release PASS。
- Pages 工作流部署成功且公开站点**不需要 GitHub 登录**，可以匿名从真正的 Android HTTPS 环境读取 feed/catalog-v1.json、feed/catalog-v1.sig 和至少一个 .rxp，且使用原证书公钥对真实内容验签并安装；新版本目录更新可以经 sequence 增量发现。
- 实机覆盖 0.7.48 或已验收基线直接安装 0.7.49，验证更新检查、目录内的官方包安装、网络断开/恢复、同版本身份核对、发布者变更不被静默接受及原有站点/网盘/元数据/媒体/Wasm 正常。

**如果公开 Pages 站点无法在现有 GitHub 权限下启用，则发布流程与实机均应明确 BLOCK；不能用本地模拟的 HTTP 或内置目录成功代替真正 U4c 公开在线验收。** U4 整体不能在此情况下宣布 DONE。
