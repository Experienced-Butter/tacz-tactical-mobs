# 2027-01-02 | astra/multi-mg
01 复核全局协议。
02 复核关键交接字段。
03 设置分析/源码/测试/交付进度。
04 确认工作树干净、基线 4fdbea5。
05 识别 r93 双方名单和事件结构。
06 Python 不可用，未产生分析结果。
07 Node 不在 PATH，切换原生 PowerShell。
08 复算 r93 关键事件、时间分布。
09 核对 r93 阵营与站位、纠正 23 发成员编号。
10 复算 r92 死亡前后火力。
11 检索团队、个体、火控入口与 roster 一致性门。
12 阅读站点采样和租约。
13 阅读站点调度与路径门。
14 阅读射线与成功收据。
15 阅读真实换弹与冷却。
16 核对个体开火优先及机动职责。
17 核对破局 owner、射界、恢复接口。
18 核对个人威胁扫描与择敌。
19 查证同一 victimAim 和结算。
20 记录分析交接。
21 切入实现。
22 接入每队协调器、站点、压制、换弹、个人副目标。
23 离线 compileJava 退出 0。
24 暂存五个源码文件。
25 立即提交 b6b58a6。
26 核对测试框架和已有场景。
27 核对破局与成员创建接口。
28 核对已知可达站点几何。
29 写源码交接和独立测试。

## 主代理续接与收口（astra-multi-mg-b，34完整步骤/1 turn）
- 继任收口测试/实现；新增/修订 `MachineGunCoordinatorTest` 共14项，`StalemateFollowupTest` 不属本分支；分支提交 `8324965`；独立全量 `test build --rerun-tasks` exit 0，189套件/1183项全绿；文档由主代理在主线补交。
- 主代理主线 cherry-pick `8324965`→`7ae67a5`，独立强制全量 exit 0：191套件/1204项，JAR 1,157,075字节 SHA-256 `B0F5C1AEF2988C745CA580BDA2A07EA2396703069DB3BD78448986C8684D67DB`。
- 实机 r97（12v12）到3v3进入新残局失联/仅伤员+狙击手，归档 `visible-r97-...` 不计自然结束；实机 r98（2MG vs2MG 7v7）自然 RED_WIN1616，四MG全开火，FIRE122、SUPPORT_STATION_RUN/END15/15、破局器2/2、无误触发，归档 `visible-r98-multimg-fcaec8.log`。
- 补齐 `HANDOFF_MULTI_MG_03_VERIFICATION.md`、最终交接、`docs/plans/MULTI_MG.md` 并归档 r97/r98。
