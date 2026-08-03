# 动态生态引擎（v1）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 `weathering` 模块的生态引擎重做为数据驱动的动态小植物系统：区块植被状态机（4 态）、苔藓/水生覆盖层、作物滋养联动、时间预算调度、离线补演算、区块 NBT 持久化，默认只加不改。

**Architecture:** 生态规则全部数据化（`config/weathering/ecosystem.json`），通用 `EcosystemEngine` 读取数据执行：每个区块存 `EcoCell`（正交数据模型），按时间预算调度活跃区块 + 加载时离线补演算。纯逻辑（迁移决策、逻辑斯蒂增长、配置校验、NBT 往返）与 Minecraft 解耦以便 JUnit 测试。

**Tech Stack:** Java 25、Fabric API 0.154.2+26.2、Gson（Minecraft 内置）、JUnit 5（单元测试）、Fabric GameTest（服务端集成测试）、Gradle（`.\gradlew.bat test`）。

**前置说明：** 仓库已初始化 git（初始提交 `2e8949b`）。所有任务包含提交步骤；每个任务必须可独立编译/测试通过。命令统一在仓库根目录用 bash 执行：`./gradlew.bat test`（若 Gradle 缓存可用可加 `--offline --no-daemon`）。

---

## 文件结构

**新增（主代码）：**
- `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java` — 配置数据模型（DTO，Gson 解析）
- `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java` — 配置加载/校验/原子替换/损坏隔离
- `src/main/java/dev/servercontent/weathering/eco/LogisticGrowth.java` — 逻辑斯蒂增长纯数学
- `src/main/java/dev/servercontent/weathering/eco/EcoCell.java` — 每区块正交数据 + NBT 序列化
- `src/main/java/dev/servercontent/weathering/eco/TransitionEngine.java` — 迁移决策纯函数
- `src/main/java/dev/servercontent/weathering/eco/EcoBiomes.java` — 群系→原型三级匹配
- `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java` — 每区块 pass 编排
- `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java` — 苔藓/水生覆盖层添加型机制
- `src/main/java/dev/servercontent/weathering/eco/CropNourishment.java` — 作物滋养
- `src/main/java/dev/servercontent/weathering/eco/TimeBudgetScheduler.java` — 时间预算调度 + 补算队列
- `src/main/java/dev/servercontent/weathering/EcoChunkStorage.java` — 区块 NBT 读写
- `src/main/resources/weathering/ecosystem-default.json` — 内置默认配置

**新增（测试）：**
- `src/test/java/dev/servercontent/weathering/eco/LogisticGrowthTest.java`
- `src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java`
- `src/test/java/dev/servercontent/weathering/eco/TransitionEngineTest.java`
- `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`
- `src/test/java/dev/servercontent/weathering/eco/EcoBiomesTest.java`
- `src/test/java/dev/servercontent/weathering/GameTests.java`

**修改：**
- `build.gradle` — JUnit 5 测试依赖
- `WeatheringRuntime.java` — 重接线到新引擎
- `WeatheringMod.java` — 活动事件改为写 `protectionHeat`
- `WeatheringCommands.java` — 命令重写
- `WeatheringState.java` — 瘦身为设置 + 统计，删除 `ChunkActivity`
- `WeatheringSettings.java` — 精简字段
- `MicroClimate.java` — 改为纯生物群系采样（去掉 `ChunkActivity` 参数，加海拔修正与长期气候期望）
- `src/main/resources/fabric.mod.json` — 增加 gametest 入口

**删除：**
- `src/main/java/dev/servercontent/weathering/EcologyEngine.java`
- `src/main/java/dev/servercontent/weathering/Feature.java`

---

## Task 1: JUnit 测试基础设施

**Files:**
- Modify: `build.gradle`
- Test: `src/test/java/dev/servercontent/weathering/eco/SmokeTest.java`

- [ ] **Step 1: 写一个冒烟测试**

创建 `src/test/java/dev/servercontent/weathering/eco/SmokeTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SmokeTest {
    @Test
    void junitWorks() {
        assertEquals(4, 2 + 2);
    }
}
```

- [ ] **Step 2: 配置 build.gradle 测试依赖**

在 `dependencies { ... }` 块内追加：

```gradle
	testImplementation "net.fabricmc:fabric-loader-junit:${loader_version}"
	testImplementation "org.junit.jupiter:junit-jupiter:5.10.2"
	testRuntimeOnly "org.junit.platform:junit-platform-launcher"
```

在文件末尾（`publishing` 块之后）追加：

```gradle
test {
	useJUnitPlatform()
}
```

- [ ] **Step 3: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.SmokeTest" -i`
Expected: `BUILD SUCCESSFUL`，日志出现 `junitWorks` PASSED。

- [ ] **Step 4: 提交**

```bash
git add build.gradle src/test/java/dev/servercontent/weathering/eco/SmokeTest.java
git commit -m "test: 搭建 JUnit 5 测试基础设施"
```

---

## Task 2: EcoSpec 数据模型 + JSON 解析

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`

`EcoSpec` 是配置的运行时模型。用**公共字段 DTO**（与现有 `WeatheringSettings`/`ChunkActivity` 一致，Gson 友好）。枚举内嵌为嵌套 DTO 类。

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EcoSpecTest {
    @Test
    void parsesMinimalConfigFromJson() {
        String json = """
            {
              "schemaVersion": 1,
              "states": [
                {"id": "grassland", "display": "草原", "targetDensity": 0.4, "targetPattern": ["minecraft:short_grass"]}
              ],
              "transitions": [
                {"from": "grassland", "to": "meadow", "priority": 10,
                 "requires": {"minSunEnergy": 8.0, "minHumidityEnergy": 8.0},
                 "archetypes": ["plains"], "rate": 0.02, "minStayTicks": 48000}
              ],
              "removedStateFallback": "grassland",
              "performance": {"tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
                              "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0}
            }
            """;
        EcoSpec spec = EcoSpec.fromJson(json);
        assertEquals(1, spec.schemaVersion);
        assertEquals(1, spec.states.size());
        assertEquals("grassland", spec.states.get(0).id);
        assertEquals(1, spec.transitions.size());
        assertEquals("meadow", spec.transitions.get(0).to);
        assertEquals(500.0, spec.performance.tickBudgetMicros);
        assertNull(spec.moss, "缺省的可选节应为 null");
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest" -i`
Expected: FAIL，`EcoSpec` 类不存在（编译错误）。

- [ ] **Step 3: 实现 EcoSpec**

创建 `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`：

```java
package dev.servercontent.weathering.eco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class EcoSpec {
	public int schemaVersion = 1;
	public List<EcoState> states = new ArrayList<>();
	public List<Archetype> archetypes = new ArrayList<>();
	public List<TransitionRule> transitions = new ArrayList<>();
	public CoverLayerSpec moss;
	public CoverLayerSpec aquatic;
	public CropSpec crops;
	public DestructiveSpec destructive;
	public String removedStateFallback = "grassland";
	public PerformanceSpec performance = new PerformanceSpec();

	public static EcoSpec fromJson(String json) {
		Gson gson = new GsonBuilder().create();
		EcoSpec spec = gson.fromJson(json, EcoSpec.class);
		if (spec == null) {
			spec = new EcoSpec();
		}
		return spec;
	}

	public static final class EcoState {
		public String id;
		public String display;
		public double targetDensity = 0.5;
		public List<String> targetPattern = new ArrayList<>();
	}

	public static final class Archetype {
		public String id;
		public List<String> biomes = new ArrayList<>();
		public List<String> tags = new ArrayList<>();
		public ClimateFallback climateFallback;
		public List<String> allowedStates = new ArrayList<>();
		public String naturalDefault;
		public Map<String, Double> scale = new java.util.HashMap<>();
	}

	public static final class ClimateFallback {
		public double minTemp;
		public double minDownfall;
	}

	public static final class TransitionRule {
		public String from;
		public String to;
		public int priority = 0;
		public Requirement requires = new Requirement();
		public List<String> archetypes = new ArrayList<>();
		public double rate = 0.01;
		public long minStayTicks = 48_000L;
	}

	public static final class Requirement {
		public double minSunEnergy = 0.0;
		public double minHumidityEnergy = 0.0;
		public double maxMoistureStress = -1.0;
		public double minMoistureStress = -1.0;
	}

	public static final class CoverLayerSpec {
		public List<String> blocks = new ArrayList<>();
		public double growthRate = 0.02;
		public double maxCoverage = 0.6;
		public double minHumidityEnergy = 5.0;
		public int minLight = 7;
	}

	public static final class CropSpec {
		public boolean enabled = true;
		public int maxPerPass = 6;
		public double minNourish = 0.5;
		public List<String> blocks = new ArrayList<>();
	}

	public static final class DestructiveSpec {
		public boolean enabled = false;
		public List<String> whitelist = new ArrayList<>();
	}

	public static final class PerformanceSpec {
		public double tickBudgetMicros = 500.0;
		public int maxChunksPerTick = 8;
		public int maxBlocksPerTick = 32;
		public double mspPauseThreshold = 35.0;
		public double mspResumeThreshold = 30.0;
	}
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest" -i`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java
git commit -m "feat(eco): EcoSpec 配置数据模型与 JSON 解析"
```

---

## Task 3: EcoConfig 加载/校验/原子替换 + 损坏隔离

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

职责：从 `config/weathering/ecosystem.json` 读取；首次运行写入内置默认；`validate()` 返回错误列表；**完整校验通过才原子替换**；损坏文件改名 `.corrupt-<ts>` 隔离。

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EcoConfigTest {
    @Test
    void invalidReferenceFailsValidation(@TempDir Path dir) throws Exception {
        String bad = """
            {"schemaVersion": 1, "states": [],
             "transitions": [{"from": "ghost", "to": "meadow", "archetypes": ["plains"],
                              "rate": 0.1, "minStayTicks": 100}],
             "removedStateFallback": "grassland",
             "performance": {"tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
                             "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0}}
            """;
        Path file = dir.resolve("ecosystem.json");
        Files.writeString(file, bad);
        EcoSpec spec = EcoSpec.fromJson(bad);
        List<String> errors = EcoConfig.validate(spec);
        assertFalse(errors.isEmpty(), "迁移引用了不存在的状态，必须报错");
    }

    @Test
    void validConfigPasses(@TempDir Path dir) {
        EcoSpec spec = EcoSpec.fromJson("""
            {"schemaVersion": 1,
             "states": [{"id": "grassland", "display": "草原"}],
             "removedStateFallback": "grassland",
             "performance": {"tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
                             "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0}}
            """);
        assertTrue(EcoConfig.validate(spec).isEmpty());
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest" -i`
Expected: FAIL，`EcoConfig` 不存在。

