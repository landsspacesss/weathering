# 决策报告：civilization 居民玩家实体移动/物理重做

- 日期：2026-08-01
- 模块：`civilization`
- 目标：居民保持玩家造型（`CivilianPlayer extends ServerPlayer`），但修复「悬浮空中、不移动」的根因缺陷
- 范围：只重做居民实体的**移动与物理**，聚落 / 蓝图 / 持久化 / 命令 / `ResidentMind` 决策逻辑全部保留

## 一、根因（已确认）

居民是 `ServerPlayer` 假玩家，无真实客户端。服务端玩家实体**只凭客户端移动包才会移动/落地**。当前实现用 `teleportTo` 步进位移，两个致命缺陷：

1. **悬浮**：服务端不会给无客户端玩家施加重力，`teleportTo` 只改 xz，居民悬在 `snapTo` 的 y 高度（不落地）。
2. **不动**：`teleportTo` 步进只在「有移动任务 **且** 增量 A* 路径算出」时才动；IDLE 居民直接 `distanceTo<=0.35` 短路，从不移动。

`teleportTo` 在视觉与物理上都不成立，必须用玩家**真实物理移动**替代。

## 二、决策

保留玩家造型，把移动层从 teleportTo 改为 **Carpet 式玩家自主移动**：给 `CivilianPlayer` 设置移动输入（`xxa/zza`），依赖 `super.tick()` → `aiStep()` → `travel()` 处理重力 / 碰撞 / 落地，让居民像真人一样走路。

### 已确认的 MC 26.2 API（javap 反编译 merged jar）

- `LivingEntity.xxa / yya / zza` —— **public 字段**（移动输入：横移/跳跃/前后）
- `LivingEntity.travel(Vec3)`、`getSpeed()`、`setSpeed(float)` —— public
- `Player.tick()` / `Player.aiStep()` / `Player.travel(Vec3)` —— public，可 override
- `Entity.applyGravity()` protected、`onGround()` / `setNoGravity()` public、`canSimulateMovement()` public
- `Player.getSpeed()/setSpeed()` 可用

### 主方案：驱动移动输入 + 依赖原生物理

`CivilianPlayer` override `tick()`：

```java
@Override
public void tick() {
    if (connection != null && getServer().getTickCount() % 10 == 0) {
        connection.resetPosition();
        level().getChunkSource().move(this);
    }
    driveTowardGoal();   // 设 xxa/yya/zza 朝向目标
    super.tick();        // aiStep -> travel：重力、碰撞、落地
}

private void driveTowardGoal() {
    if (goal == null || position().distanceTo(goal) <= 0.4) { xxa = zza = yya = 0; return; }
    setYRot((float) Math.toDegrees(Math.atan2(goal.z - getZ(), goal.x - getX()))); // 朝目标
    zza = 1.0f; xxa = 0;
    // 需翻越一格台阶时起跳（reasonix 核实 yya 触发条件）
    if (shouldJump()) yya = 1.0f;
    setSpeed(...); // 依需
}
```

`goal` 由 `CivilizationRuntime` 设置：保留 `CivilianPathSearch` 增量 A* 得 waypoint 队列，居民逐个 `goal` 物理走向，到达换下一个，失效 replan（上限 3），IDLE 目标为核心。

### 备选方案（若 xxa/zza 不被 aiStep 消费）

直接 override `travel(Vec3)`：手动算移动向量（重力 + 朝目标 + 摩擦），`move(MoverType.SELF, deltaMovement)`，并维护 `onGround`。完全可控但需自己实现物理，仅当主方案驱动无效时采用。

## 三、待 reasonix 核实的风险点

1. **`canSimulateMovement()`**：无客户端玩家服务端是否返回 `true`。若默认 `false` 导致 `aiStep` 跳过 `travel`，需 override 返回 `true`。**这是方案成败的关键**。
2. **`xxa/yya/zza` 是否仍被 26.2 的 `aiStep`/`travel` 消费**：javap 确认字段存在，但需确认读取路径；若被弃用则走备选方案。
3. **跳跃（`yya`）**：翻越一格高台阶的触发条件（前方一格高一格 + 脚下固体）与玩家跳跃实现（`jumpTriggerTime`）是否配合。
4. 玩家受击退 / 水流 / 岩浆等物理影响属正常，无需抑制；仅确认居民不掉进虚空/不淹死影响验证。
5. `Player.aiStep` 里飞行 / 游泳分支在无输入下是否安全（应安全，输入为 0）。

## 四、涉及文件

- 改：`civilization/src/main/java/dev/servercontent/civilization/CivilianPlayer.java`（新增 `goal` 字段、override `tick()` 驱动移动）
- 改：`civilization/src/main/java/dev/servercontent/civilization/CivilizationRuntime.java`
  - `moveTowards(CivilianPlayer, Vec3)` 改为**设置居民 goal**（不再 teleportTo），保留 `WalkState`（路径 / waypoint / replan）
  - `moveTowards` 传 waypoint；IDLE 传核心
- 保留：`CivilianConnection` / `CivilianGamePacketListener` / `CivilianPathSearch` / `mixin/PlayerListMixin` / mixins 配置 / `fabric.mod.json`

## 五、验证

1. `./gradlew.bat -p civilization build --offline --no-daemon`（需 `JAVA_HOME` 指向 JDK 26）—— 编译 + 单测通过
2. 实机：预置 1 聚落 + 1 居民存档 → 启动 `runServer` → 确认：
   - 居民 `onGround()` 为 true（**落地**，非悬浮）
   - 居民坐标随时间变化（**移动**）
   - `[local] logged in / joined the game` 日志出现（玩家造型）
3. 观察 IDLE 居民回核心、有任务居民走位、`maybeCreateNaturalSettlements` 不再被居民触发（已修：排除 `CivilianPlayer`）

## 六、当前工作区状态

本次玩家化（teleportTo 版）已有改动但**未提交**：新增 `CivilianPlayer` / `CivilianConnection` / `CivilianGamePacketListener` / `CivilianPathSearch` / `mixin/PlayerListMixin` / `civilization.mixins.json`，改 `CivilizationRuntime` / `fabric.mod.json`，删 `CivilianVillager.java`。reasonix 在此基础上改 `CivilianPlayer` 移动与 `CivilizationRuntime.moveTowards`。
