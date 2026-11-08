# M6-90 · Android ICU Edition 正则初始化闪退修复

## 证据与结论

用户在真机 0.7.16 导出的崩溃报告包含：
- `java.lang.ExceptionInInitializerError`
- `Caused by java.util.regex.PatternSyntaxException`
- `MediaScrapeNaming.<clinit>(MediaScrapeNaming.kt:39)`
- `OrganizeWorkbenchPanel.showAutoPosterConfirmation(...)`

根因：旧 `editionId` 正则使用转义的 `{`，但字面量结尾 `}` 没有转义。Java JVM 正则可能宽松处理，但 Android ICU 正则严格拒绝，首次访问 MediaScrapeNaming 时使对象初始化失败（抛出 Error，非 Exception）。之前 UI 的 `catch(Exception)` 不覆盖该根因。

## 范围

- 将 Edition 标签表达式改成 `Regex("[{]edition-[^{}]{1,80}[}]", RegexOption.IGNORE_CASE)`。双端字符类均明确表示字面量括号，不依赖 Java 与 ICU 对未转义右括号的兼容行为。
- 保持 `MediaScrapeNaming.propose` 的规则、TMDB 身份、年份、发行后缀和已有刮削上传/人工审核机制不变。
- 新增 Release CI 静态门禁及 JUnit 名称幂等测试（含已存在 Edition / 无 Edition / 自然语言 Edition），避免仅靠 JVM 的宽松正则行为误判 Android 兼容性。
- 固定原证书签名，仅 Release 包；`versionCode=154`，`versionName=0.7.17-m6-90-edition-regex-fix`。

## 已确认与未验证

日志已经证明 0.7.16 的 M6-89 旧 `poster.jpg` 上传记录人工解除成功（只改本机未决记录，不代表资料已上传）。这条事实与正则闪退属于不同问题。

CI 成功可以验证代码编译和 JVM 回归，仍需要真机重新触发原“预览审核 → 确认”路径，核对 Android ICU 不再抛异常。安装新版本需覆盖安装保留应用数据，不要卸载或清除原始云端恢复审计。
