# r83 丘陵停火交付

2027-01-02 +08，`astra/hill-stall-b`，`.astra-worktrees/hill-stall-b`，基线 68cfb48。交付提交为本分支 `fix: recover screened hill bounds after distant visual stalemates`，以 git 返回值为准。01、02_SCREEN 保留原取证分支标识，B 的提交与验证以本文件和 03 为准。

**目标与状态**：补上混编丘陵无同层硬墙时的真实移动机会，保留整队拒绝与火控。代码、分支离线验证完成，原局能否自然结束未验证。取证见 01 和 docs/plans/HILL_STALL.md；r83 L5065–5073 复核有新目视但无现役火力、红方零候选、双方前排等待。蓝重伤不 fit 与有无专属伤员状态分开处理，没有去掉 roster 一致性要求。

**实现/草稿**：CoverSide、CoverField、HillBound、ForwardHold、ShortRangeCombat、SupportStation 与新增 HillBoundTest，全部在本树 src，随交付提交；未碰 TeamPhaseDirector、LongGunStandoff、GunnerBrain、CaptainScreen、旧测试。继承草稿可编译，claim 与旧 lease 一致；补了健康同伴、ready、指挥半径。长枪保留实际前沿和单移动租约，受保护异高射位必须可达、能在期限内走到、真实射界与 3D 射程成立，且续查遮身。无新增射击权限。

**验证**：`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，181/1117 全绿，JAR 1074457 B；SHA-256 与报告见 03。无游戏、无 push。测试使用可控体素和路径/射界回调，未运行完整 4v5 实体场景、未证明正式计划重建或真实扣弹。风险还包括无合法坡阶、受屏线限制、真实导航绕行或局部交叉威胁仍拒绝；不承诺所有地图破局。

**下一步第一步**：主线集成复跑全量，再按计划同场景采集双方位移、slope 标识、射程、FIRE/耗弹及自然结束；无地形快照不能推断原图某格必可用。可直接接手，里程碑与步骤记录均在本树。
