# HOLD 近距侧向感知：证据、改动与验收

## 证据分层

- r34：据既有 `R34_FIRE_AUDIT.md`，416e07 首击 648015 后 40 tick 受击窗覆盖检查点。零发不是视锥故障的证据。
- r35：`docs/astra/visible-r35-diagnostics-eb8c2a.log` 386/424/469/585 行，6d48a6 在 661212 被 LIVE_FLOOR 拦截，随后三次 RECENT_HIT 余 25/28/12 tick。不能为增加射击次数跳过这些条件。
- r36：`docs/astra/visible-r36-fov-1c988c.log` 692–734、847、907、1140 行。5bae1b 于 662060/112/196 被 LIVE_FLOOR 拦截，662096 未见候选；f82e30 于 662060/076 受击余 25/9 tick。662068 的 5bae1b 处于 **fullRange=true**，range=42，checked=4，visible=1，inView=0，detectable/clear/confirmed=0。证实有人通过基础可见性检查却被旧视锥排除；未记录其身份、角度、距离，不等于这个候选就是近敌、突击手或本应能开火。
- 同一份完整日志 1209 行的 shots=7 只是 662224 时的计数。1319–1419 行 662267–331，5bae1b 已对蓝方突击手 37da8c 打出 9 发 personal=true（17.48→14.26 格）；1453–1467 行，37da8c 在 11.58 格朝他开火，5bae1b 却于 662364–372 转向 33.88 格的 cebb89，personal=false、commandLinked=false，累计至 21 发。没有证据能把后一次切回直接归因于 662068 的正式守望扫描，也不能据此断定反向射线安全。此改动不改变无计划自主选择，后段须另验。

## 入口与约束

`Perception.visible` 检查有效敌对目标、非隐形、射程、已加载区块和真实 LOS；`inView` 另判眼睛间距 ≤3 格或前方半角 60°。旧 `PersonalThreat.select` 在采样前直接拒绝锥外对象，导致朝远目标瞄准时，侧向逼近者无法累积两次个人目视。`original` 对主目标仍只读真实可见且在锥内的距离，或限时目视报告；报告不会制造候选。

仅在正式 HOLD_FIRE 静止空闲 OVERWATCH 长枪通过 spareWatch/mayDefend 后，允许已通过 visible 的非主目标在 12 格内、三维与水平都位于前半球时进入近防采样。12 格沿用 ThreatPriority 的近距分界，而不是把 26 格退出或 42 格备用范围变成全向雷达。侧向样本只供 close，要求新鲜且超过 12 格的主目标、两次个人可检测且存在安全点的目视（相隔 2–12 tick），继续按原距离优势、趋近、16 tick 保持与紧急例外选择。备用 choose 拒绝当前或上次为侧向的样本；普通自主 watch=-1 无新增权限。每 4 tick 扫描最多 4 个轮转槽，持有者逐 tick 重新验证，计划更换清空历史。

侧向选择只请求 LookControl 转头、清除私人瞄准起点并提前返回，不触发射击。下一次重新通过原视锥才开始正常瞄准延迟；健康、受击、姿态、弹匣余量、换弹、武器冷却、目标安全点与带散布的实射线复核不变。只有 TaCZ SUCCESS 对应的实弹结果才认领 owner/消耗三发预算；不记正式 TEAM_SHOT、支援、压制或伤害。未修改 LIVE_FLOOR、SupportWindow、换弹、防穿越或普通射击。

## 隔离验证

在 astra/fov-threat 运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，首轮 exit 0，39 s，7/7 任务执行；JUnit XML 142 套件、873 项、失败/错误/跳过均 0。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`。新增 PeripheralWatchTest 以向量与真实策略验证边界，以源码接线断言检查 MC/TaCZ 关口，后者不等于世界模拟。未启动客户端，未验证实际转头、实弹、安全线遮挡或胜率。下一局看 TEAM_WATCH_NO_PICK 的 peripheral 计数、PERSONAL_RETARGET 的 peripheral 标记和目标，分开核对 TEAM_WATCH_CONTACT、AIM_READY 与同目标 FIRE result=SUCCESS；前几项不能替代最后一项。
