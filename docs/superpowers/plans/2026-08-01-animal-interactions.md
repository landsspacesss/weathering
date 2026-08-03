# 动物互动 v1 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让羊/兔啃食、牛施肥、蜜蜂授粉通过区块级批量采样影响生态（grazingStress / cowPressure / pollination），使世界「肉眼可见地活」。

**Architecture:** 复用 `sampleSettlements` 的批量采样模式：新类 `AnimalSampler` 每 200 tick 扫描玩家附近区块，用一次 AABB 实体查询按类型计数，把压力写入持久化的 `EcoCell` 字段；`EcosystemEngine.processChunk` 消费这些字段（衰减、肥力加成、密度压制、授粉加成）；`NaturalDecay` 新增过牧触发分支。全部避开 26.2 事件回调（上次 `UseBlockCallback` 破坏放置的教训）。

**Tech Stack:** Minecraft 26.2 / Fabric 服务端（Loom）、Yarn 映射、Gson 配置、JUnit 5（`src/test`）、Fabric Attachment API（`EcoChunkStorage`）。构建命令必须显式设 `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"`。

**前置文档：** 设计规格 `docs/superpowers/specs/2026-08-01-animal-interactions-design.md`。里程碑 tag：`eco-v1.0`。

---

## 文件结构

**修改：**
- `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java` — `animals` 数据段 + 4 个嵌套类 + `replaceWith`
- `src/main/java/dev/servercontent/weathering/eco/EcoCell.java` — `pollination`/`cowPressure` 字段 + NBT 往返
- `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java` — `animals` 校验
- `src/main/java/dev/servercontent/weathering/eco/NaturalDecay.java` — 过牧触发分支（抽出纯函数 `evaluate`）
- `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java` — 衰减/肥力/密度压制/授粉加成
- `src/main/java/dev/servercontent/weathering/WeatheringRuntime.java` — 接入 `AnimalSampler` 采样
- `src/main/resources/weathering/ecosystem-default.json` — 加 `animals` 段
- `run/config/weathering/ecosystem.json` — 加 `animals` 段（dev 服务器配置）

**创建：**
- `src/main/java/dev/servercontent/weathering/eco/AnimalEffects.java` — 纯数学函数
- `src/main/java/dev/servercontent/weathering/eco/AnimalSampler.java` — 区块采样器
- `src/test/java/dev/servercontent/weathering/eco/AnimalEffectsTest.java`
- `src/test/java/dev/servercontent/weathering/eco/AnimalSamplerTest.java`
- `src/test/java/dev/servercontent/weathering/eco/NaturalDecayTest.java`

**测试（修改）：**
- `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java` — animals 解析
- `src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java` — 新字段 NBT 往返
- `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java` — animals 校验

---

## Task 1: EcoSpec.animals 数据模型

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`

- [ ] **Step 1: 写失败测试** — 在 `EcoSpecTest` 加解析测试

```java
	@Test
	void parsesAnimalsConfigFromJson() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [{"id": "grassland", "display": "草原"}],
			  "removedStateFallback": "grassland",
			  "animals": {
			    "sampleRadiusChunks": 2,
			    "sampleIntervalTicks": 100,
			    "grazing": {"entities": {"minecraft:sheep": 0.08}, "maxStress": 0.7},
			    "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			    "pollination": {"entities": {"minecraft:bee": 0.1}, "flowerDensityBonus": 2.0}
			  }
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.animals);
		assertEquals(2, spec.animals.sampleRadiusChunks);
		assertEquals(100, spec.animals.sampleIntervalTicks);
		assertEquals(0.08, spec.animals.grazing.entities.get("minecraft:sheep"), 1e-9);
		assertEquals(0.7, spec.animals.grazing.maxStress, 1e-9);
		assertEquals(0.1, spec.animals.fertilizing.entities.get("minecraft:cow"), 1e-9);
		assertEquals(2.0, spec.animals.pollination.flowerDensityBonus, 1e-9);
	}
```

  同时在 `parsesMinimalConfigFromJson` 末尾追加一行断言缺省为 null：`assertNull(spec.animals, "缺省的可选节应为 null");`

- [ ] **Step 2: 运行确认失败**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest"
```

Expected: FAIL（`spec.animals` 字段不存在，编译失败）。

- [ ] **Step 3: 实现** — 在 `EcoSpec` 加 `animals` 字段（与 `moss` 等可选节并列，位于 `decay` 之后）：

```java
	public DecaySpec decay;
	public AnimalsSpec animals;
```

  在 `replaceWith` 中追加：`this.animals = next.animals;`

  在 `EcoSpec` 末尾新增嵌套类：

```java
	public static final class AnimalsSpec {
		public int sampleRadiusChunks = 1;
		public int sampleIntervalTicks = 200;
		public GrazingSpec grazing;
		public FertilizingSpec fertilizing;
		public PollinationSpec pollination;
	}

	public static final class GrazingSpec {
		public Map<String, Double> entities = new java.util.HashMap<>();
		public double maxStress = 0.8;
		public double decayRate = 0.004;
		public double growthSuppression = 1.0;
		public double minStressToDecay = 0.3;
		public double eatRate = 0.1;
		public int maxRemovals = 3;
	}

	public static final class FertilizingSpec {
		public Map<String, Double> entities = new java.util.HashMap<>();
		public double maxFertilityBonus = 0.5;
	}

	public static final class PollinationSpec {
		public Map<String, Double> entities = new java.util.HashMap<>();
		public double maxPollination = 1.0;
		public double decayRate = 0.01;
		public double flowerDensityBonus = 1.5;
	}
```

  （`java.util.HashMap` 用全限定名，与现有 `Archetype.scale` 的写法一致。）

- [ ] **Step 4: 运行确认通过**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest"
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java
git commit -m "feat(eco): EcoSpec 新增 animals 数据段（啃食/施肥/授粉配置）"
```

---

## Task 2: EcoCell 新字段 + NBT 往返

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoCell.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java`

- [ ] **Step 1: 写失败测试** — 在现有 `nbtRoundTripPreservesAllFields` 中追加赋值与断言：

```java
		cell.pollination = 0.35;
		cell.cowPressure = 0.12;
```

```java
		assertEquals(cell.pollination, copy.pollination, 1e-9);
		assertEquals(cell.cowPressure, copy.cowPressure, 1e-9);
```

- [ ] **Step 2: 运行确认失败**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoCellTest"
```

Expected: FAIL（字段不存在，编译失败）。

- [ ] **Step 3: 实现** — 在 `EcoCell` 加字段（`grazingStress` 之后）：

```java
	public double pollination = 0.0;
	public double cowPressure = 0.0;
```

  `toNbt` 中追加：

```java
		tag.putDouble("pollination", pollination);
		tag.putDouble("cowPressure", cowPressure);
```

  `fromNbt` 中追加（缺省 0.0，兼容旧存档）：

```java
		cell.pollination = tag.getDoubleOr("pollination", 0.0);
		cell.cowPressure = tag.getDoubleOr("cowPressure", 0.0);
```

- [ ] **Step 4: 运行确认通过**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoCellTest"
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoCell.java src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java
git commit -m "feat(eco): EcoCell 新增 pollination/cowPressure 字段并持久化"
```

---

## Task 3: AnimalEffects 纯函数

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/AnimalEffects.java`
- Create: `src/test/java/dev/servercontent/weathering/eco/AnimalEffectsTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnimalEffectsTest {
	@Test
	void suppressedDensityReducesAndClampsAtZero() {
		assertEquals(80.0, AnimalEffects.suppressedDensity(100.0, 0.2, 1.0), 1e-9);
		assertEquals(100.0, AnimalEffects.suppressedDensity(100.0, 0.0, 1.0), 1e-9);
		assertEquals(0.0, AnimalEffects.suppressedDensity(100.0, 1.0, 1.0), 1e-9);
		assertEquals(100.0, AnimalEffects.suppressedDensity(100.0, 0.5, 0.0), 1e-9);
	}

	@Test
	void flowerBonusDensityScalesWithPollination() {
		assertEquals(100.0, AnimalEffects.flowerBonusDensity(100.0, 0.0, 1.5), 1e-9);
		assertEquals(150.0, AnimalEffects.flowerBonusDensity(100.0, 1.0, 1.5), 1e-9);
		assertEquals(125.0, AnimalEffects.flowerBonusDensity(100.0, 0.5, 1.5), 1e-9);
	}

	@Test
	void fertilityWithManureClampsToRange() {
		assertEquals(0.8, AnimalEffects.fertilityWithManure(0.6, 0.2), 1e-9);
		assertEquals(1.0, AnimalEffects.fertilityWithManure(0.9, 0.5), 1e-9);
		assertEquals(0.0, AnimalEffects.fertilityWithManure(0.1, -0.2), 1e-9);
	}

	@Test
	void decayStressNeverNegative() {
		assertEquals(0.0, AnimalEffects.decayStress(0.3, 0.1, 4.0), 1e-9);
		assertEquals(0.6, AnimalEffects.decayStress(0.8, 0.1, 2.0), 1e-9);
	}
}
```

- [ ] **Step 2: 运行确认失败**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalEffectsTest"
```

