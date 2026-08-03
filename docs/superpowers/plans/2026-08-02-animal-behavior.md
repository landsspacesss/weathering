# 动物行为学模块 v1.5 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给被动动物加行为层（觅食/躲避天敌/昼夜作息/群居 + 温和饱食 + 4 基因遗传 + 野生自主繁殖 + 好感度预留 + 紫水晶片查询），并补齐 v1.2 信号层（EcoCell +5 信号），两层通过真实吃草扣 pastureHealth 等接口互喂。

**Architecture:** 信号层（区块级场，v1.2 设计）在 `eco` 包补齐；行为层（实体级个体）新增 `animal` 包 + `mixin` 包（4 个 mixin 注入 Mob/Animal/AgeableMob/LivingEntity）。全部数据驱动（`ecosystem.json` 的 `ecology` + `behavior` 段），规则型 Goal，原版实体 + Fabric Attachment，Geyser 安全。

**Tech Stack:** Minecraft 26.2 / Fabric / Yarn / Java 25 / Mixin / Fabric Attachment API / JUnit 5

**构建命令**（仓库根目录）：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`（单任务验证）、`./gradlew.bat test`（全量测试）。所有 Java 编译以这两条为准。

**设计文档：** `docs/superpowers/specs/2026-08-02-animal-behavior-design.md`（行为层）+ `docs/superpowers/specs/2026-08-02-animal-ecology-design.md`（信号层）。

**关键 26.2 Yarn 接口备忘**（已验证）：
- Goal 注册：`goalSelector.addGoal(int, Goal)`；`Mob.registerGoals()` 被子类覆盖，行为 Goal 用 `Mob.tick()` HEAD mixin 懒注册
- 繁殖：`Animal.setInLove(Player)`、`Animal.setInLoveTime(int)`、`Animal.isInLove()`、`Animal.finalizeSpawnChildFromBreeding(ServerLevel, Animal, AgeableMob)`、`Animal.canMate(Animal)`、`AgeableMob.setAge(int)`、`AgeableMob.ageUp(int, boolean)`、`AgeableMob.isBaby()`
- 属性：`AttributeInstance.addOrReplacePermanentModifier(AttributeModifier)`、`removeModifier(Identifier)`；`new AttributeModifier(Identifier, double, Operation)`；`Attributes.MAX_HEALTH`/`MOVEMENT_SPEED`
- 实体查询：`level.getEntities(EntityTypeTest.forClass(X.class), AABB, Predicate)` 返回 `List<X>`
- 掉落：`LivingEntity.dropFromLootTable(ServerLevel, DamageSource, boolean, ResourceKey, Consumer<ItemStack>)` 内部调 `LootTable.getRandomItems(params, seed, consumer)`
- 夜晚：`level.getOverworldClockTime() % 24000L >= 13000L`（26.2 无 `getDayTime()`，用 Overworld 时钟总 tick）
- 原版宠物：`Wolf.isTame()`、`Cat.isTame()`、`Parrot.isTame()`、`AbstractHorse.isTame()`、`Llama.isTame()`；`OwnableEntity.getOwner()`
- `Math.clamp(double,double,double)`（Java 21+，本项目 Java 25）
- Attachment：`AttachmentRegistry.createPersistent(Identifier, CompoundTag.CODEC)`，目标 cast 成 `AttachmentTarget`

---

### Task 1: 信号层数据模型（EcoCell +5 + EcoSpec.ecology + 校验）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoCell.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java`（若不存在则建）

- [ ] **Step 1: EcoCell 加 5 个信号字段 + NBT 往返**

`EcoCell.java` 在 `cowPressure` 之后加：
```java
public double predatorPressure = 0.0;
public double herdDensity = 0.0;
public double trampling = 0.0;
public double rooting = 0.0;
public double pastureHealth = 1.0;
```
`toNbt()` 在 `cowPressure` 之后加：
```java
tag.putDouble("predatorPressure", predatorPressure);
tag.putDouble("herdDensity", herdDensity);
tag.putDouble("trampling", trampling);
tag.putDouble("rooting", rooting);
tag.putDouble("pastureHealth", pastureHealth);
```
`fromNbt()` 在 `cowPressure` 之后加：
```java
cell.predatorPressure = tag.getDoubleOr("predatorPressure", 0.0);
cell.herdDensity = tag.getDoubleOr("herdDensity", 0.0);
cell.trampling = tag.getDoubleOr("trampling", 0.0);
cell.rooting = tag.getDoubleOr("rooting", 0.0);
cell.pastureHealth = tag.getDoubleOr("pastureHealth", 1.0);
```

- [ ] **Step 2: EcoSpec 加 `ecology` 段 + replaceWith**

`EcoSpec.java` 顶层字段（`animals` 之后）：
```java
public EcologySpec ecology;
```
`replaceWith` 加一行：`this.ecology = next.ecology;`

`EcoSpec` 内新增嵌套类（放在 `AnimalsSpec` 之后）：
```java
/** 动物生态被动层（v1.2）：区块级"场"信号。 */
public static final class EcologySpec {
	public int sampleRadiusChunks = 1;
	public int sampleIntervalTicks = 200;
	public PredatorSpec predators;
	public DensitySpec density;
	public NicheSpec niche;
	public PastureSpec pasture;
	public CircadianSpec circadian;
}

/** 食物链：捕食者在场 → 猎物停食 → 植物恢复（营养级联）。 */
public static final class PredatorSpec {
	public Map<String, Double> predators = new java.util.HashMap<>();
	public Map<String, Double> prey = new java.util.HashMap<>();
	public double maxPressure = 1.0;
	public double decayRate = 0.004;
	public double grazeSuppression = 0.6;
	public double panicTrampling = 0.3;
}

/** 密度依赖：草食兽数量超承载量 → 抢食 + 牧场枯竭。 */
public static final class DensitySpec {
	public Map<String, Double> herbivores = new java.util.HashMap<>();
	public double carryingCapacity = 8.0;
	public double maxDensity = 1.0;
	public double decayRate = 0.01;
	public double competitionStress = 0.5;
}

/** 生态位：马/羊/牛踏草退化，猪拱土翻土。 */
public static final class NicheSpec {
	public Map<String, Double> trampling = new java.util.HashMap<>();
	public Map<String, Double> rooting = new java.util.HashMap<>();
	public double maxTrampling = 1.0;
	public double maxRooting = 1.0;
	public double tramplingSuppression = 0.5;
	public double rootingFertility = 0.3;
	public double rootingMossErosion = 0.2;
	public double decayRate = 0.004;
}

/** 牧场再生（借鉴 Hungry Animals）：啃食消耗，随时间恢复。 */
public static final class PastureSpec {
	public double eatRate = 0.02;
	public double recoverRate = 0.01;
	public double maxHealth = 1.0;
	public double minHealth = 0.0;
}

/** 昼夜节律：物种 → 活跃时段。 */
public static final class CircadianSpec {
	public boolean enabled = true;
	public Set<String> diurnal = new java.util.HashSet<>();
	public Set<String> nocturnal = new java.util.HashSet<>();
	public Set<String> crepuscular = new java.util.HashSet<>();
}
```

- [ ] **Step 3: EcoConfig 校验 `ecology` 段**

`EcoConfig.validate()` 在 `animals` 校验块之后加：
```java
if (spec.ecology == null) {
	spec.ecology = new EcoSpec.EcologySpec();
}
EcoSpec.EcologySpec ecology = spec.ecology;
if (ecology.sampleIntervalTicks <= 0) {
	errors.add("ecology.sampleIntervalTicks 必须为正");
}
if (ecology.sampleRadiusChunks < 0) {
	errors.add("ecology.sampleRadiusChunks 不能为负");
}
if (ecology.predators == null) ecology.predators = new EcoSpec.PredatorSpec();
if (ecology.density == null) ecology.density = new EcoSpec.DensitySpec();
if (ecology.niche == null) ecology.niche = new EcoSpec.NicheSpec();
if (ecology.pasture == null) ecology.pasture = new EcoSpec.PastureSpec();
if (ecology.circadian == null) ecology.circadian = new EcoSpec.CircadianSpec();
validateAnimalWeights(errors, "ecology.predators.predators", ecology.predators.predators);
validateAnimalWeights(errors, "ecology.predators.prey", ecology.predators.prey);
validateAnimalWeights(errors, "ecology.density.herbivores", ecology.density.herbivores);
validateAnimalWeights(errors, "ecology.niche.trampling", ecology.niche.trampling);
validateAnimalWeights(errors, "ecology.niche.rooting", ecology.niche.rooting);
if (ecology.predators.maxPressure <= 0.0 || ecology.predators.maxPressure > 1.0) {
	errors.add("ecology.predators.maxPressure 超出 (0,1]");
}
if (ecology.predators.decayRate < 0.0 || ecology.density.decayRate < 0.0 || ecology.niche.decayRate < 0.0) {
	errors.add("ecology 衰减率不能为负");
}
if (ecology.predators.grazeSuppression < 0.0 || ecology.predators.grazeSuppression > 1.0) {
	errors.add("ecology.predators.grazeSuppression 超出 [0,1]");
}
if (ecology.predators.panicTrampling < 0.0 || ecology.predators.panicTrampling > 1.0) {
	errors.add("ecology.predators.panicTrampling 超出 [0,1]");
}
if (ecology.density.carryingCapacity <= 0.0) {
	errors.add("ecology.density.carryingCapacity 必须为正");
}
if (ecology.density.maxDensity <= 0.0 || ecology.density.maxDensity > 1.0) {
	errors.add("ecology.density.maxDensity 超出 (0,1]");
}
if (ecology.density.competitionStress < 0.0 || ecology.density.competitionStress > 1.0) {
	errors.add("ecology.density.competitionStress 超出 [0,1]");
}
if (ecology.niche.maxTrampling <= 0.0 || ecology.niche.maxTrampling > 1.0
	|| ecology.niche.maxRooting <= 0.0 || ecology.niche.maxRooting > 1.0) {
	errors.add("ecology.niche.maxTrampling/maxRooting 超出 (0,1]");
}
if (ecology.niche.tramplingSuppression < 0.0 || ecology.niche.tramplingSuppression > 1.0) {
	errors.add("ecology.niche.tramplingSuppression 超出 [0,1]");
}
if (ecology.niche.rootingFertility < 0.0 || ecology.niche.rootingMossErosion < 0.0) {
	errors.add("ecology.niche.rooting 参数不能为负");
}
if (ecology.pasture.eatRate < 0.0 || ecology.pasture.recoverRate < 0.0) {
	errors.add("ecology.pasture 速率不能为负");
}
if (ecology.pasture.minHealth < 0.0 || ecology.pasture.maxHealth < ecology.pasture.minHealth) {
	errors.add("ecology.pasture 区间非法");
}
```
加一个 helper（复用现有 `validateAnimalWeights` 的风格，用于 `Set<String>` 列表校验）：
```java
private static void validateEntitySet(List<String> errors, String name, Set<String> ids) {
	if (ids == null) {
		return;
	}
	for (String id : ids) {
		if (id == null || id.isBlank()) {
			errors.add(name + " 存在空实体 ID");
			continue;
		}
		if (id.indexOf(':') < 0 || Identifier.tryParse(id) == null) {
			errors.add(name + " 实体 ID 必须为 namespace:path 完整形式：" + id);
		}
	}
}
```
在 `circadian` 上调用：
```java
validateEntitySet(errors, "ecology.circadian.diurnal", ecology.circadian.diurnal);
validateEntitySet(errors, "ecology.circadian.nocturnal", ecology.circadian.nocturnal);
validateEntitySet(errors, "ecology.circadian.crepuscular", ecology.circadian.crepuscular);
```

- [ ] **Step 4: 写测试并跑**

`src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java`（若已有则追加）：
```java
package dev.servercontent.weathering.eco;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class EcoCellTest {
	@Test
	void ecologyFieldsRoundTripWithDefaults() {
		EcoCell cell = new EcoCell();
		assertEquals(1.0, cell.pastureHealth, 1e-9);
		cell.predatorPressure = 0.4;
		cell.herdDensity = 0.6;
		cell.trampling = 0.2;
		cell.rooting = 0.1;
		cell.pastureHealth = 0.3;
		EcoCell back = EcoCell.fromNbt(cell.toNbt());
		assertEquals(0.4, back.predatorPressure, 1e-9);
		assertEquals(0.6, back.herdDensity, 1e-9);
		assertEquals(0.2, back.trampling, 1e-9);
		assertEquals(0.1, back.rooting, 1e-9);
		assertEquals(0.3, back.pastureHealth, 1e-9);
	}

	@Test
	void newCellDefaultsPastureHealthToOne() {
		EcoCell cell = new EcoCell();
		assertEquals(1.0, cell.pastureHealth, 1e-9);
		assertEquals(0.0, cell.predatorPressure, 1e-9);
	}

	@Test
	void oldNbtMissingEcologyFieldsDefaults() {
		CompoundTag tag = new CompoundTag();
		tag.putString("state", "grassland");
		EcoCell back = EcoCell.fromNbt(tag);
		assertEquals(1.0, back.pastureHealth, 1e-9);
		assertEquals(0.0, back.predatorPressure, 1e-9);
	}
}
```
`src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java` 追加（若文件存在则追加方法）：
```java
	@Test
	void parsesEcologySection() {
		EcoSpec spec = EcoSpec.fromJson("{\"ecology\":{\"sampleRadiusChunks\":2,\"predators\":{\"predators\":{\"minecraft:wolf\":0.5},\"prey\":{\"minecraft:sheep\":1.0}},\"density\":{\"carryingCapacity\":10.0},\"niche\":{\"rooting\":{\"minecraft:pig\":1.0}},\"pasture\":{\"eatRate\":0.03},\"circadian\":{\"diurnal\":[\"minecraft:sheep\"],\"nocturnal\":[\"minecraft:fox\"]}}}");
		EcoSpec.EcologySpec e = spec.ecology;
		assertEquals(2, e.sampleRadiusChunks);
		assertEquals(10.0, e.density.carryingCapacity, 1e-9);
		assertEquals(0.5, e.predators.predators.get("minecraft:wolf"), 1e-9);
		assertTrue(e.circadian.diurnal.contains("minecraft:sheep"));
	}
```
（`EcoSpecTest` 需 `import static org.junit.jupiter.api.Assertions.assertTrue;`）

