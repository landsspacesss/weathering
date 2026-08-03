# 动物生态被动层 v1.2 设计文档

- 日期：2026-08-02
- 模块：`weathering`（生态引擎）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容原版 Java 客户端与 Geyser 基岩客户端（仅使用原版实体/方块/粒子）
- 前置：动物互动 v1.1（见 `2026-08-01-animal-interactions-design.md`），本设计是 v1.2 动物生态被动层子集

## 1. 背景与目标

v1.1 `AnimalSampler` 让动物通过「啃食 / 施肥 / 授粉」影响环境，但**动物本身的行为是静态的**——它只读动物位置写信号，动物不会因生态而"活"。用户诉求：「动物行为更自然科学有趣」。

**红线（用户确认）**：继续走**纯信号 + 被动**路线，**不动动物 AI**（不寻路、不改目标行为）、**不改方块**（所有影响都是 EcoCell 数值信号，由现有生长/腐化/肥力消费）。目标是在不碰动物实体的前提下，让动物在场本身驱动出更丰富、更符合真实生态学的动态。

**灵感来源**：
- **Hungry Animals**：草地被啃后会再生（牧场恢复周期）。疾病部分**明确不做**（用户决定）。
- **Genetic Animals**：群系气候变异、昼夜睡眠/觅食、饲料依赖密度。孟德尔遗传/选择育种/幼崽继承/GUI **明确不做**（与纯信号+被动+只用原版冲突）。

## 2. 范围

**本轮做**（四主题，全部纯信号、被动）：

| 主题 | 关键信号 | 生态学原理 |
|------|---------|-----------|
| 捕食压力 / 食物链 | `predatorPressure` | 营养级联（trophic cascade）：捕食者在场 → 猎物停食 → 植物恢复 |
| 密度依赖 / 牧群动态 | `herdDensity` | 承载量（复用 `LogisticGrowth` 思想）：过密 → 抢食 + 牧场枯竭；过稀 → 恢复 |
| 物种专属生态位 | `trampling`、`rooting` | 马/羊/牛踏草退化；猪拱土翻土（肥 + 破苔藓） |
| 昼夜节律 | （时间因子，不入 cell） | 日行/夜行/晨昏物种不同时段活跃 |

**借调并入**：
- **牧场再生** `pastureHealth`（Hungry Animals）：啃食/践踏消耗，随时间缓慢恢复，形成荣枯循环

**明确不做（本轮）**：疾病/瘟疫、遗传育种/选择育种、动物 AI 寻路/行为、逐实体追踪、新物品/方块/实体、动物对树的影响、狐狸吃浆果。

## 3. 架构决策

**方案 B：独立新模块，零回归 v1.1**。

- 新采样器 **`AnimalEcology.java`**（仿 `AnimalSampler`）：每 `sampleIntervalTicks` 扫玩家 ±radius 区块，统计捕食者/猎物/生态位物种 → 写新信号。**不改** `AnimalSampler` 及其 grazing/fertilizing/pollination。
- 纯函数在 **`AnimalEcologyEffects.java`**（仿 `AnimalEffects`），单测直测。
- `EcoCell` 新增 5 个持久化信号字段（全 `[0,1]`）。
- `EcoSpec` 新增顶层 `ecology` 配置段 + `EcoConfig` 校验。
- `EcosystemEngine.processChunk` 在 pass 内衰减/恢复这些信号并消费。

**性能**：与 v1.1 相同的低频低半径扫描（默认 ±1 区块 / 10 秒），每采样轮每区块单次 AABB 谓词查询。新增字段为每区块 5 个 double，落盘开销可忽略。昼夜节律不落盘（实时读 `level.getDayTime()`）。

## 4. 数据模型

### 4.1 EcoCell 新字段