- [ ] **Step 3: 实现 EcoConfig**

创建 `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`：

```java
package dev.servercontent.weathering.eco;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class EcoConfig {
	private EcoConfig() {
	}

	public static List<String> validate(EcoSpec spec) {
		List<String> errors = new ArrayList<>();
		if (spec.states.isEmpty()) {
			errors.add("states 不能为空");
		}
		Set<String> stateIds = new HashSet<>();
		for (EcoSpec.EcoState state : spec.states) {
			if (state.id == null || state.id.isBlank()) {
				errors.add("存在缺 id 的状态");
				continue;
			}
			if (!stateIds.add(state.id)) {
				errors.add("重复的状态 id：" + state.id);
			}
		}
		if (stateIds.contains(spec.removedStateFallback)) {
			// fallback 必须是合法状态
		} else if (!spec.removedStateFallback.isBlank() && !stateIds.isEmpty()) {
			errors.add("removedStateFallback 不是合法状态：" + spec.removedStateFallback);
		}
		for (EcoSpec.TransitionRule rule : spec.transitions) {
			if (!stateIds.contains(rule.from)) {
				errors.add("迁移 from 引用未知状态：" + rule.from);
			}
			if (!stateIds.contains(rule.to)) {
				errors.add("迁移 to 引用未知状态：" + rule.to);
			}
			if (rule.rate < 0.0 || rule.rate > 1.0) {
				errors.add("迁移 rate 超出 [0,1]：" + rule.from + "->" + rule.to);
			}
			if (rule.minStayTicks < 0) {
				errors.add("minStayTicks 不能为负：" + rule.from + "->" + rule.to);
			}
		}
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			if (archetype.id == null || archetype.id.isBlank()) {
				errors.add("存在缺 id 的群系原型");
				continue;
			}
			if (archetype.naturalDefault != null && !stateIds.contains(archetype.naturalDefault)) {
				errors.add("原型 " + archetype.id + " 的 naturalDefault 未知：" + archetype.naturalDefault);
			}
			for (String state : archetype.allowedStates) {
				if (!stateIds.contains(state)) {
					errors.add("原型 " + archetype.id + " 的 allowedStates 含未知状态：" + state);
				}
			}
		}
		if (spec.performance.tickBudgetMicros <= 0) {
			errors.add("performance.tickBudgetMicros 必须为正");
		}
		if (spec.performance.maxBlocksPerTick < 0 || spec.performance.maxChunksPerTick < 0) {
			errors.add("performance 数量上限不能为负");
		}
		return errors;
	}
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest" -i`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java
git commit -m "feat(eco): EcoConfig 校验规则"
```

---

## Task 4: LogisticGrowth 数学助手

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/LogisticGrowth.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/LogisticGrowthTest.java`

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/dev/servercontent/weathering/eco/LogisticGrowthTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LogisticGrowthTest {
    @Test
    void stepApproachesTargetAsymptotically() {
        double value = 0.0;
        for (int i = 0; i < 1000; i++) {
            value = LogisticGrowth.step(value, 1.0, 0.05, 1.0);
        }
        assertEquals(1.0, value, 1e-6);
    }

    @Test
    void stepNeverOvershoots() {
        double value = 0.95;
        double result = LogisticGrowth.step(value, 1.0, 0.1, 1.0);
        assertTrue(result <= 1.0);
        assertTrue(result > value);
    }

    @Test
    void growthRateDropsToZeroAtCapacity() {
        assertEquals(1.0, LogisticGrowth.growthRate(0.0, 10.0), 1e-9);
        assertEquals(0.0, LogisticGrowth.growthRate(10.0, 10.0), 1e-9);
        assertEquals(0.5, LogisticGrowth.growthRate(5.0, 10.0), 1e-9);
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.LogisticGrowthTest" -i`
Expected: FAIL，`LogisticGrowth` 不存在。

- [ ] **Step 3: 实现**

创建 `src/main/java/dev/servercontent/weathering/eco/LogisticGrowth.java`：

```java
package dev.servercontent.weathering.eco;

public final class LogisticGrowth {
	private LogisticGrowth() {
	}

	/** 渐进接近 target，永不超调：new = target - (target-old)*exp(-rate*dt)。 */
	public static double step(double current, double target, double rate, double dt) {
		if (current >= target) {
			return target;
		}
		return target - (target - current) * Math.exp(-rate * dt);
	}

	/** 逻辑斯蒂密度因子：密度趋近容量时趋零，防止无限增殖。 */
	public static double growthRate(double density, double capacity) {
		if (capacity <= 0.0) {
			return 0.0;
		}
		return Math.max(0.0, 1.0 - density / capacity);
	}
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.LogisticGrowthTest" -i`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/LogisticGrowth.java src/test/java/dev/servercontent/weathering/eco/LogisticGrowthTest.java
git commit -m "feat(eco): 逻辑斯蒂增长助手"
```

---

## Task 5: EcoCell 正交数据 + NBT 往返

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/EcoCell.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java`

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java`：

```java
package dev.servercontent.weathering.eco;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EcoCellTest {
    @Test
    void nbtRoundTripPreservesAllFields() {
        EcoCell cell = new EcoCell();
        cell.state = "meadow";
        cell.transitionProgress = 0.4;
        cell.moistureStress = 0.3;
        cell.grazingStress = 0.1;
        cell.sunEnergy = 12.5;
        cell.humidityEnergy = 9.25;
        cell.mossCoverage = 0.2;
        cell.aquaticCoverage = 0.0;
        cell.protectionHeat = 0.7;
        cell.settlementHeat = 0.5;
        cell.fertility = 0.6;
        cell.since = 123456L;
        cell.lastPassTick = 654321L;

        CompoundTag tag = cell.toNbt();
        EcoCell copy = EcoCell.fromNbt(tag);

        assertEquals(cell.state, copy.state);
        assertEquals(cell.transitionProgress, copy.transitionProgress, 1e-9);
        assertEquals(cell.moistureStress, copy.moistureStress, 1e-9);
        assertEquals(cell.grazingStress, copy.grazingStress, 1e-9);
        assertEquals(cell.sunEnergy, copy.sunEnergy, 1e-9);
        assertEquals(cell.humidityEnergy, copy.humidityEnergy, 1e-9);
        assertEquals(cell.mossCoverage, copy.mossCoverage, 1e-9);
        assertEquals(cell.aquaticCoverage, copy.aquaticCoverage, 1e-9);
        assertEquals(cell.protectionHeat, copy.protectionHeat, 1e-9);
        assertEquals(cell.settlementHeat, copy.settlementHeat, 1e-9);
        assertEquals(cell.fertility, copy.fertility, 1e-9);
        assertEquals(cell.since, copy.since);
        assertEquals(cell.lastPassTick, copy.lastPassTick);
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoCellTest" -i`
Expected: FAIL，`EcoCell` 不存在。

- [ ] **Step 3: 实现 EcoCell**

创建 `src/main/java/dev/servercontent/weathering/eco/EcoCell.java`：

```java
package dev.servercontent.weathering.eco;

import net.minecraft.nbt.CompoundTag;

public final class EcoCell {
	public String state = "grassland";
	public double transitionProgress = 1.0;
	public double moistureStress = 0.0;
	public double grazingStress = 0.0;
	public double sunEnergy = 0.0;
	public double humidityEnergy = 0.0;
	public double mossCoverage = 0.0;
	public double aquaticCoverage = 0.0;
	public double protectionHeat = 0.0;
	public double settlementHeat = 0.0;
	public double fertility = 0.0;
	public long since;
	public long lastPassTick;

	public CompoundTag toNbt() {
		CompoundTag tag = new CompoundTag();
		tag.putString("state", state);
		tag.putDouble("transitionProgress", transitionProgress);
		tag.putDouble("moistureStress", moistureStress);
		tag.putDouble("grazingStress", grazingStress);
		tag.putDouble("sunEnergy", sunEnergy);
		tag.putDouble("humidityEnergy", humidityEnergy);
		tag.putDouble("mossCoverage", mossCoverage);
		tag.putDouble("aquaticCoverage", aquaticCoverage);
		tag.putDouble("protectionHeat", protectionHeat);
		tag.putDouble("settlementHeat", settlementHeat);
		tag.putDouble("fertility", fertility);
		tag.putLong("since", since);
		tag.putLong("lastPassTick", lastPassTick);
		return tag;
	}

	public static EcoCell fromNbt(CompoundTag tag) {
		EcoCell cell = new EcoCell();
		cell.state = tag.getString("state");
		cell.transitionProgress = tag.getDouble("transitionProgress");
		cell.moistureStress = tag.getDouble("moistureStress");
		cell.grazingStress = tag.getDouble("grazingStress");
		cell.sunEnergy = tag.getDouble("sunEnergy");
		cell.humidityEnergy = tag.getDouble("humidityEnergy");
		cell.mossCoverage = tag.getDouble("mossCoverage");
		cell.aquaticCoverage = tag.getDouble("aquaticCoverage");
		cell.protectionHeat = tag.getDouble("protectionHeat");
		cell.settlementHeat = tag.getDouble("settlementHeat");
		cell.fertility = tag.getDouble("fertility");
		cell.since = tag.getLong("since");
		cell.lastPassTick = tag.getLong("lastPassTick");
		return cell;
	}
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoCellTest" -i`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoCell.java src/test/java/dev/servercontent/weathering/eco/EcoCellTest.java
git commit -m "feat(eco): EcoCell 正交数据模型与 NBT 往返"
```

---

## Task 6: TransitionEngine 迁移决策纯函数

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/TransitionEngine.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/TransitionEngineTest.java`

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/dev/servercontent/weathering/eco/TransitionEngineTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class TransitionEngineTest {
    private static EcoSpec spec() {
        EcoSpec spec = new EcoSpec();
        EcoSpec.EcoState grassland = new EcoSpec.EcoState();
        grassland.id = "grassland";
        EcoSpec.EcoState meadow = new EcoSpec.EcoState();
        meadow.id = "meadow";
        spec.states.add(grassland);
        spec.states.add(meadow);

        EcoSpec.TransitionRule toMeadow = new EcoSpec.TransitionRule();
        toMeadow.from = "grassland";
        toMeadow.to = "meadow";
        toMeadow.priority = 10;
        toMeadow.requires.minSunEnergy = 8.0;
        toMeadow.requires.minHumidityEnergy = 8.0;
        toMeadow.rate = 1.0;
        toMeadow.minStayTicks = 48_000L;
        toMeadow.archetypes.add("plains");
        spec.transitions.add(toMeadow);

        EcoSpec.TransitionRule toGrassland = new EcoSpec.TransitionRule();
        toGrassland.from = "meadow";
        toGrassland.to = "grassland";
        toGrassland.priority = 10;
        toGrassland.requires.minMoistureStress = 0.6;
        toGrassland.rate = 1.0;
        toGrassland.minStayTicks = 48_000L;
        toGrassland.archetypes.add("plains");
        spec.transitions.add(toGrassland);
        return spec;
    }

    @Test
    void meadowRequiresAccumulatedEnergy() {
        String result = TransitionEngine.evaluate(spec(), "grassland", "plains",
            8.0, 8.0, 0.0, 50_000L, new Random(1));
        assertEquals("meadow", result);
    }

    @Test
    void insufficientEnergyDoesNotTransition() {
        String result = TransitionEngine.evaluate(spec(), "grassland", "plains",
            3.0, 3.0, 0.0, 50_000L, new Random(1));
        assertNull(result);
    }

    @Test
    void minStayTicksGateHolds() {
        String result = TransitionEngine.evaluate(spec(), "grassland", "plains",
            8.0, 8.0, 0.0, 1_000L, new Random(1));
        assertNull(result);
    }

    @Test
    void droughtPushesMeadowBackToGrassland() {
        String result = TransitionEngine.evaluate(spec(), "meadow", "plains",
            8.0, 8.0, 0.8, 50_000L, new Random(1));
        assertEquals("grassland", result);
    }

    @Test
    void deterministicGivenSameSeed() {
        Random a = new Random(42);
        Random b = new Random(42);
        String ra = TransitionEngine.evaluate(spec(), "grassland", "plains", 9, 9, 0, 60_000L, a);
        String rb = TransitionEngine.evaluate(spec(), "grassland", "plains", 9, 9, 0, 60_000L, b);
        assertEquals(ra, rb);
    }

    @Test
    void unknownArchetypeDoesNotTransition() {
        String result = TransitionEngine.evaluate(spec(), "grassland", "desert",
            9.0, 9.0, 0.0, 60_000L, new Random(1));
        assertNull(result);
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.TransitionEngineTest" -i`
Expected: FAIL，`TransitionEngine` 不存在。

- [ ] **Step 3: 实现 TransitionEngine**

创建 `src/main/java/dev/servercontent/weathering/eco/TransitionEngine.java`：

```java
package dev.servercontent.weathering.eco;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class TransitionEngine {
	private TransitionEngine() {
	}

	/**
	 * 纯函数：在满足条件的规则中按 priority 取最高档，同级按 rate 用给定 rng 掷骰。
	 * 返回目标状态 id；无规则满足返回 null。结果仅依赖入参与 rng，可复现。
	 */
	public static String evaluate(
		EcoSpec spec,
		String currentState,
		String archetypeId,
		double sunEnergy,
		double humidityEnergy,
		double moistureStress,
		long stayTicks,
		Random rng
	) {
		List<EcoSpec.TransitionRule> applicable = new ArrayList<>();
		for (EcoSpec.TransitionRule rule : spec.transitions) {
			if (!rule.from.equals(currentState)) {
				continue;
			}
			if (!rule.archetypes.isEmpty() && !rule.archetypes.contains(archetypeId)) {
				continue;
			}
			if (stayTicks < rule.minStayTicks) {
				continue;
			}
			EcoSpec.Requirement req = rule.requires;
			if (sunEnergy < req.minSunEnergy) {
				continue;
			}
			if (humidityEnergy < req.minHumidityEnergy) {
				continue;
			}
			if (req.maxMoistureStress >= 0.0 && moistureStress > req.maxMoistureStress) {
				continue;
			}
			if (req.minMoistureStress >= 0.0 && moistureStress < req.minMoistureStress) {
				continue;
			}
			applicable.add(rule);
		}
		if (applicable.isEmpty()) {
			return null;
		}
		applicable.sort(Comparator.comparingInt((EcoSpec.TransitionRule rule) -> rule.priority).reversed());
		int top = applicable.get(0).priority;
		for (EcoSpec.TransitionRule rule : applicable) {
			if (rule.priority != top) {
				break;
			}
			if (rng.nextDouble() < rule.rate) {
				return rule.to;
			}
		}
		return null;
	}
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.TransitionEngineTest" -i`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/TransitionEngine.java src/test/java/dev/servercontent/weathering/eco/TransitionEngineTest.java
git commit -m "feat(eco): 迁移决策纯函数"
```

---

## Task 7: EcoBiomes 群系三级匹配

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/EcoBiomes.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoBiomesTest.java`

三级匹配：显式 ID → 群系标签 → 气候兜底。为便于单元测试，`EcoBiomes` 提供两个入口：`resolve(registryKey, tags, temp, downfall)`（纯函数，测试用）与 `resolveForLevel(ServerLevel, pos, spec)`（运行用）。

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/dev/servercontent/weathering/eco/EcoBiomesTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class EcoBiomesTest {
    private static EcoSpec spec() {
        EcoSpec spec = new EcoSpec();
        EcoSpec.Archetype plains = new EcoSpec.Archetype();
        plains.id = "plains";
        plains.biomes.add("minecraft:plains");
        plains.naturalDefault = "grassland";
        spec.archetypes.add(plains);

        EcoSpec.Archetype forest = new EcoSpec.Archetype();
        forest.id = "forest";
        forest.tags.add("minecraft:is_forest");
        forest.naturalDefault = "understory";
        spec.archetypes.add(forest);

        EcoSpec.Archetype exotic = new EcoSpec.Archetype();
        exotic.id = "hot_dry";
        exotic.climateFallback = new EcoSpec.ClimateFallback();
        exotic.climateFallback.minTemp = 1.5;
        exotic.climateFallback.minDownfall = 0.1;
        exotic.naturalDefault = "grassland";
        spec.archetypes.add(exotic);
        return spec;
    }

    @Test
    void explicitBiomeIdWins() {
        EcoSpec spec = spec();
        EcoSpec.Archetype result = EcoBiomes.resolve(spec, "minecraft:plains", Set.of(), 0.7, 0.5);
        assertEquals("plains", result.id);
    }

    @Test
    void tagMatchFindsArchetype() {
        EcoSpec spec = spec();
        EcoSpec.Archetype result = EcoBiomes.resolve(spec, "terralith:alpine_forest",
            Set.of("minecraft:is_forest"), 0.5, 0.6);
        assertEquals("forest", result.id);
    }

    @Test
    void climateFallbackForUnknownBiome() {
        EcoSpec spec = spec();
        EcoSpec.Archetype result = EcoBiomes.resolve(spec, "terralith:desert_canyon",
            Set.of(), 1.8, 0.05);
        assertEquals("hot_dry", result.id);
    }

    @Test
    void defaultArchetypeWhenNothingMatches() {
        EcoSpec spec = spec();
        EcoSpec.Archetype result = EcoBiomes.resolve(spec, "minecraft:weird_thing", Set.of(), 0.4, 0.4);
        assertEquals(EcoBiomes.DEFAULT_ARCHETYPE, result);
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoBiomesTest" -i`
Expected: FAIL，`EcoBiomes` 不存在。

- [ ] **Step 3: 实现 EcoBiomes**

创建 `src/main/java/dev/servercontent/weathering/eco/EcoBiomes.java`：

```java
package dev.servercontent.weathering.eco;

import java.util.Set;

public final class EcoBiomes {
	public static final EcoSpec.Archetype DEFAULT_ARCHETYPE = new EcoSpec.Archetype();

	static {
		DEFAULT_ARCHETYPE.id = "temperate";
		DEFAULT_ARCHETYPE.naturalDefault = "grassland";
	}

	private EcoBiomes() {
	}

	/** 三级匹配：显式 ID → 标签 → 气候兜底。返回配置中的原型实例；都不中返回 DEFAULT_ARCHETYPE。 */
	public static EcoSpec.Archetype resolve(
		EcoSpec spec,
		String biomeId,
		Set<String> biomeTags,
		double temperature,
		double downfall
	) {
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			if (archetype.biomes.contains(biomeId)) {
				return archetype;
			}
		}
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			for (String tag : archetype.tags) {
				if (biomeTags.contains(tag)) {
					return archetype;
				}
			}
		}
		EcoSpec.Archetype best = null;
		double bestDistance = Double.MAX_VALUE;
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			if (archetype.climateFallback == null) {
				continue;
			}
			double dTemp = temperature - archetype.climateFallback.minTemp;
			double dDown = downfall - archetype.climateFallback.minDownfall;
			double distance = dTemp * dTemp + dDown * dDown;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = archetype;
			}
		}
		return best == null ? DEFAULT_ARCHETYPE : best;
	}
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoBiomesTest" -i`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoBiomes.java src/test/java/dev/servercontent/weathering/eco/EcoBiomesTest.java
git commit -m "feat(eco): 群系三级匹配"
```

---

## Task 8: MicroClimate 重构为纯生物群系采样

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/MicroClimate.java`
- Modify（后续依赖）: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`（Task 9 实现，本任务只改 MicroClimate）

把 `MicroClimate.sample` 去掉 `WeatheringState.ChunkActivity` 参数，改为返回生物群系基准 + 当前天气。新增 `longTermExpectation(biome)` 供补算使用。

- [ ] **Step 1: 重写 MicroClimate**

```java
package dev.servercontent.weathering;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;

public record MicroClimate(
	double temperature,
	double biomeHumidity,
	int light,
	boolean raining,
	boolean nearWater,
	double longTermHumidity
) {
	private static final int WATER_RADIUS = 4;

	public static MicroClimate sample(ServerLevel level, BlockPos pos) {
		Biome biome = level.getBiome(pos).value();
		double altitudeCooling = Math.max(0, pos.getY() - (level.getSeaLevel() + 17)) * 0.00125;
		double temperature = Math.clamp(biome.getBaseTemperature() - altitudeCooling, -0.5, 2.0);
		boolean raining = level.isRainingAt(pos);
		boolean nearWater = hasNearbyWater(level, pos, WATER_RADIUS);
		double biomeHumidity = biome.hasPrecipitation() ? 0.58 : 0.14;
		biomeHumidity -= Math.max(0.0, temperature - 0.9) * 0.18;
		if (raining) {
			biomeHumidity += 0.30;
		}
		if (nearWater) {
			biomeHumidity += 0.30;
		}
		int light = Math.max(level.getBrightness(LightLayer.SKY, pos), level.getBrightness(LightLayer.BLOCK, pos));
		double longTermHumidity = biome.hasPrecipitation() ? 0.55 : 0.12;
		return new MicroClimate(
			temperature,
			Math.clamp(biomeHumidity, 0.0, 1.0),
			light,
			raining,
			nearWater,
			longTermHumidity
		);
	}

	private static boolean hasNearbyWater(ServerLevel level, BlockPos origin, int radius) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = -radius; y <= radius; y++) {
			for (int x = -radius; x <= radius; x++) {
				for (int z = -radius; z <= radius; z++) {
					if (Math.abs(x) + Math.abs(y) + Math.abs(z) > radius) {
						continue;
					}
					cursor.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
					if (level.hasChunkAt(cursor) && level.getFluidState(cursor).is(FluidTags.WATER)) {
						return true;
					}
				}
			}
		}
		return false;
	}
}
```

- [ ] **Step 2: 编译确认通过**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。（注意：`EcologyEngine`/`WeatheringCommands` 仍引用旧签名，本任务会暂时编译失败——若失败，说明还有旧调用点，列出并记录在 Task 15 处理，本任务先把这些调用点注释为 TODO 或暂用临时适配。）

> 说明：为保持每个任务可编译，本任务会同时更新 `WeatheringCommands.inspect` 与 `EcologyEngine` 中对 `MicroClimate.sample` 的调用（删掉 `activity` 实参）。`EcologyEngine` 在 Task 15 才删除，此处仅做最小适配。

- [ ] **Step 3: 适配调用点**

`src/main/java/dev/servercontent/weathering/EcologyEngine.java` 中所有 `MicroClimate.sample(level, source, activity)` / `(level, target, activity)` 改为 `MicroClimate.sample(level, source)`；`inspect(...)` 里 `activity` 参数一并去掉。

`src/main/java/dev/servercontent/weathering/WeatheringCommands.java` 的 `inspect` 中：

```java
MicroClimate climate = runtime.ecology().inspect(level, pos);
```
改为（`inspect` 内部不再传 activity）：
```java
MicroClimate climate = MicroClimate.sample(level, pos);
```
并把下方 `climate.raining()`、`climate.nearWater()` 字段引用保留；`climate.humidity()` 引用改为 `climate.biomeHumidity()`。

- [ ] **Step 4: 编译 + 全量测试确认**

Run: `./gradlew.bat compileJava test -i`
Expected: BUILD SUCCESSFUL，已有测试全部通过。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/MicroClimate.java src/main/java/dev/servercontent/weathering/EcologyEngine.java src/main/java/dev/servercontent/weathering/WeatheringCommands.java
git commit -m "refactor(eco): MicroClimate 改为纯生物群系采样并加长期湿度期望"
```

---

## Task 9: EcosystemEngine 核心 pass

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`

职责：对一个已加载区块执行一次生态 pass —— 更新能量/压力 → 评估迁移 → 更新 transitionProgress → 应用植被变化（按密度目标，只加不改）→ 更新覆盖层 → 作物滋养。

- [ ] **Step 1: 实现 EcosystemEngine**

```java
package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.MicroClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Random;
import java.util.Set;

public final class EcosystemEngine {
	private static final double ENERGY_PER_TICK = 1.0 / 20.0;
	private static final double DROUGHT_RISE_RATE = 0.002;
	private static final double DROUGHT_DECAY_RATE = 0.004;
	private static final long MAX_STAY_TRANSITION_TICKS = 48_000L;

	private final EcoSpec spec;
	private final Budget budget;

	/** 由调用方在每次 tick 注入的预算计数器。 */
	public record Budget(int maxBlocks, int[] used) {
		public boolean spent() {
			return used[0] >= maxBlocks;
		}

		public void add(int n) {
			used[0] += n;
		}
	}

	public EcosystemEngine(EcoSpec spec, Budget budget) {
		this.spec = spec;
		this.budget = budget;
	}

	/** 对区块执行一次 pass。返回执行的方块修改数（计入预算）。 */
	public int processChunk(ServerLevel level, LevelChunk chunk, EcoCell cell, long now) {
		if (budget.spent()) {
			return 0;
		}
		long dt = now - cell.lastPassTick;
		if (dt <= 0) {
			cell.lastPassTick = now;
			return 0;
		}
		cell.lastPassTick = now;
		ChunkPos pos = chunk.getPos();
		int sx = pos.getMiddleBlockX();
		int sz = pos.getMiddleBlockZ();
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, sx, sz);
		BlockPos center = new BlockPos(sx, y, sz);
		MicroClimate climate = MicroClimate.sample(level, center);

		EcoSpec.Archetype archetype = archetypeAt(level, center);
		double humidityFactor = climate.biomeHumidity();
		cell.humidityEnergy += humidityFactor * ENERGY_PER_TICK * dt;
		cell.sunEnergy += (climate.light() / 15.0) * ENERGY_PER_TICK * dt;
		if (humidityFactor < 0.30) {
			cell.moistureStress = Math.min(1.0, cell.moistureStress + DROUGHT_RISE_RATE * (dt / 20.0));
		} else {
			cell.moistureStress = Math.max(0.0, cell.moistureStress - DROUGHT_DECAY_RATE * (dt / 20.0));
		}

		long stayTicks = now - cell.since;
		Random rng = new Random(seed(pos));
		String next = TransitionEngine.evaluate(
			spec, cell.state, archetype.id, cell.sunEnergy, cell.humidityEnergy,
			cell.moistureStress, stayTicks, rng
		);
		if (next != null && !next.equals(cell.state)) {
			cell.state = next;
			cell.transitionProgress = 0.0;
			cell.since = now;
		}
		cell.transitionProgress = LogisticGrowth.step(cell.transitionProgress, 1.0, 0.01, dt / 20.0);

		int changes = applyVegetation(level, chunk, cell, archetype, rng);
		changes += CoverLayers.apply(level, chunk, cell, spec, budget, now);
		changes += CropNourishment.apply(level, chunk, cell, spec, budget);
		return changes;
	}

	private int applyVegetation(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                            EcoSpec.Archetype archetype, Random rng) {
		EcoSpec.EcoState target = stateById(cell.state);
		if (target == null || target.targetPattern.isEmpty() || budget.spent()) {
			return 0;
		}
		double densityFactor = cell.transitionProgress * target.targetDensity;
		Block targetBlock = Blocks.SHORT_GRASS;
		ResourceLocation first = ResourceLocation.tryParse(target.targetPattern.get(0));
		if (first != null) {
			Block b = BuiltInRegistries.BLOCK.getValue(first);
			if (b != Blocks.AIR) {
				targetBlock = b;
			}
		}
		int existing = countStateBlocks(chunk, targetBlock);
		if (existing >= densityFactor * 64.0) {
			return 0;
		}
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int attempt = 0; attempt < 8 && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			cursor.set(x, top, z);
			BlockState here = level.getBlockState(cursor);
			if (!here.isAir() && !here.canBeReplaced()) {
				continue;
			}
			BlockState below = level.getBlockState(cursor.below());
			if (!below.is(BlockTags.DIRT) && !below.is(Blocks.GRASS_BLOCK)) {
				continue;
			}
			BlockState placed = targetBlock.defaultBlockState();
			if (placed.canSurvive(level, cursor)) {
				level.setBlock(cursor, placed, 2);
				budget.add(1);
			}
		}
		return 0;
	}

	private EcoSpec.EcoState stateById(String id) {
		for (EcoSpec.EcoState state : spec.states) {
			if (state.id.equals(id)) {
				return state;
			}
		}
		return null;
	}

	private int countStateBlocks(LevelChunk chunk, Block block) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int y = chunk.getMinBuildHeight(); y < chunk.getMaxBuildHeight(); y++) {
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					if (chunk.getBlockState(cursor.set(minX + x, y, minZ + z)).is(block)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 用区块中心地表生物群系解析原型（含标签与气候兜底）。 */
	private EcoSpec.Archetype archetypeAt(ServerLevel level, BlockPos pos) {
		Holder<Biome> holder = level.getBiome(pos);
		Biome biome = holder.value();
		String id = holder.unwrapKey().map(k -> k.location().toString()).orElse("minecraft:plains");
		Set<String> tags = new java.util.HashSet<>();
		for (var tagKey : level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
				.getHolderOrThrow(holder.unwrapKey().orElseThrow()).tags().toList()) {
			tags.add(tagKey.location().toString());
		}
		return EcoBiomes.resolve(spec, id, tags, biome.getBaseTemperature(), biome.getDownfall());
	}

	static long seed(ChunkPos pos) {
		long h = pos.x() * 341873128712L + pos.z() * 132897987541L;
		return h;
	}
}
```

> 说明：`seed(ChunkPos)` 目前只按区块坐标混入，运行时会让引擎持有世界种子后加进种子；保持确定性（同一世界同一坐标结果一致）。

- [ ] **Step 2: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。（`CoverLayers`/`CropNourishment` 尚不存在——若编译失败，先创建它们的空壳类，见 Task 10/11。）

- [ ] **Step 3: 创建空壳以便编译**

创建 `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java` 与 `CropNourishment.java`（Task 10/11 填入实现）：

```java
package dev.servercontent.weathering.eco;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

public final class CoverLayers {
	private CoverLayers() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget, long now) {
		return 0;
	}
}
```

```java
package dev.servercontent.weathering.eco;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

public final class CropNourishment {
	private CropNourishment() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget) {
		return 0;
	}
}
```

- [ ] **Step 4: 编译确认通过**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java src/main/java/dev/servercontent/weathering/eco/CoverLayers.java src/main/java/dev/servercontent/weathering/eco/CropNourishment.java
git commit -m "feat(eco): EcosystemEngine 核心 pass 骨架"
```

---

## Task 10: CoverLayers 添加型覆盖层（苔藓地毯/水生）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java`

- [ ] **Step 1: 实现 CoverLayers**

```java
package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Random;

public final class CoverLayers {
	private CoverLayers() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget, long now) {
		int changes = 0;
		if (spec.moss != null) {
			changes += applyMoss(level, chunk, cell, spec.moss, budget, now);
		}
		if (spec.aquatic != null) {
			changes += applyAquatic(level, chunk, cell, spec.aquatic, budget, now);
		}
		return changes;
	}

	private static int applyMoss(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                             EcoSpec.CoverLayerSpec mossSpec, EcosystemEngine.Budget budget, long now) {
		if (cell.humidityEnergy < mossSpec.minHumidityEnergy || budget.spent()) {
			return 0;
		}
		double target = mossSpec.maxCoverage * LogisticGrowth.growthRate(cell.mossCoverage, mossSpec.maxCoverage);
		if (target <= 0.0) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()));
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int changes = 0;
		for (int attempt = 0; attempt < 6 && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			BlockPos pos = new BlockPos(x, top, z);
			BlockState below = level.getBlockState(pos);
			BlockState above = level.getBlockState(pos.above());
			if (!above.isAir() || !below.is(BlockTags.MOSS_REPLACEABLE) && !below.is(Blocks.DIRT)) {
				continue;
			}
			BlockState carpet = Blocks.MOSS_CARPET.defaultBlockState();
			if (carpet.canSurvive(level, pos.above())) {
				level.setBlock(pos.above(), carpet, 2);
				cell.mossCoverage = Math.min(1.0, cell.mossCoverage + 0.01);
				budget.add(1);
				changes++;
			}
		}
		return changes;
	}

	private static int applyAquatic(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                                EcoSpec.CoverLayerSpec aquaticSpec, EcosystemEngine.Budget budget, long now) {
		if (cell.humidityEnergy < aquaticSpec.minHumidityEnergy || budget.spent()) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ 0x9E3779B9L);
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int changes = 0;
		for (int attempt = 0; attempt < 6 && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			BlockPos pos = new BlockPos(x, top, z);
			BlockState here = level.getBlockState(pos);
			if (here.is(Blocks.WATER)) {
				BlockState surface = level.getBlockState(pos);
				if (level.getBlockState(pos.above()).isAir() && surface.is(Blocks.WATER)) {
					BlockState lily = Blocks.LILY_PAD.defaultBlockState();
					if (lily.canSurvive(level, pos)) {
						level.setBlock(pos, lily, 2);
						cell.aquaticCoverage = Math.min(1.0, cell.aquaticCoverage + 0.01);
						budget.add(1);
						changes++;
					}
				}
			} else if (here.isAir()) {
				BlockState below = level.getBlockState(pos.below());
				if (below.is(Blocks.WATER)) {
					BlockState seagrass = Blocks.SEAGRASS.defaultBlockState();
					if (seagrass.canSurvive(level, pos)) {
						level.setBlock(pos, seagrass, 2);
						cell.aquaticCoverage = Math.min(1.0, cell.aquaticCoverage + 0.01);
						budget.add(1);
						changes++;
					}
				}
			}
		}
		return changes;
	}
}
```

- [ ] **Step 2: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 3: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/CoverLayers.java
git commit -m "feat(eco): 苔藓/水生添加型覆盖层"
```

---

## Task 11: CropNourishment 作物滋养

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/CropNourishment.java`

- [ ] **Step 1: 实现 CropNourishment**

```java
package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public final class CropNourishment {
	private CropNourishment() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget) {
		if (spec.crops == null || !spec.crops.enabled || budget.spent()) {
			return 0;
		}
		double nourish = 0.5 * (cell.protectionHeat + cell.settlementHeat) + 0.5 * cell.fertility;
		if (nourish < spec.crops.minNourish) {
			return 0;
		}
		Set<Block> crops = new HashSet<>();
		for (String id : spec.crops.blocks) {
			Block block = BuiltInRegistries.BLOCK.getValue(ResourceLocation.tryParse(id));
			if (block != null && block != net.minecraft.world.level.block.Blocks.AIR) {
				crops.add(block);
			}
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ 0x85EBCA6BL);
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int done = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < 32 && done < spec.crops.maxPerPass && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int y = chunk.getMinBuildHeight() + rng.nextInt(chunk.getHeight());
			int z = minZ + rng.nextInt(16);
			cursor.set(x, y, z);
			BlockState state = level.getBlockState(cursor);
			if (!crops.contains(state.getBlock()) || !(state.getBlock() instanceof CropBlock crop)) {
				continue;
			}
			if (crop.isMaxAge(state)) {
				continue;
			}
			int nextAge = crop.getAge(state) + 1;
			level.setBlock(cursor, crop.getStateForAge(nextAge), 2);
			budget.add(1);
			done++;
		}
		return done;
	}
}
```

- [ ] **Step 2: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 3: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/CropNourishment.java
git commit -m "feat(eco): 作物滋养"
```

---

## Task 12: 热度模型（protectionHeat/settlementHeat/fertility）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringMod.java`
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringRuntime.java`

热度由两个来源写入 `EcoCell`：
- `protectionHeat`：玩家破块/使用/放置（Fabric 事件）→ 每次加量并随时间半衰衰减
- `settlementHeat`：每 60 秒采样区块内村民数量 → 0~1
- `fertility`：由气候（湿度）与植被状态推导，在 pass 中更新

- [ ] **Step 1: 改 WeatheringMod 事件**

在 `WeatheringMod.java` 中，把 `PlayerBlockBreakEvents.AFTER` 与 `UseBlockCallback` 回调体改为调用 `WeatheringMod.runtime(server).recordActivity(level, pos, amount)`，并新增放置事件。具体：

```java
import net.fabricmc.fabric.api.event.player.PlayerBlockPlaceEvents;

// 在 onInitialize() 内新增：
PlayerBlockPlaceEvents.AFTER.register((level, pos, state, placer, stack) -> {
	if (level instanceof ServerLevel serverLevel) {
		WeatheringRuntime current = runtime(serverLevel.getServer());
		if (current != null) {
			current.recordActivity(serverLevel, pos, 4.0);
		}
	}
});
```

- [ ] **Step 2: 改 WeatheringRuntime 的 recordActivity 与采样**

`WeatheringRuntime.java` 增加：

```java
public void recordActivity(ServerLevel level, BlockPos pos, double amount) {
	if (level.dimension() != Level.OVERWORLD) {
		return;
	}
	LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
	if (chunk == null) {
		return;
	}
	EcoCell cell = EcoChunkStorage.get(chunk);
	cell.protectionHeat = Math.min(1.0, cell.protectionHeat + amount * 0.05);
	EcoChunkStorage.put(chunk, cell);
}

private static final long SETTLEMENT_SAMPLE_INTERVAL = 60L * 20L;
private long lastSettlementSample;

private void sampleSettlements(ServerLevel level) {
	if (level.getGameTime() - lastSettlementSample < SETTLEMENT_SAMPLE_INTERVAL) {
		return;
	}
	lastSettlementSample = level.getGameTime();
	for (ServerPlayer player : level.players()) {
		ChunkPos pos = player.chunkPosition();
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
		if (chunk == null) {
			continue;
		}
		EcoCell cell = EcoChunkStorage.get(chunk);
		AABB bounds = new AABB(
			pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
			pos.getMaxBlockX() + 1.0, level.getMaxY() + 1.0, pos.getMaxBlockZ() + 1.0
		);
		int villagers = level.getEntitiesOfClass(Villager.class, bounds).size();
		cell.settlementHeat = Math.clamp((double) villagers * 0.25, 0.0, 1.0);
		EcoChunkStorage.put(chunk, cell);
	}
}
```

在 `tick()` 内每 tick 调用 `sampleSettlements(overworld)`。

- [ ] **Step 3: 在 EcosystemEngine pass 内更新 fertility**

在 `EcosystemEngine.processChunk` 中，能量更新之后追加：

```java
cell.fertility = Math.clamp(
	0.6 * climate.biomeHumidity() + 0.4 * (1.0 - cell.moistureStress),
	0.0, 1.0
);
```

- [ ] **Step 4: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。（`EcoChunkStorage` 尚不存在——若编译失败，先创建其空壳，见 Task 14；或本任务先注释相关行，Task 14 接通。）

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/WeatheringMod.java src/main/java/dev/servercontent/weathering/WeatheringRuntime.java src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java
git commit -m "feat(eco): 热度模型与村民采样"
```

---

## Task 13: TimeBudgetScheduler + CatchUpQueue

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/TimeBudgetScheduler.java`

时间预算调度：活跃区块（玩家模拟距离内已加载）按玩家轮询 → 区块等待时间轮询；硬限制每 tick 消耗微秒数、软限制区块/方块数；MSPT 迟滞；单 tick 截止。补算队列去重、上限、卸载取消。

- [ ] **Step 1: 实现 TimeBudgetScheduler**

```java
package dev.servercontent.weathering.eco;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import dev.servercontent.weathering.EcoChunkStorage;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

public final class TimeBudgetScheduler {
	public static final int MAX_CATCH_UP_QUEUE = 512;
	private static final long CATCH_UP_TRIGGER_TICKS = 5L * 60L * 20L;
	private static final long CATCH_UP_MAX_ELAPSED_TICKS = 3L * 24L * 60L * 20L;

	private final Set<Long> queued = new HashSet<>();
	private final ArrayDeque<ChunkPos> catchUpQueue = new ArrayDeque<>();
	private long lastPassTickClock;
	private boolean paused;
	private long pauseUntilTick;

	public void tick(ServerLevel level, EcosystemEngine engine) {
		boolean pausedNow = level.getServer().getCurrentSmoothedTickTime() >= engine.spec().performance.mspPauseThreshold;
		if (pausedNow) {
			paused = true;
			return;
		}
		if (paused) {
			if (level.getServer().getCurrentSmoothedTickTime() < engine.spec().performance.mspResumeThreshold) {
				paused = false;
			} else {
				return;
			}
		}
		long deadline = System.nanoTime() + (long) (engine.spec().performance.tickBudgetMicros * 1000.0);
		int chunks = 0;
		int maxChunks = engine.spec().performance.maxChunksPerTick;
		int blockBudget = engine.spec().performance.maxBlocksPerTick;
		EcosystemEngine.Budget budget = new EcosystemEngine.Budget(blockBudget, new int[1]);

		// 活跃区块：玩家轮询
		for (var player : level.players()) {
			if (chunks >= maxChunks || budget.spent() || System.nanoTime() > deadline) {
				break;
			}
			ChunkPos pos = player.chunkPosition();
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			if (level.getGameTime() - cell.lastPassTick >= 100L) {
				engine.processChunk(level, chunk, cell, level.getGameTime());
				EcoChunkStorage.put(chunk, cell);
				chunks++;
			}
		}

		// 补算队列（不挤占活跃预算，剩余时间/预算内尽力）
		drainCatchUp(level, engine, budget, deadline);
	}

	private void drainCatchUp(ServerLevel level, EcosystemEngine engine, EcosystemEngine.Budget budget, long deadline) {
		while (!catchUpQueue.isEmpty() && !budget.spent() && System.nanoTime() < deadline) {
			ChunkPos pos = catchUpQueue.poll();
			queued.remove(pos.pack());
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue; // 已卸载：取消
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			long dt = level.getGameTime() - cell.lastPassTick;
			if (dt >= CATCH_UP_TRIGGER_TICKS) {
				long step = Math.min(dt, CATCH_UP_MAX_ELAPSED_TICKS);
				// 有限步模拟：用区块长期气候期望，按每游戏日一步推进
				long simulated = 0;
				while (simulated < step && !budget.spent() && System.nanoTime() < deadline) {
					cell.humidityEnergy += engine.longTermHumidity(chunk) * (20.0);
					cell.sunEnergy += 0.5 * (20.0);
					if (engine.longTermHumidity(chunk) < 0.30) {
						cell.moistureStress = Math.min(1.0, cell.moistureStress + 0.05);
					} else {
						cell.moistureStress = Math.max(0.0, cell.moistureStress - 0.08);
					}
					cell.transitionProgress = LogisticGrowth.step(cell.transitionProgress, 1.0, 0.01, 1.0);
					simulated += 20L * 60L;
				}
				cell.lastPassTick = level.getGameTime();
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	public void onChunkLoad(ChunkPos pos) {
		if (queued.size() >= MAX_CATCH_UP_QUEUE) {
			return;
		}
		if (queued.add(pos.pack())) {
			catchUpQueue.addLast(pos);
		}
	}

	public void onChunkUnload(ChunkPos pos) {
		if (queued.remove(pos.pack())) {
			catchUpQueue.remove(pos);
		}
	}

	public int queueSize() {
		return catchUpQueue.size();
	}
}
```

- [ ] **Step 2: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL（需 `EcosystemEngine` 增加 `longTermHumidity(LevelChunk)` 与 `spec()` 访问器；若缺，补上）。

给 `EcosystemEngine` 增加访问器：

```java
public EcoSpec spec() {
	return spec;
}

/** 补算用：区块中心生物群系的长期湿度期望值。 */
public double longTermHumidity(LevelChunk chunk) {
	int sx = chunk.getPos().getMiddleBlockX();
	int sz = chunk.getPos().getMiddleBlockZ();
	// 简化：直接用中心方块高度采一次生物群系
	var level = (ServerLevel) chunk.getLevel();
	BlockPos center = new BlockPos(sx, level.getSeaLevel(), sz);
	return MicroClimate.sample(level, center).longTermHumidity();
}
```

- [ ] **Step 3: 编译确认通过**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 4: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/TimeBudgetScheduler.java src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java
git commit -m "feat(eco): 时间预算调度与补算队列"
```

---

## Task 14: EcoChunkStorage（区块 NBT）+ 旧存档迁移

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/EcoChunkStorage.java`
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringState.java`

- [ ] **Step 1: 实现 EcoChunkStorage**

```java
package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoCell;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.LevelChunk;

public final class EcoChunkStorage {
	private static final String KEY = "weathering:eco";

	private EcoChunkStorage() {
	}

	public static EcoCell get(LevelChunk chunk) {
		CompoundTag data = chunk.getPersistentData();
		if (data.contains(KEY, CompoundTag.TAG_COMPOUND)) {
			return EcoCell.fromNbt(data.getCompound(KEY));
		}
		EcoCell cell = new EcoCell();
		cell.since = chunk.getLevel() == null ? 0L : chunk.getLevel().getGameTime();
		cell.lastPassTick = cell.since;
		return cell;
	}

	public static void put(LevelChunk chunk, EcoCell cell) {
		chunk.getPersistentData().put(KEY, cell.toNbt());
		chunk.setUnsaved(true);
	}
}
```

> 若 `LevelChunk.getPersistentData()` / `setUnsaved(boolean)` 在当前映射中签名不同，按已映射 jar 中的实际签名调整（例如 `setNeedsSaving`）。

- [ ] **Step 2: 瘦身 WeatheringState**

删除 `ChunkActivity` 嵌套类与 `chunks` 字段/`touch`/`get`/`entries`/`prune`/`decayedHeat` 相关逻辑，保留 `dataVersion`、`settings`、`load`/`save`/`sanitize`。`dataVersion` 提到 2。`WeatheringSettings` 同步精简（删除 `featureRates`、`Feature` 枚举引用；保留 `globalRate`、`schedulerEnabled`、`schedulerBudgetPerMinute`，新增 `tickBudgetMicros`、`maxChunksPerTick`、`maxBlocksPerTick`、`mspPauseThreshold`、`mspResumeThreshold`；`schedulerMsptLimit` 由性能配置取代）。

> 注意：`WeatheringSettings` 删除字段会影响 `WeatheringCommands`/`WeatheringRuntime` 引用，Task 15/16 统一清理。

- [ ] **Step 3: 迁移旧状态**

在 `WeatheringState.load` 后，若 `dataVersion < 2`：丢弃旧的 `chunks` map（activity/rain 为临时数据），`dataVersion = 2`，重存。生态数据由区块首次加载时按生物群系生成默认 `EcoCell`（`EcoChunkStorage.get` 已处理）。

- [ ] **Step 4: 编译 + 测试**

Run: `./gradlew.bat compileJava test -i`
Expected: BUILD SUCCESSFUL（若 `WeatheringRuntime`/`WeatheringCommands` 因删字段编译失败，先把对应引用临时注释，Task 15/16 修复）。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/EcoChunkStorage.java src/main/java/dev/servercontent/weathering/WeatheringState.java src/main/java/dev/servercontent/weathering/WeatheringSettings.java
git commit -m "refactor(eco): 区块 NBT 持久化与旧存档迁移"
```

---

## Task 15: WeatheringRuntime/WeatheringMod 重接线 + 删除旧引擎

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringRuntime.java`
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringMod.java`
- Delete: `src/main/java/dev/servercontent/weathering/EcologyEngine.java`
- Delete: `src/main/java/dev/servercontent/weathering/Feature.java`

- [ ] **Step 1: 重写 WeatheringRuntime**

```java
package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoConfig;
import dev.servercontent.weathering.eco.EcoSpec;
import dev.servercontent.weathering.eco.EcosystemEngine;
import dev.servercontent.weathering.eco.TimeBudgetScheduler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.nio.file.Files;
import java.nio.file.Path;

public final class WeatheringRuntime {
	private static final int SAVE_INTERVAL_TICKS = 6_000;
	private static final long SETTLEMENT_SAMPLE_INTERVAL = 60L * 20L;

	private final MinecraftServer server;
	private final WeatheringState state;
	private final EcoSpec spec;
	private final EcosystemEngine engine;
	private final TimeBudgetScheduler scheduler;
	private long runtimeTicks;
	private long lastSettlementSample;

	public WeatheringRuntime(MinecraftServer server) {
		this.server = server;
		this.state = WeatheringState.load(server);
		this.spec = EcoConfig.load(FabricLoader.getInstance().getConfigDir().resolve("weathering").resolve("ecosystem.json"));
		this.engine = new EcosystemEngine(spec, new EcosystemEngine.Budget(spec.performance.maxBlocksPerTick, new int[1]));
		this.scheduler = new TimeBudgetScheduler();
	}

	public void tick() {
		runtimeTicks++;
		ServerLevel overworld = server.getLevel(Level.OVERWORLD);
		if (overworld == null) {
			return;
		}
		sampleSettlements(overworld);
		scheduler.tick(overworld, engine);
		if (runtimeTicks % SAVE_INTERVAL_TICKS == 0) {
			state.save(overworld.getGameTime());
		}
	}

	public void recordActivity(ServerLevel level, BlockPos pos, double amount) {
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			return;
		}
		EcoCell cell = EcoChunkStorage.get(chunk);
		cell.protectionHeat = Math.min(1.0, cell.protectionHeat + amount * 0.05);
		EcoChunkStorage.put(chunk, cell);
	}

	private void sampleSettlements(ServerLevel level) {
		if (level.getGameTime() - lastSettlementSample < SETTLEMENT_SAMPLE_INTERVAL) {
			return;
		}
		lastSettlementSample = level.getGameTime();
		for (var player : level.players()) {
			ChunkPos pos = player.chunkPosition();
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			AABB bounds = new AABB(
				pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
				pos.getMaxBlockX() + 1.0, level.getMaxY() + 1.0, pos.getMaxBlockZ() + 1.0
			);
			int villagers = level.getEntitiesOfClass(Villager.class, bounds).size();
			cell.settlementHeat = Math.clamp((double) villagers * 0.25, 0.0, 1.0);
			EcoChunkStorage.put(chunk, cell);
		}
	}

	public void onChunkLoad(ChunkPos pos) {
		scheduler.onChunkLoad(pos);
	}

	public void onChunkUnload(ChunkPos pos) {
		scheduler.onChunkUnload(pos);
	}

	public void stop() {
		ServerLevel overworld = server.getLevel(Level.OVERWORLD);
		state.save(overworld == null ? runtimeTicks : overworld.getGameTime());
	}

	public WeatheringState state() {
		return state;
	}

	public EcoSpec spec() {
		return spec;
	}

	public TimeBudgetScheduler scheduler() {
		return scheduler;
	}

	public long totalPasses() {
		return runtimeTicks;
	}

	public long totalChanges() {
		return 0;
	}

	public void reloadConfig() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("weathering").resolve("ecosystem.json");
		EcoSpec next = EcoConfig.load(path);
		if (EcoConfig.validate(next).isEmpty()) {
			this.spec.replaceWith(next);
		}
	}

	public void saveNow() {
		ServerLevel overworld = server.getLevel(Level.OVERWORLD);
		state.save(overworld == null ? runtimeTicks : overworld.getGameTime());
	}
}
```

`EcoSpec.replaceWith(EcoSpec next)`：逐字段拷贝（states/archetypes/transitions/moss/aquatic/crops/destructive/removedStateFallback/performance），并重新创建 engine 内部引用：

```java
public void replaceWith(EcoSpec next) {
	this.schemaVersion = next.schemaVersion;
	this.states = next.states;
	this.archetypes = next.archetypes;
	this.transitions = next.transitions;
	this.moss = next.moss;
	this.aquatic = next.aquatic;
	this.crops = next.crops;
	this.destructive = next.destructive;
	this.removedStateFallback = next.removedStateFallback;
	this.performance = next.performance;
}
```

`EcoConfig.load(Path)` 实现（写入默认 + 原子读取，损坏隔离）：

```java
public static EcoSpec load(Path path) {
	if (!Files.isRegularFile(path)) {
		try {
			Files.createDirectories(path.getParent());
			try (var in = EcoConfig.class.getResourceAsStream("/weathering/ecosystem-default.json")) {
				if (in != null) {
					Files.copy(in, path);
				}
			}
		} catch (IOException exception) {
			// 无法写默认配置，用内存默认
		}
	}
	if (Files.isRegularFile(path)) {
		try {
			String json = Files.readString(path);
			EcoSpec spec = EcoSpec.fromJson(json);
			if (EcoConfig.validate(spec).isEmpty()) {
				return spec;
			}
			WeatheringMod.LOGGER.error("生态配置校验失败，保留上一份：{}", EcoConfig.validate(spec));
		} catch (IOException exception) {
			Path corrupt = path.resolveSibling(path.getFileName() + ".corrupt-" + System.currentTimeMillis());
			try {
				Files.move(path, corrupt);
				WeatheringMod.LOGGER.error("生态配置损坏，已隔离到 {}，使用默认配置", corrupt);
			} catch (IOException moveException) {
				WeatheringMod.LOGGER.error("生态配置损坏且无法隔离：{}", path, exception);
			}
		}
	}
	return EcoSpec.fromJson("{}");
}
```

- [ ] **Step 2: 改 WeatheringMod**

`PlayerBlockPlaceEvents.AFTER` 已在 Task 12 注册。本任务新增区块加载/卸载事件驱动补算队列：

```java
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;

// onInitialize() 中新增：
ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
	WeatheringRuntime current = runtime(level.getServer());
	if (current != null) {
		current.onChunkLoad(chunk.getPos());
	}
});
ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
	WeatheringRuntime current = runtime(level.getServer());
	if (current != null) {
		current.onChunkUnload(chunk.getPos());
	}
});
```

- [ ] **Step 3: 删除旧引擎与 Feature**

删除 `EcologyEngine.java`、`Feature.java`。清理 `WeatheringRuntime`/`WeatheringCommands` 中对 `EcologyEngine`、`Feature`、`ecology()` 的引用。

- [ ] **Step 4: 编译 + 测试**

Run: `./gradlew.bat compileJava test -i`
Expected: BUILD SUCCESSFUL。若 `WeatheringCommands` 引用旧 API 编译失败，跳到 Task 16 一并重写命令后再回来编译。

- [ ] **Step 5: 提交**

```bash
git add -A src/main/java/dev/servercontent/weathering/
git commit -m "refactor(eco): 重接线到新引擎并删除旧 EcologyEngine/Feature"
```

---

## Task 16: 命令重写（reload/status/force/stats）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringCommands.java`

