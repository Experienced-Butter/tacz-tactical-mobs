# 竞技场编成契约

需要命令权限 2、非和平主世界、启用战术 AI 和可供双方部署的安全地表。每次开一场；换场先 `/tacztactical arena stop`。以下示例按红、蓝顺序。

```text
/tacztactical arena start overwatch fire_support 4 7
/tacztactical arena start overwatch fire_support large 4 12
/tacztactical arena start overwatch fire_support custom CAPTAIN,SNIPER:2,RIFLEMAN:9 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:9
/tacztactical arena start overwatch fire_support custom CAPTAIN,SNIPER,SNIPER,MACHINE_GUNNER:2 CAPTAIN,ASSAULTER:2,SHOTGUNNER:2
/tacztactical arena status
```

- 旧式 `[players [requestedSize]]`：可省略，默认 players=4，原人数档位、随机顺序与旧环境适配保留。requestedSize 只允许 1..7，实际人数仍可能被档位限制。普通 squad spawn 和自然遭遇未扩容。
- `large <players> <size>`：players 1..64 按原接口传入，**size** 才是每队实际人数 1..12。先等员选址，再以战场采样决定角色；可靠射界允许机枪，可靠且非 CLOSE 才允许狙击。大队示例在合适地形容许多狙击和多机枪，不保证所有地形都生成。要固定专家数请改用 custom。
- `custom <redSpec> <blueSpec>`：两份名单之间用空格，名单内部不加空格或引号。允许 CAPTAIN、RIFLEMAN、ASSAULTER、SHOTGUNNER、MACHINE_GUNNER、SNIPER，不区分大小写。重复项与 `角色:正整数` 可混用，未列出即为零。每方恰好一个队长、双方总数相同、各 1..12。禁止 BOUNTY_HUNTER。按角色计数组合，队长排首位，其他位置由 compose 规范化。地形不合只提示，不擅自换人；附近找不到安全位置仍失败。
- `composition`、`teamSize`、`redRoster`、`blueRoster` 是初始编成，`redAlive`/`blueAlive` 是实时战报。`STRATEGY_ROSTER` 对比模板与实际名单，`ARENA_START` 给出实际名单，均以 squad id 对应队伍。

## 接入专家战术

以 `6519378`（含 `3b9242e`）或其集成后继为起点。`runtime/ArenaComposition` 用 `legacy/large/custom` 先定 size，`resolve(environment)` 一次取得双队模板、实际角色与提示；自动生成使用同一局的 Random，显式模板复用 `SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, counts)` 和带容量的 `TacticalRoster.adaptForLargeBattle`。切勿回退到无容量的旧重写路径或单 special 入口。

`SquadDeployment.assemble` 以 UUID 在 `Encounter.members` 中逐人保留角色。请遍历当前存活成员、按 UUID 管理多个专家的站位和任务，不能用 Role 作为唯一身份；需覆盖无某类专家、多个同职、队长单人和队长阵亡。`initialSize` 是开局人数，非存活人数。编成层不提供新的射击、位置或协同授权。`EncounterCodec` 可往返 12 人竞技场快照，`SquadManager` 仍不把临时比赛写入世界或跨重启恢复。

## 实机记录（主代理）

- r92：`custom CAPTAIN,SNIPER:2,RIFLEMAN:4`（红） vs `custom CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4`（蓝），7v7，平原 OPEN；部署与 trace 名单一致；自然 RED_WIN 914（红6/蓝0，红34发/蓝24发）；两名狙击手与两名机枪手均实弹。
- r93：双方 `custom CAPTAIN,SNIPER:2,RIFLEMAN:4,MACHINE_GUNNER:2,ASSAULTER:3`（12v12），平原 BROKEN；成功部署 12/12，状态回执 `teamSize=12`，环境警告保留指定名单；自然 RED_WIN 1724（红4/蓝0，红52发/蓝81发）；4 名狙击手与 3 名 MG 均真实开火；`SNIPER_PERCH=20/REPOSITION=46/HOLD=31`、`RELOAD_START/DONE=2/2`、`FIELD_RELOAD_WALK=1`；无破局器误触发。日志见 `docs/astra/visible-r92-custom-multi-e7e9d9.log`、`visible-r93-12v12-custom-97c8fe.log`。
- 未实机：`large` 自动大队入口、非法输入在真实命令/RCON 下的回执、不同地形/跨重启；后续多机枪/多狙击专家代理以 `ArenaComposition`/`SquadDeployment.assemble` UUID 契约继续。