Expected: FAIL（`AnimalEffects` 不存在，编译失败）。

- [ ] **Step 3: 实现**

```java
package dev.servercontent.weathering.eco;

public final class AnimalEffects {
	private AnimalEffects() {
	}

	/** 啃食压制：过牧区承载上限下降，夹紧到 ≥ 0。 */
	public static double suppressedDensity(double base, double grazingStress, double suppression) {
		return Math.max(0.0, base * (1.0 - grazingStress * suppression));
	}

	/** 授粉加成：花密度上限随授粉值放大。 */
	public static double flowerBonusDensity(double base, double pollination, double flowerDensityBonus) {
		return base * (1.0 + pollination * (flowerDensityBonus - 1.0));
	}

	/** 肥力 = 气候基础 + 牛压力，夹紧到 [0,1]。 */
	public static double fertilityWithManure(double baseFertility, double cowPressure) {
		return Math.clamp(baseFertility + cowPressure, 0.0, 1.0);
	}

	/** 压力随秒数线性衰减，不为负。 */
	public static double decayStress(double stress, double decayRate, double seconds) {
		return Math.max(0.0, stress - decayRate * seconds);
	}
}
```

- [ ] **Step 4: 运行确认通过**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalEffectsTest"
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/AnimalEffects.java src/test/java/dev/servercontent/weathering/eco/AnimalEffectsTest.java
git commit -m "feat(eco): AnimalEffects 纯函数（啃食压制/授粉加成/肥力/衰减）"
```

---

## Task 4: EcoConfig 校验 animals 段

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — 在 `EcoConfigTest` 加 3 个用例：

```java
	@Test
	void validAnimalsPasses() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 200,
			   "grazing": {"entities": {"minecraft:sheep": 0.08}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertTrue(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidAnimalsConfigFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 0,
			   "grazing": {"entities": {"minecraft:sheep": -0.1}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidEntityIdFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 200,
			   "grazing": {"entities": {"not-a-valid-id": 0.08}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
```

- [ ] **Step 2: 运行确认失败**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest"
```

Expected: FAIL（`validAnimalsPasses` 报「animals 未配置」类错误，或校验未实现导致非法用例误通过——总之红）。

- [ ] **Step 3: 实现** — 在 `EcoConfig.java` 加 import：

```java
import net.minecraft.resources.Identifier;
import java.util.Map;
```

  在 `validate` 末尾（`performance` 校验之后）追加：

```java
		if (spec.animals == null) {
			spec.animals = new EcoSpec.AnimalsSpec();
		}
		EcoSpec.AnimalsSpec animals = spec.animals;
		if (animals.sampleIntervalTicks <= 0) {
			errors.add("animals.sampleIntervalTicks 必须为正");
		}
		if (animals.sampleRadiusChunks < 0) {
			errors.add("animals.sampleRadiusChunks 不能为负");
		}
		if (animals.grazing == null)      animals.grazing = new EcoSpec.GrazingSpec();
		if (animals.fertilizing == null)  animals.fertilizing = new EcoSpec.FertilizingSpec();
		if (animals.pollination == null)  animals.pollination = new EcoSpec.PollinationSpec();
		validateAnimalWeights(errors, "grazing", animals.grazing.entities);
		validateAnimalWeights(errors, "fertilizing", animals.fertilizing.entities);
		validateAnimalWeights(errors, "pollination", animals.pollination.entities);
		if (animals.grazing.maxStress <= 0.0 || animals.grazing.maxStress > 1.0) {
			errors.add("animals.grazing.maxStress 超出 (0,1]");
		}
		if (animals.grazing.decayRate < 0.0) {
			errors.add("animals.grazing.decayRate 不能为负");
		}
		if (animals.grazing.growthSuppression < 0.0 || animals.grazing.growthSuppression > 1.0) {
			errors.add("animals.grazing.growthSuppression 超出 [0,1]");
		}
		if (animals.grazing.minStressToDecay < 0.0 || animals.grazing.minStressToDecay > 1.0) {
			errors.add("animals.grazing.minStressToDecay 超出 [0,1]");
		}
		if (animals.grazing.eatRate < 0.0 || animals.grazing.eatRate > 1.0) {
			errors.add("animals.grazing.eatRate 超出 [0,1]");
		}
		if (animals.grazing.maxRemovals < 1) {
			errors.add("animals.grazing.maxRemovals 至少为 1");
		}
		if (animals.fertilizing.maxFertilityBonus < 0.0 || animals.fertilizing.maxFertilityBonus > 1.0) {
			errors.add("animals.fertilizing.maxFertilityBonus 超出 [0,1]");
		}
		if (animals.pollination.maxPollination <= 0.0 || animals.pollination.maxPollination > 1.0) {
			errors.add("animals.pollination.maxPollination 超出 (0,1]");
		}
		if (animals.pollination.decayRate < 0.0) {
			errors.add("animals.pollination.decayRate 不能为负");
		}
		if (animals.pollination.flowerDensityBonus < 1.0) {
			errors.add("animals.pollination.flowerDensityBonus 必须 ≥ 1");
		}
```

  在 `validate` 方法外（类内）加私有辅助方法：

```java
	private static void validateAnimalWeights(List<String> errors, String section, Map<String, Double> entities) {
		if (entities == null || entities.isEmpty()) {
			return; // 空 = 该互动禁用，合法
		}
		for (var entry : entities.entrySet()) {
			if (entry.getKey() == null || entry.getKey().isBlank()) {
				errors.add("animals." + section + " 存在空实体 ID");
				continue;
			}
			if (Identifier.tryParse(entry.getKey()) == null) {
				errors.add("animals." + section + " 实体 ID 非法：" + entry.getKey());
			}
			if (entry.getValue() == null || entry.getValue() <= 0.0) {
				errors.add("animals." + section + " 权重必须为正：" + entry.getKey());
			}
		}
	}
```

  **注意**：实体 ID 只做**语法**校验（`Identifier.tryParse` 不触注册表引导，可在 JUnit 环境安全运行）；「ID 对应的实体类型是否存在」在 `AnimalSampler` 构造时检查并告警（见 Task 7）。

- [ ] **Step 4: 运行确认通过**（同时跑现有 EcoConfigTest 确保旧用例仍绿）

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest"
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java
git commit -m "feat(eco): EcoConfig 校验 animals 配置段（语法与范围）"
```

---

## Task 5: 默认配置与 dev 配置加入 animals 段

**Files:**
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Modify: `run/config/weathering/ecosystem.json`

- [ ] **Step 1: 在两个 JSON 的 `"decay": {...},` 行与 `"removedStateFallback"` 行之间插入**

```json
	"animals": {
		"sampleRadiusChunks": 1,
		"sampleIntervalTicks": 200,
		"grazing": {
			"entities": { "minecraft:sheep": 0.08, "minecraft:rabbit": 0.04 },
			"maxStress": 0.8, "decayRate": 0.004,
			"growthSuppression": 1.0, "minStressToDecay": 0.3,
			"eatRate": 0.1, "maxRemovals": 3
		},
		"fertilizing": {
			"entities": { "minecraft:cow": 0.1 }, "maxFertilityBonus": 0.5
		},
		"pollination": {
			"entities": { "minecraft:bee": 0.1 },
			"maxPollination": 1.0, "decayRate": 0.01, "flowerDensityBonus": 1.5
		}
	},
```

- [ ] **Step 2: 运行默认配置校验测试 + 全量单元测试**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```

Expected: BUILD SUCCESSFUL（`EcosystemDefaultTest` 验证默认 JSON 可解析且校验通过；全量 27+ 用例全绿）。

- [ ] **Step 3: 提交**

```bash
git add src/main/resources/weathering/ecosystem-default.json run/config/weathering/ecosystem.json
git commit -m "feat(eco): 默认配置与 dev 配置加入 animals 段"
```

---

## Task 6: NaturalDecay 过牧触发分支

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/NaturalDecay.java`
- Create: `src/test/java/dev/servercontent/weathering/eco/NaturalDecayTest.java`

- [ ] **Step 1: 写失败测试** — 新建 `NaturalDecayTest`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NaturalDecayTest {
	private static EcoSpec specWithAnimals() {
		EcoSpec spec = new EcoSpec();
		spec.decay = new EcoSpec.DecaySpec();
		spec.decay.enabled = true;
		spec.decay.minMoistureStress = 0.6;
		spec.decay.rate = 0.02;
		spec.decay.maxRemovals = 5;
		spec.animals = new EcoSpec.AnimalsSpec();
		spec.animals.grazing = new EcoSpec.GrazingSpec();
		spec.animals.grazing.minStressToDecay = 0.3;
		spec.animals.grazing.eatRate = 0.1;
		spec.animals.grazing.maxRemovals = 3;
		return spec;
	}

	@Test
	void overgrazedTriggersEvenWhenDensityTargetZero() {
		EcoCell cell = new EcoCell();
		cell.grazingStress = 0.5;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 0);
		assertTrue(mode.active());
		assertEquals(0.1, mode.chance(), 1e-9);
		assertEquals(3, mode.maxRemovals());
	}

	@Test
	void overcrowdedTakesPriorityOverGrazed() {
		EcoCell cell = new EcoCell();
		cell.grazingStress = 0.5;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 10, 5);
		assertTrue(mode.active());
		assertEquals(0.2, mode.chance(), 1e-9);
		assertEquals(5, mode.maxRemovals());
	}

	@Test
	void droughtTriggersSingleRemoval() {
		EcoCell cell = new EcoCell();
		cell.moistureStress = 0.7;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 10);
		assertTrue(mode.active());
		assertEquals(0.02, mode.chance(), 1e-9);
		assertEquals(1, mode.maxRemovals());
	}

	@Test
	void noTriggerInactive() {
		EcoCell cell = new EcoCell();
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 10);
		assertFalse(mode.active());
	}

	@Test
	void protectionHeatSuppressesGrazingChance() {
		EcoCell cell = new EcoCell();
		cell.grazingStress = 0.5;
		cell.protectionHeat = 0.8;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 0);
		assertEquals(0.02, mode.chance(), 1e-9);
	}
}
```

- [ ] **Step 2: 运行确认失败**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.NaturalDecayTest"
```

Expected: FAIL（`DecayMode`/`evaluate` 不存在，编译失败）。

- [ ] **Step 3: 实现** — 在 `NaturalDecay.java` 顶部（类内、静态方法外）加 record：

```java
	/** 腐化决策结果：是否触发、触发概率（已乘保护热抑制）、单次移除数。 */
	public record DecayMode(boolean active, double chance, int maxRemovals) {
	}
```

  新增纯决策函数（`apply` 之前）：

```java
	/**
	 * 纯决策：根据状态/配置决定是否腐化。过密优先，其次过牧，再次干旱。
	 * 过密要求 densityTarget > 0；过牧即使目标被啃食压制到 0 也触发（用温和的 eatRate）。
	 */
	public static DecayMode evaluate(EcoCell cell, EcoSpec spec, int existing, int densityTarget) {
		EcoSpec.DecaySpec decay = spec.decay;
		if (decay == null || !decay.enabled) {
			return new DecayMode(false, 0.0, 0);
		}
		EcoSpec.GrazingSpec grazing = spec.animals != null ? spec.animals.grazing : null;
		boolean overcrowded = densityTarget > 0 && existing >= densityTarget;
		boolean drought = cell.moistureStress >= decay.minMoistureStress;
		boolean overgrazed = grazing != null && cell.grazingStress >= grazing.minStressToDecay;
		if (!overcrowded && !drought && !overgrazed) {
			return new DecayMode(false, 0.0, 0);
		}
		double protection = 1.0 - cell.protectionHeat;
		if (overcrowded) {
			return new DecayMode(true, decay.rate * 10.0 * protection, decay.maxRemovals);
		}
		if (overgrazed) {
			return new DecayMode(true, grazing.eatRate * protection, grazing.maxRemovals);
		}
		return new DecayMode(true, decay.rate * protection, 1);
	}
```

  将 `apply` 方法体替换为使用 `evaluate`：

```java
	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget,
	                        EcoSpec.Archetype archetype,
	                        int existing, int densityTarget) {
		if (budget.spent()) {
			return 0;
		}
		DecayMode mode = evaluate(cell, spec, existing, densityTarget);
		if (!mode.active() || mode.chance() <= 0.0 || level.getRandom().nextDouble() >= mode.chance()) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ level.getGameTime());
		int removed = 0;
		for (int i = 0; i < mode.maxRemovals() && !budget.spent(); i++) {
			BlockPos target = findVegetationToDecay(level, chunk, rng, archetype);
			if (target == null) {
				break;
			}
			removeVegetation(level, target);
			budget.add(1);
			removed++;
		}
		return removed;
	}
```

  （`findVegetationToDecay`/`removeVegetation`/`isDecayable` 保持不变。）

- [ ] **Step 4: 运行确认通过**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.NaturalDecayTest"
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/NaturalDecay.java src/test/java/dev/servercontent/weathering/eco/NaturalDecayTest.java
git commit -m "feat(eco): NaturalDecay 新增过牧触发分支（纯决策函数 evaluate）"
```

---

## Task 7: AnimalSampler 采样器

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/AnimalSampler.java`
- Create: `src/test/java/dev/servercontent/weathering/eco/AnimalSamplerTest.java`

- [ ] **Step 1: 写失败测试** — 新建 `AnimalSamplerTest`（测纯函数 `applyToCell`）：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AnimalSamplerTest {
	private static EcoSpec.AnimalsSpec animals() {
		EcoSpec.AnimalsSpec spec = new EcoSpec.AnimalsSpec();
		spec.grazing = new EcoSpec.GrazingSpec();
		spec.fertilizing = new EcoSpec.FertilizingSpec();
		spec.pollination = new EcoSpec.PollinationSpec();
		return spec;
	}

	@Test
	void grazingAccumulatesUpToMax() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.grazing.entities.put("minecraft:sheep", 0.08);
		spec.grazing.maxStress = 0.2;
		EcoCell cell = new EcoCell();
		assertTrue(AnimalSampler.applyToCell(cell, Map.of("minecraft:sheep", 10), spec));
		assertEquals(0.2, cell.grazingStress, 1e-9);
	}

	@Test
	void cowPressureLerpsTowardTarget() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.fertilizing.entities.put("minecraft:cow", 0.1);
		spec.fertilizing.maxFertilityBonus = 0.5;
		EcoCell cell = new EcoCell();
		AnimalSampler.applyToCell(cell, Map.of("minecraft:cow", 3), spec);
		assertEquals(0.09, cell.cowPressure, 1e-9);
		AnimalSampler.applyToCell(cell, Map.of("minecraft:cow", 3), spec);
		assertEquals(0.09 + (0.3 - 0.09) * 0.3, cell.cowPressure, 1e-9);
	}

	@Test
	void pollinationAccumulatesAndCaps() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.pollination.entities.put("minecraft:bee", 0.1);
		spec.pollination.maxPollination = 0.25;
		EcoCell cell = new EcoCell();
		AnimalSampler.applyToCell(cell, Map.of("minecraft:bee", 10), spec);
		assertEquals(0.25, cell.pollination, 1e-9);
	}

	@Test
	void noAnimalsNoChange() {
		EcoSpec.AnimalsSpec spec = animals();
		EcoCell cell = new EcoCell();
		assertFalse(AnimalSampler.applyToCell(cell, Map.of(), spec));
	}
}
```

- [ ] **Step 2: 运行确认失败**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalSamplerTest"
```

Expected: FAIL（`AnimalSampler` 不存在，编译失败）。

- [ ] **Step 3: 实现**

```java
package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.WeatheringMod;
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
import java.util.Map;
import java.util.Set;

/**
 * 动物区块采样：每 sampleIntervalTicks 扫描玩家附近已加载区块，按类型统计
 * 羊/兔/牛/蜂并写入 EcoCell（grazingStress / cowPressure / pollination）。
 * 批量采样，无事件回调；权重与上限全部来自 animals 配置段。
 */
public final class AnimalSampler {
	private final EcoSpec.AnimalsSpec animals;
	private final Map<EntityType<?>, String> typeIds = new HashMap<>();

	public AnimalSampler(EcoSpec spec) {
		this.animals = spec.animals;
		if (animals == null) {
			return;
		}
		Set<String> ids = new HashSet<>();
		if (animals.grazing != null)      ids.addAll(animals.grazing.entities.keySet());
		if (animals.fertilizing != null)  ids.addAll(animals.fertilizing.entities.keySet());
		if (animals.pollination != null)  ids.addAll(animals.pollination.entities.keySet());
		for (String id : ids) {
			Identifier identifier = Identifier.tryParse(id);
			if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsId(identifier)) {
				typeIds.put(BuiltInRegistries.ENTITY_TYPE.getValue(identifier), id);
			} else {
				WeatheringMod.LOGGER.warn("未知动物实体 ID，跳过：{}", id);
			}
		}
	}

	/** 每轮采样：玩家区块 ± radius 范围内所有已加载区块去重后各处理一次。 */
	public void sample(ServerLevel level) {
		if (animals == null || typeIds.isEmpty()) {
			return;
		}
		int radius = Math.max(0, animals.sampleRadiusChunks);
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
			Map<String, Integer> counts = new HashMap<>();
			level.getEntities(EntityTypeTest.forClass(Entity.class), bounds,
					e -> typeIds.containsKey(e.getType()))
				.forEach(e -> counts.merge(typeIds.get(e.getType()), 1, Integer::sum));
			if (counts.isEmpty()) {
				continue;
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			if (applyToCell(cell, counts, animals)) {
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	/** 纯函数：把实体计数应用到 EcoCell，返回是否有变化（有变化才落盘）。 */
	static boolean applyToCell(EcoCell cell, Map<String, Integer> counts, EcoSpec.AnimalsSpec animals) {
		if (animals.grazing == null || animals.pollination == null || animals.fertilizing == null) {
			return false;
		}
		double grazingStress = Math.min(animals.grazing.maxStress, cell.grazingStress + sumWeighted(counts, animals.grazing.entities));
		double pollination = Math.min(animals.pollination.maxPollination, cell.pollination + sumWeighted(counts, animals.pollination.entities));
		double target = Math.min(animals.fertilizing.maxFertilityBonus, sumWeighted(counts, animals.fertilizing.entities));
		double cowPressure = cell.cowPressure + (target - cell.cowPressure) * 0.3;
		boolean changed = grazingStress != cell.grazingStress
			|| pollination != cell.pollination
			|| Math.abs(cowPressure - cell.cowPressure) > 1e-9;
		if (changed) {
			cell.grazingStress = grazingStress;
			cell.pollination = pollination;
			cell.cowPressure = cowPressure;
		}
		return changed;
	}

	private static double sumWeighted(Map<String, Integer> counts, Map<String, Double> weights) {
		double total = 0.0;
		for (var entry : counts.entrySet()) {
			Double weight = weights.get(entry.getKey());
			if (weight != null) {
				total += weight * entry.getValue();
			}
		}
		return total;
	}
}
```

- [ ] **Step 4: 运行确认通过**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalSamplerTest"
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/AnimalSampler.java src/test/java/dev/servercontent/weathering/eco/AnimalSamplerTest.java
git commit -m "feat(eco): AnimalSampler 区块采样器（批量计数写 EcoCell）"
```

---

## Task 8: 引擎集成（衰减/肥力/密度压制/授粉加成）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`

- [ ] **Step 1: 加字段衰减** — 在 `processChunk` 中，`cell.settlementHeat = ...halfLifeDecay(...)` 之后、`ChunkPos pos = chunk.getPos();` 之前插入：

```java
		double seconds = dt / 20.0;
		if (spec.animals != null && spec.animals.grazing != null) {
			cell.grazingStress = AnimalEffects.decayStress(cell.grazingStress, spec.animals.grazing.decayRate, seconds);
		}
		if (spec.animals != null && spec.animals.pollination != null) {
			cell.pollination = AnimalEffects.decayStress(cell.pollination, spec.animals.pollination.decayRate, seconds);
		}
```

- [ ] **Step 2: 改肥力计算** — 将现有 `cell.fertility = Math.clamp(...)` 三行替换为：

```java
		double baseFertility = Math.clamp(
			0.6 * climate.biomeHumidity() + 0.4 * (1.0 - cell.moistureStress),
			0.0, 1.0
		);
		double cowPressure = spec.animals != null && spec.animals.fertilizing != null ? cell.cowPressure : 0.0;
		cell.fertility = AnimalEffects.fertilityWithManure(baseFertility, cowPressure);
```

- [ ] **Step 3: 改密度上限** — 在 `applyVegetation` 中，把现有 `int densityTarget = (int) (...)` 两行替换为：

```java
		double density = densityFactor * 64.0 * snowiness * growthScale;
		if (spec.animals != null && spec.animals.grazing != null) {
			density = AnimalEffects.suppressedDensity(density, cell.grazingStress, spec.animals.grazing.growthSuppression);
		}
		if (spec.animals != null && spec.animals.pollination != null && target.targetPattern.contains("flower")) {
			density = AnimalEffects.flowerBonusDensity(density, cell.pollination, spec.animals.pollination.flowerDensityBonus);
		}
		int densityTarget = (int) density;
```

- [ ] **Step 4: 编译 + 全量单元测试**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```

Expected: BUILD SUCCESSFUL（引擎改动为纯集成，公式已由 Task 3/6 的单测覆盖；全量回归确认无破坏）。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java
git commit -m "feat(eco): 引擎集成动物效应（压力衰减/牛肥力/啃食压制/授粉加成）"
```

---

## Task 9: WeatheringRuntime 接入动物采样

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringRuntime.java`

- [ ] **Step 1: 加字段与构造** — 在 `EcosystemEngine engine` 字段后加：

```java
	private AnimalSampler animalSampler;
	private long lastAnimalSample;
```

  构造器中 `this.scheduler = new TimeBudgetScheduler();` 之后加：

```java
		this.animalSampler = new AnimalSampler(spec);
```

- [ ] **Step 2: 在 tick 中调用** — 在 `sampleSettlements(overworld);` 行后加 `sampleAnimals(overworld);`，并新增方法：

```java
	private void sampleAnimals(ServerLevel level) {
		EcoSpec.AnimalsSpec animals = spec.animals;
		if (animals == null) {
			return;
		}
		if (level.getGameTime() - lastAnimalSample < animals.sampleIntervalTicks) {
			return;
		}
		lastAnimalSample = level.getGameTime();
		animalSampler.sample(level);
	}
```

- [ ] **Step 3: 热重载重建采样器** — 在 `reloadConfig()` 成功分支 `spec.replaceWith(next);` 后加：

```java
			animalSampler = new AnimalSampler(spec);
```

- [ ] **Step 4: 编译 + 全量单元测试**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```

Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/WeatheringRuntime.java
git commit -m "feat(eco): WeatheringRuntime 接入动物采样与热重载重建"
```

---

## Task 10: 实机冒烟

**Files:** 无（dev 服务器验证）

- [ ] **Step 1: 编译并重启 dev 服务器**

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava
```

  重启 `runServer`（后台任务），等待启动完成。

- [ ] **Step 2: 放动物观察啃食/施肥/授粉**

  用 RCON（`%TEMP%\rcon_cli.py`，密码 `eco_test_2026`，端口 25576）在测试区生成动物：

```
/summon minecraft:sheep ~ ~ ~ 20
/summon minecraft:cow ~ ~ ~ 5
/summon minecraft:bee ~ ~ ~ 10
```

  等 1~2 分钟后 `/weathering status` 检查该区块：`grazingStress` 应随羊群上升、`fertility` 含牛加成、`pollination` 上升。观察草/花被啃秃（`grazingStress ≥ 0.3` 后触发腐化）。

- [ ] **Step 3: 验证保护热抑制**

  玩家站到羊群旁停留数秒，`/weathering status` 确认 `protectionHeat` 上升后啃食腐化概率下降（玩家区域安全）。

- [ ] **Step 4: 热重载验证**

  修改 `run/config/weathering/ecosystem.json` 中 `animals.grazing.eatRate` 后 `/weathering reload`，确认无报错且新值生效（`/weathering status` 或观察行为变化）。

- [ ] **Step 5: 回归确认**

  全量单测再跑一遍确认无回归：

```bash
JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```

  若有实机发现的问题，按 bug 修复流程处理并补提交。

---

## 自审清单

- **规格覆盖**：§3.1 EcoCell 字段→Task 2；§3.2 配置段→Task 1；§4 采样→Task 7/9；§5.1 衰减→Task 8；§5.2 肥力→Task 8；§5.3 啃食压制→Task 8；§5.4 过牧腐化→Task 6；§5.5 授粉加成→Task 8；§5.6 纯函数→Task 3；§6 校验→Task 4；§7 默认配置→Task 5；§8 测试→各任务 + Task 10。无缺口。
- **占位符扫描**：全部步骤含可执行代码与精确命令。
- **类型一致性**：`AnimalsSpec.grazing.entities` 为 `Map<String,Double>`；`AnimalSampler.applyToCell(EcoCell, Map<String,Integer>, AnimalsSpec)` 返回 boolean；`NaturalDecay.DecayMode(boolean,double,int)`；`AnimalEffects` 四个静态方法签名在 Task 3/8 一致。

---

## 追加任务（用户追加：牛粪粒子 + 拉屎速率）

规格变更见设计文档 §3.2 `FertilizingSpec.dungRate` 与新增 §5.7。`dungRate` = 每头牛每秒牛粪粒子数，只影响粒子，不影响肥力。

### Task 11: FertilizingSpec.dungRate 配置字段 + 校验 + 默认配置

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`、`src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 的 `parsesAnimalsConfigFromJson` JSON 里 fertilizing 改为 `{"entities": {"minecraft:cow": 0.1}, "dungRate": 2.0}`，追加断言 `assertEquals(2.0, spec.animals.fertilizing.dungRate, 1e-9);`。EcoConfigTest 新增：

```java
	@Test
	void negativeDungRateFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 200,
			   "grazing": {"entities": {"minecraft:sheep": 0.08}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}, "dungRate": -1.0},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest" --tests "dev.servercontent.weathering.eco.EcoConfigTest"` → FAIL（dungRate 字段不存在）。
- [ ] **Step 3: 实现** — EcoSpec.FertilizingSpec 加 `public double dungRate = 0.5;`。EcoConfig.validate 在 maxFertilityBonus 校验后加 `if (animals.fertilizing.dungRate < 0.0) { errors.add("animals.fertilizing.dungRate 不能为负"); }`。两个 JSON 的 fertilizing 加 `"dungRate": 0.5`。
- [ ] **Step 4: 运行确认通过**（同 Step 2，Expected: BUILD SUCCESSFUL）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 牛粪拉屎速率 dungRate 配置字段"`

### Task 12: 牛粪粒子发射（棕色 dust）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/AnimalEffects.java`、`src/main/java/dev/servercontent/weathering/eco/AnimalSampler.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/AnimalEffectsTest.java`

- [ ] **Step 1: 写失败测试** — AnimalEffectsTest 新增：

```java
	@Test
	void dungParticlesPerSampleScalesWithRateAndCows() {
		assertEquals(5, AnimalEffects.dungParticlesPerSample(0.5, 200, 1));
		assertEquals(10, AnimalEffects.dungParticlesPerSample(0.5, 200, 2));
		assertEquals(0, AnimalEffects.dungParticlesPerSample(0.0, 200, 5));
		assertEquals(0, AnimalEffects.dungParticlesPerSample(0.5, 200, 0));
	}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.AnimalEffectsTest"` → FAIL（方法不存在）。
- [ ] **Step 3: 实现** — AnimalEffects 加：

```java
	/** 牛粪粒子数：每头牛每采样轮的粒子数，随采样间隔自适应（真实时间速率恒定）。 */
	public static int dungParticlesPerSample(double dungRate, int sampleIntervalTicks, int cowCount) {
		return (int) Math.round(dungRate * (sampleIntervalTicks / 20.0) * cowCount);
	}
```

  AnimalSampler：加字段 `private final Set<EntityType<?>> fertilizingTypes = new HashSet<>();`，构造器中把 `fertilizing.entities` 的 key 解析进该集合（复用 typeIds 的解析逻辑）。`sample()` 中把一次实体查询的结果存为 `List<Entity> found`（先计数写 applyToCell，再调用 `emitDung(level, found, animals)`）。新增私有方法：

```java
	private void emitDung(ServerLevel level, java.util.List<Entity> found, EcoSpec.AnimalsSpec animals) {
		EcoSpec.FertilizingSpec fertilizing = animals.fertilizing;
		if (fertilizing == null || fertilizing.dungRate <= 0.0 || fertilizingTypes.isEmpty()) {
			return;
		}
		int interval = Math.max(1, animals.sampleIntervalTicks);
		for (Entity e : found) {
			if (!fertilizingTypes.contains(e.getType())) {
				continue;
			}
			int count = AnimalEffects.dungParticlesPerSample(fertilizing.dungRate, interval, 1);
			if (count <= 0) {
				continue;
			}
			level.sendParticles(
				new DustParticleOptions(new org.joml.Vector3f(0.42f, 0.26f, 0.13f), 1.0f),
				e.getX(), e.getY() + 1.0, e.getZ(), count,
				0.4, 0.2, 0.4, 0.0
			);
		}
	}
```

  需要 import：`net.minecraft.core.particles.DustParticleOptions`、`net.minecraft.world.entity.Entity`（若未导入）、`org.joml.Vector3f`。注意核实 26.2 的 `DustParticleOptions` 构造器签名（可能是 `(Vector3f, float)`）与 `ServerLevel.sendParticles` 签名；若 `DustParticleOptions` 构造器不兼容，改用 `ParticleTypes.DUST` + `addParticle` 的替代写法。
- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 牛粪棕色 dust 粒子随牛发射"`

Task 10 实机冒烟在 Task 12 完成后重跑：重启服务器，玩家上线后生成牛，观察牛身边棕色 dust 粒子，`/weathering status` 的「牛肥」随采样上升。

---

## 修复任务（2026-08-01 实机发现：花不扩散 → 草多群系建模 + 替换生长）

设计规格 §10.5。根因：sparse jungle 天然草多（31 株 > 上限 15），`existing >= densityTarget` 硬停止把所有植被算一个总预算，花即使有本地种子也永远不长。修复=草多群系建模（per-category 倍率 + 繁草原型）+ 硬停止放宽为替换生长。上限腐化（NaturalDecay overcrowded）原本已实现，不改——阈值随 densityTarget 抬高。

### Task 17: 引擎——per-category 加权 + 替换生长

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Create: `src/test/java/dev/servercontent/weathering/eco/GrowthModeTest.java`

- [ ] **Step 1: 写失败测试** — 新建 `GrowthModeTest`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GrowthModeTest {
	@Test
	void underBudgetAlwaysAdds() {
		assertEquals(EcosystemEngine.GrowthMode.ADD, EcosystemEngine.decideGrowth(10, 15, false));
		assertEquals(EcosystemEngine.GrowthMode.ADD, EcosystemEngine.decideGrowth(10, 15, true));
	}

	@Test
	void overBudgetReplacesFloraOrSkipsEmpty() {
		assertEquals(EcosystemEngine.GrowthMode.REPLACE, EcosystemEngine.decideGrowth(20, 15, true));
		assertEquals(EcosystemEngine.GrowthMode.SKIP, EcosystemEngine.decideGrowth(20, 15, false));
	}

	@Test
	void atCapCountsAsOverBudget() {
		assertEquals(EcosystemEngine.GrowthMode.REPLACE, EcosystemEngine.decideGrowth(15, 15, true));
	}

	@Test
	void categoryScaleWeightsSelection() {
		// 纯加权选择：grass 权重 1.5 vs flower 0.2，多次抽样草占多数。
		int grass = 0, flower = 0;
		java.util.List<Block> targets = java.util.List.of(
			net.minecraft.world.level.block.Blocks.SHORT_GRASS,
			net.minecraft.world.level.block.Blocks.POPPY);
		java.util.Map<String, Double> scale = new java.util.HashMap<>();
		scale.put("grass", 1.5);
		scale.put("flower", 0.2);
		java.util.Random rng = new java.util.Random(42);
		for (int i = 0; i < 1000; i++) {
			Block b = EcosystemEngine.weightedPick(targets, scale, rng);
			if (EcosystemEngine.plantCategory(b).equals("grass")) grass++;
			else flower++;
		}
		assertTrue(grass > flower * 3, "grass 权重应显著高于 flower：grass=" + grass + " flower=" + flower);
	}
}
```

  注意：`Blocks.POPPY` 在纯 JUnit 环境可能触发注册表初始化异常——若该用例在测试环境报 `ExceptionInInitializerError`，改用只测 `weightedPick` 的**权重计算**（不依赖具体 Block 实例）：`weightedPick` 返回索引/Block 的辅助函数，测试用一个不触注册表的假类别映射。实现者根据实际编译情况调整测试为「纯权重选择逻辑」。

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.GrowthModeTest"` → FAIL（GrowthMode/decideGrowth/weightedPick 不存在）。
- [ ] **Step 3: 实现** — `EcosystemEngine`：
  1. 加 `public enum GrowthMode { ADD, REPLACE, SKIP }` 与纯决策函数：
  ```java
	/** 扩散替换决策：未超上限→ADD（正常生长）；超上限→有植物可 REPLACE，空格 SKIP。 */
	static GrowthMode decideGrowth(int existing, int densityTarget, boolean spotHasFlora) {
		if (existing >= densityTarget) {
			return spotHasFlora ? GrowthMode.REPLACE : GrowthMode.SKIP;
		}
		return GrowthMode.ADD;
	}
  ```
  2. 加 per-category 加权选择。`pickTarget(targets, archetype.scale, rng)`：按 `plantCategory(block)` 查 `scale.getOrDefault(category, 1.0)` 作权重，随机选一个目标。**注意**：无类别方块（蘑菇/特定 ID）权重默认 1.0。
  ```java
	/** 按类别倍率加权随机选一个目标品种；无类别方块权重 1.0。 */
	static Block pickTarget(List<Block> targets, Map<String, Double> scale, Random rng) {
		double total = 0.0;
		double[] weights = new double[targets.size()];
		for (int i = 0; i < targets.size(); i++) {
			String cat = plantCategory(targets.get(i));
			double w = cat == null ? 1.0 : scale.getOrDefault(cat, 1.0);
			weights[i] = w;
			total += w;
		}
		double roll = rng.nextDouble() * total;
		double acc = 0.0;
		for (int i = 0; i < targets.size(); i++) {
			acc += weights[i];
			if (roll < acc) {
				return targets.get(i);
			}
		}
		return targets.get(targets.size() - 1);
	}
  ```
  3. 重构 `applyVegetation`：移除硬停止；`existing`/`densityTarget` 同前；`overBudget = existing >= densityTarget`；循环内 overBudget 时用 `findExistingFlora`（新私有方法，地表带找第一个匹配 floraFilter 且非 DoublePlantBlock 的植物格），否则 `findGrowthSpot`；`decideGrowth` 决定 ADD/REPLACE/SKIP；目标用 `pickTarget`（替换现有 `targets.get(rng.nextInt(...))`）；ADD 时 existing++，REPLACE 时不变；`placeTarget` 抽成私有方法返回 boolean（保留双格高 LOWER/UPPER 与 canSurvive）。
  4. 保护热不抑制替换。
- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): per-category 生长倍率 + 超上限替换生长"`

### Task 18: 配置——繁草原型 + per-category 倍率 + 校验

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoConfigTest 加 `negativeCategoryScaleFails`：archetype `scale` 含 `"flower": -0.1` → 非空。
- [ ] **Step 2: 运行确认失败**：EcoConfigTest → FAIL（未校验）。
- [ ] **Step 3: 实现** —
  - `EcoConfig.validate`：对每个 archetype，`scale` 里若含 `grass`/`flower`/`fern`/`vine`/`cactus`/`moss`/`growth`/`flora` 键且值 < 0 → errors.add。
  - 两个 JSON 的 archetypes 数组新增：
  ```json
  { "id": "dense_grassland", "display": "繁草",
    "biomes": ["terralith:sparse_jungle"],
    "allowedStates": ["barren", "grassland", "meadow"],
    "naturalDefault": "grassland",
    "nativePlants": ["grass", "flower", "fern"],
    "alienPlants": ["cactus", "vine", "moss"],
    "scale": { "growth": 1.0, "flora": 2.5, "grass": 1.5, "flower": 0.2, "fern": 0.3, "moss": 0.5 } }
  ```
  放到 archetypes 数组末尾（mushroom 之后）。
- [ ] **Step 4: 运行确认通过** + 全量 `./gradlew.bat test`（`EcosystemDefaultTest` 验证默认配置可解析校验）。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): dense_grassland 繁草原型映射 sparse_jungle（草主导花缓慢）"`。注意 `run/config/weathering/ecosystem.json` gitignored，只改磁盘不提交。

---

## 平衡增强任务（2026-08-01 用户追加：可达性/苔藓腐化/全局腐化/仙人掌）

设计规格见设计文档 §10。全部数据驱动、可热重载。

### Task 13: 可达性检查（横向洪泛）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/Reachability.java`、`src/test/java/dev/servercontent/weathering/eco/ReachabilityTest.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`、`src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`、`src/main/java/dev/servercontent/weathering/eco/CoverLayers.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — ReachabilityTest（纯 BFS 用 int 网格 + lambda 谓词）：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReachabilityTest {
	// 网格：0=可通行开放，1=墙，2=天空(可通行+露天)
	private static boolean inBounds(int[][] grid, int x, int z) {
		return x >= 0 && x < grid.length && z >= 0 && z < grid[0].length;
	}

	@Test
	void reachesSkyInOpenArea() {
		int[][] grid = { {0,0,0}, {0,2,0}, {0,0,0} };
		assertTrue(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			1, 1, 5));
	}

	@Test
	void sealedBoxIsUnreachable() {
		int[][] grid = { {1,1,1}, {1,0,1}, {1,1,1} };
		assertFalse(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			1, 1, 5));
	}

	@Test
	void radiusLimitsFlood() {
		int[][] grid = { {0,0,0,0}, {0,0,0,0}, {0,0,0,0}, {0,0,0,2} };
		assertFalse(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			0, 0, 2));
		assertTrue(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			0, 0, 3));
	}
}
```

  EcoSpecTest 加：`parsesAnimalsConfigFromJson`（或新用例）解析 `"reachability": { "enabled": true, "floodRadius": 12 }`，断言 `spec.reachability.floodRadius == 12`。EcoConfigTest 加 `floodRadiusZeroFails`（floodRadius 0 → 非空）。

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.ReachabilityTest"` → FAIL。
- [ ] **Step 3: 实现** — 新建 `Reachability.java`：

