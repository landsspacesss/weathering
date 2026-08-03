# 动物互动 v1 设计文档

- 日期：2026-08-01
- 模块：`weathering`（生态引擎）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容原版 Java 客户端与 Geyser 基岩客户端（仅使用原版实体/方块）
- 前置：动态生态 v1（见 `2026-07-31-dynamic-ecology-design.md`），本设计是 v1.1 动物互动子集

## 1. 背景与目标

生态引擎已有数据驱动的状态机、群系分类、覆盖层与腐化，但动物对世界没有影响。本轮让动物参与生态，世界「肉眼可见地活」：

- **羊/兔啃食**：成群的羊/兔啃秃野生草花，出现「啃秃→恢复→再长」的荣枯循环
- **牛施肥**：牛所在区块肥力上升，作物滋养更强（村庄农田受益）
- **蜜蜂授粉**：蜜蜂附近花海密度上限提高（花海更密）

**v1 安全红线（延续）**：啃食只移除**野生自然植物**（引擎自身的 `plantCategory` 植物），受 `protectionHeat` 抑制——玩家活动区安全，玩家种的植物受保护热保护。

## 2. 范围

**本轮做**：羊/兔啃食、牛施肥、蜜蜂授粉。

**明确不做（本轮）**：狐狸吃浆果/甜浆果生态植物（延后）、动物离线补演算、逐实体追踪与寻路、动物对树的影响、新物品/方块。

## 3. 数据模型

### 3.1 EcoCell 新字段

`EcoCell` 新增两个持久化字段（`grazingStress` 已存在并已在 NBT 往返，本轮启用）：

| 字段 | 类型 | 含义 | 衰减 |
|------|------|------|------|
| `grazingStress` | 0~1 | 啃食压力（已存在，本轮启用） | 采样累加，pass 内随 dt 衰减 |
| `pollination` | 0~1 | 蜜蜂授粉积累 | 采样累加，pass 内随 dt 衰减 |
| `cowPressure` | 0~1 | 牛粪肥力压力 | 采样 lerp 向目标值，不单独衰减 |

三者均加入 `toNbt`/`fromNbt` 往返（`fromNbt` 缺省 0.0，兼容旧存档）。

### 3.2 EcoSpec 新增 `animals` 配置段

`EcoSpec` 新增顶层 `public AnimalsSpec animals;` 字段与四个嵌套类：

```java
public static final class AnimalsSpec {
    public int sampleRadiusChunks = 1;       // 玩家区块 ± radius 的扫描范围
    public int sampleIntervalTicks = 200;    // 采样间隔（tick）
    public GrazingSpec grazing;
    public FertilizingSpec fertilizing;
    public PollinationSpec pollination;
}

public static final class GrazingSpec {
    public Map<String, Double> entities = new HashMap<>(); // 实体ID → 每只啃食压力
    public double maxStress = 0.8;          // grazingStress 上限
    public double decayRate = 0.004;        // 每秒衰减量（dt/20 计）
    public double growthSuppression = 1.0;  // 密度上限 × (1 − stress × suppression)
    public double minStressToDecay = 0.3;   // 超过此值触发啃食腐化
    public double eatRate = 0.1;            // 啃食腐化触发概率（每 pass）
    public int maxRemovals = 3;             // 每次啃食最多移除棵数
}

public static final class FertilizingSpec {
    public Map<String, Double> entities = new HashMap<>(); // 实体ID → 每头牛肥力压力
    public double maxFertilityBonus = 0.5;  // cowPressure 上限（= 肥力加成上限）
    public double dungRate = 0.5;           // 拉屎速率：每头牛每秒掉落的牛粪粒子数（0 = 关闭）
}

public static final class PollinationSpec {
    public Map<String, Double> entities = new HashMap<>(); // 实体ID → 每只蜂授粉增量
    public double maxPollination = 1.0;
    public double decayRate = 0.01;         // 每秒衰减量
    public double flowerDensityBonus = 1.5; // 授粉满时花密度上限倍率
}
```

