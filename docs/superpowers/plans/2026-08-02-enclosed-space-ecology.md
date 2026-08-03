# 统一封闭空间生态（EnclosedSpace）实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把温室（`greenhousePattern`）与洞穴（`CaveLifecycle`）统一成一个 `EnclosedSpace` pass——密闭检测（洪泛）+ 环境（光/湿度）→ 生长图案匹配 → 地板/洞顶/洞壁放置 + 苔藓块演化。

**Architecture:** 新增 `EnclosedSpaceSpec`（EcoSpec 内嵌套类）配置化图案规则；新 `EnclosedSpace` pass 取代 `growGreenhouses` 与 `CaveLifecycle`。每 pass 随机列自顶向下找「空气+下方实心+密闭」的 spot，采样光与湿度，匹配第一条命中的图案（亮干→草原 / 亮湿→花海 / 暗湿→洞穴 / 暗干→不长），按图案放地板植物、洞顶垂藤、洞壁地衣；苔藓块演化沿用湿度驱动 + protectionHeat 抑制。表面 `applyVegetation` 的密闭豁免移除——密闭空间统一交给 `EnclosedSpace`。`plantCategory` 的 `cave` 类别与 `isSurfaceCategory` 保留不动。

**Tech Stack:** Fabric（Minecraft 26.2 / Yarn）、Java 26、Gson（`EcoSpec` DTO）、JUnit 5（纯函数测试）、Gradle（`.\gradlew.bat`，需显式 `JAVA_HOME`）。

**前置**：`eco-v1.2`（温室 + 洞穴 + 苔藓演化）已合并；设计文档 `docs/superpowers/specs/2026-08-02-enclosed-space-ecology-design.md` 已审阅。

---

## 关键语义约定（所有任务共享）

- **光照** `light` = `max(skyBrightness, blockBrightness)`，0–15。
- **密闭** = `Reachability.isReachable` 返回 false（洪泛到不了露天）。
- **PatternSpec 阈值**：`minLight`/`minHumidity` 为**含**下界；`maxLight`/`maxHumidity` 为**不含**上界（`light < maxLight`、`humidity < maxHumidity`）。默认配置里 `dark_wet` 的 `"maxLight": 7` 即 `light < 7`，与设计的 `light < minLight` 分界一致。
- **湿度** `humidity` = `clamp(MicroClimate.sample(...).biomeHumidity() + humidityBonus, 0, 1)`。`biomeHumidity` 已含微气候湿度 + 水表面积加成（`MicroClimate.sample` 现有逻辑）。
- **苔藓演化门槛**：本 pass 找到至少一个密闭地板才运行（旧 CaveLifecycle 以「存在洞穴地板」为门槛的等价物）。
- 构建命令一律用 CLAUDE.md 约定（PowerShell）：
  ```powershell
  $env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
  .\gradlew.bat test --tests "dev.servercontent.weathering.eco.EnclosedSpaceTest"
  .\gradlew.bat compileJava
  .\gradlew.bat test
  ```

---

## 文件结构

- **新增** `src/main/java/dev/servercontent/weathering/eco/EnclosedSpace.java` — 统一 pass（纯函数 + 放置辅助 + 苔藓演化）。
- **修改** `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java` — 加 `EnclosedSpaceSpec`（含 `PatternSpec`、`MossEvolutionSpec`）；Task 9 移除旧 `CaveSpec`/`MossEvolutionSpec`/`ReachabilitySpec.greenhouse*`。
- **修改** `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java` — 加 `enclosedSpace` 校验；Task 9 移除旧校验。
- **修改** `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java` — Task 4 接线 `EnclosedSpace`、删 `growGreenhouses` 等、简化 `reachabilityBlocked`。
- **修改** `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java` — 苔藓密闭门控改用 `enclosedSpace`。
- **修改** `src/main/java/dev/servercontent/weathering/eco/Reachability.java` — `isGreenhouseSpot` → `isEnclosedBright`。
- **修改** `src/main/java/dev/servercontent/weathering/WeatheringCommands.java` — 调试输出改用 `enclosedSpace`。
- **删除** `src/main/java/dev/servercontent/weathering/eco/CaveLifecycle.java`（并入 EnclosedSpace）。
- **删除** 测试 `CaveLifecycleTest.java`、`GreenhouseTargetsTest.java`（断言并入 `EnclosedSpaceTest`）。
- **新增** `src/test/java/dev/servercontent/weathering/eco/EnclosedSpaceTest.java` — 纯函数测试。
- **修改** 测试 `EcoSpecTest.java`、`EcoConfigTest.java`、`ReachabilityTest.java`。
- **修改** `src/main/resources/weathering/ecosystem-default.json` + `run/config/weathering/ecosystem.json`。
- **修改** `CLAUDE.md`（架构段落同步 EnclosedSpace）。

---

### Task 1: EcoSpec 加 EnclosedSpaceSpec（保留旧字段，纯增量）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`

- [ ] **Step 1: 写失败测试**

在 `EcoSpecTest.java` 追加：

```java
@Test
void parsesEnclosedSpaceConfig() {
    String json = """
        {"schemaVersion": 1,
         "states": [{"id": "grassland", "display": "草原"}],
         "removedStateFallback": "grassland",
         "enclosedSpace": {
           "enabled": true, "minLight": 7, "maxPerChunk": 16, "humidityBonus": 0.2,
           "patterns": [
             {"id": "bright_dry", "minLight": 7, "maxHumidity": 0.5,
              "floor": ["grass", "flower", "fern"]},
             {"id": "dark_wet", "maxLight": 7, "minHumidity": 0.5,
              "floor": ["minecraft:red_mushroom", "minecraft:moss_block"],
              "ceiling": ["minecraft:cave_vines"],
              "wall": ["minecraft:glow_lichen"]}
           ],
           "mossEvolution": {"enabled": true, "erosionHumidity": 0.5,
                             "degradeHumidity": 0.3, "erosionRate": 0.02, "maxPerPass": 4}
         }}
        """;
    EcoSpec spec = EcoSpec.fromJson(json);
    assertNotNull(spec.enclosedSpace);
    assertTrue(spec.enclosedSpace.enabled);
    assertEquals(7, spec.enclosedSpace.minLight);
    assertEquals(16, spec.enclosedSpace.maxPerChunk);
    assertEquals(0.2, spec.enclosedSpace.humidityBonus, 1e-9);
    assertEquals(2, spec.enclosedSpace.patterns.size());
    assertEquals("bright_dry", spec.enclosedSpace.patterns.get(0).id);
    assertEquals(7, spec.enclosedSpace.patterns.get(0).minLight);
    assertEquals(0.5, spec.enclosedSpace.patterns.get(0).maxHumidity, 1e-9);
    assertEquals(3, spec.enclosedSpace.patterns.get(0).floor.size());
    assertEquals(7, spec.enclosedSpace.patterns.get(1).maxLight);
    assertEquals(0.5, spec.enclosedSpace.patterns.get(1).minHumidity, 1e-9);
    assertEquals("minecraft:cave_vines", spec.enclosedSpace.patterns.get(1).ceiling.get(0));
    assertEquals("minecraft:glow_lichen", spec.enclosedSpace.patterns.get(1).wall.get(0));
    assertEquals(0.5, spec.enclosedSpace.mossEvolution.erosionHumidity, 1e-9);
    assertEquals(0.02, spec.enclosedSpace.mossEvolution.erosionRate, 1e-9);
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest"`
Expected: FAIL — `spec.enclosedSpace` 为 null（字段未定义，Gson 忽略未知键）。

