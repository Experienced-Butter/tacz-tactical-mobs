# 多 MG 实机缺口：分析

2027-01-02，`astra/multi-mg-live`，工作树 `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-mg-live`；基线/当前 60147bd，git status --porcelain=v2 --branch 干净。目标：隔离换弹、分流、站点三类条件与观测缺口；本节点只读核查完成，未跑构建/实机，无源码草稿。

## 证据（基线行号）

对 `docs/astra/visible-r9[2378]-*.log` 按 event 与 role 交叉检索：四份均未命中 MG_*、机枪 PERSONAL_RETARGET、机枪 RELOAD_START 或机枪 SUPPORT_STATION_RUN。不能从全队站点次数推断 MG 发生争位；日志未记候选淘汰，不能还原 LOS 或断定 FIFO 饥饿。历史局不等同于当前代码重放。

- r92 L260/372 的 99fb92 两次是区域火力，后一次 74→73；18af22 在 L1730 才首发，L1975 第15发；L1316 是狙击换弹。r93 L598 的 0b5b37 75→74；L5118/5121 两枪同压 a059fe 但相差一 tick、personal=false，其中一人距 11.12；L5205 第23发。两次换弹均为狙击。
- r97 L515/614、3760 见 2923ff 与 c02247 的区域/转移火力，L3178/4309/5390 均为狙击换弹；不归因于残局。r98 L2574 与 L3233 蓝 75df21 第8发、76a508 首发相距194 tick；L3031/3175 红两枪区域火力相距42 tick。L3546 第32发，L3569 RED_WIN 1616、55+67=122、双方换弹0。按日志中 75 发起算，32 发后 43，远高于 Field 的 <25；无依据抬高阈值。
- FireControl:43–64、90–106 的 service 返回的是可开火，不是换弹成功；FieldReload:57–104 可自行周期检查，并在清晰射界时直接否决战术换弹，故末端 deferReload 的 lane 分支不能正常看到此窗口；同伴 servicing 仍可触发。另一路 TeamPhaseDirector:2036–52 先获 OPEN 再 startOpenReload，OpenReloadPolicy:116 对 requester blocksFire，旧 free 排自己。应在明确可选窗口前置协调，并仅在本人的有效 OPEN 启动许可下区分预约和已换弹；不越过 Field 原有 veto、不动真枪、空匣、归队或权限。
- PersonalThreat:100–180 排除小队焦点；仅首次、非紧急、多个样本且同伴 6 tick 内成功射击个人候选。TeamPhaseDirector:3177–3207 全距须正常观察且不能直击焦点；本地 EXIT=26，超过12还要二次确认和距离优势。FireControl:395–479 正常瞄准发生在选定之后，故同时首次选中时无 shot，等开火双方又 held。可用同伴刚实际选定的正面目标作为短暂软占用，绝不转作火力凭证，仍由本人原优先器重选。小队焦点压制不是个人分流许可。
- SupportStation:367–390、451–534 单租约/4 tick 槽、全队及单人冷却；旧 MG_STATION 只记录成功、MG_TURN 是同 tick 让枪。Turns 在未花费的占用 tick 后仅保留 3 tick，4 tick 稀疏轮询跨租约会重置 FIFO，固定先手可反复获胜。spacing 已双向且考虑高度，但只在出发选点，途中同伴移动需复核。

下一步：只改 MachineGunCoordinator、FireControl、PersonalThreat、SupportStation 和新增 MultiMgLiveTest，保留旧断言、禁止列表和实机权限。可直接接手；先做上述前置与预约判断，按原 12 tick 非滑动期限验证，后补三类场景及全量离线构建。