| 字段 | 类型 | 含义 | 默认 | 更新方式 |
|------|------|------|------|---------|
| `predatorPressure` | 0~1 | 捕食压力（捕食者+猎物同区块时累积） | 0 | 采样 lerp 向目标；pass 内随 dt 衰减 |
| `herdDensity` | 0~1 | 过载程度（头数超出承载量的比例） | 0 | 采样 lerp 向目标；pass 内随 dt 衰减 |
| `trampling` | 0~1 | 踏草退化（马/羊/牛） | 0 | 采样 lerp 向目标；pass 内随 dt 衰减 |
| `rooting` | 0~1 | 拱土翻土（猪） | 0 | 采样 lerp 向目标；pass 内随 dt 衰减 |
| `pastureHealth` | 0~1 | 牧场丰度（1=茂盛） | 1 | **pass 内连续更新**（消耗 − 恢复） |

`predatorPressure`/`herdDensity`/`trampling`/`rooting` 加入 `toNbt`/`fromNbt`（`fromNbt` 缺省 0.0，兼容旧存档）；`pastureHealth` 同样持久化（缺省 1.0）。

### 4.2 EcoSpec 新增 `ecology` 配置段

```java
public static final class EcologySpec {
    public int sampleRadiusChunks = 1;        // 玩家区块 ± radius
    public int sampleIntervalTicks = 200;     // 采样间隔（tick）
    public PredatorSpec predators;            // 食物链
    public DensitySpec density;               // 密度依赖
    public NicheSpec niche;                   // 生态位
    public PastureSpec pasture;               // 牧场再生
    public CircadianSpec circadian;           // 昼夜节律（物种活跃时段）
}

// 食物链
public static final class PredatorSpec {
    public Map<String, Double> predators = new HashMap<>(); // 捕食者ID → 捕食强度
    public Map<String, Double> prey = new HashMap<>();      // 猎物ID → 受惊权重
    public double maxPressure = 1.0;          // predatorPressure 上限
    public double decayRate = 0.004;          // 每秒衰减量
    public double grazeSuppression = 0.6;     // 营养级联：满压力时啃食压力 ×(1−grazeSuppression)
    public double panicTrampling = 0.3;       // 恐慌踩踏对牧场消耗的权重
}

// 密度依赖
public static final class DensitySpec {
    public Map<String, Double> herbivores = new HashMap<>(); // 草食兽ID → 每头占位（对承载量）
    public double carryingCapacity = 8.0;     // 每区块承载头数（相对）
    public double maxDensity = 1.0;           // herdDensity 上限
    public double decayRate = 0.01;           // 恢复率（每秒）
    public double competitionStress = 0.5;    // 过密对牧场消耗的加成权重
}

// 生态位
public static final class NicheSpec {
    public Map<String, Double> trampling = new HashMap<>(); // 马/羊/牛ID → 踏草权重
    public Map<String, Double> rooting = new HashMap<>();   // 猪ID → 拱土权重
    public double maxTrampling = 1.0;
    public double maxRooting = 1.0;
    public double tramplingSuppression = 0.5; // 土壤板结对生长上限的抑制权重
    public double rootingFertility = 0.3;     // 拱土对肥力的加成上限
    public double rootingMossErosion = 0.2;   // 拱土对苔藓覆盖的侵蚀速率
    public double decayRate = 0.004;          // 每秒衰减量
}

// 牧场再生（Hungry Animals）
public static final class PastureSpec {
    public double eatRate = 0.02;             // 啃食/践踏消耗速率（每秒，× grazing+trampling+herdDensity）
    public double recoverRate = 0.01;         // 恢复速率（每秒，× (1−herdDensity)）
    public double maxHealth = 1.0;
    public double minHealth = 0.0;
}

// 昼夜节律（数据驱动：物种 → 活跃时段；未列物种恒活跃）
public static final class CircadianSpec {
    public Set<String> diurnal = new HashSet<>();    // 日行（白天 0–12000 活跃）
    public Set<String> nocturnal = new HashSet<>();  // 夜行（夜晚 12000–24000 活跃）
    public Set<String> crepuscular = new HashSet<>();// 晨昏（黎明/黄昏活跃）
    public boolean enabled = true;                   // 关闭则全部恒活跃
}
```

