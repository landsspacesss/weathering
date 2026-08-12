# 动物行为学扩展：寿命 + 饮食分化 + 捕食链改进 设计

日期：2026-08-11
状态：设计已批准（A 寿命 / B 饮食 / C 捕食链）

## 目标

借鉴两参考 mod（HungryAnimals / Animal-Wellness）的动物行为学，给 weathering 加三块更真实的动物行为：

- **A. 寿命系统**：所有 `Animal` 子类有寿命，受新 `longevity` 基因影响，到寿老死（驯服宠物豁免）
- **B. 物种饮食分化**：每物种吃特定植物（用原版标签），错开觅食目标、减少跨物种扎堆
- **C. 捕食链改进**：补狐狸捕食、捕食者不猎幼崽、狼群群体狩猎

约束：只用原版机制（标签/方块/属性），无新物品/实体/贴图，Geyser 安全。配置全走 `ecosystem.json` + `/weathering reload`。

## 覆盖动物范围（26.2 实核，`Animal` 子类）

行为层 `AnimalBehaviorMixin` 作用于 `net.minecraft.world.entity.animal.Animal`，覆盖 ~26 种（经 javap 核实 superclass）：

家畜：牛 cow / 哞菇 mooshroom / 羊 sheep / 猪 pig / 鸡 chicken / 兔 rabbit
马科：马 horse / 驴 donkey / 骡 mule / 羊驼 llama / 行商羊驼 trader_llama / 骷髅马 / 僵尸马（亡灵，排除）
猫犬：猫 cat（TamableAnimal→Animal）/ 豹猫 ocelot / 狼 wolf
野生：狐 fox / 熊猫 panda / 北极熊 polar_bear / 山羊 goat / 骆驼 camel / 嗅探兽 sniffer / 犰狳 armadillo / 鹦鹉 parrot / 青蛙 frog
水陆：美西螈 axolotl / 海龟 turtle / 快乐恶魂 happyghast / 鹦鹉螺 nautilus（TamableAnimal→Animal，水生）

**不覆盖**（非 Animal）：海豚/蝌蚪/鱼/鱿鱼/傀儡/悦灵。

## A. 寿命系统

### 数据模型
- `AnimalData` 新增**寿命计数器** `lifeTicks`（double，累计已存活 tick）+ 新基因 `longevityA/B` + `longevityPhenotype()`。NBT 序列化，旧存档无键走默认（0 起步/0.5 基因）。

### 配置（`EcoSpec.LifespanSpec`，behavior 下）
```java
public boolean enabled = true;
public long baseTicks = 60000;      // 通用基础寿命（tick，约 50 分钟现实），可调
public double longevityMin = 0.5;   // longevity 基因倍率下界
public double longevityMax = 1.5;   // 倍率上界
public boolean tamedExempt = true;  // 驯服宠物豁免老死
public double oldFraction = 0.8;    // 存活超过基础寿命的此比例即入老年期
public double oldHpDrainPerSecond = 0.2;  // 老年期每秒掉血
```

### 生效位置（`AnimalBehavior.tick`，每 20 tick）
1. **初始化**：首次数据时 `lifeTicks = 0`，写入 longevity 基因。
2. **计数**：每 tick 调用累计 `lifeTicks += (20/20)`（即每秒 +1）。
3. **计算寿命**：`maxTicks = (long)(baseTicks * longevityScale(longevityPhenotype(), longevityMin, longevityMax))`。
4. **生命阶段**：
   - 幼年：vanilla `isBaby()`（age<0）
   - 成年：`lifeTicks < maxTicks * oldFraction`
   - 老年：`lifeTicks >= maxTicks * oldFraction` 且未死
5. **老年效果**：老年动物 `autoBreed` 禁止、生产类（羊毛/蛋/奶）倍率降低；每 tick 掉血 `oldHpDrainPerSecond`（经 `hurtServer` 虚空/老死伤害源，非暴力）。
6. **死亡**：`lifeTicks >= maxTicks` 时按老年掉血自然死（若 `tamedExempt` 且 `TamableAnimal.isTame()` → 跳过，lifeTicks 封顶不再累积，不老死）。
7. **亡灵排除**：`isInvertedHealAndHarm()` 的动物（骷髅/僵尸马）不参与寿命。

### 基因（`AnimalGenetics`）
- 新增第 11 基因 `longevity`，`wild()`/`inherit()` 加双等位，`toNbt`/`fromNbt`。
- 表型公式：`longevityScale(longevity, min, max) = min + (max-min)*clamp(longevity,0,1)`。
- 配置文件 + 校验 + 默认 json 同步。