**设计要点**：
- 实体→效果全部按**实体 ID 映射**，改配置即可换动物/调权重，纯数据驱动
- 衰减单位为「每秒」（`dt / 20.0`），与引擎现有 `DROUGHT_RISE_RATE * (dt/20)` 一致
- `grazingStress`/`pollination` 用「采样累加 + pass 内衰减」：动物在场时持续累积，离开后缓慢恢复
- `cowPressure` 用「采样 lerp 向目标值」：`cell.cowPressure += (target − cell.cowPressure) × 0.3`（与 `settlementHeat` 同模式），无需独立衰减配置

## 4. 采样机制（新类 `AnimalSampler`）

**架构决策：batch 采样，不用事件回调**。理由：
- 现有 `sampleSettlements`（村民聚落热度）已是成熟模式，直接复用
- 26.2 中事件回调踩过坑（`UseBlockCallback`/`ItemEvents.USE_ON` 即使返回 PASS 也会破坏方块放置），animal 全走 tick 上下文写入最安全
- 动物啃食本质是慢过程，区块级计数 × 10 秒采样精度足够

`AnimalSampler`（`dev.servercontent.weathering.eco` 包）：
- 构造：持有 `EcoSpec`；预解析 `animals` 中所有实体 ID → `EntityType` 集合（采样时用于过滤与计数）
- 方法：`sample(ServerLevel level, long now)` —— 每 `sampleIntervalTicks` 由 `WeatheringRuntime.tick()` 调用一次
- 流程：
  1. 遍历玩家，对每个玩家以 `chunkPosition()` 为中心，扫描 dx,dz ∈ [−radius, radius] 的已加载区块（`getChunkNow` 非 null）
  2. 每区块一次 AABB 实体查询（谓词过滤到被追踪实体类型），按类型计数
  3. 写 EcoCell（经 `EcoChunkStorage.get/put`，有变化才 put）：
     - `grazingStress = min(maxStress, grazingStress + Σ count×grazing.entities[id])`
     - `target = min(maxFertilityBonus, Σ count×fertilizing.entities[id])`；`cowPressure += (target − cowPressure)×0.3`
     - `pollination = min(maxPollination, pollination + Σ count×pollination.entities[id])`
- 只处理主世界（调用方 `WeatheringRuntime.tick()` 已限定 overworld）

**性能**：每玩家每采样轮 `(2×radius+1)²` 次查询（默认 3×3 = 9 次），每次单 AABB 谓词查询；默认 10 秒一轮，10 人在线 ≈ 90 查询/10s，量级可接受。`sampleRadiusChunks` 可配置。

## 5. 引擎集成（processChunk 内）

`EcosystemEngine.processChunk` 在现有热量衰减后新增/修改：

### 5.1 字段衰减
```
cell.grazingStress = max(0, grazingStress − grazing.decayRate × dt/20)
cell.pollination   = max(0, pollination   − pollination.decayRate × dt/20)
```
`cowPressure` 不在此衰减（由采样 lerp 自然回落）。

### 5.2 肥力
```
cell.fertility = clamp(0.6×biomeHumidity + 0.4×(1−moistureStress) + cell.cowPressure, 0, 1)
```
牛压力直接加到气候基础肥力上，`CropNourishment` 无需改动即受益。

### 5.3 啃食压制（applyVegetation）
密度上限计算处（现有 `densityTarget` 公式）追加：
```
densityTarget ×= (1 − grazingStress × growthSuppression)   // 过牧区承载下降
```
可能将目标压到 0（完全啃秃 → 不生长）。

### 5.4 啃食腐化（NaturalDecay）
`NaturalDecay.apply` 新增第三个触发条件 `overgrazed`，并重构早期返回：

