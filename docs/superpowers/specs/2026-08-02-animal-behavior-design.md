# 动物行为学模块 v1.5 设计文档

- 日期：2026-08-02
- 模块：`weathering`（生态引擎）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容原版 Java 客户端与 Geyser 基岩客户端（仅使用原版实体/方块/物品/粒子）
- 前置：动物互动 v1.1（`AnimalSampler`，见 `2026-08-01-animal-interactions-design.md`）、动物生态被动层 v1.2 设计（`2026-08-02-animal-ecology-design.md`，信号层，未实现）

## 1. 背景与目标

用户从 AMAI / Hungry Animals / Genetic Animals 三个 mod 取"动物行为有趣"的内核，要在 26.2 Fabric 服务端原生实现，延续"世界肉眼可见地活"。v1.1/v1.2 只读动物位置写 `EcoCell` 数值信号，**动物本身行为是静态的**。本轮给动物加真正的行为层（Goal），并**补齐 v1.2 信号层**——两层并存，各自负责不同粒度的生态动态。

**红线（用户确认）**：
- **温和**：饥饿不致死；玩家喂食繁殖永远有效（不门控）
- **宠物豁免**：驯服猫/狗/马/鹦鹉/羊驼保留原版系统，跳过全部野生行为；猫狗专属行为**本轮不做**，好感度只作纯数值预留
- **只加不改**：觅食只吃自然植物（短草/高草/花），不拆玩家方块；全部原版实体/物品，Geyser 安全
- **性能克制**：行为扫描节流 + 半径上限；信号层沿用低频采样

## 2. 范围

### 本轮做

**行为层**（实体级，主动）：
- 四行为包：觅食 / 躲避天敌 / 昼夜作息 / 群居
- 温和饱食（0~1，随时间衰减，吃草/被喂恢复；门控只作用于自主繁殖）
- 轻量遗传（4 基因 × 双等位基因：size / vitality / fecundity / produce）
- 野生自主繁殖（吃饱 + 不拥挤 → 自动发情，交配走原版 `BreedGoal`）
- 宠物豁免（驯服动物跳过野生行为）
- 好感度（纯数值，喂食累加，命令/紫水晶片可见，为猫狗预留）
- 查看：`/weathering genes [目标]` + 紫水晶片右键动物

**信号层（v1.2，区块级，被动）**：按 `2026-08-02-animal-ecology-design.md` 实现（`EcoCell` +5 信号 + `AnimalEcology` 采样器 + `AnimalEcologyEffects` 消费）。

### 明确不做（本轮）

- 猫狗专属行为（讨食/跟随/忠诚光环）——好感度只记录，为将来预留
- 好感度实际效果（bonded 驯化机制）
- 疾病/瘟疫、视觉体型缩放（26.2 无 `setScale`）、驯服新物种、动物对树的影响、狐狸吃浆果
- 玩家喂食繁殖门控（保原版）
- 新物品/方块/实体/纹理

## 3. 架构决策

**两层生态（用户选方案 B）**——信号层是"场"（区块级数值场），行为层是"个体"（每只动物的具体行动）。两者通过明确接口互相读写。

```
                 ┌─────────────────────────────┐
   AnimalEcology │ 信号层（区块级场）            │
   采样器         │ EcoCell: predatorPressure     │
                 │   herdDensity trampling       │
                 │   rooting pastureHealth        │
                 │  → processChunk 消费           │
                 └──────────┬──────────────────┘
                            │ 信号→行为：危险场高→警觉
                            │          拥挤场高→群散/停繁殖
                            │          草场丰→觅食偏好
                            ▼
                 ┌─────────────────────────────┐
   四行为 Goal    │ 行为层（实体级个体）          │
   AnimalData     │ 觅食/躲避/夜息/群居/自主繁殖   │
   (饱食+基因+    │ 饱食 + 遗传 + 好感度         │
    好感)         │ 行为→信号：真实吃草扣         │
                 │   pastureHealth，产仔喂密度    │
                 └─────────────────────────────┘
```

**防双计护栏**：
- `grazingStress`（v1.1）是统计压力，真实吃草是事件，两者独立——吃草只扣 `pastureHealth`，不再额外压生长上限
- `trampling` 信号不叠加行为层（信号层靠采样计数已够），避免同一压力算两遍
- 饱食门控只作用于自主繁殖，玩家喂食繁殖照原版

