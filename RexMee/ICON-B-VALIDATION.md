# RexMee B - icon resource fidelity

- Visual source: `glossy_gradient_r_play_icon.png` generated in ChatGPT during option B.
- Android base image: `drawable-nodpi/ic_rexmee_artwork.webp` (432x432 RGB WebP quality 96).
- Android foreground and legacy icon: bitmap scaling wrapper pointing at that *same* WebP, no manually recreated R/vector paths.
- Adaptive masks differ by OS/launcher. R and play symbol pixels derive from the same art master.
- App identity remains `com.rexmee.app` / `RexMee`. Version moves from `0.2.1-m2` (code 3) to `0.2.2-m2` (code 4).
- WebP SHA-256: bb241cda317e3899275e69f95e12fea3ce73988b1040c866764f56c423db28b4
- Preview exported by decoding this exact WebP. Pixel comparison WebP -> exported PNG: exact.
- Source and XML checks: performed; Android compilation and device display: NOT RUN, need CI/real device verification.
- No keystore/password included. Keep existing long-term signing Secrets and existing GitHub workflow unchanged.
