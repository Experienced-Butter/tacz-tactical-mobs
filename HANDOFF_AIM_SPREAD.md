# 交割：瞄准与散布

- 目标/验收：区分真实瞄准/方向/压制弹；修AI散布过大、短枪50+格方向乱射、日志不可审计；验证真实ADS标志；保持压制/警告/冷却/LOS/友军安全。
- 已完成：AccuracyModel收紧并保留定位带legacy；TaczGunAdapter.ads真实AIM/progress/classifier；FireControl真实ADS门槛与完整日志；短枪area范围收紧；AimSpreadTest 7项；旧测试兼容修好。
- 真实验证：worktree全量离线 `test build --rerun-tasks` exit0，158套件/963项/0fail/error/skip，JAR932981 bytes SHA256 FFD06A1AC13A20CBA129FA9D759FC2A347F7F56467BFC49B279B93B254B35CDE。
- 未完成/风险：代理被平台INVALID_REQUEST中断后主线救回；未实机。关键未验：TaCZ AI的getSynAimingProgress能否达到1、getInaccuracyType(mob)是否isAim、原生ADS散布与日志对照。方向/压制降低随机半宽仍是故意区域火，不能称为精准瞄准。
- 下一步：主线提交/cherry-pick/独立强制构建；真实r54观察AIM_ADS_WAIT、adsReady、四类意图计数、命中/画面散布，必要时按真实TaCZ NPC ADS行为调门槛，不造假。
