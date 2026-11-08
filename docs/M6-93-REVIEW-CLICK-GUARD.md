# M6-93 — 修复人工审核按钮无响应

基线：0.7.19 / M6-92；目标：0.7.20 / code 157，保留原签名 Release。

## 真机症状
- `pre_accepted` 的 `poster.jpg` 上传未决记录经只读 GET，弹窗显示「人工审核记录」。
- 用户点击该按钮后弹窗关闭，界面回到 `/Media`，没有启动审核或显示结果。

## 根因
M6-92 的显示逻辑已更新为 `hasManuallyReviewable()`，但 `inspectAbandonLegacyUpload()` 内仍检查旧条件 `hasLegacyStageUnknown()`。对于 `stage=pre_accepted`，新条件为真、旧条件为假，函数直接 return，静默吞掉点击。

## 修复
- 点击入口与按钮展示统一采用 `hasManuallyReviewable()`，只允许已满足 10 分钟冷却、FID/路径等规则的 `pre_accepted` 或阶段未知的旧记录。
- 如果记录期间发生变化，明确显示「审核条件未满足」，不静默返回。
- 审核仍要求两次完整 GET，人工点击确认后再次两次完整 GET；只有同名文件不存在、根目录与目标目录 FID 仍一致时才能保存审计并移除本机旧锁。
- 不自动重复 POST、不覆盖或删除云端文件、不清 App 数据、不修改已有 TMDB 匹配和整理机制。
- 新增 CI 断言：弹窗展示与按钮执行必须共用相同 eligibility 入口，防止回归。

## 验收
- GitHub Actions 回归/Release 构建/固定签名全部通过。
- 真机覆盖安装后，再次只读 GET →「人工审核记录」必须出现审核结果弹窗。若预审核通过，再由用户确认是否放弃历史上传记录；释放锁并不代表云端资料已补全。