- [ ] **Step 3: 实现 EnclosedSpaceSpec**

在 `EcoSpec.java` 顶部字段区加：

```java
public CaveSpec cave;
public MossEvolutionSpec mossEvolution;
public EnclosedSpaceSpec enclosedSpace;
```

在类内新增嵌套类（放在 `MossEvolutionSpec` 之后）：

```java
/** 统一封闭空间生态：密闭检测 + 环境（光/湿度）→ 生长图案 + 苔藓块演化。 */
public static final class EnclosedSpaceSpec {
	public boolean enabled = true;
	/** 密闭空间生长图案的最低光照（天空或方块光）；亮干/亮湿图案的判定基准。 */
	public int minLight = 7;
	/** 每区块每 pass 的密闭生长放置数上限（也作为随机列尝试次数上限）。 */
	public int maxPerChunk = 16;
	/** 密闭空间湿度加成（模拟密闭蓄湿），叠加到微气候湿度。 */
	public double humidityBonus = 0.2;
	/** 生长图案规则（按顺序第一条命中）。 */
	public List<PatternSpec> patterns = new ArrayList<>();
	/** 苔藓块演化规则。 */
	public MossEvolutionSpec mossEvolution = new MossEvolutionSpec();

	/** 生长图案：light/humidity 阈值 + 三类放置位。 */
	public static final class PatternSpec {
		public String id;
		/** 光照下界（含）：light ≥ minLight 命中；<0 不限。 */
		public int minLight = -1;
		/** 光照上界（不含）：light < maxLight 命中；<0 不限。 */
		public int maxLight = -1;
		/** 湿度下界（含）；<0 不限。 */
		public double minHumidity = -1.0;
		/** 湿度上界（不含）；<0 不限。 */
		public double maxHumidity = -1.0;
		/** 地板植物：类选择器（grass/flower/fern/...）或具体方块 ID。 */
		public List<String> floor = new ArrayList<>();
		/** 洞顶/天花板往下挂的植物（cave_vines 等）。 */
		public List<String> ceiling = new ArrayList<>();
		/** 洞壁贴面的植物（MultifaceBlock，glow_lichen 等）。 */
		public List<String> wall = new ArrayList<>();
	}

	/** 苔藓块演化：潮湿侵蚀、干旱退化。 */
	public static final class MossEvolutionSpec {
		public boolean enabled = true;
		public double erosionHumidity = 0.5;
		public double degradeHumidity = 0.3;
		public double erosionRate = 0.02;
		public int maxPerPass = 4;
	}
}
```

在 `replaceWith` 中补一行：

```java
this.cave = next.cave;
this.mossEvolution = next.mossEvolution;
this.enclosedSpace = next.enclosedSpace;
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest"`
Expected: PASS（含新增 `parsesEnclosedSpaceConfig`）。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java
git commit -m "feat(eco): EcoSpec 加 EnclosedSpaceSpec（密闭空间生态配置）

统一温室+洞穴的配置载体：enabled/minLight/maxPerChunk/humidityBonus/
patterns（PatternSpec: id/光湿度阈值/floor/ceiling/wall）+ mossEvolution。
旧 CaveSpec/MossEvolutionSpec/greenhousePattern 保留到迁移完成后再移除。

Co-Authored-By: Claude Sonnet 4.6 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: EcoConfig 加 enclosedSpace 校验（保留旧校验）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试**

在 `EcoConfigTest.java` 追加：

```java
@Test
void validEnclosedSpacePasses() {
    EcoSpec spec = EcoSpec.fromJson("""
        {"schemaVersion": 1,
         "states": [{"id": "grassland", "display": "草原"}],
         "removedStateFallback": "grassland",
         "enclosedSpace": {
           "enabled": true, "minLight": 7, "maxPerChunk": 16, "humidityBonus": 0.2,
           "patterns": [{"id": "dark_wet", "maxLight": 7, "minHumidity": 0.5,
                         "floor": ["minecraft:red_mushroom"]}],
           "mossEvolution": {"erosionHumidity": 0.5, "erosionRate": 0.02}
         }}
        """);
    assertTrue(EcoConfig.validate(spec).isEmpty());
}

@Test
void invalidEnclosedSpaceFails() {
    EcoSpec spec = EcoSpec.fromJson("""
        {"schemaVersion": 1,
         "states": [{"id": "grassland", "display": "草原"}],
         "removedStateFallback": "grassland",
         "enclosedSpace": {
           "enabled": true, "minLight": 16, "maxPerChunk": -1, "humidityBonus": 1.5,
           "patterns": [{"id": "bad", "maxLight": 20, "minHumidity": 1.5}],
           "mossEvolution": {"erosionRate": 1.5}}
         }}
        """);
    assertFalse(EcoConfig.validate(spec).isEmpty());
}

@Test
void missingEnclosedSpaceMaterializesDefaults() {
    EcoSpec spec = EcoSpec.fromJson("""
        {"schemaVersion": 1,
         "states": [{"id": "grassland", "display": "草原"}],
         "removedStateFallback": "grassland"}
        """);
    assertTrue(EcoConfig.validate(spec).isEmpty());
    assertNotNull(spec.enclosedSpace);
    assertEquals(7, spec.enclosedSpace.minLight);
    assertTrue(spec.enclosedSpace.mossEvolution.enabled);
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest"`
Expected: FAIL — `spec.enclosedSpace` 仍为 null（validate 未物化默认）。

- [ ] **Step 3: 实现校验**

在 `EcoConfig.validate` 中 `spec.mossEvolution` 校验块之后追加：

