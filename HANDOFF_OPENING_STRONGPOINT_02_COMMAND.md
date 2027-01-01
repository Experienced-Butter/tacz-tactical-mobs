# 开局据点 / 02 指挥恢复
2027-01-02 +08 · astra/opening-strongpoint · .astra-worktrees/opening-strongpoint · 基线/当前 e4830ff。

未提交草稿 runtime/TeamPhaseDirector.java、ShortRangeCombat.java：只有 NO_ACTIVE_FIRE 且准备和恢复移动未获准，保留队长、焦点和拒绝时刻的 20 tick 窗口。限双队 arena、无正式计划、无其它前哨、超射程、非危险/伤员/紧急任务；交叉视线时离队需伙伴。原独立 ADVANCE 与空闲 TEAM 短枪都可尝试，后者也走真实武器和接触校验，12–15 tick 重试。实际 toStation 接受且安全检查成功才发 OPENING_CONTACT/SCOUT（scope=recovery），执行权在 ForwardHold，非正式 TeamPhasePlan；不虚增长枪火力，不改最低火力、准备、近防或实弹判定。失败清理路径。

静态审查：旧 begin 和非竞技场不走额外半径。未编译/实机。下一步第一步：增设复现、负例和许可测试；可直接接手，新逻辑集中于 canOpen/startBound。风险：游戏中的地图可达、转移和命中仍需实机确认。