```
overcrowded = densityTarget > 0 && existing >= densityTarget   // 仅当目标为正
drought     = moistureStress >= decay.minMoistureStress
overgrazed  = animals.grazing != null && grazingStress >= grazing.minStressToDecay
if (!overcrowded && !drought && !overgrazed) return 0
```

三种模式选择（互斥，优先级 `overcrowded > overgrazed > drought`）：

| 模式 | 触发概率 | 单次移除数 |
|------|---------|-----------|
| 过密 overcrowded | `decay.rate × 10 × (1−protectionHeat)` | `decay.maxRemovals` |
| 过牧 overgrazed | `grazing.eatRate × (1−protectionHeat)` | `grazing.maxRemovals` |
| 干旱 drought | `decay.rate × (1−protectionHeat)` | 1 |

要点：
- `overcrowded` 要求 `densityTarget > 0`——啃食把目标压到 0 时走 `overgrazed` 分支（用温和的 `eatRate`，避免啃食腐化失控）
- `overgrazed` 与 `drought` 一样受 `protectionHeat` 抑制（玩家区域安全）
- 移除逻辑复用现有 `findVegetationToDecay`/`removeVegetation`（先 alien 后一般野生植物，高花连根两半）

### 5.5 授粉加成（applyVegetation）
targetPattern 含 `flower` 选择器时：
```
densityTarget ×= (1 + pollination × (flowerDensityBonus − 1))
```
只在花图案生效（`meadow`/`grassland` 的花分量受益），草/蕨不受授粉加成。

### 5.6 纯函数抽取（可测性）

把上述公式抽为 `AnimalEffects` 工具类的静态纯函数（不依赖 `ServerLevel`），引擎调用，单元测试直测：

```
static double suppressedDensity(double base, double grazingStress, double suppression)
static double flowerBonusDensity(double base, double pollination, double flowerDensityBonus)
static double fertilityWithManure(double baseFertility, double cowPressure)
static double decayStress(double stress, double decayRate, double seconds)   // max(0, stress − rate×sec)
```

### 5.7 牛粪粒子（可见反馈）

牛粪在生态上仍是**抽象数值**（`cowPressure` → 肥力），但给玩家一个可见反馈：采样器检测到 fertilizing 实体（牛）时，在牛所在位置发射棕色 `minecraft:dust` 粒子（原版粒子，Geyser 基岩端可显示）。

- **粒子**：`DustParticleOptions`，棕色 RGB 约 (0.42, 0.26, 0.13)，scale 1.0；每头牛每采样轮发射 `dungParticlesPerSample` 颗，带小幅随机偏移（在牛身边洒落）
- **速率**：`dungRate` = 每头牛每秒粒子数，纯函数 `dungParticlesPerSample(dungRate, sampleIntervalTicks, cowCount) = round(dungRate × sampleIntervalTicks/20 × cowCount)`——随采样间隔自适应，真实时间速率恒定
- **作用域**：`dungRate` **只**影响粒子数量，不影响肥力贡献（肥力仍由 `entities` 权重 + `maxFertilityBonus` 决定）；`dungRate = 0` 关闭粒子
- **纯函数**：`AnimalEffects` 增加 `static int dungParticlesPerSample(double dungRate, int sampleIntervalTicks, int cowCount)`

## 6. 配置校验（EcoConfig.validate 扩展）

`EcoConfig.validate` 追加 `animals` 校验：
- `animals` 为 null → 补 `new AnimalsSpec()`（兼容旧配置无此段）
- `sampleIntervalTicks > 0`；`sampleRadiusChunks ≥ 0`
- 各 `entities` 非空、所有权重 `> 0`；实体 ID 能被 `EntityType.get` 解析
- `maxStress`/`maxPollination` ∈ (0,1]；`maxFertilityBonus` ∈ [0,1]；`dungRate ≥ 0`
- `decayRate ≥ 0`；`growthSuppression` ∈ [0,1]；`minStressToDecay` ∈ [0,1]
- `eatRate` ∈ [0,1]；`maxRemovals ≥ 1`；`flowerDensityBonus ≥ 1`