```java
package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/** 生长点可达性：密封结构（房子）内不长。快路径=上方无实心非叶天花板；慢路径=有界洪泛 BFS。 */
public final class Reachability {
	private static final int[][] DIRS = { {0,1}, {1,0}, {0,-1}, {-1,0} };
	private static final long SKY_SCAN_LIMIT = 24L;
	private Reachability() { }

	/** 上方是否露天：从 y+1 向上扫到高度图，遇实心非叶方块则封闭；树叶/藤蔓不算墙。 */
	static boolean isSkyOpen(ServerLevel level, int x, int y, int z) {
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		long limit = Math.min(top, (long) y + SKY_SCAN_LIMIT);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int yy = y + 1; yy <= limit; yy++) {
			cursor.set(x, yy, z);
			BlockState state = level.getBlockState(cursor);
			if (state.isSolid() && !isCanopy(state.getBlock())) {
				return false;
			}
		}
		return true;
	}

	private static boolean isCanopy(Block block) {
		return block.defaultBlockState().is(BlockTags.LEAVES) || block.defaultBlockState().is(net.minecraft.world.level.block.Blocks.VINE);
	}

	/** 该格是否可通行：本格与上格均为空气/可替换/树叶。 */
	static boolean isPassable(ServerLevel level, int x, int y, int z) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		cursor.set(x, y, z);
		BlockState at = level.getBlockState(cursor);
		cursor.set(x, y + 1, z);
		BlockState above = level.getBlockState(cursor);
		return walkable(at) && walkable(above);
	}

	private static boolean walkable(BlockState state) {
		return state.isAir() || state.canBeReplaced() || state.is(BlockTags.LEAVES);
	}

	/** 生长点可达性：快路径 isSkyOpen；否则有界洪泛能否到达露天格。 */
	public static boolean isReachable(ServerLevel level, BlockPos spot, int radius) {
		if (isSkyOpen(level, spot.getX(), spot.getY(), spot.getZ())) {
			return true;
		}
		int y = spot.getY();
		return floodReachesSky(
			(x, z) -> isPassable(level, x, y, z),
			(x, z) -> isSkyOpen(level, x, y, z),
			spot.getX(), spot.getZ(), radius
		);
	}

	/** 纯 BFS：在 passable/skyOpen 谓词网格上，从 (startX,startZ) 起能在 radius 内到达 skyOpen 格即 true。 */
	static boolean floodReachesSky(BiPredicate<Integer, Integer> passable, BiPredicate<Integer, Integer> skyOpen,
	                               int startX, int startZ, int radius) {
		Set<Long> visited = new HashSet<>();
		ArrayDeque<Long> queue = new ArrayDeque<>();
		long start = pack(startX, startZ);
		queue.add(start);
		visited.add(start);
		while (!queue.isEmpty()) {
			long cur = queue.poll();
			int x = (int) (cur >> 32);
			int z = (int) (cur & 0xFFFFFFFFL);
			if (skyOpen.test(x, z)) {
				return true;
			}
			for (int[] d : DIRS) {
				int nx = x + d[0], nz = z + d[1];
				if (Math.max(Math.abs(nx - startX), Math.abs(nz - startZ)) > radius) {
					continue;
				}
				if (!passable.test(nx, nz)) {
					continue;
				}
				long np = pack(nx, nz);
				if (visited.add(np)) {
					queue.add(np);
				}
			}
		}
		return false;
	}

	private static long pack(int x, int z) {
		return ((long) x << 32) | (z & 0xFFFFFFFFL);
	}
}
```

  EcoSpec 加 `ReachabilitySpec` 嵌套类 + 顶层 `public ReachabilitySpec reachability;` 字段 + `replaceWith` 复制。EcoConfig.validate 加：`if (spec.reachability == null) spec.reachability = new EcoSpec.ReachabilitySpec(); if (spec.reachability.floodRadius < 1) { errors.add("reachability.floodRadius 至少为 1"); }`。EcosystemEngine 在 `applyVegetation` 找到 spot 后、放置前加：`if (reachabilityBlocked(level, spot)) { continue; }`，私有辅助 `private boolean reachabilityBlocked(ServerLevel level, BlockPos spot) { return spec.reachability != null && spec.reachability.enabled && !Reachability.isReachable(level, spot, spec.reachability.floodRadius); }`。CoverLayers.applyMoss 同样在放置前检查（方法需接收 `EcoSpec.ReachabilitySpec` 或从 spec 读取——在 `CoverLayers.apply` 里把 `spec.reachability` 传给 `applyMoss`）。两个 JSON 加 `"reachability": { "enabled": true, "floodRadius": 10 }`。
- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 生长点可达性检查（横向洪泛）"`

### Task 14: 苔藓腐化加重

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`、`src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/java/dev/servercontent/weathering/eco/CoverLayers.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 解析 moss 含 `"decayRate": 0.02, "decayMinStress": 0.7`，断言两值。EcoConfigTest 加 `negativeMossDecayFails`（decayRate -0.1 → 非空）。
- [ ] **Step 2: 运行确认失败**：EcoSpecTest + EcoConfigTest → FAIL（字段不存在）。
- [ ] **Step 3: 实现** — `CoverLayerSpec` 加 `public double decayRate = 0.01; public double decayMinStress = 0.6;`。EcoConfig.validate 在 moss 校验处加 `if (spec.moss != null) { if (spec.moss.decayRate < 0.0) errors.add("moss.decayRate 不能为负"); if (spec.moss.decayMinStress < 0.0 || spec.moss.decayMinStress > 1.0) errors.add("moss.decayMinStress 超出 [0,1]"); }`。`CoverLayers.applyMoss` 在生长逻辑后加衰退：

```java
		if (cell.mossCoverage > 0 && cell.moistureStress >= mossSpec.decayMinStress) {
			double decayChance = mossSpec.decayRate * (dt / 20.0) * (1.0 - cell.protectionHeat);
			if (decayChance > 0 && rng.nextDouble() < decayChance) {
				BlockPos victim = findMossCarpet(level, chunk, rng);
				if (victim != null) {
					level.setBlock(victim, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					cell.mossCoverage = Math.max(0.0, cell.mossCoverage - 0.01);
					budget.add(1);
					changes++;
				}
			}
		}
```

  （`applyMoss` 目前不接收 dt——需要把 `EcosystemEngine.Budget` 调用处传入 dt，或改用 `level.getGameTime()` 推算；建议 `CoverLayers.apply` 增加 `long dt` 参数，由 `EcosystemEngine.processChunk` 传入。）加私有 `findMossCarpet(level, chunk, rng)` 在地表带找 moss_carpet。两个 JSON 的 moss 加 `"decayRate": 0.01, "decayMinStress": 0.6`。
