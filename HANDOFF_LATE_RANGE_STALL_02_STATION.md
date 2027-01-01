# 02 · 接线和移动互斥

2027-01-02 01:20 +08:00，astra/late-range-stall，D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/late-range-stall，基线/当前 97549b0；草稿 runtime/{TeamPhaseDirector,SupportStation,LateRangeRecovery}.java 及节点文档，未提交。接线完成，尚未编译/测试，未实机。

TeamPhaseDirector.update 把已有 regroup（不含最近正式拒绝）、idle 及无个人转移交给站位模块。SupportStation.update 用 Contact 的 80 tick 连续安静且新鲜目击、全长枪小队；tryRun 才校验实装/弹量、队内射程、路径、保护和射界。旧执行顺序、近防和 reload 不变。仅 LATE_RANGE 不向失能队长要求 fit、无需第二健康射手，不借用孤队长权限；仍要求队长实体和指挥距离，队长 ID 真空留给 LEADERLESS。复用 STATION 预留、唯一 lease、错峰、110 tick 上限、续行时的 sprintOnlyLock；计划/危险/目击失效可撤销。不提供开火或压制授权。

风险：实地触发需看地形、指令刷新及路径；尚需检验抵达和普通入口共存。下一步第一步：新增模拟真实墙和拒绝分支测试，运行独占离线全量构建。适合接手：是，草稿已连线。