```java
if (spec.enclosedSpace == null) {
	spec.enclosedSpace = new EcoSpec.EnclosedSpaceSpec();
}
EcoSpec.EnclosedSpaceSpec es = spec.enclosedSpace;
if (es.minLight < 0 || es.minLight > 15) {
	errors.add("enclosedSpace.minLight 超出 [0,15]");
}
if (es.maxPerChunk < 0) {
	errors.add("enclosedSpace.maxPerChunk 不能为负");
}
if (es.humidityBonus < 0.0 || es.humidityBonus > 1.0) {
	errors.add("enclosedSpace.humidityBonus 超出 [0,1]");
}
if (es.patterns != null) {
	for (EcoSpec.EnclosedSpaceSpec.PatternSpec p : es.patterns) {
		if (p == null) {
			errors.add("enclosedSpace.patterns 存在空项");
			continue;
		}
		if (p.id == null || p.id.isBlank()) {
			errors.add("enclosedSpace.patterns 存在缺 id 的图案");
		}
		if (p.minLight >= 0 && p.minLight > 15) {
			errors.add("enclosedSpace.patterns." + p.id + ".minLight 超出 [0,15]");
		}
		if (p.maxLight >= 0 && p.maxLight > 15) {
			errors.add("enclosedSpace.patterns." + p.id + ".maxLight 超出 [0,15]");
		}
		if (p.minHumidity >= 0.0 && p.minHumidity > 1.0) {
			errors.add("enclosedSpace.patterns." + p.id + ".minHumidity 超出 [0,1]");
		}
		if (p.maxHumidity >= 0.0 && p.maxHumidity > 1.0) {
			errors.add("enclosedSpace.patterns." + p.id + ".maxHumidity 超出 [0,1]");
		}
		validatePlantList(errors, "enclosedSpace.patterns." + p.id + ".floor", p.floor);
		validatePlantList(errors, "enclosedSpace.patterns." + p.id + ".ceiling", p.ceiling);
		validatePlantList(errors, "enclosedSpace.patterns." + p.id + ".wall", p.wall);
	}
}
if (es.mossEvolution == null) {
	es.mossEvolution = new EcoSpec.EnclosedSpaceSpec.MossEvolutionSpec();
}
EcoSpec.EnclosedSpaceSpec.MossEvolutionSpec esMoss = es.mossEvolution;
if (esMoss.erosionHumidity < 0.0 || esMoss.erosionHumidity > 1.0) {
	errors.add("enclosedSpace.mossEvolution.erosionHumidity 超出 [0,1]");
}
if (esMoss.degradeHumidity < 0.0 || esMoss.degradeHumidity > 1.0) {
	errors.add("enclosedSpace.mossEvolution.degradeHumidity 超出 [0,1]");
}
if (esMoss.erosionRate < 0.0 || esMoss.erosionRate > 1.0) {
	errors.add("enclosedSpace.mossEvolution.erosionRate 超出 [0,1]");
}
if (esMoss.maxPerPass < 0) {
	errors.add("enclosedSpace.mossEvolution.maxPerPass 不能为负");
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest"`
Expected: PASS（含 3 个新测试；旧 cave/mossEvolution/greenhouse 校验仍生效）。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java
git commit -m "feat(eco): EcoConfig 校验 enclosedSpace 配置（缺失物化默认）"
```

---

### Task 3: 新建 EnclosedSpace.java + EnclosedSpaceTest（未接线）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/EnclosedSpace.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EnclosedSpaceTest.java`

- [ ] **Step 1: 写失败测试**

新建 `EnclosedSpaceTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EnclosedSpaceTest {
	private static EcoSpec.EnclosedSpaceSpec specWithPatterns() {
		EcoSpec.EnclosedSpaceSpec es = new EcoSpec.EnclosedSpaceSpec();
		es.minLight = 7;
		var brightDry = new EcoSpec.EnclosedSpaceSpec.PatternSpec();
		brightDry.id = "bright_dry";
		brightDry.minLight = 7;
		brightDry.maxHumidity = 0.5;
		brightDry.floor = List.of("grass", "flower", "fern");
		var brightWet = new EcoSpec.EnclosedSpaceSpec.PatternSpec();
		brightWet.id = "bright_wet";
		brightWet.minLight = 7;
		brightWet.minHumidity = 0.5;
		brightWet.floor = List.of("flower");
		var darkWet = new EcoSpec.EnclosedSpaceSpec.PatternSpec();
		darkWet.id = "dark_wet";
		darkWet.maxLight = 7;
		darkWet.minHumidity = 0.5;
		darkWet.floor = List.of("minecraft:red_mushroom", "minecraft:moss_block");
		darkWet.ceiling = List.of("minecraft:cave_vines");
		darkWet.wall = List.of("minecraft:glow_lichen");
		es.patterns = List.of(brightDry, brightWet, darkWet);
		return es;
	}

	@Test
	void selectorsMapToDefaultBlockIds() {
		assertEquals("minecraft:short_grass", EnclosedSpace.selectorBlock("grass"));
		assertEquals("minecraft:poppy", EnclosedSpace.selectorBlock("flower"));
		assertEquals("minecraft:fern", EnclosedSpace.selectorBlock("fern"));
		assertEquals("minecraft:vine", EnclosedSpace.selectorBlock("vine"));
		assertEquals("minecraft:cactus", EnclosedSpace.selectorBlock("cactus"));
		assertEquals("minecraft:moss_carpet", EnclosedSpace.selectorBlock("moss"));
	}

	@Test
	void concreteIdsAndUnknownSelectorsReturnNull() {
		assertNull(EnclosedSpace.selectorBlock("minecraft:red_mushroom"));
		assertNull(EnclosedSpace.selectorBlock("not-a-selector"));
	}

	@Test
	void enclosedHumidityAddsBonusAndClamps() {
		assertEquals(0.7, EnclosedSpace.enclosedHumidity(0.5, 0.2), 1e-9);
		assertEquals(1.0, EnclosedSpace.enclosedHumidity(0.9, 0.2), 1e-9);
		assertEquals(0.0, EnclosedSpace.enclosedHumidity(0.1, -0.2), 1e-9);
	}

	@Test
	void matchPatternBrightDry() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		EcoSpec.EnclosedSpaceSpec.PatternSpec p = EnclosedSpace.matchPattern(es, 10, 0.3);
		assertNotNull(p);
		assertEquals("bright_dry", p.id);
	}

	@Test
	void matchPatternBrightWet() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		EcoSpec.EnclosedSpaceSpec.PatternSpec p = EnclosedSpace.matchPattern(es, 10, 0.6);
		assertNotNull(p);
		assertEquals("bright_wet", p.id);
	}

	@Test
	void matchPatternDarkWet() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		EcoSpec.EnclosedSpaceSpec.PatternSpec p = EnclosedSpace.matchPattern(es, 3, 0.6);
		assertNotNull(p);
		assertEquals("dark_wet", p.id);
	}

	@Test
	void matchPatternDarkDryReturnsNull() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		assertNull(EnclosedSpace.matchPattern(es, 3, 0.3));
	}

	@Test
	void matchPatternLightBoundaryIsExclusiveMax() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		// light 7 = 亮（minLight 含）；dark_wet 的 maxLight 7 不含 → light 7 不进 dark_wet
		assertEquals("bright_dry", EnclosedSpace.matchPattern(es, 7, 0.3).id);
		assertEquals("bright_wet", EnclosedSpace.matchPattern(es, 7, 0.6).id);
		assertEquals("dark_wet", EnclosedSpace.matchPattern(es, 6, 0.6).id);
	}

	@Test
	void mossErodableIds() {
		assertTrue(EnclosedSpace.isMossErodableId("minecraft:stone"));
		assertTrue(EnclosedSpace.isMossErodableId("minecraft:cobblestone"));
		assertTrue(EnclosedSpace.isMossErodableId("minecraft:deepslate"));
		assertFalse(EnclosedSpace.isMossErodableId("minecraft:dirt"));
		assertFalse(EnclosedSpace.isMossErodableId("minecraft:oak_log"));
	}

	@Test
	void erosionChanceAppliesProtection() {
		assertEquals(0.02, EnclosedSpace.erosionChance(0.02, 0.0), 1e-9);
		assertEquals(0.01, EnclosedSpace.erosionChance(0.02, 0.5), 1e-9);
		assertEquals(0.0, EnclosedSpace.erosionChance(0.02, 1.0), 1e-9);
		assertEquals(0.0, EnclosedSpace.erosionChance(0.02, 1.5), 1e-9);
	}

	@Test
	void degradeChanceAppliesProtection() {
		assertEquals(1.0, EnclosedSpace.degradeChance(0.0), 1e-9);
		assertEquals(0.5, EnclosedSpace.degradeChance(0.5), 1e-9);
		assertEquals(0.0, EnclosedSpace.degradeChance(1.0), 1e-9);
	}
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EnclosedSpaceTest"`
Expected: FAIL — `EnclosedSpace` 类不存在，编译失败。

