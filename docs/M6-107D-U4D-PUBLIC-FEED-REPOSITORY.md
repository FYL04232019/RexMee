# RexMee 0.7.50 — M6-107D / U4d 独立公开插件分发仓库

> **状态：候选；跨仓库授权已配置，主线发布 / 新版签名 APK / 实机验收待验证。** 私有仓库 Pages 在 GitHub Free 套餐下不可用，U4c 的 [run 43184864270](https://github.com/FYL04232019/RexMee/actions/runs/43184864270) 于 `actions/deploy-pages@v4` 的 HTTP 404 阻塞；原证书 APK-only 构建 [run 43184864212](https://github.com/FYL04232019/RexMee/actions/runs/43184864212) 已成功。0.7.47 U4a 是用户实机通过基线；后续版本实机验收不能冒充完成。

## 新的固定公开表面

- **私有源码不变：** `FYL04232019/RexMee`（Private）。不公开源码、构建日志、APK 签名密钥、Cookie、云盘数据或用户 Token。
- **专用公开仓库：** `FYL04232019/RexMee-Plugin-Feed`（Public，`main` 已建立并存有签名目录与原始 8 个 `.rxp`）。禁止借用其它现有公开项目。
- **只分发：** `feed/catalog-v1.json`、`feed/catalog-v1.sig`、从原 private 源验证后复制的 8 个 `plugins/{sites,drives,metadata,samples}/PascalCase.rxp`、简短 `index.html`（以及可选的初始 `README.md`）。不发布 Android 源码或私有 APK。
- **客户端的唯一根路径：** `https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/`。直接访问公开仓库的 raw HTTPS；不要求 GitHub Pages、私人仓库读取凭证、账户升级或手机 GitHub 登录。
- `catalog.origin` 仍为 `FYL04232019/RexMee`，表示签名目录的官方源码来源，而不是公共分发仓库地址；改变 CDN 不得改变插件原始发行身份。

## 加密与权限边界

1. 原固定 RexMee APK 证书 SHA-256：`B1:48:43:35:DF:90:2D:83:AB:84:F1:87:97:98:E8:2F:9F:BE:9B:3F:B7:F7:5B:0B:B5:2D:CC:1F:92:08:AE:7B`。APK 仅信任自己 `PackageManager` 的原证书 public key；`SHA256withRSA` / `SHA256withECDSA` 验签真实的 `feed/catalog-v1.json` 原始字节和 detached signature；绝不从公开 repo 接受新信任根。
2. `sequence` 正整数单调，已验签最大值与 SHA-256 本地钉住；更旧 sequence、同 sequence 换内容、恶意路径或任意外部 HTTPS 域名均拒绝。公共 raw 上的 `main` 可以移动，但**移动并不赋予安装授权**。
3. 所有插件安装仍使用现有 SHA-256、原独立 P-256 发布者身份、声明能力和 Store `previewInstall/install`。下载失败不会静默安装不同版本；保留缓存复验、内置离线目录、用户安装确认、启停、回退。原 `.rxp` 包不改字节。
4. `OnlinePluginFeedHttpsTransport` 仅放行上述单个 raw HTTPS 前缀，以及 `feed/catalog-v1.(json|sig)` 与有限 `plugins/(sites|drives|metadata|samples)/*.rxp`；拒绝重定向、query、userinfo、port、目录穿越和任意其他文件。

## 构建和跨仓库发布

- 私有主线保护环境只读取原有 APK PKCS12 签名 Secrets；`RexMee/tools/RexMeePluginFeedSigner.java` 先验证固定证书指纹，再生成 detached signature；在仓库中从不提交密钥。APK-only `build.yml` Release 与插件公开分发是两个独立流程。
- `.github/workflows/m6-107d-u4d-publish-public-feed.yml`：先运行纯目录/8 原包验证；只在 private 源 `main` 的 `push` 或显式 `workflow_dispatch` 后运行签名发布。检查目标确实是指定 `Public` 仓库，且 default branch 为 `main`，拒绝公开库中不在白名单里的未知文件，拒绝 sequence 回退/同序列换内容。
- GitHub 官方自带 `GITHUB_TOKEN` 仅对所在仓库有效，**不能写入另一个 repo**。自动发布需要仅授予 `FYL04232019/RexMee-Plugin-Feed` **Contents: Read and write** 权限的短范围凭据，在 `RexMee` 的 Actions Secrets 中命名 `REXMEE_FEED_PUBLISH_TOKEN`。不得复用 APK 签名密钥或宽范围全账号 Token；无需用户取得 APK 签名私钥。
- 2026-11-12 经所有者亲自批准，云端浏览器已创建仅限 `RexMee-Plugin-Feed` 的 Fine-grained Token，权限为 `Contents: Read and write` 及 GitHub 必需的 `Metadata: Read-only`，有效期至 2026-12-12；已安全写入私有 `RexMee` 的仓库 Actions Secret `REXMEE_FEED_PUBLISH_TOKEN`。Token 值不写入文档、代码或输出；APK 签名 Secrets 不变。
- 每次运行均执行受认证的 `git push`，包括公开文件字节完全相同的情况；不再以匿名 clone 和无变更分支替代跨仓库写权限验证。内容相同时不制造空提交或修改插件版本。
- 公开文件 Git push 后必须从 `raw.githubusercontent.com` 匿名获取 JSON、sig 和至少一个原 `.rxp`，字节等同已签署输出；raw CDN 可能有延迟，工作流会多次验证。不同响应版本混合时应 fail closed，不变更安装状态。
- 公开 feed 目录发生实际变化需递增 `plugins/feed-channel.json` 的 `sequence`；相同内容可保持相同 sequence。新发行插件仍保持原发行者身份及独立签名。

## 当前已完成的授权与剩余验证

1. **已完成：** Public `RexMee-Plugin-Feed/main` 已建立；**原 RexMee 维持 Private**。
2. **已完成：** 所有者已批准上述最小范围 Token，私有源仓库已显示 `REXMEE_FEED_PUBLISH_TOKEN` 保存成功。到期前需要续期或替换 Secret，不得公开凭据。
3. **待验证：** U4d 最新 PR CI 通过后合并到私有 main，运行公开 feed 发布与原证书 APK 构建；取得真实匿名 HTTPS 字节一致证据及 APK 验签结果后，再交付用户做 Android 实机与后续目录增量检查。

## 不可提前宣称的验收

- PR CI：全部历史 Python、U4c/U4d 检查、JVM、Android Lint、Release assemble PASS。
- 主线 `0.7.50` 原固定证书签名、`apksigner`、APK-only Release 以及分发仓库公开发布流程均 PASS。
- 公开 JSON、sig、原签名包真正匿名 HTTPS GET 匹配；设备端原证书公钥验签及插件安装端到端通过。
- 由用户在安卓实机完成网络断开/恢复、插件版本变化发现、相同版本身份、站点/网盘/TMDB/媒体/Wasm 的原有业务验收。

**任何未完成环节仍为 BLOCK；不是 U4 DONE。**