**设计要点**：
- 实体→权重/时段全部 ID 映射，改配置即可换动物/调强度，纯数据驱动（延续 v1.1 模式）
- 衰减/恢复单位「每秒」（`dt/20`），与引擎现有 `DROUGHT_RISE_RATE * (dt/20)` 一致
- `predatorPressure`/`herdDensity`/`trampling`/`rooting` 用「采样 lerp 向目标 + pass 内衰减」；`pastureHealth` 用「pass 内连续消耗−恢复」（随 dt，不依赖 10 秒采样粒度）

## 5. 采样机制（新类 `AnimalEcology`）

**架构同 v1.1**：batch 采样，无事件回调，全走 tick 上下文（26.2 事件回调会破坏方块放置的坑）。只处理主世界（`WeatheringRuntime.tick()` 已限定）。

`AnimalEcology`（`dev.servercontent.weathering.eco` 包）：
- 构造：持 `EcoSpec`，预解析 `ecology` 内所有实体 ID → `EntityType` 集合
- 方法：`sample(ServerLevel level, long now)` —— 每 `sampleIntervalTicks` 由 `WeatheringRuntime.tick()` 调用
- 流程（每区块一次 AABB 谓词查询，按类型计数 `counts`）：
  1. **捕食**：`hasPredator = Σ counts[predators] > 0`；`hasPrey = Σ counts[prey] > 0`。目标 `target = hasPredator && hasPrey ? min(maxPressure, Σ predatorWeight) : 0`；`predatorPressure += (target − predatorPressure) × 0.3`
  2. **密度**：`herbCount = Σ counts[herbivores]`；`target = clamp((herbCount − carryingCapacity) / carryingCapacity, 0, maxDensity)`；`herdDensity += (target − herdDensity) × 0.3`
  3. **生态位**：`trampling` 目标 = `min(maxTrampling, Σ tramplingWeight)`；`rooting` 目标 = `min(maxRooting, Σ rootingWeight)`；均 lerp ×0.3
  4. **昼夜**：对捕食/生态位各物种权重乘 `circadianFactor(dayTime, 时段)`（见 5.1）
  5. `EcoChunkStorage.get/put`，有变化才 put
- `pastureHealth` **不在此写**（在 pass 内连续更新，见 6.1）

### 5.1 昼夜节律因子（纯函数）

```java
// 返回某物种在某时刻的活跃权重 [0,1]
static double circadianFactor(long dayTime, PeriodKind kind) {
    long t = dayTime % 24000;
    switch (kind) {
        case DIURNAL:     return t < 12000 ? 1.0 : 0.0;          // 白天活跃
        case NOCTURNAL:   return t >= 12000 ? 1.0 : 0.0;          // 夜晚活跃
        case CREPUSCULAR: return dawnRamp(t) + duskRamp(t);       // 黎明(0–600)/黄昏(11500–12500)活跃，软斜坡
        case ALWAYS:      return 1.0;
    }
}
```

`PeriodKind` 由物种所属集合决定（diurnal/nocturnal/crepuscular，未列 = ALWAYS）。`dawnRamp`/`duskRamp` 用线性斜坡产生晨昏渐变（自然，不突变）。`circadian.enabled=false` 时全部返回 1.0。

## 6. 引擎集成（processChunk 内）

### 6.1 信号衰减与牧场更新

在现有热量衰减后追加：

```
// 衰减（lerp 类信号）
predatorPressure = max(0, predatorPressure − predators.decayRate × dt/20)
herdDensity      = max(0, herdDensity      − density.decayRate × dt/20)
trampling        = max(0, trampling        − niche.decayRate × dt/20)
rooting          = max(0, rooting          − niche.decayRate × dt/20)

// 拱土破苔藓（随 dt，纯信号）
mossCoverage = max(0, mossCoverage − rooting × niche.rootingMossErosion × dt/20)

// 牧场连续更新（消耗 − 恢复）
eatRate = grazingStress + trampling + herdDensity × density.competitionStress
consumption = pasture.eatRate × eatRate × (1 + predators.panicTrampling × predatorPressure) × dt/20
recovery    = pasture.recoverRate × (1 − herdDensity) × dt/20
pastureHealth = clamp(pastureHealth − consumption + recovery, pasture.minHealth, pasture.maxHealth)
```

