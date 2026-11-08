# RexMee M6-92 — 夸克 OSS 上传诊断与未决恢复

基线：0.7.18 M6-91；目标：0.7.19 M6-92，versionCode 156，固定 Release 签名，不生成 Debug 包。

## 当前真机证据
20:24:57 创建 poster.jpg 上传未决记录，64,594 字节；20:24:58 `QuarkScrapeAssetUploader.oss` 收到非 2xx 的 OSS HTTP 响应，旧实现只抛通用 `OSS 未确认文件分片`，未记录响应码或 XML 错误码。因此**无法从已有日志推断一定是签名、网络或域名错误**。电影正片已存在，刮削首项失败后停止，后续 fanart/NFO 未执行；崩溃数为 0。

## 实现变更
1. 捕获并仅记录 OSS HTTP 状态码和 XML 中白名单 `<Code>` 标识（最多读取前 4096 字节）。不记录原始错误体、Signature、Authorization、Cookie、请求完整 URL、上传密钥、AuthInfo 或服务器签名内容；错误码为空时仅写 `unreported`。
2. 若预上传响应提供 `upload_url`，优先从该字段构造可信 HTTPS 上传地址，仅允许与响应 bucket 匹配的 `*.oss-*.aliyuncs.com` 或 `*.pds.quark.cn`，拒绝端口、userinfo、路径、query 或非可信域名；无此字段时保持此前 region fallback。记录域名**类别**，不记录完整地址。
3. 当服务器明确回复非 2xx 时，持久化 `lastFailureKind=oss_http_rejected`、`lastHttpStatus`、`lastOssCode`，继续保留原 pending。绝不自动重新 POST 或重复上传。
4. 除 M6-89 阶段未知的旧记录外，对**至少 10 分钟前**且 `stage=pre_accepted`、对象 FID/path/size 等符合规则的记录提供人工审核入口。预审核和点击确认后各进行两次独立完整云端 GET，核对 Media root FID、电影文件夹 FID、路径和同名冲突，不允许任何 GET 异常、同名或大小写冲突时解除。明确提示 GET 没发现文件不证明请求未发生；用户主动确认后，原 pending 与审计在同一 SharedPreferences 事务中归档/解锁，不触发任何上传。
5. 原 Match/Organize/Naming 机制不变，原用户已经整理好的正片无需重新操作。人工解锁不等于 poster 已上传。下一次人工补全仍需确认，失败则记录新的服务端错误证据。

## 验收
- CI 检查静态安全门禁、Android Release 编译、单元测试、Lint、签名一致性、仅发行 APK。
- 用户真机：旧 `pre_accepted` 记录经冷却和独立 GET 后人工审核，解除后重新扫描，进入已整理作品的「补全刮削资料」审核；若仍 OSS 失败，导出最新 TXT，依据 `oss-http-rejected status/code` 定位协议缺陷。
- 在未取得真机 OSS 服务器错误码或成功的 GET 之前，不能声称海报、背景图和 NFO 云端上传已经修复完成。
