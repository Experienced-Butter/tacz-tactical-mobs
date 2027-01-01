# 多机枪分析 | 2027-01-02 04:40 +08
分支 astra/multi-mg，隔离树 .astra-worktrees/multi-mg，基线/当前 4fdbea5；分析完成，源码未动、未编译、未实机。可独立接手，下一步先实现仅限多人 MG 的协调建议，不建立另一套开火权。

## 已核证据
- PowerShell 逐行解析 docs/astra/visible-r93-12v12-custom-97c8fe.log，按 squad/role/member/event/result 分组。L1、5208：12v12，RED_WIN 1724，红蓝 shots 52/81、hits 33/28。FIRE 136 中有 ASSAULTER 3 行不带通常站位字段，勿用 136 替代结算 133。TEAM_PHASE/RECOVERY/PHASE_END 31/176/16，无 STALEMATE。RELOAD_START/DONE 2/2，开始 L2664、4006 均 SNIPER，FIELD_RELOAD_WALK 1。
- 蓝 fa60a5 的 0b5b37 18 发（L598–5118，前段 6 次 COVERING_FIRE，首发 33.76,66,-27.25），576868 **非 18af22** 23 发（L5079–5205，首发 tick 183143）。从 182311 到 183143 两 MG 均无 FIRE，不能推断都有射界。L5089、5091 的 183153、183154 两个 tick，同压 a059fe，站位 10.75,67,-28.30 与 9.50,67,-23.75，水平相距 4.72；瞄点仅差 0.44，L5096–5104 仍交错。已有分角度射击，不证明一定有其它可打目标。0b5b37 L5130 阵亡后 576868 仍打。红 d3c8ae 零发 L1028 死，77f6e4 11 发 L2069–3627（9 TEAM_SHOT、1 COUNTER_TRANSFER），L3883 死。未见 MG 的 SUPPORT_STATION、FORWARD、MOVE 事件，不等于从未移动；无证据两枪抢格、挡枪或同时换弹。
- docs/astra/visible-r92-custom-multi-e7e9d9.log 同口径：蓝 54a94c L240/241 分别有 TEAM_ASSIGN；99fb92 L260/372 两发、L373 COUNTER_TRANSFER，L561 tick 179907 死。18af22 L1730–1975 共 15 发全在其后（180468–180557），L1988 死。幸存者可继续，不能证明立刻有射界。

## 代码事实和范围（基线行号）
- SupportStation:225–245、358–375、446–461：一个可撤销 UUID 移动租约、按人 probes，非共享开火权。全队 retryAt+4 和 (now+slot)%4、个体 +16 的组合在多槽竞争时会偏向固定相位；释放 +5 后长路线的旧 owner 可立刻再抢。find:195–221 只按路程、掩体、pivot 排序，不保护反向射线。风险未在 r93 实证。
- FireControl:57–60、90–104 的非空战术换弹未查同伴；MG 120/600 tick 窗使重叠代价高。427–432 同一正弦扫射只依赖自身 shots，可能同相，L449–456 真实采样射线不可删。PersonalThreat:112–155 已过滤视觉与射界，选中前不看其它 MG 私人目标。优先仅在同级合法候选内分流，不强改战队焦点。TeamPhaseDirector:3316–3367 逐人直射优先于站点，计划底线与 roster 验证 :790、1143 不动；TeamPhasePlanner:80、106 未见唯一 gunnerSlot 假设。
- 拟改 MG 协调器、SupportStation、FireControl、必要的局部选敌与按人瞬态字段、新测试；不改狙击、破局、地形与旧断言，不建额外移动配额，不伪造收据。草稿仅本分析及步骤表。