> 捕食者导致的「恐慌踩踏」并入牧场消耗：猎物停食的同时脚下草被踩踏（`panicTrampling`），体现「捕食压力压牧场」的中间态。

### 6.2 消费点（现有公式追加，全部走 `AnimalEcologyEffects` 纯函数）

**肥力**（现有 `fertilityWithManure` 后追加拱土）：
```
cell.fertility = fertilityWithRooting(baseFertility + cowPressure, rooting, niche.rootingFertility)
```

> 拱土破苔藓已在 6.1 的 pass 信号块处理，不在此重复。

**密度上限**（`applyVegetation`，与现有啃食压制并列）：
```
densityTarget ×= pastureMultiplier(pastureHealth)             // 牧场枯竭 → 承载下降（荣枯）
densityTarget ×= (1 − trampling × niche.tramplingSuppression) // 踏草板结 → 承载下降
```

**营养级联**（`applyVegetation` 啃食压制处，作用于 `grazingStress`）：
```
effectiveGrazing = trophicGrazing(grazingStress, predatorPressure, predators.grazeSuppression)
density = suppressedDensity(density, effectiveGrazing, grazing.growthSuppression)
```
> 捕食者在场 → 猎物停食 → `effectiveGrazing` 下降 → 啃食压制减弱 → 植物恢复。这是本设计的核心「活」点。

### 6.3 纯函数抽取（`AnimalEcologyEffects`）

```java
static double trophicGrazing(double grazingStress, double predatorPressure, double grazeSuppression)
   // = max(0, grazingStress × (1 − predatorPressure × grazeSuppression))
static double pastureMultiplier(double pastureHealth)                 // = clamp01(pastureHealth)
static double tramplingSuppression(double density, double trampling, double suppression)
   // = max(0, density × (1 − trampling × suppression))
static double fertilityWithRooting(double base, double rooting, double rootingFertility)
   // = clamp(base + rooting × rootingFertility, 0, 1)
static double stepPasture(double pastureHealth, double grazingStress, double trampling,
                          double herdDensity, double competitionStress, double panicTrampling,
                          double predatorPressure, double eatRate, double recoverRate, double seconds)
   // 见 6.1 公式，返回 clamp 后的新 pastureHealth
static double lerpToward(double current, double target, double k)     // = current + (target − current) × k
static double clamp01(double v)
static double circadianFactor(long dayTime, PeriodKind kind)
```

## 7. 配置校验（EcoConfig.validate 扩展）

`EcoConfig.validate` 追加 `ecology` 校验（`ecology` 为 null → 补 `new EcologySpec()`）：
- `sampleIntervalTicks > 0`；`sampleRadiusChunks ≥ 0`
- 各 `entities` 权重映射非空、所有权重 > 0；实体 ID 能被 `EntityType.get` 解析
- `maxPressure`/`maxDensity`/`maxTrampling`/`maxRooting` ∈ (0,1]；`carryingCapacity > 0`
- `decayRate ≥ 0`；`grazeSuppression`/`panicTrampling`/`competitionStress`/`tramplingSuppression` ∈ [0,1]
- `rootingFertility`/`rootingMossErosion` ≥ 0
- `pasture.eatRate`/`recoverRate` ≥ 0；`pasture.maxHealth ≥ minHealth ≥ 0`
- 时段集合内实体 ID 可解析

## 8. 默认配置

`src/main/resources/weathering/ecosystem-default.json` 新增 `ecology` 段，并同步到 `run/config/weathering/ecosystem.json`（dev 服务器热重载生效）：

