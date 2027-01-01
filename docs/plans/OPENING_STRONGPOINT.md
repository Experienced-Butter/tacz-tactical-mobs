# r71 开局：无有效火力时的据点接近

## 证据与原因
见 `docs/astra/visible-r71-opening-stall-91538a.log:2200–2206`。退守后中墙硬格中心距离超过原 28 格，导致 startBound 在寻路前返回 WAIT。队长仍有命令但无有效火力；一次恢复筛选 49 个候选，其中 34 个直线 ETA 超限，12 个无进展。原恢复候选并不能自动补齐这段距离。

## 处理
1. 不改正式计划、长枪的最低火力、ADS 与真实射击规则。双队竞技场 NO_ACTIVE_FIRE 且无准备/恢复动作时，仅为当前队长与焦点开放 20 tick 的移动机会。超出本枪射程、主视觉报告新鲜、成员空闲、无已有前哨与危险才允许侦察；交叉视线下离队须有伙伴。既支持原有 ADVANCE，也让未分配 TEAM 短枪行动。
2. 原 begin 仍为 28。新 beginOpening 最远看 36 格；选点沿用 nextStrongpoint 的真实硬墙、遮挡、可站、可用、侧肩射界与推进方向检查。首步 WALK，距终点不超过 26 格且安全才 RUN，最后 3 格 WALK，交叉视线或低血不冲刺。不会插入空地目标，失效时执行原有限刹车，支点只在真实抵达后生效。
3. 只有导航接受且路径检查通过才记录 `TEAM_PHASE phase=OPENING_CONTACT`、`TEAM_ASSIGN duty=SCOUT`（均 `scope=recovery`）。这是移动恢复，不计入正式火力计划或实弹回执。无墙、不可用或危险仍可等待。旧的 28 格内独立接近仍存在，不把其计作新增恢复派遣。

## 复验
分支 astra/opening-strongpoint，实现 74d899e。`.\gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，178 套件/1091 项全通过。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1056787 字节，SHA-256 `6DB3B42C2518F9318188FDF77921F5D7894388D407199D03DDF608FA6DED335B`。

尚未实机。由主代理用中心 (8,74,78) 干净超平坦、line_infantry 7v7，检查约 tick 100 内能否接敌、WAIT 是否短暂、双方实际位移和 FORWARD_APPROACH/HOLD 是否与恢复派遣一致、随后是否形成正式火力计划和真实 FIRE/伤害，最终能否自然结束、是否还出现双方满血站桩。若仍无接近，按 NO_ACTIVE_FIRE → 许可/视线 → WAIT（几何与占用）→ FORWARD_BRAKE（路线）逐层排查，不按事件数量认定成功。
