# P2 恢复掩体候选审计

`TEAM_RECOVERY_SCAN` 仅在配置已加载、arena、战术追踪开启且至少有一个合格起点时生成。每队首次采样后间隔至少 100 游戏 tick（时钟回退后重新采样）。一行对应一次实际尝试，不是时间窗累计或每个成员单独输出。按 `squad + tick` 关联同次 `TEAM_RECOVERY_MOVE_DENY` 或 `TEAM_RECOVERY_MOVE_GRANT`；未采样不代表没有扫描。

| 阶段 | 读法 |
| --- | --- |
| 起点 | `samples` 是输入成员数，`origins` 是合格起点数，`scans` 是实际完成扫描数；已有受保护的优选路线时，可跳过暴露起点。以下格数按扫描累加，不对不同成员去重。 |
| `NO_DRY` / `NO_ADJACENT` | `dry` 是图上代价非负的格数（含起点），不是实地复核通过数。`adjacent` 要求四邻有已分段障碍且对应高度为硬块。分别表示无可达格、有可达格但未通过邻接初筛。 |
| 预算 | `grouped` 仅统计实际执行优先谓词的格数（单次初筛 ≤32 时不执行）；`preferred` 为其中优先格数，`preferredSkipped` 为其未评估部分。每次扫描最多评估 96 格、返回 32 个掩体。`checkCuts`、`hideCuts` 只统计有剩余格时触顶的扫描次数，可同时命中；不要相加计算丢弃量。 |
| `NO_FACE` / `FACE_FILTERED` | `adjacent = assessed + unassessed`；`assessed = noFace + badSegment + reserved + hides`。无返回时，前者表示已评估格均无掩体面，后者表示至少一个面越界、无分段或被预留过滤。恢复当前传空预留集，后续占位检查另算。未评估尾部是否存在可用面仍未知。 |
| `ENDPOINT_FILTERED` / `PROBES` | `hides` 对应原 `candidates`，`probes` 为终点筛选通过数，`pathChecks` 对应原 `checks`，不是 `assessed`。有掩体但无探路终点时，核查拒绝行的 `same / avoided / rangeReject / noProgress / straightEtaReject / occupied / heightReject / allyReject`。有终点不代表已检查路线，更不等于移动授权。 |

先统计 `NO_COVER_CANDIDATE` 样本的阶段、截断数和未评估优先格，再决定下一步查地形、掩体面或预算。阶段描述本次扫描走到哪一步，不替代原拒绝原因；不拆分掩体面内部的遮挡、脚点等具体失败条件。不能据采样频次推断静默比例或自然终局。
