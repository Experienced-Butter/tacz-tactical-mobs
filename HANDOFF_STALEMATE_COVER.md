# 交割：停滞期预期掩体/支援射位

- 目标/验收：r52/r53后方健康满弹长枪不再长期停出生区/等不可达STATIONARY；持续真实敌情且无实弹80tick或首轮有前出突击屏障时，扩大搜索可执行预期射位并真实RUN接替；r51过伸仍禁，不假FIRE/不独立换弹。
- 已完成：新增SupportStation（16KB，单小队支援枪租约、Contact/eligibility/find/Survey/真实path+RUN、station占用、超时/释放）；CoverOccupancy.STATION释放；TeamPhaseDirector接线/排除canPeek；SupportStationTest 8项。代理构建158套件/964项全绿、JAR950152 bytes；代理被平台INVALID_REQUEST中断，主线需重验/补文档提交。
- 未完成/风险：未提交、未实机。重大接线未证点：r52/r53后方常被正式OVERWATCH/STATIONARY赋值，TeamPhaseDirector execute仅在order(m.id)==null时调用station，可能永不触发；同时update的free条件可能过窄。Contact复位逻辑/true incoming证据需真实日志。方向/范围大需关注性能/占用竞争。
- 下一步：主线提交/cherry-pick/强制全量构建；实机r54观察SUPPORT_STATION_RUN/END、真实新增射击与命中间隔。如果无租约，优先解决正式STATIONARY OVERWATCH与预期射位租约的兼容，再测r51过伸不回退。
