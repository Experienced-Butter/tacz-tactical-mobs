# 同墙终局 · 分析（2027-01-02 00:53 +08）
- 分支 `astra/late-cover-stall`，工作树 `D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/late-cover-stall`；`git status --porcelain=v2 --branch` 证实基线及当前 beead4d，初始无修改。未提交草稿仅本文件与步骤日志。
- 目标：同墙真实几何、可支援则有回执 CQB，否则有界短枪出击；分析完成，未编译、未实机。
- grep `docs/astra/visible-r72-late-cover-stall-ffb2b9.log` 3984–4027：450404 双方 3.44，红 NO_ACTIVE_FIRE、蓝队长 SUPPRESS 真 SHOT，但双方墙边人都 EVACUATE；450407 达 3.68，均 separated。9 个计划，末个 450514，未见 CQB_SORTIE、ARENA_RESULT。9104–9122：蓝三人 HEALTH，队长+霰弹 LINKED；红步枪 EMPTY 且 hardCover=false，队长/MG 对当前目标 OUTOFRANGE。不能推断没有任何其它射界，也没有补弹资源证据。
- `runtime/CoverConflictDirector` 125、269–322、344–399、482–489：先被 SameCover.nearby 的 3.5 截断，pairEnd 仅事后分类，不是调度门；无支援恢复仍下 REAR，队长在场总清空个人通道。12 tick 计划、3 tick 无回执即中断与瞄准延迟不匹配。`TeamPhaseDirector` 1447–53 先排除不健康再查距离，OUT_OF_COMMAND 不能一概解读为距离；2717–20 换弹需硬掩护。不应强制换弹、扩大射程或令伤兵支援。
- 下一步：先改 SameCover 与 TeamSnapshot，保持两格旧协议、四步旧用例；再改 CoverConflictDirector/WallSortie 的真实射界选择、有限待援和逐人退权。只加新测试；不动开局/转移/玩家逻辑。风险：斜距放宽不可吞掉旧离墙负例；无 LOS 只能走不能射。可直接接手，证据有行号，尚无代码改动。
