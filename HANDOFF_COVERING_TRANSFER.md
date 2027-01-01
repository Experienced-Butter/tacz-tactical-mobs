# 转移掩护交割

## 目标与验收
修复 r70 己方调动时掩护不足、敌方运动无专门压制、同一重伤成员 140/225 次区域射击。只接受真实位移、视觉、枪线和弹量回执；保留近防、正式最低火力、换弹与撤离优先，旧测试原样。

## 分支与提交
`astra/covering-transfer-b`，基线 `3f1ad63`，运行逻辑及测试 `b0a149e`。文档为其后独立提交。修改 CoveringFire、TeamPhaseDirector、FireControl、WoundedCombat；新增 WoundedReserve 和 CoveringTransferTest。没有待合并源码草稿，未推送。计划 `docs/plans/COVERING_TRANSFER.md`，过程 `STEPLOG_COVERING_TRANSFER.md`。

## 结果
独占执行 `gradlew.bat test build --offline --console=plain --rerun-tasks` 两次均 exit 0，终轮 41s、7 项执行。XML 176 套件、1076 项（新增 9），失败/错误/跳过均 0。存在原 API/Gradle 弃用警告。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1051430 字节，SHA-256 `94B0B8B87505EB94D8FD5CE74BBDA05A1AC154F2B6C5FB9B7BC08BF2532A7592`。

## 剩余与第一步
主会话先审查并合并该分支，复跑离线全套；再以 r70 同条件 7v7 实测。分阵营/成员按真实移动窗口统计 COVERING_FIRE、WALKING_FIRE、COUNTER_TRANSFER 的 FIRE 与时差，核对枪弹减一、伤员区域占比和具名 ADS 比例；同 tick 来源事件不重复累计。未在游戏内实测，不承诺新局实弹数或胜负。

## 风险和范围
仅空闲枪，具名射击及己方掩护优先；无目标、近防/威胁、无射界、没有余枪等仍可静默。两帧动迹不等于知道敌方命令，6 tick 短记忆可能短暂滞后；补扫成本需实测。区域限额每成员实例 6，保留可见个人自卫；重建成员不保留预算。未改玩家接敌并行文件、旧测试或依赖；没有运行游戏、操作其它工作树。
