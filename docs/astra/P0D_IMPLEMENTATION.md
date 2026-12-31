# P0D：单枪接班与本人直射

基线 4b82434，接 P0C 独立审查。只做离线实现；主代理复验实机。

## 现场与调用链

独立抽查 `live-p0b-postfix-732.log` 280–282、604–607、762–763：蓝 800212 本人目击 age=1，30/30 发、未停未举，BLOCK/PASS 已获 SUPPRESS；800292 仍亲见 age=1，1/30 发、非硬掩体，拒签。红 800368 本人目击 age=3，0/75、非硬掩体，BLOCK/PASS。队员超距不能用改姿势解决。日志没有记录每个备选落点的射界，不能据此认定存在第二个有效枪位。

`decision` 先以 planDirectHold 分配所有当前可用枪，准备候选不是火力。`forward` 原先最多查四次路径，取首个可达安全点，不按有效侧窗排序；`maneuver` 只核 6 发签发门槛，不看在途预算。先处理耗尽前的选位、接班与本人实际可见点；无安全解仍拒签。禁用阶段、租期、硬掩体、真实回执、个人精瞄延时、移动禁射等不放宽。

## 实施

- 732 日志中 20 次侧探拒绝是 12 次 NO_PEEK、8 次 PINNED。对既有最多四条短路的可达硬掩体，优先一步站姿侧窗：测走廊、出口、危险、占位、扫掠碰撞、本人射程和从候选点到真实报告的方块/友军线，保留首个安全掩体作普通推进备选。`reliefWindow` 仅是排序提示。抵达且复核隐蔽才记 TEAM_RELIEF_ARRIVED；下一次同焦点签发优先守位、优先复核到位者，绝不直接赋射击权。仍由原 offer / reserve / windowOpen 再验，侧探本人不核保。
- 运行时推进所需压制枪余弹 ≥ max(6, capacity/6)+ceil(ETA/2)，保持同令同区真实回执。HOLD 固定压制实际发弹后间隔至少 4 tick，低至 1/3 至少 6 tick；已签固定压制不足 6 发即终止重评，无低弹特赦。新侧探与换弹按当前枪种节奏核保余弹。双固定枪时低于 1/3 者可交班，另一枪须有本令真实回执且当前仍能核保；无硬掩体者只能回 OVERWATCH。交班共用每租期一次重签，清旧回执、截止不变。新计划普通换弹仍按原策略检查硬掩体和独立火力。
- 单固定枪 HOLD 可在签令同时给一名真实有线、短暂未就绪的 OVERWATCH 签 `mode=UNDERSTUDY` 的 8 tick 准备令，不接管队友。只有该成员停步举枪，准备不计火力。受压、换焦、过期或枪线失效撤销。守位每 3 tick 复测，连续两次同类有效样本才能新增正式 AIMED_FIRE 或 SUPPRESS；原固定枪不能凭区域线升级直射。TEAM_HOLD_REVIEW、TEAM_RELOAD_DENY 记录抽样原因。
- 竞技场默认启用既有单个 72% 上躯干点，`-Dtacztactical.p0.upperTorso=false` 可对照中心点。先通过个人 Perception.visible，仅中心 BLOCK 才试第二点，独立距离、加载、方块、友军线；最终确认本人当拍命中盒内点及真实散布线。TEAM_DIRECT_SAMPLE 区分中心和上躯干，FIRE 记录实际选点与 upper。未改 TaCZ、配置、存档或资源。

## 主代理P0D实机验证（首次出现准备、精瞄与真实杀伤）

真实专服开战后约698 tick的状态：红7:蓝5，红168/168血、蓝111/168血，红95发8命中、蓝1发0命中，红已真实换弹1次、2次阵亡。日志 [live-p0d-succession-698.log](live-p0d-succession-698.log)：TEAM_PREPARE_GRANT=6、TEAM_PREPARE_END=5、TEAM_HOLD_REVIEW=139、TEAM_RELOAD_GRANT=1；18张正式计划(8 LIMITED_ADVANCE、10 HOLD_FIRE)；职责出现 AIMED_FIRE6、SUPPRESS12、RELOAD1、MOVE8；TEAM_SHOT96，FIRE97=79发SUPPRESSIVE+18发DIRECT/SUCCESS(真实精瞄，upper=false中心点)，DAMAGE17、DEATH2。说明有界准备、HOLD重评、精瞄转换与换弹接班路径已在实机真实触发并造成有效伤害，较P0B的0准备/0精瞄明显推进。边界：蓝方本样本仅1发，侧探接受仍0、RELIEF_ARRIVED0、RESULT尚未自然产生；不能称全面均衡/完成，继续目标需观察完整自然对局、准备失败原因/第二层接班以及蓝方沉默是否射界或受压制真实结果。