## 7. 默认配置

`src/main/resources/weathering/ecosystem-default.json` 新增 `animals` 段（含 sheep/rabbit/cow/bee 映射），并同步到 `run/config/weathering/ecosystem.json`（dev 服务器热重载即可生效）。

## 8. 测试与验收

**单元测试**（纯逻辑，`src/test/java/dev/servercontent/weathering/eco/`）：
- `AnimalEffectsTest`：啃食压制公式、授粉 flower 加成、牛肥力 clamp、衰减公式（含负值钳制）
- `EcoCellTest`：新字段 NBT 往返（`pollination`/`cowPressure`，缺省 0.0）
- `EcoSpecTest`：`animals` 段 Gson 解析
- `EcoConfigTest`：`animals` 校验——合法通过、非法（空 entities / 负权重 / 非法实体 ID）报错
- `NaturalDecayTest`：overgrazed 触发分支（`densityTarget ≤ 0` 时仍可啃食、优先级顺序）

**实机冒烟**（dev 服务器，RCON）：
- 放一群羊在草地区 → 观察草/花被啃秃、`/weathering status` 显示 grazingStress 上升、羊离开后恢复
- 放牛在农田旁 → 作物生长加速
- 放蜂在花海旁 → 花密度上限提高（花海更密）
- 确认玩家区域（有 protectionHeat）不受啃食影响

**量化**：采样开销纳入现有 MSPT 迟滞保护观测；无新增每 tick 高频操作。

## 9. 明确不做（本轮）

- 狐狸吃浆果、甜浆果生态植物（延后）
- 动物离线补演算（补算时 animals 不生效——动物只在玩家附近活跃）
- 逐实体追踪、寻路、动物冷却持久化字段（区块级压力足够）
- 动物对树/对状态迁移方向的影响（本轮只影响密度与腐化）

## 10. 平衡增强（2026-08-01 用户追加）

四个生态平衡改动，全部数据驱动、可热重载。

### 10.1 可达性检查（横向洪泛）

**配置**（新顶层 `reachability` 段）：
```json
"reachability": { "enabled": true, "floodRadius": 10 }
```

**语义**：生长点必须可达（不在密封结构内，如带屋顶的房子）。`Reachability` 组件提供：
- **快路径** `isSkyOpen(level, x, z, y)`：从 y 向上扫描到地表，全部为空气/可替换/树叶（无实心非叶天花板）→ 可达。露天与树冠下走此路径（绝大多数情况，开销小）
- **慢路径** `isReachable(level, spot, radius)`：仅当快路径失败（上方被遮挡）时，以生长点所在水平面做有界 BFS，穿过「可通行」格（该格与上方的块均为空气/可替换/树叶），4 邻域，能否在 `floodRadius` 内到达一个 `isSkyOpen` 格。能到 → 可达；洪泛耗尽 → 封闭 → 不长
- 树叶不算墙（保林下在树冠下生长）；房子（实心墙+顶）判封闭
- **应用**：`applyVegetation` 的生长点与 `CoverLayers.applyMoss` 的苔藓点
- **温室扩展**：`enabled` 开关即可关闭检查；将来温室系统可在配置中加豁免方块或区块标记
- **性能**：快路径一次短向上扫描；洪泛只在遮挡点触发（少）

### 10.2 苔藓腐化加重

**配置**（`moss` 段追加）：
```json
"moss": { "...现有字段...", "decayRate": 0.01, "decayMinStress": 0.6 }
```

**机制**（`CoverLayers.applyMoss` 内）：`cell.moistureStress ≥ decayMinStress` 且 `mossCoverage > 0` 时，按 `decayRate × (dt/20) × (1−protectionHeat)` 概率每 pass 移除一片 `moss_carpet` 并让 `mossCoverage` 下降 0.01——干旱期苔藓明显退潮，受保护热抑制。

### 10.3 全局随机腐化（整体触发 + 各株 roll）