```json
"ecology": {
  "sampleRadiusChunks": 1, "sampleIntervalTicks": 200,
  "predators": {
    "predators": { "minecraft:wolf": 0.5, "minecraft:fox": 0.3, "minecraft:cat": 0.2, "minecraft:ocelot": 0.2 },
    "prey":     { "minecraft:sheep": 1.0, "minecraft:rabbit": 1.0, "minecraft:chicken": 1.0, "minecraft:cow": 0.6 },
    "maxPressure": 1.0, "decayRate": 0.004, "grazeSuppression": 0.6, "panicTrampling": 0.3
  },
  "density": {
    "herbivores": { "minecraft:sheep": 1.0, "minecraft:cow": 1.0, "minecraft:rabbit": 0.5, "minecraft:chicken": 0.5 },
    "carryingCapacity": 8.0, "maxDensity": 1.0, "decayRate": 0.01, "competitionStress": 0.5
  },
  "niche": {
    "trampling": { "minecraft:horse": 1.0, "minecraft:sheep": 0.4, "minecraft:cow": 0.5 },
    "rooting":   { "minecraft:pig": 1.0 },
    "maxTrampling": 1.0, "maxRooting": 1.0, "tramplingSuppression": 0.5,
    "rootingFertility": 0.3, "rootingMossErosion": 0.2, "decayRate": 0.004
  },
  "pasture": { "eatRate": 0.02, "recoverRate": 0.01, "maxHealth": 1.0, "minHealth": 0.0 },
  "circadian": {
    "enabled": true,
    "diurnal":     ["minecraft:sheep", "minecraft:cow", "minecraft:chicken", "minecraft:pig", "minecraft:horse", "minecraft:bee", "minecraft:wolf"],
    "nocturnal":   ["minecraft:fox", "minecraft:cat", "minecraft:ocelot"],
    "crepuscular": ["minecraft:rabbit"]
  }
}
```

## 9. 测试与验收

**单元测试**（纯逻辑，`src/test/java/dev/servercontent/weathering/eco/`）：
- `AnimalEcologyEffectsTest`：`trophicGrazing`（捕食压啃食）、`pastureMultiplier`/`tramplingSuppression`、`fertilityWithRooting` clamp、`stepPasture`（消耗−恢复、clamp 边界）、`circadianFactor`（昼/夜/晨昏/关闭）
- `EcoCellTest`：5 新字段 NBT 往返（`pastureHealth` 缺省 1.0，其余缺省 0.0）
- `EcoSpecTest`：`ecology` 段 Gson 解析
- `EcoConfigTest`：`ecology` 校验——合法通过、非法（空权重 / 负权重 / 非法实体 ID / 负 eatRate）报错
- `AnimalEcologyTest`：`applyToCell`（捕食需猎物同时在场、密度超载 clamp、生态位 lerp）

**实机冒烟**（dev 服务器，RCON）：
- 放狼+羊同区块 → `predatorPressure` 上升、草地啃食压制减弱（植物恢复）
- 放一群马在草地 → 草密度下降、`pastureHealth` 回落
- 放猪在苔藓区 → `rooting` 上升、苔藓覆盖回落、肥力上升
- 白天放蜂 vs 夜晚放蜂 → 昼夜因子生效（v1.1 授粉本身不受昼夜门控，仅 ecology 内物种）
- `/weathering status` 显示新字段

**量化**：采样开销并入现有 MSPT 迟滞保护观测；无新增每 tick 高频操作。

## 10. 明确不做（本轮）

- 疾病/瘟疫（用户决定延后；粪肥只保留 v1.1 纯肥力 `cowPressure`）
- 遗传育种/选择育种/幼崽继承/动物 GUI（与纯信号+被动+只用原版冲突）
- 动物 AI 寻路/行为/逐实体追踪（区块级信号足够）
- 昼夜门控 v1.1 的 grazing/pollination（避免回归，仅 ecology 内物种）
- 动物对树/状态迁移方向的影响（本轮只影响密度/腐化/肥力/苔藓/牧场）
- 狐狸吃浆果、新物品/方块/实体
