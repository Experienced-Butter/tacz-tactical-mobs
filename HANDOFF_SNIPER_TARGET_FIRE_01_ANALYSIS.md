# 副目标实射 · 01 分析

2027-01-02（上海）｜`.astra-worktrees/sniper-target-fire`｜`astra/sniper-target-fire`｜基线及 HEAD `96bf289`。`git status --porcelain=v2 --branch` 初始干净。仅分析与步骤文档未提交；未构建、未启动游戏。

## 证据和根因

- `docs/astra/visible-r99-12v12-allfixes-d8316d.log`：主代理统计 27 次分配、11 次 split，115 次 FIRE 无 personal=true；定向检索亦未发现 personal=true。行 904、1202、1215、1228、1426：830f03 在 724320 警告，724369 分到 4948c2，724370 尚余 4 tick 冷却、未起瞄、delay=27，724373 已回 d04533，724400 瞄足 27 tick 后对后者 SUCCESS。行 2991/2998、3820/3824：c3ad97 的两次 split 分别只隔 2/1 tick 就 return。不能断定其余每次具体是哪道门失败，日志没有逐 tick 的拒绝码。
- `GunnerBrain:41-61`：伤病、冲突、FieldReload 先行，狙击分支在普通 phase.execute 前返回。`SniperTargeting:80-156` 从真实 candidates 经 visible、视锥/可见度、环境射程、visiblePoint（含方块/友军）取样；非主目标已先过 mayDefend，select 还要求 localRecovery。`TeamPhaseDirector:157,3162-3187`：恢复、无紧急/计划/准备等条件和普通防务 watch、managed、岗位/枪态、预警等门槛并非独立狙击授权。日志出现 split **不是**同 tick mayDefend 必拒绝的证据。
- 每 tick 重算，建议仅当 tick、主目标、敌队匹配有效；搭档临时退出可使匹配清空。`SniperPositioner:185-265` 在 canAim、冷却、静止、错峰之前打点；切换经 lower 清 aim/burst，未就绪清私有瞄准。`PersonalThreat:26-43,67-78` 按 UUID 和连续 tick 追踪，断帧失效；该路径不把副点写进 m.sight/sightAt。`FireControl:393-444` 再验 mayDefend、owns、不是主目标，使用个人点/时刻/aimSince；因此真正的问题是连续获得有效分配并完成起瞄，不是私有 fire 强制解析主目标。
- `clearShot:367-380` 会写 cover/observe，不能拿来校验副目标。完整 fire 保留 triggerBlocked、service、delay 二验、ADS、视线与散布后枪线、真实 TaCZ SUCCESS 才计 shots/FIRE，个人路径不记 shortRange；禁止假造命中、耗弹和团队收据。

## 下一步

可直接接手：在 SniperTargeting、SniperPositioner、FireControl 内分离狙击授权与通用防务，允许有界续瞄但每 tick 必须真实复验；保留预警、危险、冲突、枪态和多狙错峰。不改普通防务/MG/团队系统和旧测试。首步实现并编译，新增回归后全量构建。风险：同伴短暂不可用、弹道与实际耗弹仍需主线实机复核。
