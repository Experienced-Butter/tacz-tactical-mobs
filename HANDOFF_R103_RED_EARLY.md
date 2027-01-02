# R103 火力支援镜像 · 最终交接

2027-01-02 12:59 +08:00 · `astra/r103-fire-support-red` · `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\r103-fire-support-red` · 基线及实际验证代码 `bc6e5ea`。交付提交为本文件所在文档提交，可用 `git log -1 --format=%H -- HANDOFF_R103_RED_EARLY.md` 查得。

**验收：已完成第 2 局证据核账，反馈部分成立。** [逐人表、证据行与原因](docs/plans/R103_RED_EARLY.md)；[分析](HANDOFF_R103_RED_EARLY_01_ANALYSIS.md)；[修复决策](HANDOFF_R103_RED_EARLY_02_FIX.md)；[验证](HANDOFF_R103_RED_EARLY_03_VERIFICATION.md)；[步骤](STEPLOG_R103_RED_EARLY.md)。仅这六份文档，无源码/测试改动或遗留代码草稿。未推送。

以 ARENA_FIGHT 而非早 30t 的 ARENA_START 计。前 300t 红仅两名机枪手 14 发，蓝 4 人 19 发；[206,437) 红 0 发、蓝 23 发，红方步枪手 100/102 次决策采样静止。红队 9 名非机枪手均有位移，但队长与 6 名步枪手以横撤为主；前 600t 6 人射击、前 900t 8 人、终局 9 人，2028t 红胜。零发红 C0/R4/A7、蓝 C0/A8；两名突击手均有移动、受伤后死亡。主要证据指向退避后驻守、焦点超距和视线阻挡。双方前 600t 各 48 次原地 STATION 拒绝，不等于原版寻路失败（红 1 蓝 8）。无证据支持关闭真实视野、射程或安全路径筛选。

`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0；195 套件/1244 通过，失败、错误、跳过均 0。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1,182,195 字节，SHA-256 `E0E1C170CF71C089E3A2A2017307EE8F2984022B1390DE018D49EC8E92910FC3`。

无构建阻塞；单场离散状态不证明连续帧或普遍性，未启动游戏、未实机复测。可直接接手，第一步由主代理同阵容同地形互换出生侧，核对 t100–600 步枪手前移、合法射线和连续断火；若存在已验证更优安全移动却反复被跳过，再查恢复候选排序与租约，不按队色特判。