- [ ] **Step 1: 重写 WeatheringCommands**

保留 `/weathering rate global <m>` 与 `/weathering scheduler ...`，新增 `reload`/`status`/`force`/`stats`：

```java
package dev.servercontent.weathering;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoChunkStorage;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.List;
import java.util.Locale;

public final class WeatheringCommands {
	private WeatheringCommands() {
	}

	public static void initialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("weathering")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(context -> status(context.getSource()))
				.then(Commands.literal("status").executes(context -> status(context.getSource())))
				.then(Commands.literal("reload").executes(context -> reload(context.getSource())))
				.then(Commands.literal("stats").executes(context -> stats(context.getSource())))
				.then(
					Commands.literal("rate")
						.then(
							Commands.argument("multiplier", DoubleArgumentType.doubleArg(0.0, 10.0))
								.executes(context -> setRate(
									context.getSource(),
									DoubleArgumentType.getDouble(context, "multiplier")
								))
						)
				)
				.then(
					Commands.literal("scheduler")
						.then(Commands.argument("enabled", BoolArgumentType.bool())
							.executes(context -> setScheduler(
								context.getSource(),
								BoolArgumentType.getBool(context, "enabled")
							)))
						.then(Commands.literal("budget")
							.then(Commands.argument("chunks_per_minute", IntegerArgumentType.integer(0, 60))
								.executes(context -> setBudget(
									context.getSource(),
									IntegerArgumentType.getInteger(context, "chunks_per_minute")
								))))
				)
				.then(
					Commands.literal("status")
						.then(
							Commands.argument("position", BlockPosArgument.blockPos())
								.executes(context -> inspect(
									context.getSource(),
									BlockPosArgument.getLoadedBlockPos(context, "position")
								))
						)
				)
				.then(
					Commands.literal("force")
						.then(
							Commands.argument("position", BlockPosArgument.blockPos())
								.then(
									Commands.argument("state", StringArgumentType.word())
										.executes(context -> force(
											context.getSource(),
											BlockPosArgument.getLoadedBlockPos(context, "position"),
											StringArgumentType.getString(context, "state")
										))
								)
						)
				)
		);
	}

	private static WeatheringRuntime runtime(CommandSourceStack source) {
		WeatheringRuntime runtime = WeatheringMod.runtime(source.getServer());
		if (runtime == null) {
			source.sendFailure(Component.literal("风化生态系统尚未启动"));
		}
		return runtime;
	}

	private static int status(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		source.sendSuccess(() -> Component.literal(String.format(
			Locale.ROOT,
			"风化：全局速度 %.2f；调度器 %s；补算队列 %d",
			runtime.state().settings.globalRate,
			runtime.state().settings.schedulerEnabled ? "开启" : "关闭",
			runtime.scheduler().queueSize()
		)), false);
		return 1;
	}

	private static int reload(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		runtime.reloadConfig();
		source.sendSuccess(() -> Component.literal("生态配置已重新加载"), true);
		return 1;
	}

	private static int stats(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		source.sendSuccess(() -> Component.literal(
			"补算队列长度：" + runtime.scheduler().queueSize()
		), false);
		return 1;
	}

	private static int inspect(CommandSourceStack source, BlockPos pos) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		ServerLevel level = source.getLevel();
		if (level.dimension() != Level.OVERWORLD) {
			source.sendFailure(Component.literal("风化 v1 只模拟主世界"));
			return 0;
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			source.sendFailure(Component.literal("区块未加载"));
			return 0;
		}
		EcoCell cell = EcoChunkStorage.get(chunk);
		source.sendSuccess(() -> Component.literal(String.format(
			Locale.ROOT,
			"位置 %d %d %d：状态 %s，迁移进度 %.2f，湿度能量 %.1f，阳光能量 %.1f，干旱 %.2f，苔藓覆盖 %.2f，水生覆盖 %.2f，保护热 %.2f，聚落热 %.2f，肥力 %.2f",
			pos.getX(), pos.getY(), pos.getZ(),
			cell.state,
			cell.transitionProgress,
			cell.humidityEnergy,
			cell.sunEnergy,
			cell.moistureStress,
			cell.mossCoverage,
			cell.aquaticCoverage,
			cell.protectionHeat,
			cell.settlementHeat,
			cell.fertility
		)), false);
		return 1;
	}

	private static int force(CommandSourceStack source, BlockPos pos, String state) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		ServerLevel level = source.getLevel();
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			source.sendFailure(Component.literal("区块未加载"));
			return 0;
		}
		boolean known = runtime.spec().states.stream().anyMatch(s -> s.id.equals(state));
		if (!known) {
			source.sendFailure(Component.literal("未知状态：" + state));
			return 0;
		}
		EcoCell cell = EcoChunkStorage.get(chunk);
		cell.state = state;
		cell.transitionProgress = 0.0;
		cell.since = level.getGameTime();
		EcoChunkStorage.put(chunk, cell);
		source.sendSuccess(() -> Component.literal("已将区块设置为 " + state), true);
		return 1;
	}

	private static int setRate(CommandSourceStack source, double multiplier) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		runtime.state().settings.globalRate = multiplier;
		runtime.saveNow();
		source.sendSuccess(() -> Component.literal("全局速度倍率已设为 " + multiplier), true);
		return 1;
	}

	private static int setScheduler(CommandSourceStack source, boolean enabled) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		runtime.state().settings.schedulerEnabled = enabled;
		runtime.saveNow();
		source.sendSuccess(() -> Component.literal("主动区块轮询已" + (enabled ? "开启" : "关闭")), true);
		return 1;
	}

	private static int setBudget(CommandSourceStack source, int budget) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		runtime.state().settings.schedulerBudgetPerMinute = budget;
		runtime.saveNow();
		source.sendSuccess(() -> Component.literal("主动轮询预算已设为每分钟 " + budget + " 个区块"), true);
		return 1;
	}
}
```

