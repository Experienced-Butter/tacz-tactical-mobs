# 交割：20格内明显更近威胁
- 目标：r56/r57蓝突击约19.5/19.17/16.39格打死红MG/步枪，红只OUTOFRANGE；扩大真实私有近防到26格，允许受压力静止OW反应，仍真LOS/ADS/安全。
- 已完成：CloseThreat.java、RearAmbush intercept/range26、Perception/PersonalThreat/TeamPhaseDirector接线；保留FireControl旧结构与owns重载；CloseThreatTest3项；全量离线测试exit0（160套件976项，主线合入后再强制重验/构建）。
- 风险：CloseThreat只允许静止、planned仅STATIONARY OVERWATCH无destination、无emergency/恢复等；可能r57 MG窗口符合但核验未实机。need真机看CLOSE_THREAT/ADS开火与命中，不应仅纯测试通过。
- 下一步：主线提交分支；cherry-pick；强制test build --rerun-tasks；重启专服/客户端，r58核对CLOSE_THREAT/真实ADS/命中与旧回归。