`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java` 追加：
```java
	@Test
	void rejectsBadEcologyValues() {
		EcoSpec spec = EcoSpec.fromJson("{\"ecology\":{\"density\":{\"carryingCapacity\":-1}}}");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void acceptsValidEcologyWithNullDefaults() {
		EcoSpec spec = EcoSpec.fromJson("{\"ecology\":{}}");
		assertTrue(EcoConfig.validate(spec).isEmpty());
		assertNotNull(spec.ecology.density);
		assertNotNull(spec.ecology.pasture);
	}
```
（需 `import static org.junit.jupiter.api.Assertions.assertFalse/assertNotNull/assertTrue;`）

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoCellTest" --tests "dev.servercontent.weathering.eco.EcoSpecTest" --tests "dev.servercontent.weathering.eco.EcoConfigTest"`
Expected: 全部 PASS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoCell.java src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java
git commit -m "feat(eco): 信号层数据模型——EcoCell +5 信号 + ecology 配置段与校验"
```

---

### Task 2: 信号层纯函数 AnimalEcologyEffects + 测试

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/AnimalEcologyEffects.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/AnimalEcologyEffectsTest.java`

- [ ] **Step 1: 写失败测试**

`src/test/java/dev/servercontent/weathering/eco/AnimalEcologyEffectsTest.java`：
```java
package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.eco.AnimalEcologyEffects.PeriodKind;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AnimalEcologyEffectsTest {
	@Test
	void trophicGrazingSuppressesWhenPredatorPresent() {
		assertEquals(0.5, AnimalEcologyEffects.trophicGrazing(0.5, 0.0, 0.6), 1e-9);
		assertEquals(0.2, AnimalEcologyEffects.trophicGrazing(0.5, 1.0, 0.6), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.trophicGrazing(0.5, 1.0, 1.0), 1e-9);
	}

	@Test
	void pastureMultiplierIsClamped() {
		assertEquals(1.0, AnimalEcologyEffects.pastureMultiplier(1.0), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.pastureMultiplier(0.0), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.pastureMultiplier(1.5), 1e-9);
	}

	@Test
	void tramplingSuppressionReducesAndFloorsAtZero() {
		assertEquals(80.0, AnimalEcologyEffects.tramplingSuppression(100.0, 0.2, 0.5), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.tramplingSuppression(100.0, 1.0, 0.5), 1e-9);
	}

	@Test
	void fertilityWithRootingClamps() {
		assertEquals(0.6, AnimalEcologyEffects.fertilityWithRooting(0.5, 0.2, 0.5), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.fertilityWithRooting(0.9, 0.5, 0.5), 1e-9);
	}

	@Test
	void stepPastureConsumesAndRecovers() {
		// no grazing → recovers
		assertEquals(0.5 + 0.01 * 10.0, AnimalEcologyEffects.stepPasture(0.5, 0, 0, 0, 0.5, 0.3, 0, 0.02, 0.01, 10.0), 1e-9);
		// heavy grazing → depletes
		assertEquals(0.0, AnimalEcologyEffects.stepPasture(0.5, 1.0, 1.0, 1.0, 0.5, 0.3, 1.0, 0.02, 0.01, 10.0), 1e-9);
		// clamps at max
		assertEquals(1.0, AnimalEcologyEffects.stepPasture(0.99, 0, 0, 0, 0.5, 0.3, 0, 0.02, 0.01, 10.0), 1e-9);
	}

	@Test
	void circadianFactorDayNightCrepuscular() {
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(6000, PeriodKind.DIURNAL), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.circadianFactor(18000, PeriodKind.DIURNAL), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(18000, PeriodKind.NOCTURNAL), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.circadianFactor(6000, PeriodKind.NOCTURNAL), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(6000, PeriodKind.ALWAYS), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(300, PeriodKind.CREPUSCULAR), 1e-9);
	}
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalEcologyEffectsTest"`
Expected: 编译失败（类不存在）

- [ ] **Step 3: 实现**

`src/main/java/dev/servercontent/weathering/eco/AnimalEcologyEffects.java`：
```java
package dev.servercontent.weathering.eco;

/** 动物生态被动层（v1.2）纯函数：捕食/密度/生态位/牧场/昼夜。 */
public final class AnimalEcologyEffects {
	private AnimalEcologyEffects() {
	}

	public enum PeriodKind {
		DIURNAL, NOCTURNAL, CREPUSCULAR, ALWAYS
	}

	/** 营养级联：捕食者在场 → 猎物停食 → 啃食压力降低。 */
	public static double trophicGrazing(double grazingStress, double predatorPressure, double grazeSuppression) {
		return Math.max(0.0, grazingStress * (1.0 - predatorPressure * grazeSuppression));
	}

	/** 牧场丰度缩放：枯竭 → 生长上限下降。 */
	public static double pastureMultiplier(double pastureHealth) {
		return Math.clamp(pastureHealth, 0.0, 1.0);
	}

	/** 踏草板结：密度上限随践踏下降。 */
	public static double tramplingSuppression(double density, double trampling, double suppression) {
		return Math.max(0.0, density * (1.0 - trampling * suppression));
	}

	/** 拱土增肥：肥力 + rooting × 上限，夹紧到 [0,1]。 */
	public static double fertilityWithRooting(double base, double rooting, double rootingFertility) {
		return Math.clamp(base + rooting * rootingFertility, 0.0, 1.0);
	}

	/** 牧场连续更新：消耗（啃食+践踏+竞争）×（1+恐慌）− 恢复 ×（1−拥挤），夹紧 [0,1]。 */
	public static double stepPasture(double pastureHealth, double grazingStress, double trampling,
	                                 double herdDensity, double competitionStress, double panicTrampling,
	                                 double predatorPressure, double eatRate, double recoverRate, double seconds) {
		double eat = grazingStress + trampling + herdDensity * competitionStress;
		double consumption = eatRate * eat * (1.0 + panicTrampling * predatorPressure) * seconds;
		double recovery = recoverRate * (1.0 - herdDensity) * seconds;
		return Math.clamp(pastureHealth - consumption + recovery, 0.0, 1.0);
	}

	/** 采样 lerp 向目标。 */
	public static double lerpToward(double current, double target, double k) {
		return current + (target - current) * k;
	}

	/** 昼夜活跃权重 [0,1]。 */
	public static double circadianFactor(long dayTime, PeriodKind kind) {
		long t = dayTime % 24000L;
		switch (kind) {
			case DIURNAL: return t < 12000 ? 1.0 : 0.0;
			case NOCTURNAL: return t >= 12000 ? 1.0 : 0.0;
			case CREPUSCULAR: return dawnRamp(t) + duskRamp(t);
			default: return 1.0;
		}
	}

	/** 黎明 0~600 线性升起。 */
	private static double dawnRamp(long t) {
		return t < 600 ? t / 600.0 : 0.0;
	}

	/** 黄昏 11500~12500 线性回落。 */
	private static double duskRamp(long t) {
		return t >= 11500 && t < 12500 ? (12500 - t) / 1000.0 : 0.0;
	}
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalEcologyEffectsTest"`
Expected: 全部 PASS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/eco/AnimalEcologyEffects.java src/test/java/dev/servercontent/weathering/eco/AnimalEcologyEffectsTest.java
git commit -m "feat(eco): 信号层纯函数 AnimalEcologyEffects（营养级联/牧场/拱土/昼夜）"
```

---

### Task 3: 信号层采样器 + 引擎集成 + Runtime 接线

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/AnimalEcology.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringRuntime.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/AnimalEcologyTest.java`

- [ ] **Step 1: 写采样器**

`src/main/java/dev/servercontent/weathering/eco/AnimalEcology.java`（仿 `AnimalSampler`）：
```java
package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.WeatheringMod;
import dev.servercontent.weathering.eco.AnimalEcologyEffects.PeriodKind;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 动物生态被动层采样器：低频扫玩家 ±radius 区块，按类型统计捕食/密度/生态位信号写入 EcoCell。 */
public final class AnimalEcology {
	private final EcoSpec.EcologySpec ecology;
	private final Set<EntityType<?>> predatorTypes = new HashSet<>();
	private final Set<EntityType<?>> preyTypes = new HashSet<>();
	private final Map<EntityType<?>, String> herbivoreIds = new HashMap<>();
	private final Map<EntityType<?>, String> trampleIds = new HashMap<>();
	private final Map<EntityType<?>, String> rootIds = new HashMap<>();

	public AnimalEcology(EcoSpec spec) {
		this.ecology = spec.ecology;
		if (ecology == null) {
			return;
		}
		Set<String> ids = new HashSet<>();
		if (ecology.predators != null) {
			ids.addAll(ecology.predators.predators.keySet());
			ids.addAll(ecology.predators.prey.keySet());
		}
		if (ecology.density != null) ids.addAll(ecology.density.herbivores.keySet());
		if (ecology.niche != null) {
			ids.addAll(ecology.niche.trampling.keySet());
			ids.addAll(ecology.niche.rooting.keySet());
		}
		for (String id : ids) {
			EntityType<?> type = parseEntityType(id);
			if (type == null) {
				continue;
			}
			if (ecology.predators != null && ecology.predators.predators.containsKey(id)) predatorTypes.add(type);
			if (ecology.predators != null && ecology.predators.prey.containsKey(id)) preyTypes.add(type);
			if (ecology.density != null && ecology.density.herbivores.containsKey(id)) herbivoreIds.put(type, id);
			if (ecology.niche != null && ecology.niche.trampling.containsKey(id)) trampleIds.put(type, id);
			if (ecology.niche != null && ecology.niche.rooting.containsKey(id)) rootIds.put(type, id);
		}
	}

	private static EntityType<?> parseEntityType(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
			return BuiltInRegistries.ENTITY_TYPE.getValue(identifier);
		}
		WeatheringMod.LOGGER.warn("未知实体 ID，跳过：{}", id);
		return null;
	}

	public void sample(ServerLevel level) {
		if (ecology == null) {
			return;
		}
		int radius = Math.max(0, ecology.sampleRadiusChunks);
		Set<ChunkPos> positions = new HashSet<>();
		for (var player : level.players()) {
			ChunkPos center = player.chunkPosition();
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					positions.add(new ChunkPos(center.x() + dx, center.z() + dz));
				}
			}
		}
		for (ChunkPos pos : positions) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			AABB bounds = new AABB(
				pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
				pos.getMaxBlockX() + 1.0, level.getMaxY() + 1.0, pos.getMaxBlockZ() + 1.0
			);
			List<Entity> found = level.getEntities(EntityTypeTest.forClass(Entity.class), bounds,
				e -> predatorTypes.contains(e.getType()) || preyTypes.contains(e.getType())
					|| herbivoreIds.containsKey(e.getType()) || trampleIds.containsKey(e.getType())
					|| rootIds.containsKey(e.getType()));
			Map<String, Integer> counts = new HashMap<>();
			for (Entity e : found) {
				String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
				counts.merge(id, 1, Integer::sum);
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			if (applyToCell(cell, counts, ecology, level.getDayTime())) {
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	/** 纯函数：把实体计数按昼夜权重应用到 EcoCell。 */
	static boolean applyToCell(EcoCell cell, Map<String, Integer> counts, EcoSpec.EcologySpec ecology, long dayTime) {
		if (ecology.predators == null || ecology.density == null || ecology.niche == null) {
			return false;
		}
		double predatorWeight = weighted(counts, ecology.predators.predators, ecology, dayTime);
		double preyWeight = weighted(counts, ecology.predators.prey, ecology, dayTime);
		double predatorTarget = predatorWeight > 0 && preyWeight > 0
			? Math.min(ecology.predators.maxPressure, predatorWeight) : 0.0;
		double herbCount = weighted(counts, ecology.density.herbivores, ecology, dayTime);
		double densityTarget = Math.clamp(
			(herbCount - ecology.density.carryingCapacity) / ecology.density.carryingCapacity,
			0.0, ecology.density.maxDensity);
		double trampleTarget = Math.min(ecology.niche.maxTrampling, weighted(counts, ecology.niche.trampling, ecology, dayTime));
		double rootTarget = Math.min(ecology.niche.maxRooting, weighted(counts, ecology.niche.rooting, ecology, dayTime));
		double np = AnimalEcologyEffects.lerpToward(cell.predatorPressure, predatorTarget, 0.3);
		double nd = AnimalEcologyEffects.lerpToward(cell.herdDensity, densityTarget, 0.3);
		double nt = AnimalEcologyEffects.lerpToward(cell.trampling, trampleTarget, 0.3);
		double nr = AnimalEcologyEffects.lerpToward(cell.rooting, rootTarget, 0.3);
		boolean changed = Math.abs(np - cell.predatorPressure) > 1e-9
			|| Math.abs(nd - cell.herdDensity) > 1e-9
			|| Math.abs(nt - cell.trampling) > 1e-9
			|| Math.abs(nr - cell.rooting) > 1e-9;
		if (changed) {
			cell.predatorPressure = np;
			cell.herdDensity = nd;
			cell.trampling = nt;
			cell.rooting = nr;
		}
		return changed;
	}

	/** 按物种昼夜活跃权重缩放计数贡献。 */
	private static double weighted(Map<String, Integer> counts, Map<String, Double> weights,
	                               EcoSpec.EcologySpec ecology, long dayTime) {
		double total = 0.0;
		for (var entry : weights.entrySet()) {
			Integer count = counts.get(entry.getKey());
			if (count == null) {
				continue;
			}
			total += entry.getValue() * count * circadianFor(entry.getKey(), ecology, dayTime);
		}
		return total;
	}

	/** 该物种当前时刻的昼夜权重。 */
	private static double circadianFor(String id, EcoSpec.EcologySpec ecology, long dayTime) {
		EcoSpec.CircadianSpec c = ecology.circadian;
		if (c == null || !c.enabled) {
			return 1.0;
		}
		PeriodKind kind = c.nocturnal.contains(id) ? PeriodKind.NOCTURNAL
			: c.crepuscular.contains(id) ? PeriodKind.CREPUSCULAR
			: c.diurnal.contains(id) ? PeriodKind.DIURNAL : PeriodKind.ALWAYS;
		return AnimalEcologyEffects.circadianFactor(dayTime, kind);
	}
}
```