- [ ] **Step 3: 实现 EnclosedSpace.java**

新建文件，完整内容：

```java
package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.MicroClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 统一封闭空间生态 pass：密闭检测（洪泛）+ 环境（光/湿度）→ 生长图案 + 苔藓块演化。
 *  取代原 greenhousePattern（growGreenhouses）与 CaveLifecycle（cave_air 检测）。 */
public final class EnclosedSpace {
	/** 向下扫描深度：覆盖典型洞穴与地下房间（与旧 CaveLifecycle 一致）。 */
	private static final int SCAN_DEPTH = 64;

	private EnclosedSpace() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                        EcosystemEngine.Budget budget, Random rng) {
		EcoSpec.EnclosedSpaceSpec es = spec.enclosedSpace;
		if (es == null || !es.enabled || budget.spent()) {
			return 0;
		}
		int changes = 0;
		double sealedHumidity = -1.0; // 首个密闭地板采样到的湿度，供苔藓演化
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int attempts = Math.min(Math.max(es.maxPerChunk, 1), 16);
		for (int i = 0; i < attempts && !budget.spent(); i++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			BlockPos floor = findEnclosedFloor(level, x, z, spec);
			if (floor == null) {
				continue;
			}
			int light = Math.max(
				level.getBrightness(LightLayer.SKY, floor),
				level.getBrightness(LightLayer.BLOCK, floor)
			);
			double humidity = enclosedHumidity(
				MicroClimate.sample(level, floor, spec.climate).biomeHumidity(), es.humidityBonus);
			if (sealedHumidity < 0.0) {
				sealedHumidity = humidity;
			}
			EcoSpec.EnclosedSpaceSpec.PatternSpec pattern = matchPattern(es, light, humidity);
			if (pattern == null) {
				continue; // 暗干：不长
			}
			changes += growFloor(level, floor, pattern.floor, budget, rng);
			changes += growCeiling(level, floor, pattern.ceiling, budget, rng);
			changes += growWall(level, floor, pattern.wall, budget, rng);
		}
		if (sealedHumidity >= 0.0 && es.mossEvolution != null && es.mossEvolution.enabled) {
			changes += mossEvolution(level, chunk, sealedHumidity, es.mossEvolution, cell.protectionHeat, budget, rng);
		}
		return changes;
	}

	/** 纯函数：密闭湿度 = 基础湿度 + bonus，clamp [0,1]。 */
	static double enclosedHumidity(double baseHumidity, double bonus) {
		return Math.clamp(baseHumidity + bonus, 0.0, 1.0);
	}

	/** 纯函数：按光/湿度匹配第一条命中的图案；无命中返回 null（暗干）。 */
	static EcoSpec.EnclosedSpaceSpec.PatternSpec matchPattern(EcoSpec.EnclosedSpaceSpec es, int light, double humidity) {
		if (es == null || es.patterns == null) {
			return null;
		}
		for (EcoSpec.EnclosedSpaceSpec.PatternSpec p : es.patterns) {
			if (p == null) {
				continue;
			}
			boolean lightOk = (p.minLight < 0 || light >= p.minLight)
				&& (p.maxLight < 0 || light < p.maxLight);
			boolean humOk = (p.minHumidity < 0 || humidity >= p.minHumidity)
				&& (p.maxHumidity < 0 || humidity < p.maxHumidity);
			if (lightOk && humOk) {
				return p;
			}
		}
		return null;
	}

	/** 纯函数：类选择器 → 默认方块 ID 字符串；具体 ID/未知返回 null。 */
	static String selectorBlock(String selector) {
		return switch (selector) {
			case "grass" -> "minecraft:short_grass";
			case "flower" -> "minecraft:poppy";
			case "fern" -> "minecraft:fern";
			case "vine" -> "minecraft:vine";
			case "cactus" -> "minecraft:cactus";
			case "moss" -> "minecraft:moss_carpet";
			default -> null;
		};
	}

	/** 纯函数：该块 ID 是否可被苔藓侵蚀（#minecraft:moss_replaceable 主要成员）。 */
	static boolean isMossErodableId(String blockId) {
		return switch (blockId) {
			case "minecraft:stone", "minecraft:cobblestone", "minecraft:deepslate",
			     "minecraft:andesite", "minecraft:diorite", "minecraft:granite",
			     "minecraft:tuff", "minecraft:mossy_cobblestone", "minecraft:mossy_stone_bricks" -> true;
			default -> false;
		};
	}

	/** 纯函数：苔藓侵蚀概率 = erosionRate × (1 - protectionHeat)，clamp [0,1]。 */
	static double erosionChance(double erosionRate, double protectionHeat) {
		return erosionRate * Math.clamp(1.0 - protectionHeat, 0.0, 1.0);
	}

	/** 纯函数：苔藓退化概率 = (1 - protectionHeat)，clamp [0,1]。 */
	static double degradeChance(double protectionHeat) {
		return Math.clamp(1.0 - protectionHeat, 0.0, 1.0);
	}

	/** 纯列扫描：从顶部向下找第一个「空气/可替换 + 下方实心 + 密闭」的 spot；找不到返回 null。
	 *  表面格经 isSkyOpen 快路径判可达（露天）后继续下钻，直到地下密闭腔体。 */
	private static BlockPos findEnclosedFloor(ServerLevel level, int x, int z, EcoSpec spec) {
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = top - 1; y >= top - SCAN_DEPTH && y >= level.getMinY(); y--) {
			cursor.set(x, y, z);
			BlockState state = level.getBlockState(cursor);
			if (!(state.isAir() || state.canBeReplaced()) || state.is(Blocks.SNOW)) {
				continue;
			}
			if (!state.getFluidState().isEmpty()) {
				continue; // 水下不算密闭地板
			}
			if (!level.getBlockState(cursor.below()).isSolid()) {
				continue;
			}
			if (Reachability.isReachable(level, cursor, spec.reachability.floodRadius)) {
				continue; // 露天 → 不属于密闭空间，继续往下找
			}
			return cursor.immutable();
		}
		return null;
	}

	/** 放地板植物：单格或多格（DoublePlantBlock）目标，canSurvive 校验。 */
	private static int growFloor(ServerLevel level, BlockPos floor, List<String> floorIds,
	                             EcosystemEngine.Budget budget, Random rng) {
		if (floorIds == null || floorIds.isEmpty()) {
			return 0;
		}
		Block plant = resolveBlock(floorIds.get(rng.nextInt(floorIds.size())));
		if (plant == null) {
			return 0;
		}
		if (plant instanceof DoublePlantBlock doublePlant) {
			BlockState aboveState = level.getBlockState(floor.above());
			boolean upperSpace = (aboveState.isAir() || aboveState.canBeReplaced())
				&& aboveState.getFluidState().isEmpty();
			if (!upperSpace) {
				return 0;
			}
			BlockState lower = doublePlant.defaultBlockState()
				.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
			BlockState upper = doublePlant.defaultBlockState()
				.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
			if (!lower.canSurvive(level, floor)) {
				return 0;
			}
			level.setBlock(floor, lower, Block.UPDATE_CLIENTS);
			level.setBlock(floor.above(), upper, Block.UPDATE_CLIENTS);
			budget.add(2);
			return 1;
		}
		BlockState state = plant.defaultBlockState();
		if (state.canSurvive(level, floor) && level.getBlockState(floor).isAir()) {
			level.setBlock(floor, state, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}

	/** 洞顶垂藤：从地板沿腔体上扫，找第一个实心格（洞顶/天花板），在其下方挂植物。 */
	private static int growCeiling(ServerLevel level, BlockPos floor, List<String> ceilingIds,
	                               EcosystemEngine.Budget budget, Random rng) {
		if (ceilingIds == null || ceilingIds.isEmpty()) {
			return 0;
		}
		Block vine = resolveBlock(ceilingIds.get(rng.nextInt(ceilingIds.size())));
		if (vine == null) {
			return 0;
		}
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = floor.getY() + 1; y <= floor.getY() + SCAN_DEPTH; y++) {
			cursor.set(floor.getX(), y, floor.getZ());
			BlockState state = level.getBlockState(cursor);
			if (state.isAir() || state.canBeReplaced()) {
				continue; // 仍在腔体内
			}
			if (state.isSolid()) {
				BlockPos spot = cursor.below();
				BlockState vineState = vine.defaultBlockState();
				if (vineState.canSurvive(level, spot) && level.getBlockState(spot).isAir()) {
					level.setBlock(spot, vineState, Block.UPDATE_CLIENTS);
					budget.add(1);
					return 1;
				}
			}
			break; // 非空气非实心（如含水）→ 停
		}
		return 0;
	}

	/** 洞壁贴面：在腔体内找有实心邻面的格，放置 MultifaceBlock（如 glow_lichen）。 */
	private static int growWall(ServerLevel level, BlockPos floor, List<String> wallIds,
	                            EcosystemEngine.Budget budget, Random rng) {
		if (wallIds == null || wallIds.isEmpty()) {
			return 0;
		}
		Block lichen = resolveBlock(wallIds.get(rng.nextInt(wallIds.size())));
		if (lichen == null) {
			return 0;
		}
		BlockPos wall = findWallSpot(level, floor);
		if (wall == null) {
			return 0;
		}
		BlockState state = lichenStateOnWall(level, wall, lichen);
		if (state != null && level.getBlockState(wall).isAir()) {
			level.setBlock(wall, state, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}

	/** 从地板沿腔体向上扫，找第一个有实心邻面的腔体格（含洞顶）；出腔体仍无则 null。 */
	private static BlockPos findWallSpot(ServerLevel level, BlockPos floor) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = floor.getY() + 1; y <= floor.getY() + SCAN_DEPTH; y++) {
			cursor.set(floor.getX(), y, floor.getZ());
			BlockState state = level.getBlockState(cursor);
			if (!(state.isAir() || state.canBeReplaced())) {
				return null; // 出了腔体（到洞顶/岩层），没找到壁面
			}
			for (Direction dir : Direction.values()) {
				if (MultifaceBlock.canAttachTo(level, cursor, dir)) {
					return cursor.immutable();
				}
			}
		}
		return null;
	}

	/** 计算洞壁贴面状态：找该格一个实心邻面，返回带该面的状态；无贴面返回 null。 */
	private static BlockState lichenStateOnWall(ServerLevel level, BlockPos pos, Block lichen) {
		for (Direction dir : Direction.values()) {
			if (MultifaceBlock.canAttachTo(level, pos, dir)) {
				return lichen.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(dir), true);
			}
		}
		return null;
	}

	/** 解析图案条目：类选择器 → 默认方块 ID → 注册表；具体 ID 直接走注册表。 */
	private static Block resolveBlock(String id) {
		String blockId = selectorBlock(id);
		if (blockId == null) {
			blockId = id;
		}
		Identifier identifier = Identifier.tryParse(blockId);
		if (identifier == null) {
			return null;
		}
		Block block = BuiltInRegistries.BLOCK.getValue(identifier);
		return block == Blocks.AIR ? null : block;
	}

	/** 苔藓块演化：湿度≥erosionHumidity 时 #moss_replaceable → moss_block；
	 *  湿度<degradeHumidity 时 moss_block → stone。概率受 protectionHeat 抑制。 */
	private static int mossEvolution(ServerLevel level, LevelChunk chunk, double humidity,
	                                 EcoSpec.EnclosedSpaceSpec.MossEvolutionSpec moss,
	                                 double protectionHeat, EcosystemEngine.Budget budget, Random rng) {
		int changes = 0;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		double erosion = erosionChance(moss.erosionRate, protectionHeat);
		double degrade = degradeChance(protectionHeat);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < moss.maxPerPass && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top; y > top - SCAN_DEPTH && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				BlockState state = level.getBlockState(cursor);
				boolean erodable = state.is(BlockTags.MOSS_REPLACEABLE)
					|| isMossErodableId(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
				if (humidity >= moss.erosionHumidity && erodable && rng.nextDouble() < erosion) {
					level.setBlock(cursor, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					budget.add(1);
					changes++;
				} else if (humidity < moss.degradeHumidity && state.is(Blocks.MOSS_BLOCK)
						&& rng.nextDouble() < degrade) {
					level.setBlock(cursor, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					budget.add(1);
					changes++;
				}
			}
		}
		return changes;
	}
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EnclosedSpaceTest"`
Expected: PASS（11 个纯函数测试）。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/EnclosedSpace.java src/test/java/dev/servercontent/weathering/eco/EnclosedSpaceTest.java
git commit -m "feat(eco): EnclosedSpace pass 纯函数 + 放置逻辑（未接线）