**性能**：Goal 扫描节流（10~40 tick）+ 半径上限（≤8 格）；信号层每 10 秒低频采样；`Mob.tick()` 每 tick 只加一次闩判断。

## 4. 行为层组件

### 4.1 四行为 + 自主繁殖 + 捕食

| Goal | 适用 | 机制 | 优先级 |
|---|---|---|---|
| `FleePredatorGoal` | 猎物（prey） | 见配置天敌逃跑（`DefaultRandomPos.getPosAway`）；predatorPressure 高→更警觉（半径/速度上调） | 1 |
| `AutoBreedGoal` | 成年动物 | 吃饱 + herdDensity < 承载量 + 附近有同种成年伙伴 → 自动发情（`setInLoveTime(600)`），交配走原版 `BreedGoal` | 2 |
| `NightRestGoal` | 全部动物（restAtNight） | 夜晚站定（MOVE flag 压住游荡），白天恢复 | 3 |
| `ForageGoal` | foragers | 饱食 < 阈值时找附近草/花走过去吃（真实消费、扣 pastureHealth、+饱食）；优先去 pastureHealth 高区块 | 4 |
| `FlockFollowGoal` | herders | 同种成年松散聚群；herdDensity 高→不扎堆 | 5 |
| `HuntGoal` | 捕食者 | `NearestAttackableTargetGoal` 追杀配置猎物 | targetSelector 3 |

**行为注册**：`AnimalBehaviorMixin` 在 `Mob.tick()` HEAD 懒注册（@Unique 闩），仅对 `Animal` 且非宠物、且其类型在行为配置中列出时添加 Goal。

### 4.2 饱食（温和）

- 字段：0~1，默认 0.7；随时间衰减（`decayPerSecond`），吃草/被喂恢复
- 门控：**只作用于自主繁殖**（`AutoBreedGoal.canUse` 需饱食 ≥ 阈值）；玩家喂食 `setInLove` 永不受阻
- 繁殖成本：`finalizeSpawnChildFromBreeding` 时父母各扣 `breedingCost`（0.3）——连生需再觅食/喂食
- 喂幼崽：`ageUp` 按饱食缩放生长速度（0.8~1.2×）
- 视觉提示：饱食 < `lowParticleSatiety`（0.25）偶发微弱暗绿粒子；< `lowSpeedSatiety`（0.15）移速降低（临时属性修正）

### 4.3 遗传（4 基因 × 双等位基因）

每基因两个等位基因（各 0~1），表型 = 两者平均。后代各取一亲一 allele + 随机变异（`mutationRate`/`mutationMagnitude`）。野生生成随机落在 `wildAlleleMin`~`wildAlleleMax`（0.2~0.8），给选择育种留空间。

| 基因 | 效果 | 实现 |
|---|---|---|
| `size` 体型 | 死亡掉落量 ×（0.7~1.6） | `dropFromLootTable` consumer 包裹（`LootScaleMixin`，require=0 软注入） |
| `vitality` 活力 | 最大生命 +（0~6 颗心） | `AttributeInstance.addOrReplacePermanentModifier`，一次应用 |
| `fecundity` 产仔 | 繁殖冷却 ×（0.6~1.4） | @Redirect `setAge(6000)` 缩放 |
| `produce` 产量 | 羊毛量 / 下蛋频率 / 牛奶量 | 羊 `shear` / 鸡蛋计时 / 牛 `mobInteract` 三个小拦截（配置开关） |

### 4.4 宠物豁免

`BehaviorExempt.isVanillaPet(Mob)`：驯服的 Wolf/Cat/Parrot/AbstractHorse/Llama → 跳过全部行为层 Goal（不自主繁殖/不群居/不夜息/不逃跑/不追杀）。饱食衰减 + 遗传照常（喂食/配种仍受饱食与基因影响）。因默认行为配置不含这些物种，此为防御性守卫。

### 4.5 好感度（纯数值预留）

- 每只动物按玩家记录 `Map<UUID, double>`（0~1，喂食 +`feedAmount`）
- v1 无实际效果；命令/紫水晶片可见。为将来猫狗忠诚/讨食系统打地基

### 4.6 查看方式