- [ ] **Step 2: 引擎集成（processChunk 衰减 + 消费）**

`EcosystemEngine.java` 在 `processChunk` 里现有热度衰减（`cell.settlementHeat = ...` 之后、`double seconds = dt / 20.0;` 附近）加：
```java
if (spec.ecology != null) {
	EcoSpec.EcologySpec ecology = spec.ecology;
	cell.predatorPressure = Math.max(0.0, cell.predatorPressure - ecology.predators.decayRate * seconds);
	cell.herdDensity = Math.max(0.0, cell.herdDensity - ecology.density.decayRate * seconds);
	cell.trampling = Math.max(0.0, cell.trampling - ecology.niche.decayRate * seconds);
	cell.rooting = Math.max(0.0, cell.rooting - ecology.niche.decayRate * seconds);
	cell.mossCoverage = Math.max(0.0, cell.mossCoverage - cell.rooting * ecology.niche.rootingMossErosion * seconds);
	cell.pastureHealth = AnimalEcologyEffects.stepPasture(cell.pastureHealth, cell.grazingStress, cell.trampling,
		cell.herdDensity, ecology.density.competitionStress, ecology.predators.panicTrampling,
		cell.predatorPressure, ecology.pasture.eatRate, ecology.pasture.recoverRate, seconds);
}
```
`processChunk` 的肥力行改为：
```java
double cowPressure = spec.animals != null && spec.animals.fertilizing != null ? cell.cowPressure : 0.0;
double baseWithManure = AnimalEffects.fertilityWithManure(baseFertility, cowPressure);
cell.fertility = spec.ecology != null
	? AnimalEcologyEffects.fertilityWithRooting(baseWithManure, cell.rooting, spec.ecology.niche.rootingFertility)
	: baseWithManure;
```
`applyVegetation` 的啃食压制块改为（在 `if (spec.animals != null && spec.animals.grazing != null) { ... }` 内部改 effectiveGrazing，并在其后加牧场/踏草）：
```java
if (spec.animals != null && spec.animals.grazing != null) {
	double effectiveGrazing = spec.ecology != null
		? AnimalEcologyEffects.trophicGrazing(cell.grazingStress, cell.predatorPressure, spec.ecology.predators.grazeSuppression)
		: cell.grazingStress;
	density = AnimalEffects.suppressedDensity(density, effectiveGrazing, spec.animals.grazing.growthSuppression);
}
if (spec.ecology != null) {
	density *= AnimalEcologyEffects.pastureMultiplier(cell.pastureHealth);
	density = AnimalEcologyEffects.tramplingSuppression(density, cell.trampling, spec.ecology.niche.tramplingSuppression);
}
```

- [ ] **Step 3: Runtime 接线**

`WeatheringRuntime.java`：
- 字段：`private AnimalEcology animalEcology;`
- 构造器：`this.animalEcology = new AnimalEcology(spec);`
- `tick()` 的 `sampleAnimals` 之后加 `sampleEcology(overworld);`
- 新方法：
```java
private long lastEcologySample;

private void sampleEcology(ServerLevel level) {
	EcoSpec.EcologySpec ecology = spec.ecology;
	if (ecology == null) {
		return;
	}
	if (level.getGameTime() - lastEcologySample < ecology.sampleIntervalTicks) {
		return;
	}
	lastEcologySample = level.getGameTime();
	animalEcology.sample(level);
}
```
- `reloadConfig()` 里 `animalSampler = new AnimalSampler(spec);` 之后加 `animalEcology = new AnimalEcology(spec);`

- [ ] **Step 4: 写测试**

`src/test/java/dev/servercontent/weathering/eco/AnimalEcologyTest.java`：
```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimalEcologyTest {
	private static EcoSpec.EcologySpec ecology() {
		EcoSpec spec = EcoSpec.fromJson("{\"ecology\":{"
			+ "\"predators\":{\"predators\":{\"minecraft:wolf\":0.5},\"prey\":{\"minecraft:sheep\":1.0},\"maxPressure\":1.0},"
			+ "\"density\":{\"herbivores\":{\"minecraft:sheep\":1.0,\"minecraft:cow\":1.0},\"carryingCapacity\":2.0,\"maxDensity\":1.0},"
			+ "\"niche\":{\"trampling\":{\"minecraft:cow\":0.5},\"rooting\":{\"minecraft:pig\":1.0},\"maxTrampling\":1.0,\"maxRooting\":1.0},"
			+ "\"circadian\":{\"enabled\":false}}}");
		return spec.ecology;
	}

	@Test
	void predatorPressureNeedsBothPredatorAndPrey() {
		Map<String, Integer> counts = new HashMap<>();
		counts.put("minecraft:wolf", 1);
		EcoCell cell = new EcoCell();
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		assertEquals(0.0, cell.predatorPressure, 1e-9);

		counts.put("minecraft:sheep", 2);
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		assertTrue(cell.predatorPressure > 0.0);
	}

	@Test
	void herdDensityClampsOverCapacity() {
		Map<String, Integer> counts = new HashMap<>();
		counts.put("minecraft:sheep", 5);
		counts.put("minecraft:cow", 3);
		EcoCell cell = new EcoCell();
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		// (8-2)/2 = 3 → clamp to maxDensity 1.0
		assertEquals(1.0, cell.herdDensity, 1e-9);
	}

	@Test
	void nicheLerpsTowardTargets() {
		Map<String, Integer> counts = new HashMap<>();
		counts.put("minecraft:cow", 1);
		counts.put("minecraft:pig", 1);
		EcoCell cell = new EcoCell();
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		assertTrue(cell.trampling > 0.0);
		assertTrue(cell.rooting > 0.0);
	}
}
```

- [ ] **Step 5: 跑测试**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalEcologyTest"`
Expected: 全部 PASS

- [ ] **Step 6: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/eco/AnimalEcology.java src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java src/main/java/dev/servercontent/weathering/WeatheringRuntime.java src/test/java/dev/servercontent/weathering/eco/AnimalEcologyTest.java
git commit -m "feat(eco): 信号层采样器 AnimalEcology + 引擎集成（信号衰减/牧场更新/肥力与密度消费）"
```

---

### Task 4: AnimalData + AnimalDataStorage（实体 Attachment）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/animal/AnimalData.java`
- Create: `src/main/java/dev/servercontent/weathering/animal/AnimalDataStorage.java`
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringMod.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/AnimalDataTest.java`

- [ ] **Step 1: AnimalData POJO**

`src/main/java/dev/servercontent/weathering/animal/AnimalData.java`：
```java
package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 每只动物的持久数据：饱食 + 4 基因（各双等位）+ 好感度（按玩家）。 */
public final class AnimalData {
	public double satiety = 0.7;
	public double sizeA = 0.5, sizeB = 0.5;
	public double vitalityA = 0.5, vitalityB = 0.5;
	public double fecundityA = 0.5, fecundityB = 0.5;
	public double produceA = 0.5, produceB = 0.5;
	public Map<UUID, Double> favor = new HashMap<>();

	public double sizePhenotype() { return (sizeA + sizeB) / 2.0; }
	public double vitalityPhenotype() { return (vitalityA + vitalityB) / 2.0; }
	public double fecundityPhenotype() { return (fecundityA + fecundityB) / 2.0; }
	public double producePhenotype() { return (produceA + produceB) / 2.0; }

	public CompoundTag toNbt() {
		CompoundTag tag = new CompoundTag();
		tag.putDouble("satiety", satiety);
		tag.putDouble("sizeA", sizeA);
		tag.putDouble("sizeB", sizeB);
		tag.putDouble("vitalityA", vitalityA);
		tag.putDouble("vitalityB", vitalityB);
		tag.putDouble("fecundityA", fecundityA);
		tag.putDouble("fecundityB", fecundityB);
		tag.putDouble("produceA", produceA);
		tag.putDouble("produceB", produceB);
		CompoundTag favorTag = new CompoundTag();
		for (var entry : favor.entrySet()) {
			favorTag.putDouble(entry.getKey().toString(), entry.getValue());
		}
		tag.put("favor", favorTag);
		return tag;
	}

	public static AnimalData fromNbt(CompoundTag tag) {
		AnimalData data = new AnimalData();
		data.satiety = tag.getDoubleOr("satiety", data.satiety);
		data.sizeA = tag.getDoubleOr("sizeA", data.sizeA);
		data.sizeB = tag.getDoubleOr("sizeB", data.sizeB);
		data.vitalityA = tag.getDoubleOr("vitalityA", data.vitalityA);
		data.vitalityB = tag.getDoubleOr("vitalityB", data.vitalityB);
		data.fecundityA = tag.getDoubleOr("fecundityA", data.fecundityA);
		data.fecundityB = tag.getDoubleOr("fecundityB", data.fecundityB);
		data.produceA = tag.getDoubleOr("produceA", data.produceA);
		data.produceB = tag.getDoubleOr("produceB", data.produceB);
		CompoundTag favorTag = tag.getCompoundOr("favor", new CompoundTag());
		for (String key : favorTag.getAllKeys()) {
			UUID id = UUID.fromString(key);
			data.favor.put(id, favorTag.getDouble(key));
		}
		return data;
	}
}
```
> 若 `CompoundTag.getDoubleOr` / `getCompoundOr` / `getAllKeys` 在 26.2 Yarn 中命名不同，用 `EcoCell` 里已用的 `getDoubleOr` 对照；`getAllKeys` 对应 `keySet()`（旧名）。编译时报错则按 IDE 提示替换。

- [ ] **Step 2: AnimalDataStorage（镜像 EcoChunkStorage）**

`src/main/java/dev/servercontent/weathering/animal/AnimalDataStorage.java`：
```java
package dev.servercontent.weathering.animal;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

public final class AnimalDataStorage {
	private static final Identifier ANIMAL_DATA_ID = Identifier.fromNamespaceAndPath("weathering", "animal_data");
	private static boolean registered;
	private static AttachmentType<CompoundTag> animalData;

	private AnimalDataStorage() {
	}

	public static synchronized void register() {
		if (!registered) {
			animalData = AttachmentRegistry.createPersistent(ANIMAL_DATA_ID, CompoundTag.CODEC);
			registered = true;
		}
	}

	private static AttachmentType<CompoundTag> type() {
		if (!registered) {
			register();
		}
		return animalData;
	}

	public static boolean contains(Entity entity) {
		return ((AttachmentTarget) entity).getAttached(type()) != null;
	}

	public static AnimalData get(Entity entity) {
		CompoundTag data = ((AttachmentTarget) entity).getAttached(type());
		return data != null ? AnimalData.fromNbt(data) : new AnimalData();
	}

	public static void put(Entity entity, AnimalData data) {
		((AttachmentTarget) entity).setAttached(type(), data.toNbt());
	}
}
```

- [ ] **Step 3: WeatheringMod 注册**

`WeatheringMod.java` 的 `onInitialize()` 里 `EcoChunkStorage.register();` 之后加：
```java
AnimalDataStorage.register();
```
并 `import dev.servercontent.weathering.animal.AnimalDataStorage;`

- [ ] **Step 4: 测试**

`src/test/java/dev/servercontent/weathering/animal/AnimalDataTest.java`：
```java
package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AnimalDataTest {
	@Test
	void nbtRoundTripPreservesAllFields() {
		AnimalData data = new AnimalData();
		data.satiety = 0.3;
		data.sizeA = 0.2; data.sizeB = 0.8;
		data.vitalityA = 0.4; data.vitalityB = 0.6;
		data.fecundityA = 0.5; data.fecundityB = 0.5;
		data.produceA = 0.9; data.produceB = 0.1;
		data.favor.put(UUID.fromString("00000000-0000-0000-0000-000000000001"), 0.4);

		AnimalData back = AnimalData.fromNbt(data.toNbt());
		assertEquals(0.3, back.satiety, 1e-9);
		assertEquals(0.2, back.sizeA, 1e-9);
		assertEquals(0.8, back.sizeB, 1e-9);
		assertEquals(0.5, back.fecundityA, 1e-9);
		assertEquals(0.5, back.fecundityA, 1e-9);
		assertEquals(0.9, back.produceA, 1e-9);
		assertEquals(0.4, back.favor.get(UUID.fromString("00000000-0000-0000-0000-000000000001")), 1e-9);
	}

	@Test
	void phenotypeIsAverageOfAlleles() {
		AnimalData data = new AnimalData();
		data.sizeA = 0.2; data.sizeB = 0.8;
		assertEquals(0.5, data.sizePhenotype(), 1e-9);
	}

	@Test
	void missingNbtDefaults() {
		AnimalData back = AnimalData.fromNbt(new CompoundTag());
		assertEquals(0.7, back.satiety, 1e-9);
		assertEquals(0.5, back.sizePhenotype(), 1e-9);
		assertEquals(0, back.favor.size());
	}
}
```

- [ ] **Step 5: 跑测试**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.AnimalDataTest"`
Expected: 全部 PASS

- [ ] **Step 6: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/AnimalData.java src/main/java/dev/servercontent/weathering/animal/AnimalDataStorage.java src/main/java/dev/servercontent/weathering/WeatheringMod.java src/test/java/dev/servercontent/weathering/animal/AnimalDataTest.java
git commit -m "feat(animal): AnimalData 实体 Attachment（饱食+4基因+好感度）"
```

---

### Task 5: 纯函数 SatietyModel / FavorModel / AnimalGenetics + 测试

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/animal/SatietyModel.java`
- Create: `src/main/java/dev/servercontent/weathering/animal/FavorModel.java`
- Create: `src/main/java/dev/servercontent/weathering/animal/AnimalGenetics.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/SatietyModelTest.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/FavorModelTest.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/AnimalGeneticsTest.java`