统一密闭空间生态：密闭地板扫描（空气+实心+洪泛失败）→ 光/湿度采样 →
图案匹配（亮干/亮湿/暗湿/暗干）→ 地板/洞顶/洞壁放置 + 苔藓块演化。
selectors 解析（grass/flower/fern/...）从 EcosystemEngine 迁入。

Co-Authored-By: Claude Sonnet 4.6 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: 接线 EnclosedSpace，删 CaveLifecycle + growGreenhouses

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Delete: `src/main/java/dev/servercontent/weathering/eco/CaveLifecycle.java`
- Delete: `src/test/java/dev/servercontent/weathering/eco/CaveLifecycleTest.java`
- Delete: `src/test/java/dev/servercontent/weathering/eco/GreenhouseTargetsTest.java`

- [ ] **Step 1: 删除被取代的测试文件**

```bash
git rm src/test/java/dev/servercontent/weathering/eco/CaveLifecycleTest.java src/test/java/dev/servercontent/weathering/eco/GreenhouseTargetsTest.java
```
（断言已在 Task 3 的 `EnclosedSpaceTest` 覆盖：`enclosedHumidity`/`isMossErodableId`/`erosionChance`/`degradeChance`/`selectorBlock`。）

- [ ] **Step 2: 修改 EcosystemEngine**

