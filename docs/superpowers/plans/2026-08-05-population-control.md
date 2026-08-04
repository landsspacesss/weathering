# 种群自然控制 + 草原刷狼 + 饿死弱加载修复 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 解决生产服「草原牛羊猪超级多、浮在河里」的过密问题：(1) 草原少量自然刷狼提供天敌压力；(2) 基于承载量的自然清理（食草动物+狼超限都清）；(3) 修饿死在弱加载区块误杀（生物不能移动但 satiety 照衰减）。

**Architecture:** 新增 `PopulationController`（照 `AnimalSampler`/`AnimalEcology` 模式），由 `WeatheringRuntime` 周期性调度。它做两件事：在目标群系低概率刷狼（封顶）、以及密度/数量超限时自然清理（`entity.discard()`）。饿死修复在 `AnimalBehavior.tick` 加加载守卫（非全量 tick 时暂停 satiety 衰减）。

**Tech Stack:** Java 26 / Fabric / Gson / JUnit 5。`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat`。

---

### Task 1: PopulationSpec 配置（EcoSpec + 校验 + 默认 json）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/PopulationSpecTest.java` (新建)

- [ ] **Step 1: 写失败测试**

新建 `src/test/java/dev/servercontent/weathering/eco/PopulationSpecTest.java`：
```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationSpecTest {
	@Test
	void defaultsPresent() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec);
		EcoSpec.PopulationSpec p = spec.behavior.population;
		assertEquals(true, p.enabled);
		assertEquals(200, p.intervalTicks);
		assertEquals(true, p.wolfSpawnEnabled);
		assertTrue(p.wolfBiomes.contains("minecraft:plains"));
		assertEquals(2, p.wolfTargetPerArea);
		assertEquals(2, p.wolfRadiusChunks);
		assertEquals(0.05, p.wolfChancePerSample, 1e-9);
		assertEquals(0.9, p.herbivoreDensityThreshold, 1e-9);
		assertEquals(2, p.herbivoreMaxPerPass);
		assertEquals(4, p.predatorMaxPerArea);
		assertEquals(1, p.predatorMaxPerPass);
	}

	@Test
	void jsonOverrides() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"population\":{\"wolfTargetPerArea\":5,\"herbivoreDensityThreshold\":0.7}}}");
		EcoConfig.validate(spec);
		assertEquals(5, spec.behavior.population.wolfTargetPerArea);
		assertEquals(0.7, spec.behavior.population.herbivoreDensityThreshold, 1e-9);
		assertEquals(2, spec.behavior.population.wolfRadiusChunks); // 未覆盖保默认
	}
}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.PopulationSpecTest"
```
Expected: 编译失败，`BehaviorSpec` 无 `population` 字段。

- [ ] **Step 3: 实现 EcoSpec**

在 `EcoSpec.BehaviorSpec` 里（`genetics` 字段旁）加：
```java
	public PopulationSpec population = new PopulationSpec();
```
在 `GeneticsSpec` 类定义后加嵌套类：
```java
	/** 种群自然控制：草原刷狼 + 承载量清理。 */
	public static final class PopulationSpec {
		public boolean enabled = true;
		/** 周期（tick）。 */
		public int intervalTicks = 200;
		/** 草原自然刷狼。 */
		public boolean wolfSpawnEnabled = true;
		public java.util.List<String> wolfBiomes = new java.util.ArrayList<>(java.util.List.of(
			"minecraft:plains", "minecraft:meadow", "minecraft:sunflower_plains"));
		/** 每区域狼目标数（超出即清理）。 */
		public int wolfTargetPerArea = 2;
		public int wolfRadiusChunks = 2;
		public double wolfChancePerSample = 0.05;
		/** 食草动物承载量清理：herdDensity 达阈值则清。 */
		public double herbivoreDensityThreshold = 0.9;
		public int herbivoreMaxPerPass = 2;
		/** 捕食者数量清理：区域内狼数超上限则清。 */
		public int predatorMaxPerArea = 4;
		public int predatorMaxPerPass = 1;
	}
```

- [ ] **Step 4: 实现 EcoConfig 校验**