- [ ] **Step 1: 写三个纯函数类**

`SatietyModel.java`：
```java
package dev.servercontent.weathering.animal;

/** 温和饱食纯函数：衰减/恢复/繁殖成本/生长缩放，全部夹紧。 */
public final class SatietyModel {
	private SatietyModel() {
	}

	public static double clamp01(double v) {
		return Math.clamp(v, 0.0, 1.0);
	}

	public static double decay(double satiety, double decayPerSecond, double seconds) {
		return Math.max(0.0, satiety - decayPerSecond * seconds);
	}

	public static double restore(double satiety, double amount) {
		return clamp01(satiety + amount);
	}

	public static double afterBreeding(double satiety, double breedingCost) {
		return Math.max(0.0, satiety - breedingCost);
	}

	/** 饱食 0~1 线性映射到 [min,max] 的生长速度因子。 */
	public static double growthFactor(double satiety, double min, double max) {
		return min + (max - min) * clamp01(satiety);
	}
}
```

`FavorModel.java`：
```java
package dev.servercontent.weathering.animal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 好感度纯函数：按玩家累加/读取。v1 无实际效果，为猫狗系统预留。 */
public final class FavorModel {
	private FavorModel() {
	}

	public static Map<UUID, Double> addFavor(Map<UUID, Double> favor, UUID player, double amount) {
		Map<UUID, Double> copy = new HashMap<>(favor);
		copy.put(player, Math.clamp(copy.getOrDefault(player, 0.0) + amount, 0.0, 1.0));
		return copy;
	}

	public static double getFavor(Map<UUID, Double> favor, UUID player) {
		return favor.getOrDefault(player, 0.0);
	}

	public static double maxFavor(Map<UUID, Double> favor) {
		double max = 0.0;
		for (double v : favor.values()) {
			max = Math.max(max, v);
		}
		return max;
	}
}
```

`AnimalGenetics.java`：
```java
package dev.servercontent.weathering.animal;

import net.minecraft.util.RandomSource;

/** 轻量遗传纯函数：野生等位、双亲继承+变异、表型公式。 */
public final class AnimalGenetics {
	private AnimalGenetics() {
	}

	/** 野生生成：等位基因随机落在 [min,max]，给选择育种留空间。 */
	public static void wild(AnimalData data, RandomSource rng, double min, double max) {
		data.sizeA = rand(rng, min, max);
		data.sizeB = rand(rng, min, max);
		data.vitalityA = rand(rng, min, max);
		data.vitalityB = rand(rng, min, max);
		data.fecundityA = rand(rng, min, max);
		data.fecundityB = rand(rng, min, max);
		data.produceA = rand(rng, min, max);
		data.produceB = rand(rng, min, max);
	}

	/** 后代继承：每个等位基因从双亲对应等位随机取一，叠加小变异，夹紧 [0,1]。 */
	public static void inherit(AnimalData child, AnimalData mother, AnimalData father, RandomSource rng,
	                           double mutationRate, double mutationMagnitude) {
		child.sizeA = allele(mother.sizeA, father.sizeA, rng, mutationRate, mutationMagnitude);
		child.sizeB = allele(mother.sizeB, father.sizeB, rng, mutationRate, mutationMagnitude);
		child.vitalityA = allele(mother.vitalityA, father.vitalityA, rng, mutationRate, mutationMagnitude);
		child.vitalityB = allele(mother.vitalityB, father.vitalityB, rng, mutationRate, mutationMagnitude);
		child.fecundityA = allele(mother.fecundityA, father.fecundityA, rng, mutationRate, mutationMagnitude);
		child.fecundityB = allele(mother.fecundityB, father.fecundityB, rng, mutationRate, mutationMagnitude);
		child.produceA = allele(mother.produceA, father.produceA, rng, mutationRate, mutationMagnitude);
		child.produceB = allele(mother.produceB, father.produceB, rng, mutationRate, mutationMagnitude);
	}

	/** 体型 → 死亡掉落量乘子（0 体型→min，1 体型→max）。 */
	public static double sizeLootMultiplier(double size, double min, double max) {
		return min + (max - min) * Math.clamp(size, 0.0, 1.0);
	}

	/** 活力 → 最大生命加成（HP 点数；1 心 = 2 HP）。 */
	public static double vitalityBonus(double vitality, double maxHearts) {
		return Math.clamp(vitality, 0.0, 1.0) * maxHearts * 2.0;
	}

	/** 产仔 → 繁殖冷却缩放（高产仔→短冷却：fecundity 1→min，0→max）。 */
	public static double cooldownScale(double fecundity, double min, double max) {
		double f = Math.clamp(fecundity, 0.0, 1.0);
		return max - (max - min) * f;
	}

	/** 产量 → 羊毛量乘子。 */
	public static double produceWoolScale(double produce) {
		return 0.7 + 0.6 * Math.clamp(produce, 0.0, 1.0);
	}

	/** 产量 → 下蛋频率乘子（≥1）。 */
	public static double produceEggSpeed(double produce) {
		return 1.0 + 0.8 * Math.clamp(produce, 0.0, 1.0);
	}

	/** 产量 → 挤奶额外桶数（满产量给 1 桶额外）。 */
	public static int produceMilkBonus(double produce) {
		return produce >= 1.0 ? 1 : 0;
	}

	private static double allele(double a, double b, RandomSource rng, double rate, double mag) {
		double base = rng.nextBoolean() ? a : b;
		if (rng.nextDouble() < rate) {
			base += (rng.nextDouble() * 2.0 - 1.0) * mag;
		}
		return Math.clamp(base, 0.0, 1.0);
	}

	private static double rand(RandomSource rng, double min, double max) {
		return min + rng.nextDouble() * (max - min);
	}
}
```

- [ ] **Step 2: 写测试**

`SatietyModelTest.java`：
```java
package dev.servercontent.weathering.animal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SatietyModelTest {
	@Test
	void decayIsLinearAndFloorsAtZero() {
		assertEquals(0.5, SatietyModel.decay(0.5, 0.001, 0.0), 1e-9);
		assertEquals(0.49, SatietyModel.decay(0.5, 0.001, 10.0), 1e-9);
		assertEquals(0.0, SatietyModel.decay(0.1, 0.01, 100.0), 1e-9);
	}

	@Test
	void restoreClampsToOne() {
		assertEquals(0.8, SatietyModel.restore(0.6, 0.2), 1e-9);
		assertEquals(1.0, SatietyModel.restore(0.9, 0.2), 1e-9);
	}

	@Test
	void breedingCostFloorsAtZero() {
		assertEquals(0.4, SatietyModel.afterBreeding(0.7, 0.3), 1e-9);
		assertEquals(0.0, SatietyModel.afterBreeding(0.2, 0.3), 1e-9);
	}

	@Test
	void growthFactorMapsSatietyLinearly() {
		assertEquals(0.8, SatietyModel.growthFactor(0.0, 0.8, 1.2), 1e-9);
		assertEquals(1.2, SatietyModel.growthFactor(1.0, 0.8, 1.2), 1e-9);
		assertEquals(1.0, SatietyModel.growthFactor(0.5, 0.8, 1.2), 1e-9);
	}
}
```

`FavorModelTest.java`：
```java
package dev.servercontent.weathering.animal;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FavorModelTest {
	private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void addFavorAccumulatesAndClamps() {
		Map<UUID, Double> favor = new HashMap<>();
		favor = FavorModel.addFavor(favor, P1, 0.05);
		favor = FavorModel.addFavor(favor, P1, 0.05);
		assertEquals(0.1, favor.get(P1), 1e-9);
		favor = FavorModel.addFavor(favor, P1, 0.99);
		assertEquals(1.0, favor.get(P1), 1e-9);
	}

	@Test
	void favorIsPerPlayer() {
		Map<UUID, Double> favor = new HashMap<>();
		favor = FavorModel.addFavor(favor, P1, 0.3);
		assertEquals(0.0, FavorModel.getFavor(favor, P2), 1e-9);
		assertEquals(0.3, FavorModel.getFavor(favor, P1), 1e-9);
	}

	@Test
	void maxFavorAcrossPlayers() {
		Map<UUID, Double> favor = new HashMap<>();
		favor.put(P1, 0.2);
		favor.put(P2, 0.7);
		assertEquals(0.7, FavorModel.maxFavor(favor), 1e-9);
	}
}
```

`AnimalGeneticsTest.java`：
```java
package dev.servercontent.weathering.animal;

import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimalGeneticsTest {
	@Test
	void wildAllelesStayInRange() {
		AnimalData data = new AnimalData();
		AnimalGenetics.wild(data, RandomSource.create(42), 0.2, 0.8);
		assertTrue(data.sizeA >= 0.2 && data.sizeA <= 0.8);
		assertTrue(data.produceB >= 0.2 && data.produceB <= 0.8);
	}

	@Test
	void inheritPicksFromParentsAndClamps() {
		AnimalData mother = new AnimalData();
		mother.sizeA = 0.9; mother.sizeB = 0.9;
		AnimalData father = new AnimalData();
		father.sizeA = 0.1; father.sizeB = 0.1;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(1), 0.0, 0.0);
		// 无变异时只能取 0.9 或 0.1
		assertTrue(child.sizeA == 0.9 || child.sizeA == 0.1);
		assertTrue(child.sizeB == 0.9 || child.sizeB == 0.1);
	}

	@Test
	void mutationStaysInBounds() {
		AnimalData mother = new AnimalData();
		mother.fecundityA = 0.99; mother.fecundityB = 0.99;
		AnimalData father = new AnimalData();
		father.fecundityA = 0.99; father.fecundityB = 0.99;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(7), 1.0, 0.05);
		assertTrue(child.fecundityA <= 1.0 && child.fecundityA >= 0.0);
	}

	@Test
	void formulaScales() {
		assertEquals(0.7, AnimalGenetics.sizeLootMultiplier(0.0, 0.7, 1.6), 1e-9);
		assertEquals(1.6, AnimalGenetics.sizeLootMultiplier(1.0, 0.7, 1.6), 1e-9);
		assertEquals(0.0, AnimalGenetics.vitalityBonus(0.0, 6.0), 1e-9);
		assertEquals(12.0, AnimalGenetics.vitalityBonus(1.0, 6.0), 1e-9);
		assertEquals(1.4, AnimalGenetics.cooldownScale(0.0, 0.6, 1.4), 1e-9);
		assertEquals(0.6, AnimalGenetics.cooldownScale(1.0, 0.6, 1.4), 1e-9);
		assertEquals(1.3, AnimalGenetics.produceWoolScale(1.0), 1e-9);
		assertEquals(1.0, AnimalGenetics.produceEggSpeed(0.0), 1e-9);
		assertEquals(1, AnimalGenetics.produceMilkBonus(1.0));
		assertEquals(0, AnimalGenetics.produceMilkBonus(0.5));
	}
}
```

- [ ] **Step 3: 跑测试**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.SatietyModelTest" --tests "dev.servercontent.weathering.animal.FavorModelTest" --tests "dev.servercontent.weathering.animal.AnimalGeneticsTest"`
Expected: 全部 PASS

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/ src/test/java/dev/servercontent/weathering/animal/SatietyModelTest.java src/test/java/dev/servercontent/weathering/animal/FavorModelTest.java src/test/java/dev/servercontent/weathering/animal/AnimalGeneticsTest.java
git commit -m "feat(animal): 饱食/好感度/遗传纯函数 + 单测"
```

---

### Task 6: 行为配置段 BehaviorSpec + 校验

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: EcoSpec 加 `behavior` 段 + replaceWith**

`EcoSpec.java` 顶层字段（`ecology` 之后）：
```java
public BehaviorSpec behavior;
```
`replaceWith` 加：`this.behavior = next.behavior;`

嵌套类（放在 `EcologySpec` 之后）：
```java
/** 动物行为层：四行为包 + 饱食 + 遗传 + 自主繁殖 + 好感度。 */
public static final class BehaviorSpec {
	public boolean enabled = true;
	/** 捕食关系：捕食者 ID → 猎物 ID 列表。 */
	public Map<String, List<String>> predation = new java.util.HashMap<>();
	/** 会觅食的物种。 */
	public List<String> foragers = new ArrayList<>();
	/** 会群居的物种。 */
	public List<String> herders = new ArrayList<>();
	/** 是否夜晚休息（全部动物）。 */
	public boolean restAtNight = true;
	public ForageSpec forage = new ForageSpec();
	public FleeSpec flee = new FleeSpec();
	public FlockSpec flock = new FlockSpec();
	public AutoBreedSpec autoBreed = new AutoBreedSpec();
	public SatietySpec satiety = new SatietySpec();
	public GeneticsSpec genetics = new GeneticsSpec();
	public FavorSpec favor = new FavorSpec();
	/** 查询基因用的右键物品。 */
	public String queryItem = "minecraft:amethyst_shard";

	/** 该猎物的天敌列表（从 predation 反查）。 */
	public List<String> predatorsOf(String preyId) {
		List<String> result = new ArrayList<>();
		for (var entry : predation.entrySet()) {
			if (entry.getValue() != null && entry.getValue().contains(preyId)) {
				result.add(entry.getKey());
			}
		}
		return result;
	}

	/** 是否参与野生自主繁殖（forager/herder/猎物）。 */
	public boolean canAutoBreed(String id) {
		if (foragers.contains(id) || herders.contains(id)) {
			return true;
		}
		for (List<String> preyList : predation.values()) {
			if (preyList != null && preyList.contains(id)) {
				return true;
			}
		}
		return false;
	}

	public boolean isForager(String id) { return foragers.contains(id); }
	public boolean isHerder(String id) { return herders.contains(id); }
}

public static final class ForageSpec {
	public int scanIntervalTicks = 20;
	public int radius = 8;
	public double eatThreshold = 0.9;
	public double eatRestore = 0.15;
	public int cooldownTicks = 100;
}

