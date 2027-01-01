# 续作实现 · 2027-01-02 02:11 +08
astra/captain-safety-b，D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/captain-safety-b；基线/当前 68cfb48，未提交。以本记录修正旧 02_SCREEN/02_WIRING：CaptainScreen.capture 核对当前登记成员、活实体和 UUID；剔除近期受伤屏护者。候选优先可用枪线，掩体探头也查走廊及枪线，仍无射击授权。GunnerBrain 按值判断改站，原搜索腿先算时钟。

TeamPhaseDirector 在原四次正式路径预算中按整条路线排序；NO_ACTIVE_FIRE 仅在已合法路线评分时降权，不再将越线伪报 Fixed.ALLY，也不在执行复核时因屏线变化撤销。SEEK_COVER 不干预。TeamPhasePlanner 保留同扇区已进入交战带时的后排门；若全扇区离得远且无其他机动者，只能由有压制支援的队长破局时，允许原硬掩体路线。风险：回退并非绝对禁止前出。可接手，第一步补边界测试；尚未跑构建或实机。
