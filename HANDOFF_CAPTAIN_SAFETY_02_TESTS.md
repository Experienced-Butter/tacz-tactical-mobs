# 行为回归 · 2027-01-02 02:07 +08
astra/captain-safety，D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/captain-safety，基线/当前 140a2f9。新增未提交 src/test/java/com/example/tacztactical/runtime/CaptainScreenTest.java，既有断言不变。已编写尚未执行，未实机。

以 r82 实际坐标和明确构造的友军屏线验证红蓝两方；覆盖角色与紧急例外、掉队、孤立侧翼、路径拒绝、候选安全性、队长后续跟进、射界和压制。模拟输入不证明游戏实体射击或实际存活率。可独立接手：先运行 gradlew.bat test build --offline --console=plain --rerun-tasks，再核实 XML/产物和静态风险。