- [ ] **Step 4: 运行确认通过** + 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 苔藓干旱衰退（decayRate/decayMinStress）"`

### Task 15: 全局随机腐化（整体触发 + 各株 roll）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`、`src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/java/dev/servercontent/weathering/eco/NaturalDecay.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`、`src/test/java/dev/servercontent/weathering/eco/NaturalDecayTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 解析 decay 含 `"ambientChance": 0.03, "ambientPerPlant": 0.02`，断言。EcoConfigTest 加 `invalidAmbientDecayFails`（ambientPerPlant 1.5 → 非空）。NaturalDecayTest 加：

```java
	@Test
	void ambientPerPlantChanceAppliesProtection() {
		EcoSpec.DecaySpec decay = new EcoSpec.DecaySpec();
		decay.ambientPerPlant = 0.05;
		EcoCell cell = new EcoCell();
		assertEquals(0.05, NaturalDecay.ambientPerPlantChance(decay, cell), 1e-9);
		cell.protectionHeat = 0.8;
		assertEquals(0.01, NaturalDecay.ambientPerPlantChance(decay, cell), 1e-9);
		assertEquals(0.0, NaturalDecay.ambientPerPlantChance(null, cell), 1e-9);
	}
```

- [ ] **Step 2: 运行确认失败**：EcoSpecTest/EcoConfigTest/NaturalDecayTest → FAIL。
- [ ] **Step 3: 实现** — `DecaySpec` 加 `public double ambientChance = 0.02; public double ambientPerPlant = 0.01;`。EcoConfig.validate 加 `if (decay 存在) { if (spec.decay.ambientChance < 0 || > 1) ...; if (spec.decay.ambientPerPlant < 0 || > 1) ...; }`（注意现有 validate 不直接访问 spec.decay——补 `if (spec.decay != null)` 守卫）。NaturalDecay 加纯函数与 ambient 步骤：

