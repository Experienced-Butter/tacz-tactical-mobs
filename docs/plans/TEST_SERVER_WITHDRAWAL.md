# 测试服关闭整队撤离

`enableTeamWithdrawal`（`TacticalConfig.ENABLE_TEAM_WITHDRAWAL`，默认 true）控制 `SquadTactics.update` 的 `WITHDRAW_TEAM` 决策。设为 false 时忽略整队撤离分支并继续正常交战/火力决策；不改变 `WoundedCombat` 的个人重伤后撤、近防或路径安全。测试服 `run/config/tacztactical-server.toml` 已设 `enableTeamWithdrawal = false`。

新增 `TeamWithdrawalSwitchTest` 只校验开关对 `WITHDRAW_TEAM` 与 HOLD/LAST_STAND 的区分，不改旧测试。主线强制构建exit 0，167套件/1001项，0失败/错误/跳过；JAR996291字节，SHA256 `CEE69C70173CD5A15C021CE8EA0228A2B03EC239A746F4506FE7E70682A742FF`。需重启专服加载新配置后实机确认蓝/红均不会再出现 `RETREAT_TEAM` 提前认输；个人`WOUNDED_RETREAT`应继续存在。

## r62实机验证

重启专服后实际配置为 `enableTeamWithdrawal = false`（注意旧服运行时改配置会被关闭心跳回写，必须先停服再改再启动）。r62干净自然局 `docs/astra/visible-r62-no-withdraw-8d2dbf.log`：BLUE_WIN988，红0全灭/蓝3，红/蓝 `withdrawn=false`；`RETREAT_TEAM=0`、`WITHDRAW=0`、`WITHDRAW_COMPLETE=0`。同时 `WOUNDED_RETREAT=4`、`WOUNDED_REAR=1`、`wounded=true FIRE=29`、`WALKING_FIRE=1`、`COVERING_FIRE=11`、成功FIRE共122发。整队撤离已经关闭，战斗按全灭结束，个人重伤后撤仍保留；伤员持续压制首次获得近期实机正例。
