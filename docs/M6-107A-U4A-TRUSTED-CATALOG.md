# RexMee 0.7.47 / M6-107A — U4a 受信插件目录（APK 固定快照）

> 状态：U4 第一阶段候选，CI、原证书 APK Release 和用户实机验收未完成，不得标为 PASS 或 U4 整体 DONE。
>
> 已验收基线：0.7.46 / versionCode 183，U3 用户确认通过。

## 目标与范围

在不改变既有 .rxp、已安装插件 ID、原 App 签名和云端业务规则的前提下，让用户直接在 App 中浏览仓库官方目录并验证、安装或更新。仍保留本地导入与原 Store 的启停、回退、卸载，不把任何插件放进 APK Release 附件。正式发布位置始终是 plugins/sites、plugins/drives、plugins/metadata、plugins/samples，固定 PascalCase.rxp 文件名。

## 认证的仓库快照

- 新增 plugins/catalog-v1.json；它由实际 8 个仓库发布 .rxp 的原始字节生成，记录 category、原 ID、原名称、三段版本、Host API、声明能力与权限、文件相对路径、确切文件大小、SHA-256，以及扩展类发布者公钥指纹。
- 目录字节原封不动打包入 RexMee 原签名 APK 的 assets/plugin_catalog/catalog-v1.json。JVM 测试另有完全一致的 resources 快照。CI 不接受索引与仓库实际发布文件或 APK 内索引不一致。
- 八项分别为 FilmyHub、HMXZ、Quark、TMDB、MediaIntelligence、MediaIntelligenceDemo、StreamIntelligence、WasmDemo。四个 samples 显示为示例，不冒充生产发布者。
- 当前下载来源固定至本次受信快照内容所属的不可变 GitHub commit：2c2b04e094ea0384e72906d95bd5ff6c3e277b5c，官方地址仅在 raw.githubusercontent.com/FYL04232019/RexMee 之下，由合法相对路径组成，不从插件清单读取任意网络下载 URL。

## 校验与原子安装

- TrustedPluginCatalog 只从由 App 原证书保护的 APK 内置 index 读取信任声明，拒绝任意 origin、类别错配、非法路径、旧/未知 Host API、重复身份、未知能力、非法发布者指纹和额外写权限。
- TrustedCatalogInstaller 通过 HTTPS 下载，禁用重定向，限制包大小与读写超时。下载回来的包先进行完整 SHA-256、字节长度校验，再进入原 UnifiedPluginManager.previewInstall 原类型解析器。原 ExtensionPackageInspector 仍验证 P-256 ECDSA 签名及绑定公钥，不由目录声明替代。
- 再核对原 name/id/version/family/capabilities 与目录逐项匹配。预览不会修改安装状态。仅用户确认后调用原 UnifiedPluginManager.install；原 Store 再次检查提案和当前 state，执行保留旧包的安全升级/回退。
- 扩展发布者指纹变化仍需原 Store 允许且用户明确批准；界面显示两枚发布者指纹前缀。不会因在官方仓库出现包就自动授权未知身份。
- 离线、404、GitHub 重定向、下载被篡改、超时、假签名、旧版或权限冲突，均不能覆盖正常工作的旧插件。Cookie、TMDB Token、云盘文件与原用户配置不参与此流程。

## 原生 UI

插件管理页现有全局操作收为一个 48dp 的省略号菜单：「浏览插件目录」「导入本地 .rxp」。目录按站点/网盘/元数据/示例分类展示插件名、版本、状态；点卡片可查看能力及验证安装或更新。下载在工作线程，验证之后再次弹窗确认。无需外露多个按钮或新增大段说明。

## U4a 局限与下一阶段 U4b

**本版不是可变的远端签名目录订阅器**。APK 自带的是已批准的快照，因此能可信下载已列八项、查是否比本地版本更新；以后主线新发布的目录和新包不会在本 APK 中自动成为可信文件。

下一阶段 U4b 需建设可更新的远程受信索引：独立发行者数字签名、不可回滚序列/有效期/吊销、固定来源、对签名失败的保守处理，并在满足用户明确批准时复用安装器。密钥由发布方受控管理，不由最终用户保存。仅 HTTPS 或 GitHub 用户名不足以作为签名根；不能偷换此约束。

## 测试/实机门槛

CI 检验三个快照逐字节一致，8 包内容哈希与 manifest，JVM 检验目录恶意变形、路径、能力、权限、签名指纹与 SHA 错配；使用真实 P-256 签名 MediaIntelligence 1.0.0 → 1.1.0 完成原 Store 安装升级/回退并验证启用状态；断网、篡改不修改旧包。全历史 Python、JVM、Lint、Release assemble，原证书 apksigner、SHA256、APK-only Release。

实机在已验收 0.7.46 上直接覆盖，不卸载/清数据；检查插件管理单一省略号菜单、在线目录八项及示例归类、按审批安装/更新、同版本不重复、断网仍可浏览快照且不影响旧插件、原本地导入和回退；复核来源搜索、夸克电脑版、TMDB、媒体及 Wasm 原业务。用户确认之前不标记实机 PASS 或 U4 DONE。
