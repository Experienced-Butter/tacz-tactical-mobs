# 02 独存 · 2027-01-02 +08

**最终状态（2027-01-02 +08）**：`.astra-worktrees/fire-reload-solo-c` / `astra/fire-reload-solo-c`，`b397e05` → `045cdeb`。Encounter.loneCaptain 以存活 roster 和队长身份判断，SquadManager 切换后绕过团队调度，disbandForSolo 幂等清理并保留目标和物理换弹；GunnerBrain 走个人路径。全量 exit 0，183/1143 全过，见 [验证](HANDOFF_FIRE_RELOAD_SOLO_03_VERIFICATION.md)。无源码草稿；接手先实测队长带伤员不解散、独存后不刷 NO_TEAM 和真实 FIRE。以下仅为历史记录。

复核 B（astra/fire-reload-solo-b 同名树，基线/当前 b397e05）：保留 Encounter/SquadManager 唯一活队长切换，跳过团队与短枪调度，GunnerBrain 补个人枪态；保留真实 reloadStarted/openFeeds。草稿编译 exit 0；修订未提交未验证，可直接接手；下一步测试 roster 与状态失效，实机仍需主线。下文是历史。

astra/fire-reload-solo，.astra-worktrees/fire-reload-solo，基线/当前 b397e05。草稿 runtime/{Encounter,SquadManager,GunnerBrain,FireControl}.java，未构建、未提交、未实机。可直接接手：是，先查两人到一人的 disbandForSolo。

成员表与已加载存活的队长一致且唯一才激活，不过滤伤员和离链成员。切换先关 OPEN、释放占位与旧导航，重建 phase/conflict/openLine 使全部团队租约失效，仅转存 OPEN 的真实栈观测。队长和感知不清，停止战略/TEAM 调度，伤员和危险仍在个人前。普通单兵每 tick clearShot 采用与团队相同的可见身体点，静止才调用原 FireControl.fire；独存向线索短步 terrain.move，无伪造移动许可。未声称 41.97 已真开枪。需验证地形层是否还另有限制，以及切换后日志、真实耗弹。下一步完成 R2、测试和构建。
