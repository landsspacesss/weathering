# 基因系统扩展设计

日期：2026-08-04
状态：设计已批准（基因优先，成就系统暂缓）

## 目标

在现有 4 个被动基因基础上新增 6 个基因，让基因系统覆盖**外观 / 运动 / 成长 / 性格**四个维度，形成「有性格」的育种小生态——看得见的（颜色）、跑得动的（速度/跳跃）、长得快的（生长）、有行为差异的（贪吃/感知），同时保持原版机制、Geyser 安全。

约束：只用原版属性/效果/变体/粒子，无新物品、无新实体、无新贴图。

## 基因总表（10 个）

### 现有保留 4 个（不动逻辑，只扩配置）
| 基因 | 作用 | 现有变现 |
|------|------|---------|
| `size` | 体型 | 死亡掉落量乘子 `sizeLootMultiplier` + 可见体型缩放 `SCALE` 属性修饰符（26.2 有 `Attributes.SCALE`）|
| `vitality` | 活力 | 最大生命加成 `vitalityBonus`（`AnimalBehavior.applyVitality` 属性修饰符）|
| `fecundity` | 产仔 | 繁殖冷却缩放 `cooldownScale` |
| `produce` | 产量 | 羊毛/下蛋/挤奶乘子 |

### 新增 6 个
| 基因 | 作用 | 变现方式 | Geyser |
|------|------|---------|--------|
| `speed` | 跑得快 | `MOVEMENT_SPEED` 属性修饰符（倍率）| ✅ |
| `jump` | 跳得高 | `JUMP_STRENGTH` 属性修饰符 | ✅ |
| `growth` | 幼体长得快 | 幼体每 tick 加速 `age` 增长 | ✅ |
| `color` | 有变体动物变色 | 映射原版变体枚举（见下）| ✅ |
| `appetite` | 贪吃 | 调高觅食触发阈值（更早开始吃）、回饱食更多 | ✅ |
| `senses` | 感知 | 放大觅食/逃天敌/狩猎侦测半径 | ✅ |

## 数据模型（AnimalData）

新增 6 个双等位字段，与现有 `sizeA/B` 等一致：

```
public double speedA, speedB;
public double jumpA, jumpB;
public double growthA, growthB;
public double colorA, colorB;
public double appetiteA, appetiteB;
public double sensesA, sensesB;
```

配套 6 个 `phenotype()` 方法（`(A+B)/2.0`）。`toNbt`/`fromNbt` 序列化，旧存档无这些键时走默认 `0.5`（`getDoubleOr` 已兼容，无需迁移）。

## 遗传与野生生成（AnimalGenetics）

- `wild()`：6 个新基因同样随机落在 `[wildAlleleMin, wildAlleleMax]`。
- `inherit()`：每个新等位同样从双亲取一 + 变异，夹紧 `[0,1]`。
- 新增 6 个**表型公式**纯函数：
  - `speedScale(speed, min, max)` → 移动速度倍率
  - `jumpScale(jump, min, max)` → 跳跃强度倍率
  - `growthScale(growth, min, max)` → 幼体成长倍率
  - `colorIndex(color, count)` → 变体索引 `floor(color*count) % count`
  - `appetiteThreshold(appetite, min, max)` → 觅食触发饱食阈值（贪吃→阈值更高→更早开始吃）
  - `sensesRadius(senses, maxBonus)` → 侦测半径加成

## 配置（GeneticsSpec 扩展）

新增字段（沿用现有默认值风格，均可热重载 `/weathering reload`）：

```java
public double speedMin = 0.8;   // 速度倍率下界
public double speedMax = 1.3;   // 速度倍率上界
public double jumpMin = 0.5;    // 跳跃强度倍率下界
public double jumpMax = 1.5;    // 跳跃强度倍率上界
public double growthMin = 1.0;  // 成长倍率下界
public double growthMax = 2.0;  // 成长倍率上界
public double appetiteMin = 0.8; // 觅食触发阈值下界（较懒）
public double appetiteMax = 1.0; // 觅食触发阈值上界（贪吃）
public int    sensesRadiusMax = 8; // 侦测半径最大加成（格）
public double sizeScaleMin = 0.8;  // 体型可见缩放倍率下界（0.5 基因 → 1.0x）
public double sizeScaleMax = 1.2;  // 体型可见缩放倍率上界（高 → 1.2x、低 → 0.8x）
public boolean colorEnabled = true; // 颜色基因开关
```

默认值保证 0.5 基因 ≈ 现状（speed 倍率约 1.05、jump 中性 0.5 → 1.0x ≈ 现状、growth 约 1.5、appetite 0.5 → 阈值 0.9 ≈ 原默认 eatThreshold）。

## 生效位置

### 属性类：speed / jump（AnimalBehavior）
照 `applyVitality` 的 `addOrReplacePermanentModifier` 幂等模式，新增两个固定 id 修饰符：