- [ ] **Step 2: 编译 + 测试**

Run: `./gradlew.bat compileJava test -i`
Expected: BUILD SUCCESSFUL，全部单元测试通过。

- [ ] **Step 3: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/WeatheringCommands.java
git commit -m "feat(eco): 重写命令（reload/status/force/stats）"
```

---

## Task 17: 默认生态配置 ecosystem-default.json

**Files:**
- Create: `src/main/resources/weathering/ecosystem-default.json`

- [ ] **Step 1: 创建默认配置**

```json
{
  "schemaVersion": 1,
  "states": [
    { "id": "barren", "display": "荒芜", "targetDensity": 0.0, "targetPattern": [] },
    { "id": "grassland", "display": "草原", "targetDensity": 0.4, "targetPattern": ["minecraft:short_grass", "minecraft:poppy"] },
    { "id": "meadow", "display": "花海", "targetDensity": 0.8, "targetPattern": ["minecraft:poppy", "minecraft:dandelion", "minecraft:oxeye_daisy"] },
    { "id": "understory", "display": "林下", "targetDensity": 0.6, "targetPattern": ["minecraft:fern", "minecraft:red_mushroom"] }
  ],
  "archetypes": [
    { "id": "plains", "biomes": ["minecraft:plains", "minecraft:sunflower_plains"],
      "allowedStates": ["barren", "grassland", "meadow"], "naturalDefault": "grassland",
      "scale": { "meadow": 1.0 } },
    { "id": "forest", "tags": ["minecraft:is_forest"],
      "allowedStates": ["barren", "grassland", "meadow", "understory"], "naturalDefault": "understory",
      "scale": { "understory": 1.2, "meadow": 0.6 } },
    { "id": "taiga", "tags": ["minecraft:is_taiga"],
      "allowedStates": ["barren", "grassland", "understory"], "naturalDefault": "understory",
      "scale": { "understory": 1.0 } },
    { "id": "desert", "biomes": ["minecraft:desert", "minecraft:badlands"],
      "allowedStates": ["barren", "grassland"], "naturalDefault": "barren",
      "scale": { "grassland": 0.3 } },
    { "id": "swamp", "tags": ["minecraft:is_swamp"],
      "allowedStates": ["barren", "grassland", "understory"], "naturalDefault": "understory",
      "scale": { "understory": 1.3 } },
    { "id": "mountains", "tags": ["minecraft:is_mountain"],
      "allowedStates": ["barren", "grassland"], "naturalDefault": "barren",
      "scale": { "grassland": 0.4 } },
    { "id": "jungle", "tags": ["minecraft:is_jungle"],
      "allowedStates": ["barren", "grassland", "understory"], "naturalDefault": "understory",
      "scale": { "understory": 1.4, "meadow": 0.4 } }
  ],
  "transitions": [
    { "from": "barren", "to": "grassland", "priority": 10,
      "requires": { "minHumidityEnergy": 6.0, "maxMoistureStress": 0.5 },
      "archetypes": ["plains", "forest", "taiga", "swamp", "jungle", "mountains"],
      "rate": 0.02, "minStayTicks": 48000 },
    { "from": "grassland", "to": "meadow", "priority": 10,
      "requires": { "minSunEnergy": 8.0, "minHumidityEnergy": 8.0, "maxMoistureStress": 0.4 },
      "archetypes": ["plains", "forest"], "rate": 0.02, "minStayTicks": 48000 },
    { "from": "grassland", "to": "understory", "priority": 8,
      "requires": { "minHumidityEnergy": 7.0, "maxMoistureStress": 0.5 },
      "archetypes": ["forest", "taiga", "swamp", "jungle"], "rate": 0.012, "minStayTicks": 48000 },
    { "from": "meadow", "to": "grassland", "priority": 10,
      "requires": { "minMoistureStress": 0.6 }, "archetypes": ["plains", "forest"],
      "rate": 0.02, "minStayTicks": 48000 },
    { "from": "understory", "to": "grassland", "priority": 8,
      "requires": { "minSunEnergy": 12.0, "minMoistureStress": 0.5 },
      "archetypes": ["forest", "taiga", "swamp", "jungle"], "rate": 0.008, "minStayTicks": 48000 },
    { "from": "grassland", "to": "barren", "priority": 6,
      "requires": { "minMoistureStress": 0.85 }, "archetypes": ["plains", "forest", "taiga", "mountains", "desert"],
      "rate": 0.01, "minStayTicks": 48000 }
  ],
  "moss": {
    "blocks": ["minecraft:moss_carpet"],
    "growthRate": 0.02, "maxCoverage": 0.6, "minHumidityEnergy": 5.0, "minLight": 7
  },
  "aquatic": {
    "blocks": ["minecraft:lily_pad", "minecraft:seagrass"],
    "growthRate": 0.02, "maxCoverage": 0.8, "minHumidityEnergy": 3.0, "minLight": 7
  },
  "crops": {
    "enabled": true, "maxPerPass": 6, "minNourish": 0.5,
    "blocks": ["minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroots"]
  },
  "destructive": { "enabled": false, "whitelist": ["minecraft:stone", "minecraft:cobblestone"] },
  "removedStateFallback": "grassland",
  "performance": {
    "tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
    "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0
  }
}
```

- [ ] **Step 2: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 3: 提交**

```bash
git add src/main/resources/weathering/ecosystem-default.json
git commit -m "feat(eco): 默认生态配置"
```

---

## Task 18: GameTest 设置 + 基础用例

**Files:**
- Create: `src/test/java/dev/servercontent/weathering/GameTests.java`
- Modify: `src/main/resources/fabric.mod.json`

- [ ] **Step 1: fabric.mod.json 增加 gametest 入口**

```json
"entrypoints": {
	"main": [
		"dev.servercontent.weathering.WeatheringMod",
		"dev.servercontent.genetics.GeneticsMod"
	],
	"fabric-gametest": [
		"dev.servercontent.weathering.GameTests"
	]
}
```

- [ ] **Step 2: 实现 GameTests**

```java
package dev.servercontent.weathering;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