`processChunk` 末尾（原 `CaveLifecycle.apply` 行）替换：

```java
		changes += CactusLifecycle.apply(level, chunk, cell, spec, budget, archetype, rng);
		changes += EnclosedSpace.apply(level, chunk, cell, spec, budget, rng);
		return changes;
```

`applyVegetation` 开头（原温室 pass）删除三行并改返回值：

```java
	private VegetationResult applyVegetation(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                                         Budget budget, Random rng, EcoSpec.Archetype archetype,
	                                         java.util.Map<Long, Boolean> reachCache) {
		EcoSpec.EcoState target = stateById(cell.state);
		if (target == null || target.targetPattern.isEmpty() || budget.spent()) {
			return new VegetationResult(0, 0, 0);
		}
```

删除以下方法（整个方法体）：`growGreenhouses`、`resolveGreenhouseTargets`、`greenhouseSelectorBlock`、`isGreenhouseSpot`。

`reachabilityBlocked` 简化为（移除密闭豁免，密闭空间统一交给 EnclosedSpace）：

```java
	/** 可达性检查：密闭空间（洪泛失败）统一交给 EnclosedSpace pass，表面植被不在密闭处生长。
	 *  同列洪泛结果 pass 内缓存复用。 */
	private boolean reachabilityBlocked(ServerLevel level, BlockPos spot, java.util.Map<Long, Boolean> reachCache) {
		if (spec.reachability == null || !spec.reachability.enabled) {
			return false;
		}
		long key = Reachability.key(spot.getX(), spot.getZ());
		Boolean cached = reachCache.get(key);
		boolean reachable;
		if (cached != null) {
			reachable = cached;
		} else {
			reachable = Reachability.isReachable(level, spot, spec.reachability.floodRadius);
			reachCache.put(key, reachable);
		}
		return !reachable;
	}
```

删除 import `net.minecraft.world.level.LightLayer`（EcosystemEngine 内已无其他使用）。

- [ ] **Step 3: 删除 CaveLifecycle.java**

```bash
git rm src/main/java/dev/servercontent/weathering/eco/CaveLifecycle.java
```

- [ ] **Step 4: 编译 + 全量测试**

Run:
```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat compileJava
.\gradlew.bat test
```
Expected: BUILD SUCCESSFUL，全部测试 PASS（现有 92 测试 − 2 删除文件测试 + 11 EnclosedSpaceTest ≈ 仍绿）。

- [ ] **Step 5: 提交**

```bash
git add -A
git commit -m "refactor(eco): EnclosedSpace 接线，删除 CaveLifecycle/growGreenhouses

processChunk 用 EnclosedSpace.apply 取代 CaveLifecycle.apply；
applyVegetation 删除 greenhouse pass，reachabilityBlocked 简化为密闭即拦截
（密闭空间统一由 EnclosedSpace 处理）。greenhouseSelectorBlock 迁入 EnclosedSpace。

Co-Authored-By: Claude Sonnet 4.6 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Reachability.isGreenhouseSpot → isEnclosedBright

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/Reachability.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java`（仅方法名）
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringCommands.java`（仅方法名）
- Test: `src/test/java/dev/servercontent/weathering/eco/ReachabilityTest.java`

- [ ] **Step 1: 改测试**

`ReachabilityTest.java` 中 `greenhouseSpotRequiresEnclosedAndLit` 改为：

```java
	@Test
	void enclosedBrightRequiresEnclosedAndLit() {
		assertTrue(Reachability.isEnclosedBright(false, 10, 7));
		assertFalse(Reachability.isEnclosedBright(false, 3, 7));
		assertFalse(Reachability.isEnclosedBright(true, 10, 7));
		assertFalse(Reachability.isEnclosedBright(true, 3, 7));
	}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.ReachabilityTest"`
Expected: FAIL — 方法 `isEnclosedBright` 不存在。

- [ ] **Step 3: 重命名方法并更新调用方**

`Reachability.java`：

```java
	/** 密闭亮判定：密闭（洪泛失败）+ 光照 ≥ minLight → 密闭亮空间（温室/洞穴口等可生长）。 */
	public static boolean isEnclosedBright(boolean floodReachable, int light, int minLight) {
		return !floodReachable && light >= minLight;
	}
```

`CoverLayers.java` 中 `mossHumidityAllowed` 内 `Reachability.isGreenhouseSpot(reachable, light, minLight)` → `Reachability.isEnclosedBright(reachable, light, minLight)`。

`WeatheringCommands.java` 中 `inspect` 内 `Reachability.isGreenhouseSpot(reachable, Math.max(sky, block), minLight)` → `Reachability.isEnclosedBright(reachable, Math.max(sky, block), minLight)`。

- [ ] **Step 4: 编译 + 测试**

Run:
```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat compileJava
.\gradlew.bat test --tests "dev.servercontent.weathering.eco.ReachabilityTest"
```
Expected: BUILD SUCCESSFUL，PASS。

- [ ] **Step 5: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/Reachability.java src/main/java/dev/servercontent/weathering/eco/CoverLayers.java src/main/java/dev/servercontent/weathering/WeatheringCommands.java src/test/java/dev/servercontent/weathering/eco/ReachabilityTest.java
git commit -m "refactor(eco): Reachability.isGreenhouseSpot → isEnclosedBright

统一模型下密闭亮空间不再特指温室，改为通用判定名。
（数据来源仍为旧字段，Task 6/7 切到 enclosedSpace。）"
```

---

### Task 6: CoverLayers 苔藓密闭门控改用 enclosedSpace

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java`

（无纯函数可单测——需要 ServerLevel；由 compileJava + 实机冒烟验证。）

- [ ] **Step 1: 改 applyMoss 签名与调用**

`apply` 中（原传 `spec.moss, spec.reachability`）：

```java
		if (spec.moss != null) {
			changes += applyMoss(level, chunk, cell, spec.moss, spec, reachCache, budget, now, dt, archetype);
		}
```

`applyMoss` 签名与湿度门控调用：