```java
private static final Identifier SPEED_GENE_ID  = Identifier.fromNamespaceAndPath("weathering","speed_gene");
private static final Identifier JUMP_GENE_ID   = Identifier.fromNamespaceAndPath("weathering","jump_gene");
```

`tick()` 里已有的 `HUNGER_SPEED_ID` 是减速修饰符；`speed` 基因用一个独立固定 id 的 `ADD_MULTIPLIED_TOTAL` 正倍率，两者并存（饿 + 快基因取乘积，符合直觉）。`JUMP_STRENGTH` 同理用乘数修饰符。

### 体型可见缩放：size（AnimalBehavior.applySize）
`SCALE` 属性（26.2 存在）乘数修饰符，固定 id `size_gene`，幂等 `addOrReplacePermanentModifier`。`sizeScaleMin/Max`（默认 0.8/1.2）经 `speedScale(sizePhenotype, ...)` 映射：0.5 基因 → 1.0x（≈ 现状）、1.0 基因 → 1.2x、0.0 基因 → 0.8x。用 `getAttribute(SCALE)` 可能为 null（部分实体未注册该属性），空则跳过不崩。

### 成长：growth（AnimalBehavior.tick）
`initialize` 首次数据时已有基因；`tick()` 里若 `animal.isBaby()` 且基因 > 0，额外减少 `age`（原版 AgeableMob `age` 值每 tick 自增 1，负到 0 成年）。`growth` 倍率映射为每 tick 减 `(growthScale-1)` 额外点，即 `age -= (growthScale-1)` 每 tick，加速成年。无 baby 阶段的动物（蜜蜂等）此基因无效果，安全。

### 颜色：color（AnimalBehavior.initialize + 出生）
`colorPhenotype` → 变体索引，仅对**有原版变体**的动物生效：

| 动物 | 映射 | 实现 |
|------|------|------|
| 兔子 | 8 种毛色 | `Rabbit.Variant` values()[index] |
| 绵羊 | 羊毛色（16 染）| `DyeColor` values()[index]（剪毛重置前设 wool 颜色）|
| 狐狸 | 红/北极 | `Fox.Variant` |
| 鹦鹉 | 5 色 | `Parrot.Variant` |
| 猫 | 项圈图案 | `CatVariant`（未实现，本次范围外）|
| 驯狼 | 项圈色（16 染）| `DyeColor`（已驯服才可见；未实现，本次范围外）|

无变体动物（牛/猪/鸡/羊驼等）只存基因值不影响外观。变体映射用**纯字符串/索引函数**（对照现有 `plantCategoryId` 的 JUnit 测试规避 `ExceptionInInitializerError` 的做法），枚举取值放进跑在真实注册表上下文的方法。

### 性格：appetite / senses（各 Goal）
- `appetite`：`ForageGoal` 的触发饱食阈值从 `b.satiety.lowForageSatiety`（或现有阈值）改为按 `appetiteThreshold(phenotype, ...)` 计算，贪吃→阈值更高→更早开始吃、更频繁觅食；吃到草的回饱食量按 `appetite` 略增（回饱食乘子，本版未实现），同时 `AnimalBehavior.tick` 的饥饿粒子/减速阈值也随贪吃下移（贪吃更饿更快）。
- `senses`：`ForageGoal`/`FleePredatorGoal`/`HuntGoal` 的扫描半径基础值 + `sensesRadius(phenotype, maxBonus)`。

## 稀有基因层（后续可选，本次仅留接口）

本次**不做**稀有/传说基因的完整实现，但在 `GeneticsSpec` 预留字段位（`legendChance`），并在 `AnimalGenetics.wild/inherit` 里预留一处可插入的高值变异分支，避免后续改 `AnimalData` 结构。视觉发光粒子（现有 `DustParticleOptions` 模式）留作后续。

## Geyser 安全

只用原版属性（`MOVEMENT_SPEED`/`JUMP_STRENGTH`）、原版变体枚举、原版粒子。无新物品/实体/贴图。颜色仅映射到原版已有变体。

## 测试

- `AnimalGeneticsTest`：新基因 `wild`/`inherit` 落在范围内、夹紧 `[0,1]`、`phenotype` 均值正确、6 个表型公式边界（0/1/0.5）。
- `GeneticsSpecTest`：默认值加载、配置反序列化、旧存档 `AnimalData.fromNbt` 无新键不崩。
- 纯函数颜色索引测试（不触发注册表）。
- 实机验证：`/weathering genes` 显示 10 基因；观察绵羊/兔颜色变体、跑速差、幼体成长速度、贪吃动物觅食更勤。

## 明确不做（scope 克制）

- `ferocity`（勇猛）：暂缓，后续若想狼狩猎更强再补。
- `docile`（忠诚/易驯服）：涉及驯服逻辑改动，工程量较大，暂缓。
- `luck`/`resilience`/`glow` 独立基因：本次不做。
- `size`/`color` 的可见**体型缩放**：26.2 已有 `Attributes.SCALE`（本次已接入 size 基因），color 无通用体型映射，故不涉及。
- 成就系统：本次不做（已确认基因优先）。