**配置**（`decay` 段追加）：
```json
"decay": { "...现有字段...", "ambientChance": 0.02, "ambientPerPlant": 0.01 }
```

**机制**（`NaturalDecay.apply` 新增 ambient 步骤，与条件腐化独立）：每 pass 先 roll `ambientChance`；命中则扫描区块地表带所有可腐化植物，每株 roll `ambientPerPlant × (1−protectionHeat)` 决定是否移除（尊重预算）——全局稀疏荣枯。干旱/过密/过牧的条件腐化保持不变。

### 10.4 仙人掌生命周期

**配置**（新顶层 `cactus` 段）：
```json
"cactus": {
  "enabled": true, "maxPerChunk": 24,
  "growthChance": 0.02, "flowerChance": 0.01,
  "maxFlowersPerChunk": 6, "maxHeight": 3
}
```

**新组件 `CactusLifecycle`**（processChunk 内、对 `nativePlants` 含 cactus 的群系原型——默认仅 desert——运行）：
- **繁殖**：`count < maxPerChunk` 且 roll 中 `growthChance` → 在沙面（`#sand` 支撑）放一株新仙人掌（高度 1，原版随机刻自然长高至 maxHeight）
- **严格腐化**：`count > maxPerChunk` → 主动移除超出数量，优先从柱顶削矮（保柱体完整）——硬上限
- **开花**：roll 中 `flowerChance` 且 `flowerCount < maxFlowersPerChunk` → 选一株仙人掌开花（26.2 若 `CactusBlock` 有 `FLOWER` 属性则置真；否则在顶部放 `minecraft:cactus_flower` 独立方块，实现时核实）
- **计数**：地表带扫描（复用 `countFloraInChunk` 模式）统计 cactus 方块与 cactus_flower

### 10.5 草多群系 + 替换生长 + per-category 倍率

**问题**：`applyVegetation` 的 `existing >= densityTarget` 硬停止把所有植被算一个总预算。在自然密集的群系（sparse jungle），草/蕨占满预算，花即使有本地种子也永远不长（2026-08-01 实机复现：区块 31 株植被 > 上限 15，硬停止 + 保护热抑制腐化 → 区块冻住）。

**设计**（用户确认）：草多群系是天然特性，建模为「繁草」原型 + 三个机制共用同一 `densityTarget`：

1. **per-category 生长倍率**：archetype `scale` 增加 `grass`/`flower`/`fern`/`vine`/`cactus` 键（默认 1.0）。`applyVegetation` 选目标品种时按类别倍率**加权**——grass 1.5 更常被选中，flower 0.2 稀少。草多群系由此「草主导、花缓慢」。
2. **硬停止放宽为替换生长**：移除 `existing >= densityTarget` 的完全停止。未超上限 → ADD（正常生长到空格）；超上限 → REPLACE（随机找一个**现有自然植物**，用本地目标品种替换，净零，总量有界）。纯决策函数 `GrowthMode decideGrowth(existing, densityTarget, spotHasFlora)`：`ADD`/`REPLACE`/`SKIP`，可单测。保护热**不抑制**替换（扩散是生长行为）。
3. **新原型 `dense_grassland`（繁草）**：映射 `terralith:sparse_jungle`，`flora: 2.5` 把 densityTarget 抬高（15→37），草多区块（31 < 37）既不被硬停挡住、也不触发上限腐化——保持草多原样。`grass: 1.5, flower: 0.2, fern: 0.3`。

**上限腐化**（`NaturalDecay.evaluate` 的 `overcrowded` 分支）**原本已实现**：`existing >= densityTarget` → `rate × 10 × (1−protectionHeat)` 削超载。本设计不改它——阈值随原型 densityTarget 抬高，草多群系自然不触发；超上限时替换生长（净零）与上限腐化（削减）并存，围绕 densityTarget 荣枯振荡。

**校验**：per-category 倍率 ≥ 0。