## B. 物种饮食分化

### 配置（`EcoSpec.DietSpec`，behavior 下）
```java
public boolean enabled = true;
// 每物种 → 该物种可食的"食物条目"（原版方块标签 或 weathering 伪标签）
public Map<String, List<String>> diet = { /* 见下表 */ };
```
食物条目：
- **原版方块标签**：`minecraft:small_flowers` / `minecraft:flowers` / `minecraft:crops` / `minecraft:moss_blocks` / `minecraft:cave_vines`
- **weathering 伪标签**：`weathering:grass`（short_grass/tall_grass/fern/large_fern/**moss_carpet**）、`weathering:berry`（sweet_berry_bush 成熟丛）

### 默认饮食表（只列 forager 草食）
| 物种 | 食物条目 |
|------|---------|
| 牛 | weathering:grass, minecraft:flowers |
| 羊 | weathering:grass, minecraft:small_flowers |
| 猪 | weathering:grass, minecraft:crops, minecraft:moss_blocks |
| 鸡 | minecraft:crops |
| 兔 | weathering:grass, minecraft:small_flowers |
| 马/驴/骡 | weathering:grass, minecraft:crops |
| 羊驼/行商羊驼 | weathering:grass |
| 山羊 | weathering:grass, minecraft:flowers |
| 骆驼 | weathering:grass |
| 狐 | weathering:berry, minecraft:small_flowers |

**moss_carpet 归 `weathering:grass`**（可食）；**moss_block 归 `minecraft:moss_blocks`**（受既有 `eatsMoss` 门控，默认关）。

### 生效位置（`ForageGoal.findPlant`）
- 目标筛选改为：先取该物种 `diet` 列表，`scan` 时匹配「属于任一配置标签/伪标签的方块」。
- 标签匹配：`TagKey.create(Registries.BLOCK, id)` 得 `TagKey<Block>` + `blockState.is(tagKey)`（原版标签）；`weathering:` 前缀条目走硬编码方块判断（伪标签）。
- 物种无 diet 配置 → 回退现有一套（grass/flower，向后兼容）。
- 沿用**随机扫描起点**（`wrapOffset`，已实现）——每物种只在其 diet 内随机选目标，进一步错开。

## C. 捕食链改进

### 1. 补狐狸捕食
- `behavior.predation` 加：`"minecraft:fox": ["minecraft:rabbit", "minecraft:chicken"]`（原版狐猎兔/鸡）。
- `predatorMeat.items` 狐狸也能吃（`#minecraft:wolf_food` 或加 `#minecraft:fox_food` 若存在）。

### 2. 不猎幼崽（`HuntGoal`）
- `HuntGoal` 目标 Predicate 加 `!(target instanceof AgeableMob && ((AgeableMob) target).isBaby())`——捕食者不猎幼崽（照 HungryAnimals `age<0` 排除）。

### 3. 群体狩猎（`HuntGoal` herding）
- 新配置 `behavior.huntHerding = true`（狼群）。
- `HuntGoal.start()` 时：若开启 herding，通知半径内（如 12 格）同类捕食者把 `setTarget` 设为同一猎物（`alertOthers`，照 HungryAnimals）。
- 参与的同种捕食者也满足「不饿才捕」门控。

## Geyser 安全
全程原版标签/方块/实体/伤害源（老死用 `damageSources().genericKill()` 或虚空类），无新内容。

## 测试
- 纯函数：`longevityScale` 边界（0/0.5/1）、`AnimalData` 新旧 NBT 兼容（lifeTicks/longevity 键）、diet 标签匹配纯函数、`HuntGoal` 幼崽排除判定。
- 配置：`LifespanSpec`/`DietSpec` 默认值 + 反序列化 + 校验（baseTicks 非负、倍率 min≤max）。
- 实机：`/weathering genes` 显示 11 基因；观察老死、饮食错开、狼不猎幼崽、狼群围猎、狐狸捕兔。

## 明确不做（写进实施计划备注）
- 特殊动物饮食：熊猫竹 / 嗅探兽种子 / 海龟海草 / 肉食动物植物饮食——延迟，不做。
- `grass_block` 被吃转 `dirt`（原版风格）——延迟，不做。
- 捕食链 chance/check_sight 参数、孕期/性别、口渴、逃玩家、粪/避秽、亲和系统——不做（参考 mod 其它特性）。
