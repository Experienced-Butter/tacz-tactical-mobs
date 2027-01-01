# 多 MG 协调 | 2027-01-02 +08
astra/multi-mg，.astra-worktrees/multi-mg，4fdbea5 → b6b58a6；源码已提交，gradlew.bat compileJava --offline --console=plain 退出 0（69 秒，仅 deprecated 提示）。测试/实机未运行。分析与步骤文件未提交，可独立接手，下一步跑新增策略用例。

runtime/MachineGunCoordinator 由 TeamPhaseDirector 每队持有，分 UUID 记录实发、让拍与节流；SupportStation 单移动租约不变，申请者 FIFO，按原 slot 和预算竞争，目标格过滤双方窄线并偏好拉开角度；FireControl 只在可选换弹时保最后一条线，空匣、真实压制枪态、终射线复核和计数原路；PersonalThreat 仅在新选非紧急副目标时重用原合法选择器，保留无备选回退。未改 Encounter、独立狙击、破局、旧测试、floor 或配额。风险：每次 MG 压制采样增加同伴枪态/射界查询；动态换位和射线需要主代理实机确认。