```java
	private static int applyMoss(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                             EcoSpec.CoverLayerSpec mossSpec, EcoSpec spec,
	                             java.util.Map<Long, Boolean> reachCache,
	                             EcosystemEngine.Budget budget, long now, long dt,
	                             EcoSpec.Archetype archetype) {
		...
		if (!mossHumidityAllowed(level, spot, spec, reachCache, chunkWet)) {
			continue;
		}
		...
	}
```

- [ ] **Step 2: 改 mossHumidityAllowed**

```java
	/** 苔藓湿度门控（含密闭空间局部湿度）：
	 * - 未启用可达性：仅区块湿度能量门控。
	 * - 露天可达 spot：仅区块湿度能量门控（原行为）。
	 * - 密闭 spot：enclosedSpace 启用且密闭亮（minLight）→ 局部湿度足够（区块湿 或 附近有水）才长；
	 *   否则拦截（密封暗室不长）。同列结果在 pass 内缓存复用。 */
	private static boolean mossHumidityAllowed(ServerLevel level, BlockPos spot, EcoSpec spec,
	                                           java.util.Map<Long, Boolean> reachCache, boolean chunkWet) {
		EcoSpec.ReachabilitySpec reachability = spec.reachability;
		if (reachability == null || !reachability.enabled) {
			return chunkWet;
		}
		long key = Reachability.key(spot.getX(), spot.getZ());
		Boolean cached = reachCache.get(key);
		boolean reachable;
		if (cached != null) {
			reachable = cached;
		} else {
			reachable = Reachability.isReachable(level, spot, reachability.floodRadius);
			reachCache.put(key, reachable);
		}
		if (reachable) {
			return chunkWet;
		}
		EcoSpec.EnclosedSpaceSpec es = spec.enclosedSpace;
		if (es == null || !es.enabled || es.minLight <= 0) {
			return false;
		}
		int light = Math.max(
			level.getBrightness(LightLayer.SKY, spot),
			level.getBrightness(LightLayer.BLOCK, spot)
		);
		if (!Reachability.isEnclosedBright(reachable, light, es.minLight)) {
			return false;
		}
		return chunkWet || waterNearby(level, spot);
	}
```

（`waterNearby` 方法保持不变。）

- [ ] **Step 3: 编译**

Run: `.\gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL（`EcoSpec.ReachabilitySpec` import 若不再使用可移除——确认 `CoverLayers` 无其他 `reachability` 引用后删除）。

- [ ] **Step 4: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/eco/CoverLayers.java
git commit -m "refactor(eco): 苔藓密闭门控改用 enclosedSpace.minLight

温室苔藓湿度门控从 reachability.greenhouseMinLight 迁到 enclosedSpace。"
```

---

### Task 7: WeatheringCommands 调试输出改用 enclosedSpace

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/WeatheringCommands.java`

（命令调试输出，无单测；compileJava + 实机 `/weathering status <pos>` 验证。）

- [ ] **Step 1: 改 inspect 调试行**

`inspect` 的第二个 `sendSuccess`（原读 `r.greenhouseMinLight`）替换为：

```java
		source.sendSuccess(() -> {
			int sky = level.getBrightness(LightLayer.SKY, pos);
			int block = level.getBrightness(LightLayer.BLOCK, pos);
			EcoSpec.EnclosedSpaceSpec es = runtime.spec().enclosedSpace;
			EcoSpec.ReachabilitySpec r = runtime.spec().reachability;
			int radius = r != null ? r.floodRadius : 10;
			int minLight = es != null ? es.minLight : 0;
			boolean reachable = Reachability.isReachable(level, pos, radius);
			boolean enclosedBright = es != null && es.enabled
				&& Reachability.isEnclosedBright(reachable, Math.max(sky, block), minLight);
			return Component.literal(String.format(Locale.ROOT,
				"调试：天空光 %d，方块光 %d，密闭 %s，密闭亮 %s（enclosedSpace minLight %d%s）",
				sky, block, reachable ? "否" : "是", enclosedBright ? "是" : "否",
				minLight, es != null && es.enabled ? "" : "，enclosedSpace 关闭"));
		}, false);
```

- [ ] **Step 2: 编译**

Run: `.\gradlew.bat compileJava`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 3: 提交**

```bash
git add src/main/java/dev/servercontent/weathering/WeatheringCommands.java
git commit -m "feat(eco): /weathering status 调试改用 enclosedSpace.minLight"
```

---

### Task 8: 更新默认配置与 run 配置

**Files:**
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Modify: `run/config/weathering/ecosystem.json`（gitignored，仅磁盘；不入提交）
- Test: `src/test/java/dev/servercontent/weathering/eco/EcosystemDefaultTest.java`（不变，应仍绿）

- [ ] **Step 1: 改默认配置**

`ecosystem-default.json`：

`reachability` 段（去掉 `greenhouseMinLight`/`greenhousePattern`）：

```json
	"reachability": { "enabled": true, "floodRadius": 10 },
```

删除顶层 `"cave": {...}` 与 `"mossEvolution": {...}` 两个段。

新增 `enclosedSpace` 段（放在 `reachability` 之后）：

```json
	"enclosedSpace": {
		"enabled": true,
		"minLight": 7,
		"maxPerChunk": 16,
		"humidityBonus": 0.2,
		"patterns": [
			{ "id": "bright_dry", "minLight": 7, "maxHumidity": 0.5,
				"floor": ["grass", "flower", "fern"] },
			{ "id": "bright_wet", "minLight": 7, "minHumidity": 0.5,
				"floor": ["flower"] },
			{ "id": "dark_wet", "maxLight": 7, "minHumidity": 0.5,
				"floor": ["minecraft:red_mushroom", "minecraft:brown_mushroom", "minecraft:moss_block"],
				"ceiling": ["minecraft:cave_vines"],
				"wall": ["minecraft:glow_lichen"] }
		],
		"mossEvolution": {
			"enabled": true, "erosionHumidity": 0.5, "degradeHumidity": 0.3,
			"erosionRate": 0.02, "maxPerPass": 4
		}
	},