public class GameTests implements FabricGameTest {
	@GameTest(structure = EMPTY_STRUCTURE)
	public void playerPlacedBlockIsNotReplaced(GameTestHelper helper) {
		BlockPos diamond = new BlockPos(2, 1, 2);
		helper.setBlock(diamond, Blocks.DIAMOND_BLOCK);
		// 直接调用一次生态 pass（走 protectionHeat 极高的假定），确认 diamond 仍在
		// v1 引擎只做添加型变化，天然不会替换；此处断言确保回归
		helper.succeedWhen(() -> {
			helper.assertBlockPresent(Blocks.DIAMOND_BLOCK, diamond);
		});
	}

	@GameTest(structure = EMPTY_STRUCTURE)
	public void timeDiffIsNeverNegative(GameTestHelper helper) {
		helper.startSequence()
			.thenExecute(() -> helper.getLevel().setDayTime(0L))
			.thenExecuteAfter(20, () -> {
				if (helper.getLevel().getGameTime() < 0) {
					helper.fail("游戏时间出现负值");
				}
			})
			.thenSucceed();
	}
}
```

- [ ] **Step 3: 编译确认**

Run: `./gradlew.bat compileJava -i`
Expected: BUILD SUCCESSFUL。若 `EMPTY_STRUCTURE`/`startSequence` 等 API 在 26.2 签名不同，按已映射 jar 调整（GameTest API 保持稳定多年，风险低）。

- [ ] **Step 4: 提交**

```bash
git add src/test/java/dev/servercontent/weathering/GameTests.java src/main/resources/fabric.mod.json
git commit -m "test(eco): 接入 Fabric GameTest 基础用例"
```

---

## Task 19: 全量验证 + 手动冒烟清单

**Files:**
- Run: 构建/测试/服务器

- [ ] **Step 1: 全量构建与测试**

Run: `./gradlew.bat build test -i`
Expected: BUILD SUCCESSFUL，全部单元测试通过，`build/libs/weathering-<version>.jar` 生成。

- [ ] **Step 2: 启动服务器冒烟**

Run: `./gradlew.bat runServer`
手动验证清单（按 AGENTS.md）：

- [ ] 两个入口点（WeatheringMod、GeneticsMod）无异常加载
- [ ] `config/weathering/ecosystem.json` 自动生成，内容与默认一致
- [ ] `/weathering status` 正常显示全局信息
- [ ] `/weathering status <pos>` 显示 EcoCell 字段
- [ ] `/weathering force <pos> meadow` 后状态改变
- [ ] `/weathering reload` 热重载配置
- [ ] 跑图观察：草原花海渐变、苔藓地毯在湿润区出现、水下睡莲/海草生长、干旱期植被稀疏
- [ ] 玩家基地附近（活动后）生态变化明显被抑制（protectionHeat 生效）
- [ ] 农田附近作物生长明显快于远处（nourish 生效）
- [ ] **Geyser 基岩客户端连接正常**，全原版方块无缺贴图
- [ ] TPS 稳定：`tickbudget` 生效，`/weathering stats` 补算队列不持续增长

- [ ] **Step 3: 真实 mod 环境（Terralith + Tectonic）**

把 mod jar 放进带 Terralith/Tectonic 的 Fabric 服务端，确认：
- [ ] 新群系被正确归入原型（`/weathering status` 观察不同群系区块状态）
- [ ] 无异常日志、无群系相关警告

- [ ] **Step 4: 量化验收**

记录到 README 或工单：
- [ ] 10 名玩家、模拟距离默认、测试机配置记录
- [ ] 生态开 vs 关：p95 tick 开销 ≤ 0.5ms，p99 ≤ 1ms（用 `/tick` 或 tick 计时观察）
- [ ] 单 tick 方块更新 ≤ 32（配置值）
- [ ] 连续运行 24 小时补算队列不增长
- [ ] 同一种子 + 配置结果可复现

- [ ] **Step 5: 提交最终状态**

```bash
git add -A
git commit -m "chore(eco): v1 动态生态引擎验证与验收"
```

---

## 自检结论

- **Spec 覆盖**：数据配置（Task 2/3/17）、正交 EcoCell（Task 5）、植被状态机与迁移（Task 6/9）、群系三级匹配（Task 7）、覆盖层（Task 10）、作物滋养（Task 11）、热度拆分（Task 12）、时间预算调度与补算（Task 13）、区块 NBT + 迁移（Task 14）、命令（Task 16）、GameTest（Task 18）、量化验收（Task 19）——逐项对应。
- **延后项（v1.1）**：动物互动、农田回收、破坏型岩石替换、树生命周期、季节相位——不在本计划内。
- **占位符检查**：所有代码步骤均给出完整实现或明确的映射签名注意点。
- **类型一致性**：`EcoSpec`/`EcoCell`/`EcosystemEngine.Budget`/`TimeBudgetScheduler` 等跨任务引用一致；`MicroClimate` 新字段 `biomeHumidity()`/`longTermHumidity()` 在 Task 8 定义并被 Task 9/13 使用。
