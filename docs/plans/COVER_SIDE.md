# 掩体方向性：禁止从朝敌外侧稳定射击并拉回受保护侧

## r58证据

红后墙x4..10,z49；敌在+z。红步枪`768f81` tick374在墙后`COVER_OCCUPY(4,48)`→tick382`COVER_RELEASE resample`→`COVER_UNAVAILABLE FLANK UNREACHABLE`；tick822 `SEARCH_ADVANCE goal(8.5,70.5)` `TERRAIN_PATH from(4.57,48.55)`，tick852–860在(4.6,51.6)已站到墙朝敌外侧并SUPPRESS；tick928再次`SEARCH_ADVANCE`从(4.61,51.59)出发，tick937 `OPEN_PRONE(5.21,52.20)`，tick1045更到(6.32,54.41)。截图tick≈1000红兵在深色后墙前方射击；支援站只选过MG，不是该步枪位置来源。

根因：搜索/阵线/支援站/卧倒只验证干地、可站、能开火，不加区分“旁边有硬块/背后有墙”，未检查已知敌向下的实体保护侧；路径从保护侧领出后在暴露前侧被新任务/压制截停，随后继续在此SUPPRESS/OPEN_PRONE。

## 实现

- 新纯核心 `core.cover.CoverSide`：
  - `protectedAt(field,feet,eye)` 用真实 `VoxelRay` 从身位到已知敌眼方向，只有真实实体硬块遮挡（≤6格）才保护；或存在一步侧移（tuck）后同一硬块真遮挡；不把脚下地面/远处建筑/背后墙当保护。
  - `behind(field,feet,eye)` 非空仅在当前暴露侧，列出同一硬墙后真实干燥hide（考虑敌方向、墙侧、遮挡与可达foot）。
  - `station`：已有安全位不能选择到暴露面；暴露位若有真实hide则不能继续当稳定station；无真实保护/无hide的开阔地仍允许普通机动。`refuge`优先真实可射肩位，否则最近安全hide，运行时有占用/真实路面/枪/LoS检查。
- runtime `CoverFront`：按敌向（当前真实sight/本刻defensiveEye/120tick内lastSeen）计算暴露和受保护侧；`recover`仅在普通静止fallback/搜索/开放线分配时，真实RUN归还到最近可用保护侧（≤80tick、拒绝/occupied/无路回退，不无限卡），不改重伤/应急/正式开火CQ职责。
- 接线：`GunnerBrain`搜索落/停战时拒绝暴露端点并归还/停滞回退；`OpenLineDirector`与`SupportStation`预期站/落点要求方向性稳定；`OpenProne.prepare`暴露前侧不settle成低姿；`TeamPhaseDirector.shoot`非应急/非行走在暴露前侧不继续稳定射；`TerrainWalker.toStation`精确终点/回退，不把半途/坡面当好站位；`CoverField.dry`支持非arena自然遭遇live survey。

## 验证与边界

新增 `CoverSideTest` 2项：单硬墙后侧protection true/前侧false；前侧返回真实hide、后侧无hide；保护侧不能选暴露前面、暴露位不能原地当station而必须返回保护侧；远离掩体的普通移动仍允许。代理草稿被INVALID_REQUEST中断后主线补测试；工作树旧162套件全绿，新增测试通过，主线将强制重跑。

未实机。需r60确认：墙后兵不再被搜索/OpenLine/支援站送到墙前趴射；`COVER_FRONT_HOLD`/归还RUN能出现且不把全队锁死；无掩体开阔地仍可趴/推进；重伤、近防、掩体后peek、ADS、区域压制、支援站/独存/普通怪不回归。若仍有人在前侧射击，需看其是否处于walking/emergency/重伤豁免或以别的位置源落点，不可仅凭静态测试宣称解决。

## r60/r61实机与推进锁死修正

主线 `b4aff9c` 将 `CoverSide.station` 收窄为仅拒绝“停在局部掩体朝敌暴露前缘”，不再拒绝从墙后向无局部掩体的开阔地推进；否则r60出现 `COVER_FRONT_HOLD=11`、蓝方仅5发0中、后墙龟缩后迅速溃败。修正后强制构建exit 0，163套件/984项全绿，JAR987343字节。

r61（166套件/1000项、JAR995807的整合构建）干净自然局 `docs/astra/visible-r61-walking-wounded-3b03be.log`：BLUE_WIN485，红2/蓝7，红撤退；`COVER_FRONT_HOLD=6`、`COVER_OCCUPY`正常、`WALKING_FIRE=1`、`COVERING_FIRE=18`、蓝33发21中且7人存活。说明修正后蓝方未再被掩体方向规则锁死，能推进、走射压制并赢得自然局；仍不能证明所有前侧站立都被完全杜绝，需更多样本核对`COVER_FRONT_HOLD`/实际位置/真实exposed反击。
