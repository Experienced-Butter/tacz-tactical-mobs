# 狙击副目标实射 · 步骤日志（2027-01-02）

1. 复核工作区协议与关键节点交接要求。
2. 确认隔离分支及干净基线 96bf289。
3. r99 定向检索 split/return 及个人实射。
4. 定位 SniperPositioner 的选位、冷却、瞄准、错峰及切换顺序。
5. 核对 SniperTargeting 分配与单 tick 推荐契约。
6. 审查 FireControl 的枪态、射程、两次枪线检查及成功记账。
7. 核对 mayDefend、occupied、lower、个人连续持有与 GunnerBrain 优先级。
8. 审查旧分配测试及 TaCZ 快照接口。
9. r99 对照 M700 的 27 tick 延时与 4 tick 返回，记录 01 分析。

## B 树复核与实现（astra/sniper-target-fire-b，基线 b4a68a3）

10. 读取本地协议、核对交割节点和分支；01 属原树历史，本次以 B 树为准。
11. 草稿 `gradlew.bat compileJava --offline --console=plain` 成功，退出 0，43s。
12. 核对 01 与本日志，补充 r100 旧入口可偶发实射的边界（见 02）。
13. 复核选敌、逐帧分配、切换、错峰及真实 private fire 调用链。
14. 确认 `closeSight → trackClose → raised → owns` 并非普通防务发证；必须每 tick 自行复验。
15. 核对既有分配测试、枪态签名、阶段火力/冲突占用与威胁门。
16. 修正当前瞄准在搭档恢复后的分配抖动、本人断帧重瞄及扣扳机前的存活/持枪/延时复验。
17. 新增 SniperSecondaryFireTest 八项，不改已有断言；止于 dispatch 回调，不伪造 SUCCESS。
18. 定向命令独立通配符被 Windows 展开成文件名，退出 1，未进入测试。
19. 改用 `--tests=*Sniper* --tests=*MachineGun* --tests=*MG*` 后定向测试退出 0，66s。
20. 暂存三份运行时代码和一份新增测试；全量离线强制重构建退出 0，76s。
21. 全绿后立即提交源码和测试，893fc16。
22. 读取 testsuite 统计，195/1244，零失败、错误和跳过；核对 JAR 字节数及 SHA-256。
23. 完成 03、最终交接和同编成实机复测计划，文档单独交付。