```java
	/** 纯函数：ambient 单株腐化概率（已乘保护热抑制）；decay 为 null 时 0。 */
	public static double ambientPerPlantChance(EcoSpec.DecaySpec decay, EcoCell cell) {
		if (decay == null || !decay.enabled) {
			return 0.0;
		}
		return decay.ambientPerPlant * (1.0 - cell.protectionHeat);
	}

	/** ambient 腐化：每 pass roll ambientChance，命中则扫描地表带所有可腐化植物各 roll。 */
	private static int applyAmbient(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                                EcosystemEngine.Budget budget) {
		EcoSpec.DecaySpec decay = spec.decay;
		if (decay == null || !decay.enabled || decay.ambientChance <= 0.0 || budget.spent()) {
			return 0;
		}
		if (level.getRandom().nextDouble() >= decay.ambientChance) {
			return 0;
		}
		double perPlant = ambientPerPlantChance(decay, cell);
		if (perPlant <= 0.0) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ level.getGameTime() ^ 0x0A7B1E57L);
		int removed = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16 && !budget.spent(); x++) {
			for (int z = 0; z < 16; z++) {
				if (budget.spent()) {
					return removed;
				}
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					if (!isDecayable(level.getBlockState(cursor).getBlock())) {
						continue;
					}
					if (rng.nextDouble() < perPlant) {
						removeVegetation(level, cursor);
						budget.add(1);
						removed++;
					}
					break; // 每列最多移除一株
				}
			}
		}
		return removed;
	}
```

  在 `apply` 中把条件腐化与 ambient 拆开：条件分支跑完移除逻辑后 `removed += applyAmbient(...)`（条件不满足时也跑 ambient）。两个 JSON 的 decay 加 `"ambientChance": 0.02, "ambientPerPlant": 0.01`。