public static final class FleeSpec {
	public int scanIntervalTicks = 10;
	public int radius = 8;
	public double walkSpeed = 1.2;
	public double sprintSpeed = 1.7;
	public double safeDistance = 12.0;
}

public static final class FlockSpec {
	public int scanIntervalTicks = 40;
	public int radius = 6;
	public double minDist = 2.0;
	public double maxDist = 3.5;
}

public static final class AutoBreedSpec {
	public double satietyThreshold = 0.7;
	public int scanIntervalTicks = 40;
	public int radius = 8;
	/** 本区块 herdDensity ≥ 此值时停止自主繁殖。 */
	public double maxHerdDensity = 0.7;
}

public static final class SatietySpec {
	public double initial = 0.7;
	public double decayPerSecond = 0.0005;
	public double breedingCost = 0.3;
	public double feedRestore = 0.2;
	public double lowParticleSatiety = 0.25;
	public double lowSpeedSatiety = 0.15;
	public double growthSpeedMin = 0.8;
	public double growthSpeedMax = 1.2;
}

public static final class GeneticsSpec {
	public boolean enabled = true;
	public double mutationRate = 0.1;
	public double mutationMagnitude = 0.05;
	public double wildAlleleMin = 0.2;
	public double wildAlleleMax = 0.8;
	public double sizeLootMin = 0.7;
	public double sizeLootMax = 1.6;
	public double vitalityMaxHearts = 6.0;
	public double cooldownMin = 0.6;
	public double cooldownMax = 1.4;
	public boolean produceSheep = true;
	public boolean produceChicken = true;
	public boolean produceCow = true;
}

public static final class FavorSpec {
	public double feedAmount = 0.05;
}
```

- [ ] **Step 2: EcoConfig 校验 `behavior` 段**

`EcoConfig.validate()` 在 `ecology` 校验块之后加：
```java
if (spec.behavior == null) {
	spec.behavior = new EcoSpec.BehaviorSpec();
}
EcoSpec.BehaviorSpec behavior = spec.behavior;
if (behavior.forage == null) behavior.forage = new EcoSpec.ForageSpec();
if (behavior.flee == null) behavior.flee = new EcoSpec.FleeSpec();
if (behavior.flock == null) behavior.flock = new EcoSpec.FlockSpec();
if (behavior.autoBreed == null) behavior.autoBreed = new EcoSpec.AutoBreedSpec();
if (behavior.satiety == null) behavior.satiety = new EcoSpec.SatietySpec();
if (behavior.genetics == null) behavior.genetics = new EcoSpec.GeneticsSpec();
if (behavior.favor == null) behavior.favor = new EcoSpec.FavorSpec();
if (behavior.foragers == null) behavior.foragers = new ArrayList<>();
if (behavior.herders == null) behavior.herders = new ArrayList<>();
validateAnimalWeights(errors, "behavior.predation", flattenPredation(behavior.predation));
validateEntitySet(errors, "behavior.foragers", new java.util.HashSet<>(behavior.foragers));
validateEntitySet(errors, "behavior.herders", new java.util.HashSet<>(behavior.herders));
if (behavior.forage.scanIntervalTicks <= 0 || behavior.flee.scanIntervalTicks <= 0
	|| behavior.flock.scanIntervalTicks <= 0 || behavior.autoBreed.scanIntervalTicks <= 0) {
	errors.add("behavior 各扫描间隔必须为正");
}
if (behavior.forage.radius < 1 || behavior.flee.radius < 1 || behavior.flock.radius < 1 || behavior.autoBreed.radius < 1) {
	errors.add("behavior 各半径至少为 1");
}
if (behavior.forage.eatThreshold < 0.0 || behavior.forage.eatThreshold > 1.0) {
	errors.add("behavior.forage.eatThreshold 超出 [0,1]");
}
if (behavior.forage.eatRestore < 0.0 || behavior.forage.eatRestore > 1.0) {
	errors.add("behavior.forage.eatRestore 超出 [0,1]");
}
if (behavior.forage.cooldownTicks < 0) {
	errors.add("behavior.forage.cooldownTicks 不能为负");
}
if (behavior.flee.walkSpeed <= 0.0 || behavior.flee.sprintSpeed <= 0.0 || behavior.flee.safeDistance <= 0.0) {
	errors.add("behavior.flee 速度/安全距离必须为正");
}
if (behavior.flock.minDist < 0.0 || behavior.flock.maxDist < behavior.flock.minDist) {
	errors.add("behavior.flock 距离区间非法");
}
if (behavior.autoBreed.satietyThreshold < 0.0 || behavior.autoBreed.satietyThreshold > 1.0) {
	errors.add("behavior.autoBreed.satietyThreshold 超出 [0,1]");
}
if (behavior.autoBreed.maxHerdDensity < 0.0 || behavior.autoBreed.maxHerdDensity > 1.0) {
	errors.add("behavior.autoBreed.maxHerdDensity 超出 [0,1]");
}
if (behavior.satiety.decayPerSecond < 0.0) {
	errors.add("behavior.satiety.decayPerSecond 不能为负");
}
if (behavior.satiety.breedingCost < 0.0 || behavior.satiety.breedingCost > 1.0) {
	errors.add("behavior.satiety.breedingCost 超出 [0,1]");
}
if (behavior.satiety.feedRestore < 0.0 || behavior.satiety.feedRestore > 1.0) {
	errors.add("behavior.satiety.feedRestore 超出 [0,1]");
}
if (behavior.satiety.growthSpeedMin < 0.0 || behavior.satiety.growthSpeedMax < behavior.satiety.growthSpeedMin) {
	errors.add("behavior.satiety 生长速度区间非法");
}
if (behavior.genetics.mutationRate < 0.0 || behavior.genetics.mutationRate > 1.0) {
	errors.add("behavior.genetics.mutationRate 超出 [0,1]");
}
if (behavior.genetics.mutationMagnitude < 0.0) {
	errors.add("behavior.genetics.mutationMagnitude 不能为负");
}
if (behavior.genetics.wildAlleleMin < 0.0 || behavior.genetics.wildAlleleMax > 1.0
	|| behavior.genetics.wildAlleleMin > behavior.genetics.wildAlleleMax) {
	errors.add("behavior.genetics.wildAllele 区间非法");
}
if (behavior.genetics.sizeLootMin <= 0.0 || behavior.genetics.sizeLootMax < behavior.genetics.sizeLootMin) {
	errors.add("behavior.genetics.sizeLoot 区间非法");
}
if (behavior.genetics.cooldownMin <= 0.0 || behavior.genetics.cooldownMax < behavior.genetics.cooldownMin) {
	errors.add("behavior.genetics.cooldown 区间非法");
}
if (behavior.favor.feedAmount < 0.0 || behavior.favor.feedAmount > 1.0) {
	errors.add("behavior.favor.feedAmount 超出 [0,1]");
}
if (behavior.queryItem == null || behavior.queryItem.isBlank()
	|| behavior.queryItem.indexOf(':') < 0 || Identifier.tryParse(behavior.queryItem) == null) {
	errors.add("behavior.queryItem 必须为 namespace:path 完整形式");
}
```
加 helper：
```java
/** 把 predation 的 Map<捕食者,List<猎物>> 展开成 Map<猎物,权重> 供 validateAnimalWeights 校验。 */
private static Map<String, Double> flattenPredation(Map<String, List<String>> predation) {
	Map<String, Double> flat = new java.util.LinkedHashMap<>();
	if (predation == null) {
		return flat;
	}
	for (var entry : predation.entrySet()) {
		if (entry.getKey() == null || entry.getKey().isBlank()) {
			continue;
		}
		flat.put(entry.getKey(), 1.0);
		if (entry.getValue() != null) {
			for (String prey : entry.getValue()) {
				if (prey != null && !prey.isBlank()) {
					flat.put(prey, 1.0);
				}
			}
		}
	}
	return flat;
}
```

- [ ] **Step 3: 测试**

`EcoSpecTest` 追加：
```java
	@Test
	void parsesBehaviorSection() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{"
			+ "\"predation\":{\"minecraft:wolf\":[\"minecraft:sheep\"]},"
			+ "\"foragers\":[\"minecraft:sheep\"],\"herders\":[\"minecraft:cow\"],"
			+ "\"autoBreed\":{\"satietyThreshold\":0.8},\"genetics\":{\"mutationRate\":0.2}}}");
		EcoSpec.BehaviorSpec b = spec.behavior;
		assertEquals(0.8, b.autoBreed.satietyThreshold, 1e-9);
		assertEquals(0.2, b.genetics.mutationRate, 1e-9);
		assertEquals(1, b.predatorsOf("minecraft:sheep").size());
		assertTrue(b.canAutoBreed("minecraft:sheep"));
		assertTrue(b.isForager("minecraft:sheep"));
	}
```

`EcoConfigTest` 追加：
```java
	@Test
	void acceptsValidBehaviorWithNullDefaults() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{}}");
		assertTrue(EcoConfig.validate(spec).isEmpty());
		assertNotNull(spec.behavior.forage);
		assertNotNull(spec.behavior.genetics);
	}

	@Test
	void rejectsBadBehaviorValues() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"autoBreed\":{\"maxHerdDensity\":2.0}}}");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void rejectsBadQueryItem() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"queryItem\":\"not-a-valid-id\"}}");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
```

- [ ] **Step 4: 跑测试**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest" --tests "dev.servercontent.weathering.eco.EcoConfigTest"`
Expected: 全部 PASS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java
git commit -m "feat(eco): 行为层配置段 BehaviorSpec + 校验"
```

---

### Task 7: BehaviorContext / BehaviorExempt / BehaviorGoals 注册

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/animal/BehaviorContext.java`
- Create: `src/main/java/dev/servercontent/weathering/animal/BehaviorExempt.java`
- Create: `src/main/java/dev/servercontent/weathering/animal/BehaviorGoals.java`

- [ ] **Step 1: BehaviorContext（运行时取当前 behavior 配置）**

`src/main/java/dev/servercontent/weathering/animal/BehaviorContext.java`：
```java
package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.WeatheringMod;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.MinecraftServer;

/** 从当前 runtime 取行为配置；服务器未启动或关闭时返回 null。 */
public final class BehaviorContext {
	private BehaviorContext() {
	}

	public static EcoSpec.BehaviorSpec get(MinecraftServer server) {
		if (server == null) {
			return null;
		}
		var runtime = WeatheringMod.runtime(server);
		if (runtime == null) {
			return null;
		}
		return runtime.spec().behavior;
	}
}
```

- [ ] **Step 2: BehaviorExempt（宠物豁免守卫）**

`src/main/java/dev/servercontent/weathering/animal/BehaviorExempt.java`：
```java
package dev.servercontent.weathering.animal;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.Llama;

/** 原版驯服宠物：跳过全部野生行为，保留原版宠物系统。 */
public final class BehaviorExempt {
	private BehaviorExempt() {
	}

	public static boolean isVanillaPet(Mob mob) {
		if (mob instanceof Wolf wolf && wolf.isTame()) return true;
		if (mob instanceof Cat cat && cat.isTame()) return true;
		if (mob instanceof Parrot parrot && parrot.isTame()) return true;
		if (mob instanceof AbstractHorse horse && horse.isTame()) return true;
		if (mob instanceof Llama llama && llama.isTame()) return true;
		return false;
	}
}
```
> 若 26.2 中 `Wolf/Cat/Parrot` 在 `net.minecraft.world.entity.animal.*`，`Llama` 也在；`AbstractHorse` 在 `net.minecraft.world.entity.animal.equine`。编译报错则按 IDE 修正 import。

- [ ] **Step 3: BehaviorGoals（按配置给 mob 加 Goal）**

`src/main/java/dev/servercontent/weathering/animal/BehaviorGoals.java`：
```java
package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.animal.goal.AutoBreedGoal;
import dev.servercontent.weathering.animal.goal.FleePredatorGoal;
import dev.servercontent.weathering.animal.goal.FlockFollowGoal;
import dev.servercontent.weathering.animal.goal.ForageGoal;
import dev.servercontent.weathering.animal.goal.HuntGoal;
import dev.servercontent.weathering.animal.goal.NightRestGoal;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.Animal;

import java.util.List;

/** 按当前 behavior 配置给一只动物注册行为 Goal（由 mixin 在首 tick 调用一次）。 */
public final class BehaviorGoals {
	private BehaviorGoals() {
	}

	public static void add(GoalSelector goals, GoalSelector targets, Animal animal) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString();
		List<String> predators = b.predatorsOf(id);
		if (!predators.isEmpty()) {
			goals.addGoal(1, new FleePredatorGoal(animal, predators));
		}
		if (b.canAutoBreed(id)) {
			goals.addGoal(2, new AutoBreedGoal(animal));
		}
		if (b.restAtNight) {
			goals.addGoal(3, new NightRestGoal(animal));
		}
		if (b.isForager(id)) {
			goals.addGoal(4, new ForageGoal(animal));
		}
		if (b.isHerder(id)) {
			goals.addGoal(5, new FlockFollowGoal(animal));
		}
		List<String> preyList = b.predation.get(id);
		if (preyList != null && !preyList.isEmpty()) {
			targets.addGoal(3, new HuntGoal(animal, preyList));
		}
	}
}
```
> 此任务引用的 goal 类在 Task 8-11 创建。为保持编译通过，可在本任务先建 6 个空壳 goal 类（只实现 `canUse() { return false; }`），后续任务逐个填充。建议先建空壳再实现。

- [ ] **Step 4: 建 6 个空壳 Goal 类（保证编译）**

`src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java`（其余 5 个同名模式）：
```java
package dev.servercontent.weathering.animal.goal;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;

/** 占位：Task 8 填充。 */
public final class ForageGoal extends Goal {
	public ForageGoal(Animal animal) {
	}

	@Override
	public boolean canUse() {
		return false;
	}
}
```
`AutoBreedGoal` 构造器 `(Animal)`、`FleePredatorGoal` 构造器 `(Animal, java.util.List<String>)`、`NightRestGoal` 构造器 `(Animal)`、`FlockFollowGoal` 构造器 `(Animal)`、`HuntGoal` 构造器 `(Animal, java.util.List<String>)`。全部只 `canUse() { return false; }`。

