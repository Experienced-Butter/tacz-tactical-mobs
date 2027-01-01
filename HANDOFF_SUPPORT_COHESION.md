# 交割：远程支援跟随
- 目标：解决r61双方长枪缩旧位、与前线脱节；在真实屏线/接触/可用步调下允许RELAY跟随射位HOLD迁移，保留火力底线/掩体/ADS/WALK配对。
- 已完成草稿：SupportStation（RELAY、screened、spare、WALK与HOLD迁移、真实station查询）、TeamPhaseDirector（HOLD plan id、stationaryAlly、coverAdvance maintaining）、SupportCohesionTest5项；worktree全量167套件1006项通过（基于eae08b1，未含dbd0d82 withdrawal switch）。代理INVALID_REQUEST中断后主线补文档/提交/合入/重验。
- 风险/未实机：r63需确认SUPPORT_STATION_RUN mode=RELAY是否真实出现、位置随前线上移、不过度全员搬迁/不抢floor/不卡退；if no triggers inspect spare watch floor/cover budget/stationaryAlly。
- 下一步：commit分支/cherry-pick main/强制构建/r63。