- [ ] **Step 4: 运行确认通过** + 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 全局随机腐化（ambientChance + ambientPerPlant）"`

### Task 16: 仙人掌生命周期

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/CactusLifecycle.java`、`src/test/java/dev/servercontent/weathering/eco/CactusLifecycleTest.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`、`src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 解析 cactus 段（`{"enabled": true, "maxPerChunk": 24, "growthChance": 0.02, "flowerChance": 0.01, "maxFlowersPerChunk": 6}`），断言各值。EcoConfigTest 加 `invalidCactusFails`（growthChance 1.5 → 非空）。CactusLifecycleTest：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CactusLifecycleTest {
	@Test
	void removalsOverCapIsExcess() {
		assertEquals(0, CactusLifecycle.removalsOverCap(10, 24));
		assertEquals(5, CactusLifecycle.removalsOverCap(29, 24));
		assertEquals(0, CactusLifecycle.removalsOverCap(0, 0));
	}

	@Test
	void shouldGrowUnderCap() {
		assertTrue(CactusLifecycle.shouldGrow(10, 24));
		assertFalse(CactusLifecycle.shouldGrow(24, 24));
		assertFalse(CactusLifecycle.shouldGrow(30, 24));
	}
}
```

- [ ] **Step 2: 运行确认失败**：CactusLifecycleTest → FAIL（类不存在）。
- [ ] **Step 3: 实现** — EcoSpec 加 `CactusSpec` 嵌套类（enabled/maxPerChunk/growthChance/flowerChance/maxFlowersPerChunk/maxHeight）+ 顶层 `public CactusSpec cactus;` + replaceWith。EcoConfig.validate 加 `if (spec.cactus == null) spec.cactus = new EcoSpec.CactusSpec(); if (spec.cactus.maxPerChunk < 0) ...; if (spec.cactus.growthChance < 0 || > 1) ...; if (spec.cactus.flowerChance < 0 || > 1) ...; if (spec.cactus.maxFlowersPerChunk < 0) ...; if (spec.cactus.maxHeight < 1) ...;`。新建 `CactusLifecycle.java`（纯函数 + 实体逻辑）：

```java
package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Random;