- [ ] **Step 5: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/BehaviorContext.java src/main/java/dev/servercontent/weathering/animal/BehaviorExempt.java src/main/java/dev/servercontent/weathering/animal/BehaviorGoals.java src/main/java/dev/servercontent/weathering/animal/goal/
git commit -m "feat(animal): 行为注册骨架 BehaviorContext/Exempt/Goals + 6 个空壳 Goal"
```

---

### Task 8: ForageGoal（觅食）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java`
- Create: `src/main/java/dev/servercontent/weathering/animal/AnimalEcologyHooks.java`

- [ ] **Step 1: 实现 ForageGoal**

`ForageGoal.java` 完整实现：
```java
package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalEcologyHooks;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.TallFlowerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.EnumSet;

/** 觅食：饱食低于阈值时找附近草/花走过去吃，真实消费植物、扣 pastureHealth、回饱食。 */
public final class ForageGoal extends Goal {
	private final Animal animal;
	private BlockPos target;
	private int scanTimer;
	private int cooldown;

	public ForageGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		if (!b.isForager(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString())) {
			return false;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		if (data.satiety >= b.forage.eatThreshold) {
			return false;
		}
		if (cooldown > 0) {
			cooldown--;
			return false;
		}
		if (--scanTimer > 0) {
			return target != null;
		}
		scanTimer = b.forage.scanIntervalTicks;
		target = findPlant(b.forage.radius);
		return target != null;
	}

	@Override
	public void start() {
		moveTo();
	}

	@Override
	public void tick() {
		if (target == null) {
			return;
		}
		if (animal.level().getBlockState(target).isAir()) {
			target = null;
			return;
		}
		double distSqr = animal.distanceToSqr(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
		if (distSqr < 2.5) {
			eat();
			EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
			cooldown = b != null ? b.forage.cooldownTicks : 100;
			target = null;
		} else {
			moveTo();
		}
	}

	private void moveTo() {
		if (target != null) {
			animal.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
		}
	}

	private void eat() {
		ServerLevel level = (ServerLevel) animal.level();
		BlockState state = level.getBlockState(target);
		Block block = state.getBlock();
		if (!isEdible(block)) {
			return;
		}
		if (block instanceof DoublePlantBlock) {
			DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
			BlockPos other = half == DoubleBlockHalf.UPPER ? target.below() : target.above();
			level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		level.setBlock(target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
		AnimalData data = AnimalDataStorage.get(animal);
		if (b != null) {
			data.satiety = SatietyModel.restore(data.satiety, b.forage.eatRestore);
		}
		AnimalDataStorage.put(animal, data);
		AnimalEcologyHooks.onForageEat(level, target);
		animal.playSound(SoundEvents.GRASS_HIT, 0.8F, 1.0F);
		level.sendParticles(
			new DustParticleOptions(ARGB.color(90, 140, 70), 0.8f),
			target.getX() + 0.5, target.getY() + 0.3, target.getZ() + 0.5,
			3, 0.2, 0.1, 0.2, 0.1);
	}

	private BlockPos findPlant(int radius) {
		ServerLevel level = (ServerLevel) animal.level();
		BlockPos origin = animal.blockPosition();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				for (int dy = -2; dy <= 2; dy++) {
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					if (isEdible(level.getBlockState(cursor).getBlock())) {
						return cursor.immutable();
					}
				}
			}
		}
		return null;
	}

	private static boolean isEdible(Block block) {
		return block == Blocks.SHORT_GRASS || block == Blocks.TALL_GRASS
			|| block == Blocks.FERN || block == Blocks.LARGE_FERN
			|| block instanceof FlowerBlock || block instanceof TallFlowerBlock;
	}
}
```

- [ ] **Step 2: AnimalEcologyHooks（真实吃草扣 pastureHealth）**

`src/main/java/dev/servercontent/weathering/animal/AnimalEcologyHooks.java`：
```java
package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.eco.EcoCell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** 行为层 → 信号层桥：真实吃草扣区块 pastureHealth。 */
public final class AnimalEcologyHooks {
	private AnimalEcologyHooks() {
	}

	/** 每吃一棵草扣除少量牧场丰度（≈1 秒自然恢复量）。 */
	public static void onForageEat(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkAt(pos);
		EcoCell cell = EcoChunkStorage.get(chunk);
		double before = cell.pastureHealth;
		cell.pastureHealth = Math.max(0.0, before - 0.01);
		if (cell.pastureHealth != before) {
			EcoChunkStorage.put(chunk, cell);
		}
	}
}
```

- [ ] **Step 3: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java src/main/java/dev/servercontent/weathering/animal/AnimalEcologyHooks.java
git commit -m "feat(animal): ForageGoal 觅食——真实吃草/回饱食/扣 pastureHealth"
```

---

### Task 9: FleePredatorGoal + HuntGoal（躲避天敌 / 捕食）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/FleePredatorGoal.java`
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java`

- [ ] **Step 1: 实现 FleePredatorGoal**

`FleePredatorGoal.java`：
```java
package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 躲避天敌：猎物见配置捕食者逃跑；predatorPressure 高更警觉。 */
public final class FleePredatorGoal extends Goal {
	private final PathfinderMob mob;
	private final Set<EntityType<?>> predatorTypes = new HashSet<>();
	private LivingEntity predator;
	private Vec3 fleePos;
	private int scanTimer;

	public FleePredatorGoal(Animal animal, List<String> predatorIds) {
		this.mob = animal;
		for (String id : predatorIds) {
			Identifier identifier = Identifier.tryParse(id);
			if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
				predatorTypes.add(BuiltInRegistries.ENTITY_TYPE.getValue(identifier));
			}
		}
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		if (--scanTimer > 0) {
			return predator != null && predator.isAlive();
		}
		scanTimer = b.flee.scanIntervalTicks;
		int radius = b.flee.radius;
		predator = findPredator(radius);
		if (predator == null) {
			return false;
		}
		fleePos = DefaultRandomPos.getPosAway(mob, 16, 7, predator.position());
		return fleePos != null;
	}

	@Override
	public void start() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b != null && fleePos != null) {
			mob.getNavigation().moveTo(fleePos.x, fleePos.y, fleePos.z, b.flee.walkSpeed);
		}
	}

	@Override
	public void tick() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || predator == null || !predator.isAlive()) {
			return;
		}
		double safe = b.flee.safeDistance;
		if (mob.distanceToSqr(predator) > safe * safe) {
			return;
		}
		Vec3 away = DefaultRandomPos.getPosAway(mob, 16, 7, predator.position());
		if (away != null) {
			mob.getNavigation().moveTo(away.x, away.y, away.z, b.flee.sprintSpeed);
		}
	}

	private LivingEntity findPredator(int radius) {
		if (predatorTypes.isEmpty()) {
			return null;
		}
		AABB box = mob.getBoundingBox().inflate(radius);
		List<LivingEntity> found = mob.level().getEntities(
			EntityTypeTest.forClass(LivingEntity.class), box,
			e -> predatorTypes.contains(e.getType()) && mob.getSensing().hasLineOfSight(e));
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : found) {
			double d = mob.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}
}
```

- [ ] **Step 2: 实现 HuntGoal**

`HuntGoal.java`：
```java
package dev.servercontent.weathering.animal.goal;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 捕食：捕食者追杀配置的猎物。 */
public final class HuntGoal extends NearestAttackableTargetGoal<LivingEntity> {
	public HuntGoal(Animal predator, List<String> preyIds) {
		super(predator, LivingEntity.class, 10, true, false, (target, level) -> preyTypes(preyIds).contains(target.getType()));
	}

	private static Set<EntityType<?>> preyTypes(List<String> preyIds) {
		Set<EntityType<?>> types = new HashSet<>();
		for (String id : preyIds) {
			Identifier identifier = Identifier.tryParse(id);
			if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
				types.add(BuiltInRegistries.ENTITY_TYPE.getValue(identifier));
			}
		}
		return types;
	}
}
```
> `NearestAttackableTargetGoal(Mob, Class<LivingEntity>, int randomInterval, boolean mustSee, boolean mustReach, TargetingConditions.Selector)`——Selector 是函数式接口 `(LivingEntity, ServerLevel) -> boolean`。若此重载签名不符，用 `(Mob, Class, boolean, boolean, Selector)`（4 参版，`randomInterval` 默认）替换。

- [ ] **Step 3: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/FleePredatorGoal.java src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java
git commit -m "feat(animal): FleePredatorGoal 逃跑 + HuntGoal 捕食"
```

---

### Task 10: NightRestGoal + FlockFollowGoal（昼夜作息 / 群居）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/NightRestGoal.java`
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/FlockFollowGoal.java`

- [ ] **Step 1: 实现 NightRestGoal**

`NightRestGoal.java`：
```java
package dev.servercontent.weathering.animal.goal;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** 夜晚站定休息（MOVE flag 压住游荡），白天恢复。 */
public final class NightRestGoal extends Goal {
	private final Mob mob;

	public NightRestGoal(Mob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		return mob.level().getOverworldClockTime() % 24000L >= 13000L;
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public void start() {
		mob.getNavigation().stop();
	}

	@Override
	public void tick() {
		mob.getNavigation().stop();
	}
}
```

- [ ] **Step 2: 实现 FlockFollowGoal**

`FlockFollowGoal.java`：
```java
package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.List;

/** 群居：同种成年松散聚群；herdDensity 高则散开。 */
public final class FlockFollowGoal extends Goal {
	private final Animal animal;
	private LivingEntity leader;
	private int scanTimer;

	public FlockFollowGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		if (--scanTimer > 0) {
			return leader != null && leader.isAlive();
		}
		scanTimer = b.flock.scanIntervalTicks;
		EcoCell cell = EcoChunkStorage.get(animal.level().getChunkAt(animal.blockPosition()));
		if (cell.herdDensity > 0.5) {
			leader = null;
			return false;
		}
		leader = findLeader(b.flock.radius);
		return leader != null && animal.distanceToSqr(leader) > b.flock.minDist * b.flock.minDist;
	}

	@Override
	public void tick() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || leader == null || !leader.isAlive()) {
			return;
		}
		double d = animal.distanceToSqr(leader);
		if (d > b.flock.maxDist * b.flock.maxDist) {
			animal.getNavigation().moveTo(leader, 1.0);
		} else if (d < b.flock.minDist * b.flock.minDist) {
			animal.getNavigation().stop();
		}
	}

	private LivingEntity findLeader(int radius) {
		AABB box = animal.getBoundingBox().inflate(radius);
		List<Animal> found = animal.level().getEntities(
			EntityTypeTest.forClass(animal.getClass()), box,
			e -> e != animal && !e.isBaby() && e.getType() == animal.getType());
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (Animal e : found) {
			double d = animal.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}
}
```

- [ ] **Step 3: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/NightRestGoal.java src/main/java/dev/servercontent/weathering/animal/goal/FlockFollowGoal.java
git commit -m "feat(animal): NightRestGoal 夜息 + FlockFollowGoal 群居"
```

---

### Task 11: AutoBreedGoal（野生自主繁殖）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/AutoBreedGoal.java`

- [ ] **Step 1: 实现 AutoBreedGoal**

`AutoBreedGoal.java`：
```java
package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.List;

/** 野生自主繁殖：成年+吃饱+不拥挤+附近有同种伙伴 → 双方自动发情，交配交给原版 BreedGoal。 */
public final class AutoBreedGoal extends Goal {
	private final Animal animal;
	private Animal partner;
	private int scanTimer;

	public AutoBreedGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		if (animal.isBaby() || animal.isInLove() || animal.getAge() != 0) {
			return false;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		if (data.satiety < b.autoBreed.satietyThreshold) {
			return false;
		}
		EcoCell cell = EcoChunkStorage.get(animal.level().getChunkAt(animal.blockPosition()));
		if (cell.herdDensity >= b.autoBreed.maxHerdDensity) {
			return false;
		}
		if (--scanTimer > 0) {
			return partner != null && partner.isAlive();
		}
		scanTimer = b.autoBreed.scanIntervalTicks;
		partner = findPartner(b.autoBreed.radius, b.autoBreed.satietyThreshold);
		return partner != null;
	}

	@Override
	public void tick() {
		if (partner == null || !partner.isAlive() || !animal.isAlive()) {
			return;
		}
		animal.setInLoveTime(600);
		partner.setInLoveTime(600);
	}

	private Animal findPartner(int radius, double threshold) {
		AABB box = animal.getBoundingBox().inflate(radius);
		List<Animal> found = animal.level().getEntities(
			EntityTypeTest.forClass(animal.getClass()), box,
			e -> e != animal && !e.isBaby() && !e.isInLove()
				&& AnimalDataStorage.get(e).satiety >= threshold);
		Animal nearest = null;
		double best = Double.MAX_VALUE;
		for (Animal e : found) {
			double d = animal.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}
}
```

- [ ] **Step 2: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/AutoBreedGoal.java
git commit -m "feat(animal): AutoBreedGoal 野生自主繁殖（饱食+承载量双门控）"
```

---

### Task 12: mixin 基础设施 + AnimalBehaviorMixin

**Files:**
- Create: `src/main/resources/weathering.mixins.json`
- Modify: `src/main/resources/fabric.mod.json`
- Create: `src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java`
- Create: `src/main/java/dev/servercontent/weathering/mixin/AnimalBehaviorMixin.java`

- [ ] **Step 1: mixins.json + fabric.mod.json**

`src/main/resources/weathering.mixins.json`：
```json
{
	"required": true,
	"package": "dev.servercontent.weathering.mixin",
	"compatibilityLevel": "JAVA_25",
	"server": [
		"AnimalBehaviorMixin",
		"AnimalBreedingMixin",
		"AgeableGrowthMixin",
		"LootScaleMixin"
	],
	"injectors": {
		"defaultRequire": 1
	}
}
```
`fabric.mod.json` 在 `"entrypoints"` 之后加：
```json
	"mixins": [
		"weathering.mixins.json"
	],
