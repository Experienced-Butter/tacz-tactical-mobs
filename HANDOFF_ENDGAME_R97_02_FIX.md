# R97 / 02 实现 · 2027-01-02 +08

`astra/endgame-r97`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\endgame-r97`，基线/当前 `60147bd`。目标：修真实移动和失联搜索，不改射击与伤员。未提交草稿仅 runtime/EndgameSearch、StalemateBreaker、GunnerBrain、SniperPositioner 和新 EndgameSearchTest、交接文档。

根据 01 的 3v3 数据，普通步枪手在走，不能将真位移从反应剔除。改搜索腿覆盖历史/部署后翼；冷场时允许独立静止狙击手在队友移动时通过自身控制器认领单个 CheckedWalk，不占普通机动槽。普通长枪仍首次优先，失败交替重试。旧 80/280t 接口未延寿；独立缓存 1200t 后退回敌方部署，近点改搜外圈。伤员、危险、枪锁、空匣、占位、同行冲突、完整路径保留，不写感知或命中。

初版 `gradlew.bat compileJava --offline --console=plain` exit 0，20s，仅既存弃用提示；后补近点外圈及新测试待全量。没有运行游戏或更改旧测试。风险：真实地图干地连接、狙击同伴间距和战斗恢复需主代理复测。下一步执行离线全量并先提交代码；可直接接手。
