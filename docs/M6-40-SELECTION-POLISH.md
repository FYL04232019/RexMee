# RexMee M6-40 — Selection sheet visual polish

Version 0.6.66-m6-40-selection-polish (versionCode 103), package com.rexmee.app. Fixed-signing Release only.

Changes are limited to UI:
- Outer selection dock transparent; insets 18dp left/right, 12dp top and 20dp bottom; inner 20dp white/theme surface stays rounded; zero elevation eliminates grey shadow corner artifacts.
- Selection circle graphic 20dp instead of 24dp; header select-all circle 20dp instead of 22dp. Hit target remains 44dp.
- Action named "整理" instead of "自动整理"/"自动整理所选", same existing Media auto engine. Global full-library option stays unchanged.
- "资源信息" becomes "详情" and is last in single-resource footer. Redundant "查看详情" action removed from footer because tapping the file body still opens its existing detail screen.

Single Media folder action order: 整理, 详情. No cloud writer, metadata parser, selection-scope policy, or signing identity changed. Device visual/touch acceptance required.
