# r76 行为测试 · 2027-01-02 +08:00
分支 astra/late-range-stall-b，工作树 .astra-worktrees/late-range-stall-b；基线/当前 97549b0。

目标：验证 2–3 人全长枪超距可以只借一个安全移动名额，不能以移动替代开火。新增未提交 src/test/java/com/example/tacztactical/runtime/LateRangeRecoveryTest.java 共 12 个测试；不改旧断言。与 02_REVIEW 的三份生产草稿配套。

覆盖 47.34 格、失能队长、4 发步枪和 13/25 发 MG、己方有射程/无目击/伤病/危险/换弹/短枪/独员/开局否决、体素墙后射位、仅暴露面/无射线/无地面/无路径、三次不同路径探测、错峰互斥、静默及撤销。Field 使用确定性墙体，ground/lane/path 为测试回调；没有模拟游戏客户端或真实枪械。

状态：已写未运行，不能推定通过。可直接接手，第一步独占执行 gradlew.bat test build --offline --console=plain --rerun-tasks；如失败先定位生产逻辑，不动旧测试。实机另验。