- `/weathering genes [目标]`：显示目标动物的 4 基因（表型 + 等位）、饱食、好感度
- **紫水晶片右键动物**：聊天栏显示同样信息。实现走 `Animal.mobInteract` mixin（HEAD 拦截，返回 SUCCESS），**不注册 UseBlock/UseItem 事件**（绕开 26.2 "右键回调干扰方块放置"的坑）。`amethyst_shard` 是原版物品，Geyser 安全

## 5. 信号层（v1.2，补齐）

按 `2026-08-02-animal-ecology-design.md` §3-§8 实现：
- `AnimalEcology` 采样器（仿 `AnimalSampler`）：每 `sampleIntervalTicks`（200）扫玩家 ±radius 区块，按类型计数捕食者/猎物/草食兽/生态位物种 → 写 `EcoCell` 信号
- `EcoCell` +5 字段：`predatorPressure` / `herdDensity` / `trampling` / `rooting` / `pastureHealth`
- `AnimalEcologyEffects` 纯函数：`trophicGrazing`（营养级联压啃食）、`pastureMultiplier`（牧场缩放生长上限）、`tramplingSuppression`、`fertilityWithRooting`（拱土增肥）、`stepPasture`（消耗−恢复）、`lerpToward`、`circadianFactor`（昼夜）
- `processChunk` 集成：信号衰减 + pasture 连续更新 + 消费到密度/肥力/苔藓
- `EcoSpec` 新增 `ecology` 段（predators / density / niche / pasture / circadian）

## 6. 数据模型

- `EcoCell` +5 字段（见 v1.2 文档 §4.1），`toNbt`/`fromNbt`（缺省：pastureHealth 1.0，其余 0.0）
- `AnimalData`（新，Fabric Attachment `weathering:animal_data`，CompoundTag，镜像 `EcoChunkStorage` 模式）：
  - `satiety` double
  - 8 个基因等位：`size_a/b` `vitality_a/b` `fecundity_a/b` `produce_a/b`（各 0~1）
  - `favor` Map<UUID, double>（嵌套 CompoundTag 序列化）
- `EcoSpec` 新增 `behavior` 段 + `AnimalDataStorage` 注册

## 7. 配置

### 7.1 `behavior` 段（新，默认配置）

```json
"behavior": {
  "enabled": true,
  "predation": { "minecraft:wolf": ["minecraft:sheep","minecraft:cow","minecraft:rabbit"], "minecraft:fox": ["minecraft:chicken","minecraft:rabbit"] },
  "foragers": ["minecraft:sheep","minecraft:cow","minecraft:rabbit","minecraft:chicken","minecraft:pig"],
  "herders": ["minecraft:sheep","minecraft:cow"],
  "restAtNight": true,
  "forage": { "scanIntervalTicks": 20, "radius": 8, "eatThreshold": 0.9, "eatRestore": 0.15, "cooldownTicks": 100 },
  "flee": { "scanIntervalTicks": 10, "radius": 8, "walkSpeed": 1.2, "sprintSpeed": 1.7, "safeDistance": 12 },
  "flock": { "scanIntervalTicks": 40, "radius": 6, "minDist": 2.0, "maxDist": 3.5 },
  "autoBreed": { "satietyThreshold": 0.7, "scanIntervalTicks": 40, "radius": 8 },
  "satiety": { "initial": 0.7, "decayPerSecond": 0.0005, "breedingCost": 0.3, "feedRestore": 0.2, "lowParticleSatiety": 0.25, "lowSpeedSatiety": 0.15, "growthSpeedMin": 0.8, "growthSpeedMax": 1.2 },
  "genetics": { "enabled": true, "mutationRate": 0.1, "mutationMagnitude": 0.05, "wildAlleleMin": 0.2, "wildAlleleMax": 0.8, "sizeLootMin": 0.7, "sizeLootMax": 1.6, "vitalityMaxHearts": 6.0, "cooldownMin": 0.6, "cooldownMax": 1.4, "produceSheep": true, "produceChicken": true, "produceCow": true },
  "favor": { "feedAmount": 0.05 },
  "queryItem": "minecraft:amethyst_shard"
}
```

### 7.2 `ecology` 段（v1.2，见该设计文档 §8）

### 7.3 校验（`EcoConfig.validate`）

`behavior` 与 `ecology` 段：实体 ID 可解析（`namespace:path`）、各 interval > 0、radius ≥ 0、各概率/数值在合理区间、predation 边引用的实体 ID 合法、`queryItem` 可解析且非空。错误收集为 `List<String>`（沿用现有模式）。