```

- [ ] **Step 2: AnimalBehavior 运行时 helper**

`src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java`：
```java
package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;

/** 行为层每 tick 逻辑：初始化（饱食+野生基因+活力）、饱食衰减、饥饿粒子/减速。 */
public final class AnimalBehavior {
	private static final Identifier VITALITY_ID = Identifier.fromNamespaceAndPath("weathering", "vitality");
	private static final Identifier HUNGER_SPEED_ID = Identifier.fromNamespaceAndPath("weathering", "hunger_slow");

	private AnimalBehavior() {
	}

	/** 首 tick：无数据则写入初始饱食+野生基因；应用活力属性。 */
	public static void initialize(Animal animal) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		if (!AnimalDataStorage.contains(animal)) {
			AnimalData data = AnimalDataStorage.get(animal);
			data.satiety = b.satiety.initial;
			if (b.genetics.enabled) {
				AnimalGenetics.wild(data, animal.getRandom(), b.genetics.wildAlleleMin, b.genetics.wildAlleleMax);
			}
			AnimalDataStorage.put(animal, data);
		}
		if (b.genetics.enabled) {
			applyVitality(animal, b);
		}
	}

	/** 活力基因 → 最大生命修正（addOrReplace 幂等，固定 id）。 */
	public static void applyVitality(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		double bonus = AnimalGenetics.vitalityBonus(data.vitalityPhenotype(), b.genetics.vitalityMaxHearts);
		AttributeInstance attr = animal.getAttribute(Attributes.MAX_HEALTH);
		if (attr != null) {
			attr.addOrReplacePermanentModifier(
				new AttributeModifier(VITALITY_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	/** 每 20 tick：饱食衰减 + 减速 + 饥饿粒子。 */
	public static void tick(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		data.satiety = SatietyModel.decay(data.satiety, b.satiety.decayPerSecond, 1.0);
		AnimalDataStorage.put(animal, data);

		AttributeInstance speed = animal.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			if (data.satiety < b.satiety.lowSpeedSatiety) {
				speed.addOrReplacePermanentModifier(
					new AttributeModifier(HUNGER_SPEED_ID, -0.4, AttributeModifier.Operation.MULTIPLY_TOTAL));
			} else {
				speed.removeModifier(HUNGER_SPEED_ID);
			}
		}
		if (data.satiety < b.satiety.lowParticleSatiety && animal.getRandom().nextFloat() < 0.2f) {
			ServerLevel level = (ServerLevel) animal.level();
			level.sendParticles(
				new DustParticleOptions(ARGB.color(80, 110, 60), 0.7f),
				animal.getX(), animal.getY() + 0.4, animal.getZ(),
				1, 0.1, 0.05, 0.1, 0.0);
		}
	}
}
```

- [ ] **Step 3: AnimalBehaviorMixin**

`src/main/java/dev/servercontent/weathering/mixin/AnimalBehaviorMixin.java`：
```java
package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalBehavior;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.BehaviorExempt;
import dev.servercontent.weathering.animal.BehaviorGoals;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 懒注册行为 Goal + 饱食衰减 + 活力属性（Mob.tick HEAD，服务端）。 */
@Mixin(Mob.class)
public abstract class AnimalBehaviorMixin {
	@Unique
	private boolean weathering$goalsRegistered;
	@Unique
	private int weathering$tickCounter;

	@Inject(method = "tick", at = @At("HEAD"))
	private void weathering$onTick(CallbackInfo ci) {
		Mob mob = (Mob) (Object) this;
		if (mob.level().isClientSide() || !(mob instanceof Animal animal)) {
			return;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		if (!weathering$goalsRegistered) {
			weathering$goalsRegistered = true;
			AnimalBehavior.initialize(animal);
			if (!BehaviorExempt.isVanillaPet(mob)) {
				BehaviorGoals.add(this.goalSelector, this.targetSelector, animal);
			}
		}
		if (++weathering$tickCounter >= 20) {
			weathering$tickCounter = 0;
			AnimalBehavior.tick(animal, b);
		}
	}
}
```
> `this.goalSelector` / `this.targetSelector` 是 `Mob` 的 protected 字段，mixin 已合入 `Mob`，可直接访问。

- [ ] **Step 4: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL
> 注：`AnimalBreedingMixin`/`AgeableGrowthMixin`/`LootScaleMixin` 尚未创建，`weathering.mixins.json` 引用它们会让运行时报错，但**编译**不受影响。为安全，本任务先把它们创建为空壳 mixin（`@Mixin` 注解但无注入方法），Task 13-14 填充。或暂时把 mixins.json 只列 `AnimalBehaviorMixin`，Task 13/14 再加回。

- [ ] **Step 5: Commit**

```bash
git add src/main/resources/weathering.mixins.json src/main/resources/fabric.mod.json src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java src/main/java/dev/servercontent/weathering/mixin/AnimalBehaviorMixin.java
git commit -m "feat(mixin): mixin 基建 + AnimalBehaviorMixin（懒注册/饱食衰减/活力）"
```

---

### Task 13: AnimalBreedingMixin（喂食好感/遗传注入/冷却缩放/紫水晶片查询）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java`
- Create: `src/main/java/dev/servercontent/weathering/mixin/AnimalBreedingMixin.java`

- [ ] **Step 1: AnimalQuery（聊天栏基因查询）**

`src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java`：
```java
package dev.servercontent.weathering.animal;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;

import java.util.Locale;

/** 显示动物的基因/饱食/好感（命令与紫水晶片共用）。 */
public final class AnimalQuery {
	private AnimalQuery() {
	}

	public static void send(ServerPlayer player, Animal animal) {
		AnimalData data = AnimalDataStorage.get(animal);
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString();
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"%s 饱食 %.0f%% 好感 %.0f%% | 体型 %.2f 活力 %.2f 产仔 %.2f 产量 %.2f",
			id, data.satiety * 100.0, FavorModel.maxFavor(data.favor) * 100.0,
			data.sizePhenotype(), data.vitalityPhenotype(), data.fecundityPhenotype(), data.producePhenotype())));
	}
}
```

- [ ] **Step 2: AnimalBreedingMixin**

`src/main/java/dev/servercontent/weathering/mixin/AnimalBreedingMixin.java`：
```java
package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.AnimalQuery;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.FavorModel;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 喂食回饱食+好感、繁殖遗传注入+冷却缩放+父母扣饱食、紫水晶片查询。 */
@Mixin(Animal.class)
public abstract class AnimalBreedingMixin {
	@Inject(method = "setInLove", at = @At("HEAD"))
	private void weathering$onSetInLove(@Nullable Player player, CallbackInfo ci) {
		Animal animal = (Animal) (Object) this;
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		data.satiety = SatietyModel.restore(data.satiety, b.satiety.feedRestore);
		if (player != null) {
			data.favor = FavorModel.addFavor(data.favor, player.getUUID(), b.favor.feedAmount);
		}
		AnimalDataStorage.put(animal, data);
	}

	@Inject(method = "finalizeSpawnChildFromBreeding", at = @At("HEAD"))
	private void weathering$onBreed(ServerLevel level, Animal partner, @Nullable AgeableMob offspring, CallbackInfo ci) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
		if (b == null || !b.enabled || offspring == null) {
			return;
		}
		Animal mother = (Animal) (Object) this;
		AnimalData motherData = AnimalDataStorage.get(mother);
		AnimalData fatherData = AnimalDataStorage.get(partner);
		AnimalData childData = AnimalDataStorage.get(offspring);
		if (b.genetics.enabled) {
			AnimalGenetics.inherit(childData, motherData, fatherData, level.getRandom(),
				b.genetics.mutationRate, b.genetics.mutationMagnitude);
		}
		childData.satiety = SatietyModel.clamp01((motherData.satiety + fatherData.satiety) / 2.0);
		AnimalDataStorage.put(offspring, childData);

		motherData.satiety = SatietyModel.afterBreeding(motherData.satiety, b.satiety.breedingCost);
		fatherData.satiety = SatietyModel.afterBreeding(fatherData.satiety, b.satiety.breedingCost);
		AnimalDataStorage.put(mother, motherData);
		AnimalDataStorage.put(partner, fatherData);
	}

	@Redirect(method = "finalizeSpawnChildFromBreeding",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/Animal;setAge(I)V"))
	private void weathering$scaleCooldown(Animal mob, int age) {
		if (age != 6000) {
			mob.setAge(age);
			return;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled || !b.genetics.enabled) {
			mob.setAge(age);
			return;
		}
		AnimalData data = AnimalDataStorage.get(mob);
		double scale = AnimalGenetics.cooldownScale(data.fecundityPhenotype(), b.genetics.cooldownMin, b.genetics.cooldownMax);
		mob.setAge((int) (6000 * scale));
	}

	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void weathering$onMobInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Animal animal = (Animal) (Object) this;
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		ItemStack stack = player.getItemInHand(hand);
		Item queryItem = queryItem(b.queryItem);
		if (queryItem == null || !stack.is(queryItem)) {
			return;
		}
		if (player instanceof ServerPlayer sp) {
			AnimalQuery.send(sp, animal);
			cir.setReturnValue(InteractionResult.SUCCESS);
		}
	}

	/** 解析查询物品；非法/未知 ID 返回 null（查询禁用）。 */
	private static Item queryItem(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier == null || !BuiltInRegistries.ITEM.containsKey(identifier)) {
			return null;
		}
		return BuiltInRegistries.ITEM.getValue(identifier);
	}
}
```

- [ ] **Step 3: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL
> 若 `setAge` 的目标描述符或 `@Redirect` 参数不匹配导致运行期注入失败，把 mixins.json 里该项标 `"required": false` 或该 @Redirect 加 `require = 0`（见 Task 12 说明）。

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java src/main/java/dev/servercontent/weathering/mixin/AnimalBreedingMixin.java
git commit -m "feat(mixin): AnimalBreedingMixin 喂食/遗传注入/冷却缩放/紫水晶片查询"
```

---

### Task 14: AgeableGrowthMixin + LootScaleMixin

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/mixin/AgeableGrowthMixin.java`
- Create: `src/main/java/dev/servercontent/weathering/mixin/LootScaleMixin.java`

- [ ] **Step 1: AgeableGrowthMixin（喂幼崽生长随饱食缩放）**

`src/main/java/dev/servercontent/weathering/mixin/AgeableGrowthMixin.java`：
```java
package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 喂幼崽生长速度随饱食缩放（饿 → 长得慢）。 */
@Mixin(AgeableMob.class)
public abstract class AgeableGrowthMixin {
	@ModifyVariable(method = "ageUp(IZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private int weathering$scaledSeconds(int seconds) {
		if (seconds <= 0) {
			return seconds;
		}
		AgeableMob mob = (AgeableMob) (Object) this;
		if (!(mob instanceof Animal animal)) {
			return seconds;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled) {
			return seconds;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		double factor = SatietyModel.growthFactor(data.satiety, b.satiety.growthSpeedMin, b.satiety.growthSpeedMax);
		return (int) (seconds * factor);
	}
}
```
> `ageUp` 有两个重载 `(I)V` 和 `(IZ)V`，这里显式锁定 2 参版。若 `@ModifyVariable` 注入失败，改 `@Inject(method="ageUp(IZ)V", at=@At("HEAD"), cancellable=true)` + `ci.cancel()` 后手动 `mob.ageUp(scaled, forced)`（用 `@Invoker` 或 `@Shadow` 调原方法）。

- [ ] **Step 2: LootScaleMixin（体型 → 死亡掉落量缩放，软注入）**

`src/main/java/dev/servercontent/weathering/mixin/LootScaleMixin.java`：
```java
package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Consumer;

/** 体型基因 → 死亡掉落量乘子（仅 Animal + 有基因）。require=0 软注入。 */
@Mixin(LivingEntity.class)
public abstract class LootScaleMixin {
	@ModifyArg(
		method = "dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;ZLnet/minecraft/resources/ResourceKey;Ljava/util/function/Consumer;)V",
		at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;JLjava/util/function/Consumer;)V"),
		index = 2,
		require = 0)
	private Consumer<ItemStack> weathering$scaleLoot(Consumer<ItemStack> consumer) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!(self instanceof Animal animal)) {
			return consumer;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled || !b.genetics.enabled) {
			return consumer;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		double multiplier = AnimalGenetics.sizeLootMultiplier(data.sizePhenotype(), b.genetics.sizeLootMin, b.genetics.sizeLootMax);
		if (Math.abs(multiplier - 1.0) < 1e-6) {
			return consumer;
		}
		return stack -> {
			if (stack == null || stack.isEmpty()) {
				consumer.accept(stack);
				return;
			}
			int count = (int) Math.round(stack.getCount() * multiplier);
			if (count > 0) {
				consumer.accept(stack.copyWithCount(count));
			}
		};
	}
}
```
> 若描述符与运行时不匹配（`require = 0`），注入静默跳过，不影响服务器启动——这是有意的软性保护。

- [ ] **Step 3: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/mixin/AgeableGrowthMixin.java src/main/java/dev/servercontent/weathering/mixin/LootScaleMixin.java
git commit -m "feat(mixin): AgeableGrowthMixin 生长缩放 + LootScaleMixin 体型掉落"
```

---

### Task 15: 产量基因拦截（羊/鸡/牛）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/mixin/ProduceMixin.java`

- [ ] **Step 1: 实现 ProduceMixin**

`src/main/java/dev/servercontent/weathering/mixin/ProduceMixin.java`（三个子 mixin，全部 `require=0` 软注入）：
```java
package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiConsumer;

/** 产量基因：羊毛量 / 下蛋频率 / 牛奶量。三个子 mixin 全部 require=0 软注入。 */
public final class ProduceMixin {
	private ProduceMixin() {
	}

	/** 羊：剪切后按 produce 追加额外羊毛（不碰原掉落）。 */
	@Mixin(Sheep.class)
	public abstract static class SheepMixin {
		@Inject(method = "shear", at = @At("TAIL"), require = 0)
		private void weathering$extraWool(ServerLevel level, net.minecraft.sounds.SoundSource soundSource, ItemStack tool, CallbackInfo ci) {
			Sheep sheep = (Sheep) (Object) this;
			EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
			if (b == null || !b.enabled || !b.genetics.enabled || !b.genetics.produceSheep) {
				return;
			}
			double factor = AnimalGenetics.produceWoolScale(AnimalDataStorage.get(sheep).producePhenotype());
			if (factor <= 1.001) {
				return;
			}
			int extra = Math.max(1, (int) Math.round((factor - 1.0) * 2.0));
			ItemStack wool = new ItemStack(woolForColor(sheep.getColor()));
			wool.setCount(extra);
			level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level,
				sheep.getX(), sheep.getY() + 0.5, sheep.getZ(), wool));
		}

		/** DyeColor → 对应羊毛 Item。 */
		private static net.minecraft.world.item.Item woolForColor(net.minecraft.world.item.DyeColor color) {
			net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse("minecraft:" + color.getSerializedName() + "_wool");
			return id != null ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id) : net.minecraft.world.item.Items.WHITE_WOOL;
		}
	}
```

`ChickenMixin`（下蛋频率）：
```java
	@Mixin(Chicken.class)
	public abstract static class ChickenMixin {
		@Redirect(method = "aiStep",
			at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/animal/chicken/Chicken;eggTime:I", opcode = org.objectweb.asm.Opcodes.PUTFIELD),
			require = 0)
		private void weathering$scaleEggTimer(Chicken chicken, int value) {
			EcoSpec.BehaviorSpec b = BehaviorContext.get(chicken.level().getServer());
			double factor = 1.0;
			if (b != null && b.enabled && b.genetics.enabled && b.genetics.produceChicken) {
				factor = AnimalGenetics.produceEggSpeed(AnimalDataStorage.get(chicken).producePhenotype());
			}
			chicken.eggTime = Math.max(1200, (int) (value / factor));
		}
	}
```
> `Chicken.eggTime` 是 `public int eggTime`，mixin 直接可写。`@Redirect` PUTFIELD 时 handler 参数 `(Chicken instance, int newValue)`。

`CowMixin`（牛奶）：
```java
	@Mixin(AbstractCow.class)
	public abstract static class CowMixin {
		@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true, require = 0)
		private void weathering$bonusMilk(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
			AbstractCow cow = (AbstractCow) (Object) this;
			if (cow.isBaby() || !player.getItemInHand(hand).is(Items.BUCKET)) {
				return;
			}
			EcoSpec.BehaviorSpec b = BehaviorContext.get(cow.level().getServer());
			if (b == null || !b.enabled || !b.genetics.enabled || !b.genetics.produceCow) {
				return;
			}
			int bonus = AnimalGenetics.produceMilkBonus(AnimalDataStorage.get(cow).producePhenotype());
			if (bonus <= 0) {
				return;
			}
			ItemStack milk = new ItemStack(Items.MILK_BUCKET);
			if (!player.getInventory().add(milk)) {
				cow.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(cow.level(),
					player.getX(), player.getY(), player.getZ(), milk));
			}
		}
	}
```
> 注：原版 `AbstractCow.mobInteract` 里已返回 `SUCCESS` 并替换手上的桶；这里在 HEAD 追加一桶奶（若背包满则掉落）。不改原返回。

- [ ] **Step 2: 修正 mixins.json**

`weathering.mixins.json` 的 `server` 数组加 `"ProduceMixin$SheepMixin"`、`"ProduceMixin$ChickenMixin"`、`"ProduceMixin$CowMixin"`（内部类用 `$` 分隔）。

- [ ] **Step 3: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL
> 若 `getColor().getWool()` 或某注入点不匹配，`require=0` 保证不炸服；编译报错则按 IDE 修正类型名（如 DyeColor 相关）。

- [ ] **Step 4: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/mixin/ProduceMixin.java src/main/resources/weathering.mixins.json
git commit -m "feat(mixin): 产量基因拦截——羊毛量/下蛋频率/牛奶量（软注入）"
```

---

### Task 16: /weathering genes 命令 + status 扩展

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringCommands.java`

- [ ] **Step 1: 加 genes 子命令**

`WeatheringCommands.register()` 里 `Commands.literal("force")...` 之后加：
```java
					.then(Commands.literal("genes")
						.executes(context -> genes(context.getSource())))
```
`register` 闭包外加方法：
```java
	private static int genes(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		if (!(source.getEntity() instanceof ServerPlayer player)) {
			source.sendFailure(Component.literal("该命令需要玩家执行"));
			return 0;
		}
		Animal animal = findLookedAtAnimal(player, 10);
		if (animal == null) {
			source.sendFailure(Component.literal("没有看向任何动物（10 格内）"));
			return 0;
		}
		AnimalQuery.send(player, animal);
		return 1;
	}

	/** 找玩家视线方向 10 格内最近的动物。 */
	private static Animal findLookedAtAnimal(ServerPlayer player, double range) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition(1.0F);
		net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
		AABB box = new AABB(eye, eye.add(look.scale(range))).inflate(3.0);
		List<Animal> animals = player.level().getEntities(EntityTypeTest.forClass(Animal.class), box,
			e -> !e.isRemoved());
		Animal best = null;
		double bestDot = Double.NEGATIVE_INFINITY;
		for (Animal a : animals) {
			net.minecraft.world.phys.Vec3 to = a.getEyePosition(1.0F).subtract(eye).normalize();
			double dot = to.dot(look);
			if (dot > 0.5 && dot > bestDot) {
				bestDot = dot;
				best = a;
			}
		}
		return best;
	}
```
`inspect` 的状态字符串末尾追加 5 个新信号：
```java
			"... 牛肥 %.2f，捕食 %.2f，密度 %.2f，践踏 %.2f，拱土 %.2f，牧场 %.2f",
			... cell.cowPressure,
			cell.predatorPressure, cell.herdDensity, cell.trampling, cell.rooting, cell.pastureHealth
```
`import` 补充：
```java
import dev.servercontent.weathering.animal.AnimalQuery;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import java.util.List;
```

- [ ] **Step 2: 编译**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add src/main/java/dev/servercontent/weathering/WeatheringCommands.java
git commit -m "feat(cmd): /weathering genes 动物基因查询 + status 显示信号层"
```

---

### Task 17: 默认配置 JSON（ecology + behavior 段）

**Files:**
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Modify: `run/config/weathering/ecosystem.json`

- [ ] **Step 1: ecosystem-default.json 加两段**

在 `"animals"` 段之后、`"reachability"` 之前插入：
```json
	"ecology": {
		"sampleRadiusChunks": 1,
		"sampleIntervalTicks": 200,
		"predators": {
			"predators": { "minecraft:wolf": 0.5, "minecraft:fox": 0.3, "minecraft:cat": 0.2, "minecraft:ocelot": 0.2 },
			"prey": { "minecraft:sheep": 1.0, "minecraft:rabbit": 1.0, "minecraft:chicken": 1.0, "minecraft:cow": 0.6 },
			"maxPressure": 1.0, "decayRate": 0.004, "grazeSuppression": 0.6, "panicTrampling": 0.3
		},
		"density": {
			"herbivores": { "minecraft:sheep": 1.0, "minecraft:cow": 1.0, "minecraft:rabbit": 0.5, "minecraft:chicken": 0.5 },
			"carryingCapacity": 8.0, "maxDensity": 1.0, "decayRate": 0.01, "competitionStress": 0.5
		},
		"niche": {
			"trampling": { "minecraft:horse": 1.0, "minecraft:sheep": 0.4, "minecraft:cow": 0.5 },
			"rooting": { "minecraft:pig": 1.0 },
			"maxTrampling": 1.0, "maxRooting": 1.0, "tramplingSuppression": 0.5,
			"rootingFertility": 0.3, "rootingMossErosion": 0.2, "decayRate": 0.004
		},
		"pasture": { "eatRate": 0.02, "recoverRate": 0.01, "maxHealth": 1.0, "minHealth": 0.0 },
		"circadian": {
			"enabled": true,
			"diurnal": ["minecraft:sheep", "minecraft:cow", "minecraft:chicken", "minecraft:pig", "minecraft:horse", "minecraft:bee", "minecraft:wolf"],
			"nocturnal": ["minecraft:fox", "minecraft:cat", "minecraft:ocelot"],
			"crepuscular": ["minecraft:rabbit"]
		}
	},
	"behavior": {
		"enabled": true,
		"predation": {
			"minecraft:wolf": ["minecraft:sheep", "minecraft:cow", "minecraft:rabbit"],
			"minecraft:fox": ["minecraft:chicken", "minecraft:rabbit"]
		},
		"foragers": ["minecraft:sheep", "minecraft:cow", "minecraft:rabbit", "minecraft:chicken", "minecraft:pig"],
		"herders": ["minecraft:sheep", "minecraft:cow"],
		"restAtNight": true,
		"forage": { "scanIntervalTicks": 20, "radius": 8, "eatThreshold": 0.9, "eatRestore": 0.15, "cooldownTicks": 100 },
		"flee": { "scanIntervalTicks": 10, "radius": 8, "walkSpeed": 1.2, "sprintSpeed": 1.7, "safeDistance": 12.0 },
		"flock": { "scanIntervalTicks": 40, "radius": 6, "minDist": 2.0, "maxDist": 3.5 },
		"autoBreed": { "satietyThreshold": 0.7, "scanIntervalTicks": 40, "radius": 8, "maxHerdDensity": 0.7 },
		"satiety": { "initial": 0.7, "decayPerSecond": 0.0005, "breedingCost": 0.3, "feedRestore": 0.2, "lowParticleSatiety": 0.25, "lowSpeedSatiety": 0.15, "growthSpeedMin": 0.8, "growthSpeedMax": 1.2 },
		"genetics": { "enabled": true, "mutationRate": 0.1, "mutationMagnitude": 0.05, "wildAlleleMin": 0.2, "wildAlleleMax": 0.8, "sizeLootMin": 0.7, "sizeLootMax": 1.6, "vitalityMaxHearts": 6.0, "cooldownMin": 0.6, "cooldownMax": 1.4, "produceSheep": true, "produceChicken": true, "produceCow": true },
		"favor": { "feedAmount": 0.05 },
		"queryItem": "minecraft:amethyst_shard"
	},
```

- [ ] **Step 2: 同步到 run/config**

把同样的两段 JSON 插入 `run/config/weathering/ecosystem.json` 的相同位置（`animals` 段后）。**用 Edit 工具精确插入，不要用 python 重排**（历史教训：json.dump 会重排 831 行 diff）。

- [ ] **Step 3: 校验 + 测试**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test`
Expected: 全量 JUnit PASS（含 `TerralithMappingTest`——它加载 default JSON，需两段合法）

- [ ] **Step 4: Commit**

```bash
git add src/main/resources/weathering/ecosystem-default.json run/config/weathering/ecosystem.json
git commit -m "feat(eco): 默认配置加 ecology + behavior 段"
```

---

### Task 18: 全量构建 + 实机冒烟

**Files:**
- 无（验证任务）

- [ ] **Step 1: 全量 build + test**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat build`
Expected: BUILD SUCCESSFUL，jar 在 `build/libs/weathering-1.0.0.jar`，全部测试 PASS

- [ ] **Step 2: 重启 dev 服务器**

Run: `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat runServer`（后台 `run_in_background: true`）
等待服务器就绪（约 30-60s），RCON 端口 25576 可用。

- [ ] **Step 3: RCON 冒烟清单（用 `%TEMP%\rcon_query.py "<cmd>" <outfile>`，Read 读中文输出）**

1. 放羊在草地：`/summon minecraft:sheep ~ ~ ~` → 观察 1 分钟后 `/weathering genes`（玩家看向羊）应显示饱食下降或恢复、基因值
2. 放狼近羊：`/summon minecraft:wolf ~5 ~ ~` → 羊应逃跑
3. 夜晚：`/time set night` → 羊站定；`/time set day` → 恢复
4. 自主繁殖：两只吃饱羊在空旷处（`/weathering status` 确认 `密度` 低）→ 等待 → 出现小羊
5. 拥挤门控：圈一大群羊 → `密度` 上升 → 自主繁殖停止
6. 紫水晶片：`/give <玩家> minecraft:amethyst_shard 1` → 右键羊 → 聊天栏显示基因
7. 掉落缩放：`/summon minecraft:cow` → `/weathering genes` 看体型 → 击杀对比掉落量
8. 饥饿提示：`/weathering force` 不用；直接改 config `satiety.initial: 0.05` → reload → 观察羊有暗绿粒子/变慢
9. `/weathering status <pos>` 显示捕食/密度/践踏/拱土/牧场 5 新信号

- [ ] **Step 4: 修复发现的问题并回归**

发现问题 → 定位根因 → 修代码 → `compileJava` → 重启服务器 → 重测。循环直到清单全过。

- [ ] **Step 5: 打 tag**

全部通过后：
```bash
git tag eco-v1.6
git log --oneline -5
```

---

## 自审

**Spec 覆盖**：信号层（Task 1-3）、四行为包（Task 8-10）、饱食（Task 5/12/13/14）、4 基因遗传（Task 5/12/13/14/15）、自主繁殖（Task 11）、宠物豁免（Task 7/12）、好感度（Task 5/13）、紫水晶片+命令（Task 13/16）、防双计护栏（Task 8 `AnimalEcologyHooks` 只扣 pastureHealth）、默认配置（Task 17）、测试与实机（Task 18）。全部覆盖。

**占位符扫描**：无 TBD/TODO；6 个空壳 Goal 在 Task 7 明确为占位并在 Task 8-11 逐个填充。

**类型一致性**：`AnimalData` 字段/方法、`EcoSpec.BehaviorSpec` 子段名、`AnimalGenetics` 公式签名在 Task 4/5/6 统一定义，后续任务引用一致。`autoBreed.maxHerdDensity` 为设计文档外的补充字段（原文档只写 satietyThreshold/scanIntervalTicks/radius），已在 Task 6 与 Task 17 同步。
