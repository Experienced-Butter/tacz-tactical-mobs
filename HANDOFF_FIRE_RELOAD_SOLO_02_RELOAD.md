# 02 换弹 · 2027-01-02 +08

**最终状态（2027-01-02 +08）**：`.astra-worktrees/fire-reload-solo-c` / `astra/fire-reload-solo-c`，`b397e05` → `045cdeb`。FieldReload 以本次手持物为单位限次尝试实路 ≤3 格的安全遮挡；占位冲突、无合规路径、行程超时或无移动配额时回退到 FireControl 的原地请求。真实枪态不允许则等候，失败请求间隔 5 tick；战术补弹让位于射机。全量 exit 0，183/1143 全过，见 [验证](HANDOFF_FIRE_RELOAD_SOLO_03_VERIFICATION.md)。无需找草稿；接手先对照无掩体与短程遮挡的实机装填观测。以下仅为历史记录。

复核 B（astra/fire-reload-solo-b 同名树，基线/当前 b397e05）：FieldReload 分离物理适格与绕路名额，空匣关 peek，普通占用只禁绕路；重复请求节流五 tick，换手或中断释放，保留真实 OPEN 和伤员渠道。新 triggerBlocked 锁住路上及换弹中。草稿编译 exit 0；本次修订未验证未提交，下一步全量和观测；可直接接手。下文是历史。

astra/fire-reload-solo，.astra-worktrees/fire-reload-solo，基线/当前 b397e05。草稿 runtime/{FieldReload,Encounter,FireControl,GunnerBrain,TeamPhaseDirector}.java，未提交，尚未构建/实机。可接手：是，首查 FieldReload.begin/continuing 和真实 CoverField/occupancy。

个人 tick 在危血、紧急冲突后优先处理普通空匣；FireControl.service 与独立入口共用 FieldReload.service。不要求团队 RELOAD、报告、硬掩体许可；OPEN 物理请求和观测仍独立。本人 MOVE/恢复 mover、站点、探头、归队、OPEN 与紧急任务不抢。有弹低于 1/3，窗口且非火力任务、无清线时才考虑。一次按手中栈尝试 3 格实际节点路、±1 高差、真实安全站立遮挡、实体和占位、热区；最长 24 tick，失败原地请求，补弹观测后复位。无伪造弹药/完成。保留危血专用、旧协作策略测试入口。风险：须核对独立场景无地图与突发抢占路径、枪态锁；下一步 R2 门禁、R3 解散及全量离线验证。