在 `EcoConfig.validate` 的 behavior 校验区加（照 `maxHerdDensity` 校验风格）：
```java
		if (behavior.population != null) {
			if (behavior.population.intervalTicks < 0)
				errors.add("behavior.population.intervalTicks 不能为负");
			if (behavior.population.herbivoreDensityThreshold < 0.0 || behavior.population.herbivoreDensityThreshold > 1.0)
				errors.add("behavior.population.herbivoreDensityThreshold 超出 [0,1]");
			if (behavior.population.wolfTargetPerArea < 0)
				errors.add("behavior.population.wolfTargetPerArea 不能为负");
			if (behavior.population.predatorMaxPerArea < 0)
				errors.add("behavior.population.predatorMaxPerArea 不能为负");
		}
```
（先确认 `behavior.population` 是否默认非 null —— `= new PopulationSpec()` 内联初始化则非 null，直接访问；若 validate 对 behavior 各段做 null 补齐，照现有模式。）

- [ ] **Step 5: 更新 ecosystem-default.json**

在 `behavior` 段内（如 genetics 之后）加 `"population": {...}` 对象，字段与默认一致（enabled/intervalTicks/wolfSpawnEnabled/wolfBiomes/wolfTargetPerArea/wolfRadiusChunks/wolfChancePerSample/herbivoreDensityThreshold/herbivoreMaxPerPass/predatorMaxPerArea/predatorMaxPerPass）。

- [ ] **Step 6: 运行确认通过**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.PopulationSpecTest"
```
Expected: PASS。

- [ ] **Step 7: 提交**
```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/main/resources/weathering/ecosystem-default.json src/test/java/dev/servercontent/weathering/eco/PopulationSpecTest.java && git commit -m "feat(weathering): PopulationSpec 配置（草原刷狼 + 承载量清理）"
```

---

### Task 2: PopulationController（刷狼 + 清理）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/PopulationController.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/PopulationControllerTest.java` (新建)

- [ ] **Step 1: 写失败测试（纯函数：清理目标筛选 + 刷狼位置/生物群系判定）**

新建 `src/test/java/dev/servercontent/weathering/eco/PopulationControllerTest.java`：
```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationControllerTest {
	@Test
	void herbivoreOverDensityShouldCull() {
		assertTrue(PopulationController.shouldCullHerbivores(0.9, 0.9));   // 达阈值
		assertTrue(PopulationController.shouldCullHerbivores(1.0, 0.9));   // 超阈值
		assertFalse(PopulationController.shouldCullHerbivores(0.5, 0.9));  // 未到
	}

	@Test
	void predatorOverLimitShouldCull() {
		assertTrue(PopulationController.shouldCullPredators(5, 4));
		assertFalse(PopulationController.shouldCullPredators(4, 4));
		assertFalse(PopulationController.shouldCullPredators(2, 4));
	}

	@Test
	void wolfBiomeTarget() {
		assertTrue(PopulationController.isWolfBiome("minecraft:plains", List.of("minecraft:plains", "minecraft:meadow")));
		assertFalse(PopulationController.isWolfBiome("minecraft:forest", List.of("minecraft:plains", "minecraft:meadow")));
	}

	@Test
	void cullCandidateIsHerbivoreNotPredator() {
		Map<String, Double> herb = Map.of("minecraft:cow", 1.0, "minecraft:sheep", 1.0);
		Map<String, Double> pred = Map.of("minecraft:wolf", 1.0);
		assertTrue(PopulationController.isCullCandidate("minecraft:cow", herb, pred));
		assertFalse(PopulationController.isCullCandidate("minecraft:wolf", herb, pred));
		assertFalse(PopulationController.isCullCandidate("minecraft:pig", herb, pred)); // 不在清理名单
	}
}
```

- [ ] **Step 2: 运行确认失败**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.PopulationControllerTest"
```
Expected: 编译失败，类不存在。

- [ ] **Step 3: 实现纯函数部分**

新建 `src/main/java/dev/servercontent/weathering/eco/PopulationController.java`，先实现可测纯函数：
```java
package dev.servercontent.weathering.eco;

import java.util.Collection;
import java.util.Map;

/** 种群自然控制：草原刷狼 + 承载量清理。纯函数可单测；实体操作走主线程。 */
public final class PopulationController {
	private PopulationController() {
	}