/** 仙人掌生命周期：严格控量繁殖/腐化 + 随机开花。仅 cactus-native 群系原型生效。 */
public final class CactusLifecycle {
	private CactusLifecycle() { }

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                        EcosystemEngine.Budget budget, EcoSpec.Archetype archetype, Random rng) {
		EcoSpec.CactusSpec cactus = spec.cactus;
		if (cactus == null || !cactus.enabled || budget.spent()) {
			return 0;
		}
		if (!archetype.nativePlants.contains("cactus")) {
			return 0;
		}
		int count = countCacti(level, chunk);
		int changes = 0;
		int excess = removalsOverCap(count, cactus.maxPerChunk);
		if (excess > 0) {
			changes += removeExcess(level, chunk, excess, budget, rng);
		} else if (cactus.growthChance > 0 && rng.nextDouble() < cactus.growthChance) {
			changes += growOne(level, chunk, budget, rng);
		}
		if (cactus.flowerChance > 0 && rng.nextDouble() < cactus.flowerChance
				&& countFlowers(level, chunk) < cactus.maxFlowersPerChunk) {
			changes += bloomOne(level, chunk, budget, rng);
		}
		return changes;
	}

	static int removalsOverCap(int count, int maxPerChunk) {
		return Math.max(0, count - maxPerChunk);
	}

	static boolean shouldGrow(int count, int maxPerChunk) {
		return count < maxPerChunk;
	}

	private static int countCacti(ServerLevel level, LevelChunk chunk) {
		return countInSurfaceBand(level, chunk, Blocks.CACTUS);
	}

	private static int countFlowers(ServerLevel level, LevelChunk chunk) {
		return countInSurfaceBand(level, chunk, Blocks.CACTUS_FLOWER);
	}

	private static int countInSurfaceBand(ServerLevel level, LevelChunk chunk, Block target) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top + 1; y >= top - 8 && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					if (level.getBlockState(cursor).is(target)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static int growOne(ServerLevel level, LevelChunk chunk, EcosystemEngine.Budget budget, Random rng) {
		BlockPos spot = EcosystemEngine.findGrowthSpot(level, minX + rng.nextInt(16), minZ + rng.nextInt(16),
			state -> state.is(BlockTags.SAND));
		if (spot == null) {
			return 0;
		}
		BlockState cactus = Blocks.CACTUS.defaultBlockState();
		if (cactus.canSurvive(level, spot)) {
			level.setBlock(spot, cactus, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}

	private static int removeExcess(ServerLevel level, LevelChunk chunk, int excess,
	                                EcosystemEngine.Budget budget, Random rng) {
		int removed = 0;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int i = 0; i < excess && !budget.spent(); i++) {
			BlockPos victim = findCactusTop(level, chunk, minX, minZ, rng);
			if (victim == null) {
				break;
			}
			level.setBlock(victim, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			budget.add(1);
			removed++;
		}
		return removed;
	}

	/** 随机找一株仙人掌的顶部块（其上方非 cactus）。 */
	private static BlockPos findCactusTop(ServerLevel level, LevelChunk chunk, int minX, int minZ, Random rng) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < 32; attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top + 2; y >= top - 8 && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				if (!level.getBlockState(cursor).is(Blocks.CACTUS)) {
					continue;
				}
				if (!level.getBlockState(cursor.above()).is(Blocks.CACTUS)) {
					return cursor.immutable();
				}
			}
		}
		return null;
	}

	/** 开花：随机找一株仙人掌顶部，设 FLOWER 属性（26.2 若有）；否则顶部放 cactus_flower。 */
	private static int bloomOne(ServerLevel level, LevelChunk chunk, EcosystemEngine.Budget budget, Random rng) {
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		BlockPos top = findCactusTop(level, chunk, minX, minZ, rng);
		if (top == null) {
			return 0;
		}
		BlockState state = level.getBlockState(top);
		if (state.hasProperty(net.minecraft.world.level.block.CactusBlock.FLOWER)) {
			level.setBlock(top, state.setValue(net.minecraft.world.level.block.CactusBlock.FLOWER, true), Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		BlockPos flowerSpot = top.above();
		BlockState flower = Blocks.CACTUS_FLOWER.defaultBlockState();
		if (flower.canSurvive(level, flowerSpot) && level.getBlockState(flowerSpot).isAir()) {
			level.setBlock(flowerSpot, flower, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}
}
```

  EcosystemEngine.processChunk 在 `NaturalDecay.apply` 之后加 `changes += CactusLifecycle.apply(level, chunk, cell, spec, budget, archetype, rng);`（rng 已在 processChunk 创建）。两个 JSON 加 `"cactus": { "enabled": true, "maxPerChunk": 24, "growthChance": 0.02, "flowerChance": 0.01, "maxFlowersPerChunk": 6, "maxHeight": 3 }`。**核实 26.2**：`Blocks.CACTUS_FLOWER` 是否存在、`CactusBlock.FLOWER` 属性是否存在；若 `cactus_flower` 不是独立方块而是 cactus 的 FLOWER 属性，则 bloomOne 只走属性分支，`countFlowers` 统计 `state.getValue(FLOWER)` 为 true 的 cactus。
- [ ] **Step 4: 运行确认通过** + 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 仙人掌生命周期（严格控量繁殖/腐化/开花）"`
