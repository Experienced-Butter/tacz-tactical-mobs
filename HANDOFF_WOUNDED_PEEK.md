# 伤员火力与墙后探头交割

## 目标与验收
有可信敌情、真实卧姿与安全射线的伤员能持续分段压制；墙后健康队员仅在有实弹支援和安全侧肩时探出、开火、回收。无假弹、假回执、无支援强探或路线放宽。

## 已完成
隔离分支 `astra/wounded-peek`，基线 `3330fd8`，代码与新增测试 `9afd6ec`。WoundedCombat / WoundedPolicy 保留同焦点、原时间的短期观测；FireControl 将伤员低姿压制与普通短枪射程分开；TeamExposureDirector / PeekController 支持真实侧肩和有限远距压制。详见 `docs/plans/WOUNDED_PEEK.md` 中 r58/r59 逐 tick 证据。无未提交的代码草稿，不 push、不动主树。

## 实际验证
`gradlew.bat test build --offline --console=plain --rerun-tasks` 第一次 exit 1，唯一失败 AimSpreadTest:124；修复普通射击入口后第二次 exit 0，50 秒，7 tasks executed，XML 165 套 993 测试 0 失败 0 错误 0 跳过。旧断言未改。`build/libs/tacztactical-0.1.0-alpha.1.jar` SHA-256 `120242CCE5EACCE92E8DD423223E67B054D56D47D5E20F595B78642E7E814F45`。

## 未完成与风险
按约未开游戏。真实 TaCZ 弹耗、ADS 持续时间、实体侧移惯性、伤员复射和完整返程尚无 r60 数据。单元测试验证的是枪状态快照、结果记账、报告寿命和几何，不是游戏录制。旧日志未记录逐 tick 伤员射线，不能断言 r59 每一枪都仅因射程受阻。NO_PEEK、无支援或不安全仍须停火，不承诺每次出击。

## 下一步第一步
主代理审阅并集成 `9afd6ec` 与其后文档提交，重跑全量，再启动 r60 同图对照。按计划核对 wounded 成功 FIRE 与空匣恢复、TEAM_EXPOSURE 的支援/真实出击/射击/回收链，统计 OUTOFRANGE、NOLOS 和 ADS 比例。若仍零发，先加低频伤员拒因与真实距离/射线日志，不能放松安全门槛。