```

- [ ] **Step 2: 同步 run 配置**

将同样的 `reachability` 截断、删除 `cave`/`mossEvolution`、新增 `enclosedSpace` 应用到 `run/config/weathering/ecosystem.json`（该文件不入 git）。

- [ ] **Step 3: 验证默认配置可解析**

Run:
```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EcosystemDefaultTest"
```
Expected: PASS — 默认配置解析 + 校验通过。

- [ ] **Step 4: 提交**

```bash
git add src/main/resources/weathering/ecosystem-default.json
git commit -m "config(eco): 默认配置切到 enclosedSpace（删 cave/mossEvolution/greenhousePattern）"
```

---

### Task 9: 移除旧 Spec 字段与校验

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`
- Modify: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`
- Modify: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 先改测试**

`EcoSpecTest.java`：
- `parsesGreenhouseAndClimateConfig` 改为 `parsesClimateConfig`，删除 `greenhouseMinLight`/`greenhousePattern` 断言，仅保留 climate 断言：

```java
	@Test
	void parsesClimateConfig() {
		String json = """
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "reachability": {"enabled": true, "floodRadius": 10},
			 "climate": {"heatTags": ["#minecraft:campfires"], "heatBonus": 0.2,
			             "waterPerBlockHumidity": 0.1, "waterRadius": 6}}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertEquals("#minecraft:campfires", spec.climate.heatTags.get(0));
		assertEquals(0.2, spec.climate.heatBonus, 1e-9);
		assertEquals(0.1, spec.climate.waterPerBlockHumidity, 1e-9);
		assertEquals(6, spec.climate.waterRadius);
	}
```
- 删除 `parsesCaveAndMossEvolutionConfig`（旧 cave/mossEvolution 已并入 enclosedSpace，断言已被 Task 1 的 `parsesEnclosedSpaceConfig` 覆盖）。
- `parsesMinimalConfigFromJson` 中 `assertNull(spec.cave, ...)` 与 `assertNull(spec.mossEvolution, ...)` 改断言 `assertNull(spec.enclosedSpace, "缺省的可选节应为 null")`（注意：validate 才会物化默认，`fromJson` 不物化）。

`EcoConfigTest.java`：
- 删除 `invalidCaveConfigFails`、`invalidMossEvolutionFails`、`invalidGreenhouseLightFails`、`blankGreenhousePatternFails`（对应功能由 Task 2 的 `invalidEnclosedSpaceFails` 覆盖）。

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest" --tests "dev.servercontent.weathering.eco.EcoConfigTest"`
Expected: FAIL（编译错误——引用了待删除字段；或断言失败）。

- [ ] **Step 3: 移除 EcoSpec 旧字段**

`EcoSpec.java`：
- 删除字段 `public CaveSpec cave;`、`public MossEvolutionSpec mossEvolution;`
- `replaceWith` 删除 `this.cave = next.cave;`、`this.mossEvolution = next.mossEvolution;`
- 删除嵌套类 `CaveSpec`、`MossEvolutionSpec`
- `ReachabilitySpec` 删除 `greenhouseMinLight` 与 `greenhousePattern` 字段及其 javadoc

- [ ] **Step 4: 移除 EcoConfig 旧校验**

`EcoConfig.java`：
- 删除 `greenhouseMinLight` 校验（`if (spec.reachability.greenhouseMinLight < 0 || ... > 15)`）
- 删除 `greenhousePattern` 空项校验循环
- 删除 `spec.cave` 校验块（物化 + humidityBonus/minHumidity/maxPerChunk + validatePlantList × 3）
- 删除 `spec.mossEvolution` 校验块（物化 + erosionHumidity/degradeHumidity/erosionRate/maxPerPass）

- [ ] **Step 5: 全量测试**

Run:
```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat compileJava
.\gradlew.bat test
```
Expected: BUILD SUCCESSFUL，全部 PASS。

- [ ] **Step 6: 提交**

```bash
git add -A
git commit -m "refactor(eco): 移除旧 CaveSpec/MossEvolutionSpec/greenhouse*

EnclosedSpaceSpec 接管后清理：EcoSpec 删旧嵌套类与 ReachabilitySpec.greenhouse*，
EcoConfig 删对应校验，测试改指向 enclosedSpace。"
```

---

### Task 10: 文档同步 + 实机冒烟

**Files:**
- Modify: `CLAUDE.md`

- [ ] **Step 1: 更新 CLAUDE.md**

将生态引擎架构段落中「温室 v1.2」与「洞穴生态」两条合并替换为：

```markdown
- **统一封闭空间生态 `EnclosedSpace`**：密闭检测（洪泛失败）+ 环境采样（光/湿度）→ 图案匹配（亮干→草原/亮湿→花海/暗湿→洞穴/暗干→不长）→ 地板/洞顶（cave_vines）/洞壁（glow_lichen）放置 + 苔藓块演化（湿度驱动 + protectionHeat 抑制）。取代旧 `greenhousePattern`（`growGreenhouses`）与 `CaveLifecycle`（cave_air）。密闭空间（温室/洞穴/地下室）长什么完全看内部环境——洞穴加光+土壤可直接改造成温室。`plantCategory` 的 `cave` 类别保留（蘑菇/cave_vines/glow_lichen/moss_block，`isSurfaceCategory` 不算表面植被，不腐化）
```

并删除「26.2 兼容陷阱」里 `minecraft:cave_air 按深度生成不可靠` 条目中「洞穴识别应走密闭洪泛，不能靠 cave_air」之外的过期描述（该条目保留——仍是经验），检查其余引用无残留。

- [ ] **Step 2: 全量测试 + 提交**

Run:
```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat test
```
Expected: 全绿。

```bash
git add CLAUDE.md
git commit -m "docs: CLAUDE.md 同步统一封闭空间生态（EnclosedSpace）"
```

- [ ] **Step 3: 实机冒烟（RCON）**

重启 dev 服务器后按设计文档 §6 验收：
1. `/weathering rate 10`（沿用加速档）。
2. 天然洞穴（暗湿）→ 地板蘑菇/苔藓块、洞顶 cave_vines、洞壁 glow_lichen。
3. 洞穴加光源 + 土壤 → light 升 → 图案转亮湿/亮干 → 长花/草（改造成温室）。
4. 亮密闭房间（原温室）→ 草/花（`bright_dry`）。
5. 苔藓块侵蚀/退化 + protectionHeat 抑制（玩家站附近不侵蚀）。
6. `/weathering status <坐标>` 显示「密闭/密闭亮」与 minLight。
7. `/weathering reload` 后配置热重载正常（enclosedSpace 改动即时生效）。

实机发现行为不符时按既有流程：`compileJava` → 重启 `runServer` → RCON 验证。

---

## 自查记录（Self-Review）

**Spec 覆盖：**
- 密闭检测（洪泛失败，不用 cave_air）→ Task 3 `findEnclosedFloor` + `Reachability.isReachable`。
- 环境采样（光/湿度，每 spot）→ Task 3 `apply` 内 light/microclimate 采样。
- 环境→生长图案（亮干/亮湿/暗湿/暗干）→ Task 3 `matchPattern` + 默认配置 Task 8。
- 特殊放置（地板/洞顶/洞壁）→ Task 3 `growFloor`/`growCeiling`/`growWall`。
- 苔藓块演化（湿度驱动 + protectionHeat）→ Task 3 `mossEvolution`。
- plantCategory `cave` 类别保留 / `isSurfaceCategory` → 未改动，由 Task 10 文档确认。
- EcoSpec 变更（新 EnclosedSpaceSpec，旧字段移除）→ Task 1 + Task 9。
- 引擎接线（取代 growGreenhouses + CaveLifecycle）→ Task 4。
- 单元测试 + 校验 → Task 1/2/3；实机冒烟 → Task 10。

**占位符扫描：** 无 TBD/TODO；每个代码步骤含完整代码。

**类型一致性：** `EnclosedSpaceSpec.PatternSpec`/`.MossEvolutionSpec`、`matchPattern(es, light, humidity)`、`selectorBlock`、`enclosedHumidity`、`isEnclosedBright(floodReachable, light, minLight)` 在各任务间签名一致。