	/** 食草动物清理：herdDensity 达阈值则清理。 */
	public static boolean shouldCullHerbivores(double herdDensity, double threshold) {
		return herdDensity >= threshold;
	}

	/** 捕食者清理：区域内数量超上限则清理。 */
	public static boolean shouldCullPredators(int count, int maxPerArea) {
		return count > maxPerArea;
	}

	/** 该群系是否为刷狼目标群系。 */
	public static boolean isWolfBiome(String biomeId, Collection<String> targets) {
		return targets.contains(biomeId);
	}

	/** 该实体 id 是否为清理候选（在食草名单内且不在捕食者名单）。 */
	public static boolean isCullCandidate(String id, Map<String, Double> herbivores, Map<String, Double> predators) {
		return herbivores.containsKey(id) && !predators.containsKey(id);
	}
}
```

- [ ] **Step 4: 运行确认通过**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.PopulationControllerTest"
```
Expected: PASS。

- [ ] **Step 5: 提交**
```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/eco/PopulationController.java src/test/java/dev/servercontent/weathering/eco/PopulationControllerTest.java && git commit -m "feat(weathering): PopulationController 纯函数（清理判定/刷狼群系）"
```

---

### Task 3: PopulationController 实体操作（刷狼 + 清理运行时）+ 调度

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/PopulationController.java`
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringRuntime.java`

> **26.2 API（已 javap 验证）**：`EntityType.WOLF` **非静态字段**；取狼类型用 `BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.of("minecraft","wolf"))`（返回 `EntityType<?>`）。生成：`wolfType.create(ServerLevel, EntitySpawnReason)` 返回 T；`ServerLevel.addFreshEntity(Entity)`。`Entity.discard()` 移除实体。实体首 tick 经 `AnimalBehavior.initialize` 自动写入野生基因（无需手动）。

- [ ] **Step 1: 实现运行时 sample（刷狼 + 清理）**

在 `PopulationController.java` 加实例方法（构造传 spec）。参考 `AnimalSampler.sample` 的玩家区块遍历。骨架：
```java
	private final EcoSpec.PopulationSpec pop;
	private final Set<EntityType<?>> herbivoreTypes = new HashSet<>();
	private final Set<EntityType<?>> predatorTypes = new HashSet<>();
	private final EntityType<?> wolfType;
	private final Set<EntityType<?>> wolfBiomeTypes = new HashSet<>(); // 仅记录用于群系判定

	public PopulationController(EcoSpec spec) {
		this.pop = spec.behavior.population;
		if (pop == null || !pop.enabled) { this.wolfType = null; return; }
		EcoSpec.EcologySpec e = spec.ecology;
		wolfType = parseType("minecraft:wolf");
		if (e != null) {
			if (e.density != null) e.density.herbivores.keySet().forEach(id -> herbivoreTypes.add(parseType(id)));
			if (e.predators != null) e.predators.predators.keySet().forEach(id -> predatorTypes.add(parseType(id)));
		}
	}

	/** 周期入口：先清食草动物+捕食者超限，再补草原狼。 */
	public void sample(ServerLevel level) {
		if (pop == null || !pop.enabled || wolfType == null) return;
		cull(level);
		if (pop.wolfSpawnEnabled) wolfSpawn(level);
	}
```
- `cull(ServerLevel)`：遍历玩家 ±`wolfRadiusChunks` 区块（或复用 radius），对每区块：
  - 取 EcoCell；若 `shouldCullHerbivores(cell.herdDensity, pop.herbivoreDensityThreshold)`：查区块内 herbivoreTypes 实体，`discard()` 最多 `herbivoreMaxPerPass` 只。
  - 数区块内 predatorTypes（wolf），若 `shouldCullPredators(count, pop.predatorMaxPerArea)`：`discard()` 最多 `predatorMaxPerPass` 只。
  - 用 AABB（照 `AnimalSampler` line 83-86）查实体；用 `level.getEntities(EntityTypeTest.forClass(Entity.class), bounds, e -> herbivoreTypes.contains(e.getType()))`。