## 8. 关键 mixin 接口（全部服务端，`weathering.mixins.json`）

1. `AnimalBehaviorMixin` @Mixin(Mob)：`tick()` HEAD——懒注册行为 Goal（@Unique 闩，仅 Animal 且非宠物）、饱食衰减（每 20 tick）、vitality 属性应用（一次）、饥饿粒子/减速计时。`require=1`
2. `AnimalBreedingMixin` @Mixin(Animal)：`setInLove` HEAD（喂食 → satiety+feedRestore、favor+feedAmount，不门控）、`finalizeSpawnChildFromBreeding` HEAD（遗传注入 offspring + 父母扣 breedingCost）+ @Redirect 两个 `setAge(6000)` 按 fecundity 缩放、`mobInteract` HEAD（紫水晶片查询，返回 SUCCESS）。`require=1`
3. `AgeableGrowthMixin` @Mixin(AgeableMob)：`ageUp(int,boolean)` HEAD——按饱食缩放喂食生长。`require=1`
4. `LootScaleMixin` @Mixin(LivingEntity)：`dropFromLootTable(...,Consumer)` @ModifyArg 包裹 consumer 按 size 缩放掉落（仅 Animal + 有基因）。`require=0`（软注入，签名漂移不炸服）

`fabric.mod.json` 加 `"mixins": ["weathering.mixins.json"]`。

## 9. 文件结构

```
src/main/java/dev/servercontent/weathering/
├── mixin/
│   ├── AnimalBehaviorMixin.java
│   ├── AnimalBreedingMixin.java
│   ├── AgeableGrowthMixin.java
│   └── LootScaleMixin.java
├── animal/
│   ├── AnimalData.java            (POJO + NBT)
│   ├── AnimalDataStorage.java     (AttachmentRegistry)
│   ├── AnimalGenetics.java        (纯函数)
│   ├── SatietyModel.java          (纯函数)
│   ├── FavorModel.java            (纯函数)
│   ├── BehaviorExempt.java        (isVanillaPet)
│   ├── BehaviorGoals.java         (按 spec 给 mob 构建 Goal)
│   └── goal/
│       ├── ForageGoal.java
│       ├── FleePredatorGoal.java
│       ├── NightRestGoal.java
│       ├── FlockFollowGoal.java
│       ├── AutoBreedGoal.java
│       └── HuntGoal.java
└── eco/
    ├── AnimalEcology.java         (v1.2 采样器)
    ├── AnimalEcologyEffects.java  (v1.2 纯函数)
    └── EcoCell.java               (+5 字段)
```

`EcoSpec`/`EcoConfig`/`WeatheringRuntime`/`WeatheringCommands` 相应扩展；`ecosystem-default.json` + `run/config/weathering/ecosystem.json` 加两段。

## 10. 测试与验收

**单元测试**（纯逻辑，`src/test/java/dev/servercontent/weathering/`）：
- `SatietyModelTest`：衰减/恢复/繁殖成本/生长缩放 clamp 边界
- `AnimalGeneticsTest`：野生等位区间、继承（各取一亲）、变异夹紧、表型平均、掉落/血量/冷却/产量公式
- `FavorModelTest`：累加/clamp/多玩家隔离
- `AnimalEcologyEffectsTest`：v1.2 纯函数（营养级联/牧场/拱土/昼夜）
- `EcoSpecTest` / `EcoConfigTest`：behavior+ecology 段解析与校验（非法 ID/负值报错）

**实机冒烟**（dev 服务器，RCON）：
- 放羊在草地 → 吃草、饱食上升、`/weathering genes` 可见
- 放狼近羊 → 羊逃跑；放狐狸近鸡 → 鸡逃跑
- 夜晚 → 羊站定；白天恢复
- 两只吃饱羊在空旷处 → 自主繁殖，幼崽基因继承；`/weathering genes` 看双亲→幼崽
- 围栏拥挤（herdDensity 超）→ 自主繁殖停止
- 紫水晶片右键羊 → 聊天栏基因+饱食+好感
- 高 size 牛死亡 → 掉落更多；喂食 → 好感 +0.05
- 饿羊 → 暗绿粒子 + 移速降
- `/weathering status` 显示新信号

**量化**：行为扫描并入现有 MSPT 迟滞保护观测；无新增每 tick 高频操作（除闩判断）。
