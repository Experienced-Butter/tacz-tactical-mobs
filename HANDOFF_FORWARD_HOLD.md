# Forward hold 交割：用户要求立即收口

- 范围：astra/forward-hold，基线 f464e811ef55948fbee5a975fe74d634b98ad800；修独立短枪越过前进掩体，保留正式任务、伤员、自卫、装填及原射程。r62 证据与 r63 观察见 docs/plans/FORWARD_HOLD.md。
- 已写草稿：CoverSide.foothold、CoverFront.available 复用、ForwardHold、ShortRangeCombat 独立推进接入及新增 ForwardHoldTest（8 例）；未改旧断言、未改长枪控制器。分支交割提交以 git log -1 为准，原始 r62 日志只读不入提交。
- 主线复核：修复`VoxelRay/Hit/trace`跨包public可见性后，在worktree运行全量`test build --offline --console=plain`成功：exit 0，169套件/1015项全绿，JAR1008543字节，SHA256 `C4B752BA7F473A57F142AE4E73087B1968794B60C2265A339515DB9C765D4635`；尚未实机。
- 下一步：提交本修复与文档、cherry-pick主线并独立强制构建；r63实机观察FORWARD_APPROACH/FORWARD_HOLD/ADVANCE_RESUME、是否停在中央保护侧、是否会在风险解除后恢复推进、是否造成僵局。
- 风险：精确路径到站/拥挤、短暂接管后恢复、多方向目视持续造成驻守时间过长、超射程墙后枪线未实机；r62是旧版，不能据此评价当前长枪RELAY跟进。未实机。