- `wolfSpawn(ServerLevel)`：遍历玩家 ±`wolfRadiusChunks` 区块，若区块中心生物群系 `isWolfBiome(id, pop.wolfBiomes)` 且区块内 wolf 数 `< pop.wolfTargetPerArea` 且 `level.random < pop.wolfChancePerSample`：
  - 找生成位：从 `level.getHeight(...)` 向下找非流体、上方空气的实心顶面（照生态 `findGrowthSpot` 思路简化为顶部非流体）；得到 BlockPos。
  - `Entity wolf = wolfType.create(level, EntitySpawnReason.NATURAL); wolf.moveTo(pos.getX()+0.5, pos.getY(), pos.getZ()+0.5, level.random.nextFloat()*360f, 0); level.addFreshEntity(wolf);`
  - `parseType`/群系 id 取 `level.getBiome(pos).value()` 的 key（`level.getBiome(pos)` 返回 `Holder<Biome>`，`.unwrapKey().get().location().toString()`）。
- **主线程保证**：`sample` 只从 `WeatheringRuntime` 的 tick 上下文调用（照现有 sampler），不加额外线程。

- [ ] **Step 2: 接入 WeatheringRuntime**

照 `animalSampler`/`animalEcology` 模式（line 33-35, 55-56, 157-174, 212-213）：
- 字段 `private PopulationController population;`
- 构造里 `this.population = new PopulationController(spec);`
- tick 里（照 line 157-161）加周期调用：
```java
		if (level.getGameTime() - lastPopulationSample >= populationInterval) {
			lastPopulationSample = level.getGameTime();
			population.sample(level);
		}
```
  `populationInterval` 用 `spec.behavior.population.intervalTicks`（或 200）。reload 时重建 `population`。

- [ ] **Step 3: 编译检查**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava
```
Expected: BUILD SUCCESSFUL。若 `EntitySpawnReason.NATURAL` 不存在，`javap` 查 `net.minecraft.world.entity.EntitySpawnReason` 用真实值。若 `create`/`discard` 签名不同，适配并报告偏差。

- [ ] **Step 4: 全量测试**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
Expected: 全 PASS。

- [ ] **Step 5: 提交**
```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/eco/PopulationController.java src/main/java/dev/servercontent/weathering/WeatheringRuntime.java && git commit -m "feat(weathering): PopulationController 运行时刷狼+清理，接入 WeatheringRuntime"
```

---

### Task 4: 饿死弱加载修复（AnimalBehavior.tick 加加载守卫）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java`

- [ ] **Step 1: 加加载守卫**

`AnimalBehavior.tick(Animal, b)` 开头（`AnimalData data = ...` 之前）加：若所在位置**非全量 tick**，则暂停 satiety 衰减与饿死（直接 return，仅保留必要的状态不落盘/不衰减）：
```java
		ServerLevel level = (ServerLevel) animal.level();
		// 弱加载守卫：非全量 tick（生物无法正常行动/寻路觅食）时不衰减饱食、不饿死，
		// 避免弱加载区块生物被 tick 计时但够不到食物而集体饿死。
		if (!level.isPositionEntityTicking(animal.blockPosition())) {
			return;
		}
```
（`isPositionEntityTicking(BlockPos)` 已 javap 验证存在，`ServerLevel` 公开方法，语义为「该位置实体是否正常 tick」。若对返回值语义有疑，javap 确认。）

- [ ] **Step 2: 编译 + 全量测试**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
Expected: BUILD SUCCESSFUL + 全 PASS。

- [ ] **Step 3: 提交**
```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java && git commit -m "fix(weathering): 弱加载区块暂停饱食衰减，防集体饿死"
```

---

## 自检对照

| 需求 | Task |
|------|------|
| 草原少量自然刷狼（天敌压力） | Task 1 配置 + Task 2/3 wolfSpawn |
| 承载量自然回落（食草+狼超限清理）| Task 1 配置 + Task 2/3 cull |
| 饿死弱加载误杀修复 | Task 4 |
| Geyser 安全（原版狼实体）| 全程原版 |
| 配置可热重载 + 纯函数测试 | Task 1/2 |

**不做**：不改 vanilla 刷怪表（用 mod 周期刷狼而非 biome spawn 注入，更可控、Geyser 安全）；不改变 predators 名单本身。
