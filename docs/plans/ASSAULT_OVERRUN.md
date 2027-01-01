# HOLD 后方长枪应对逼近突击手

基线 `475dc97`。只读检查旧 `assault-overrun` 草稿，未移植其历史。此改动只处理一类错失射击机会，不保证红方胜率，也不以阵营为条件。

## 日志复核

按 `docs/astra/visible-r31-watch-f66a79.log`、`visible-r32-watch-9d166f.log`、`visible-r33-red-longgun-5a8e81.log` 各自的红方 squad + member 统计 `event=FIRE result=SUCCESS`，不计选择、举枪、AIM_READY、TEAM_SHOT。时长用 `ARENA_RESULT.ticks`，并非转述的 814/644/638。

| 局 | 结果与红蓝存活 | 红步枪两人 / MG / 队长成功发数 |
| --- | --- | --- |
| r31 | RED_WIN 795，3:0 | c48e7a 30、46a729 17 / 15 / 30 |
| r32 | BLUE_WIN 640，0:3 | 2e088d 0、815bea 6 / 6 / 30 |
| r33 | BLUE_WIN 617，0:4 | 8311fb 5、7e3b08 17 / 75 / 23 |

- r32：2e088d 在 618816 仅一次 TEAM_WATCH_CONTACT（计划 618801 至 618849、备用 850098、余 30）；618844 又转 60cad6，38.71 格，并非已证实近敌。全局无成功发射，618941 才首次受伤，618956 见 HEALTH。815bea 在 618745 中弹。MG eb8f5d 在 618789 中弹，末发 618791，618801 已见 HEALTH，余 69，619276 死亡。不可把存活时间都算成可开火时间。
- r33：2ae0e0 在 620154 WALK→RUN 之后，39dbd7 仍成功 17 发（末发 620255，620257 EMPTY），7e3b08 仍成功 14 发（620348 HEALTH），队长还有 23 发。8311fb 在冲锋前 620133 已见 HEALTH。不能据此推断冲锋冻结全体后排，也无法从这些日志重放每一帧 LOS。

## 问题与取舍

旧的正式 HOLD 仅为主目标超距且无直射线的备用步枪开放全射程替代目标；健康、有弹的静止警戒枪面对更近的可见来敌没有一般的个人分支。单纯认领目标还会锁住整段租期，即使未成功发射。草稿提出排除本人后验证覆盖和近距迟滞，方向正确，但也允许截走 AIMED_FIRE、扩大扫描频次；个人射击共享 burst、冷却和潜在换位，无法保证被借走的正式射手可及时归位。保守地只借用零最低弹量的 STATIONARY OVERWATCH，绝不借 AIMED_FIRE、SUPPRESS、指挥者、换弹、移动或短枪职责。

- HOLD 经过 6 tick 且仍在有效期。activeFire 只做结构否决；`covered(..., m.id, FloorUse.LIVE)` 明确排除本人，并利用非空 omit 的现有逻辑要求其余每个计入者都有本计划内未过期的正式实弹回执、现时可用射线、姿态和弹量，达到 minimumFire。只有 READY 或本人有实弹均不够。触发前 `firePersonal` 再经 `mayDefend` 复查。无保底则不借。
- 仅允许匹配正式武器的 RIFLEMAN/MID 或 MACHINE_GUNNER/MACHINE_GUN；保留原有伤势、移动、警告、拔枪、换弹、姿态和冷却门槛，开火后至少余 6 发且不低于容量三分之一。保留原 4 tick 分槽扫描（每次四个候选），持有者逐 tick 复验。新近敌必须有两次个人有效样本（间隔 2–12 tick）、当前视线和安全点；按 ThreatPriority 对比新鲜主目标，常规 20 格内、确认逼近可到 24 格、保留上限 26，始终受真实射程限制。仅原步枪超距例外可退回全射程候选。失联、遮挡或条件失效即回原执行路径。
- 举枪仅短暂互斥，失联后不锁整期；冷却不能扫描获取新目标。首个真实成功回执才认领该截止时间，至多三发或本轮 burst 结束，重签同截止时间不续。个人射击不写 TEAM_SHOT、压制、movement 或短枪支援回执；不改 SupportWindow、authority、validCloseGun、防穿越制动、OPEN_RELOAD 或独立空匣换弹。
- 对账用 `PERSONAL_RETARGET.closeWatch` 区分近距与备用；`TEAM_WATCH_CONTACT.fullRangeAllowed` 仅标志是否允许远距候选。只有 `FIRE personal=true result=SUCCESS` 表示真的射出。建议实机按 member、plan、victimAim 对齐，另核验正式枪是否持续成功、余弹和换弹轮换。

## 首轮验证

独占 worktree 执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`。首次 exit 1：原接线要求显式 canFire 检查；新增测试夹具构造了非法未覆盖计划，且字符串边界误匹配 mayDefend。恢复显式扳机复查，修正新增夹具和匹配边界，未修改任何既有测试。重跑 exit 0，7 tasks executed，140 套件、865 测试、0 失败/错误/跳过；`build/libs/tacztactical-0.1.0-alpha.1.jar` 875195 字节。新增纯策略与源码接线断言不是游戏模拟；未启动客户端或游戏服，未验证实战效果或性能。
