# 洞穴生态 + 苔藓块演化 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 洞穴（cave_air 识别）在湿度达标时生长洞穴植物（蘑菇/苔藓块/cave_vines/glow_lichen），苔藓块按湿度侵蚀石头/退化，温室苔藓看湿度。

**Architecture:** 新 `CaveLifecycle` 组件（类似 CactusLifecycle）每 pass 扫区块找 cave_air → 洞穴地板 → 湿度达标 → 放洞穴植物 + 苔藓块侵蚀/退化；`plantCategory` 加 `cave` 类别统一处理；温室苔藓用局部湿度。全部数据驱动、可热重载。

**Tech Stack:** Minecraft 26.2 / Fabric（Loom）、Yarn 映射、Gson 配置、JUnit 5。构建命令必须显式设 `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"`。

**前置文档：** 设计规格 `docs/superpowers/specs/2026-08-02-cave-ecology-design.md`。里程碑 tag：`eco-v1.2`。

---

## 文件结构

**修改：**
- `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java` — `CaveSpec`/`MossEvolutionSpec` + `cave`/`mossEvolution` 字段 + `replaceWith`
- `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java` — cave/mossEvolution 校验
- `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java` — `plantCategory` 加 cave 类别（拆 `plantCategoryId` 纯函数）+ processChunk 调 CaveLifecycle
- `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java` — 温室苔藓看湿度
- `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json` — cave/mossEvolution 段

**创建：**
- `src/main/java/dev/servercontent/weathering/eco/CaveLifecycle.java`
- `src/test/java/dev/servercontent/weathering/eco/CaveLifecycleTest.java`

**测试（修改）：**
- `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`EcoConfigTest.java`、`GreenhouseTargetsTest.java`（或新建 `PlantCategoryTest`）

---

## Task 1: EcoSpec——CaveSpec + MossEvolutionSpec

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 加：

```java
	@Test
	void parsesCaveAndMossEvolutionConfig() {
		String json = """
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "cave": {"enabled": true, "humidityBonus": 0.3, "minHumidity": 0.6,
			          "maxPerChunk": 24,
			          "floorPlants": ["minecraft:moss_block"],
			          "ceilingPlants": ["minecraft:cave_vines"],
			          "wallPlants": ["minecraft:glow_lichen"]},
			 "mossEvolution": {"enabled": true, "erosionHumidity": 0.6, "erosionRate": 0.03}}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertEquals(0.3, spec.cave.humidityBonus, 1e-9);
		assertEquals(0.6, spec.cave.minHumidity, 1e-9);
		assertEquals("minecraft:cave_vines", spec.cave.ceilingPlants.get(0));
		assertEquals(0.6, spec.mossEvolution.erosionHumidity, 1e-9);
		assertEquals(0.03, spec.mossEvolution.erosionRate, 1e-9);
	}
```

  同时在 `parsesMinimalConfigFromJson` 追加 `assertNull(spec.cave, ...)` 与 `assertNull(spec.mossEvolution, ...)`。

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest"` → FAIL（字段不存在）。
- [ ] **Step 3: 实现** — `EcoSpec` 末尾（`ClimateSpec` 之后）新增：

```java
	public static final class CaveSpec {
		public boolean enabled = true;
		public double humidityBonus = 0.2;
		public double minHumidity = 0.5;
		public int maxPerChunk = 16;
		public List<String> floorPlants = new ArrayList<>(List.of(
			"minecraft:red_mushroom", "minecraft:brown_mushroom", "minecraft:moss_block"));
		public List<String> ceilingPlants = new ArrayList<>(List.of("minecraft:cave_vines"));
		public List<String> wallPlants = new ArrayList<>(List.of("minecraft:glow_lichen"));
	}

	public static final class MossEvolutionSpec {
		public boolean enabled = true;
		public double erosionHumidity = 0.5;
		public double degradeHumidity = 0.3;
		public double erosionRate = 0.02;
		public int maxPerPass = 4;
	}
```

  顶层加 `public CaveSpec cave;` 与 `public MossEvolutionSpec mossEvolution;`（可选节并列），`replaceWith` 加 `this.cave = next.cave;` 与 `this.mossEvolution = next.mossEvolution;`。

- [ ] **Step 4: 运行确认通过**（同 Step 2）。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 洞穴/苔藓演化配置段（CaveSpec + MossEvolutionSpec）"`

---

## Task 2: EcoConfig 校验 + 默认配置

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoConfigTest 加：

```java
	@Test
	void invalidCaveConfigFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "cave": {"humidityBonus": 1.5}}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidMossEvolutionFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "mossEvolution": {"erosionRate": 1.5}}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest"` → FAIL（未校验）。
- [ ] **Step 3: 实现** — `EcoConfig.validate` 加：

```java
		if (spec.cave == null) {
			spec.cave = new EcoSpec.CaveSpec();
		}
		if (spec.cave.humidityBonus < 0.0 || spec.cave.humidityBonus > 1.0) {
			errors.add("cave.humidityBonus 超出 [0,1]");
		}
		if (spec.cave.minHumidity < 0.0 || spec.cave.minHumidity > 1.0) {
			errors.add("cave.minHumidity 超出 [0,1]");
		}
		if (spec.cave.maxPerChunk < 0) {
			errors.add("cave.maxPerChunk 不能为负");
		}
		validatePlantList(errors, "cave.floorPlants", spec.cave.floorPlants);
		validatePlantList(errors, "cave.ceilingPlants", spec.cave.ceilingPlants);
		validatePlantList(errors, "cave.wallPlants", spec.cave.wallPlants);

		if (spec.mossEvolution == null) {
			spec.mossEvolution = new EcoSpec.MossEvolutionSpec();
		}
		if (spec.mossEvolution.erosionHumidity < 0.0 || spec.mossEvolution.erosionHumidity > 1.0) {
			errors.add("mossEvolution.erosionHumidity 超出 [0,1]");
		}
		if (spec.mossEvolution.degradeHumidity < 0.0 || spec.mossEvolution.degradeHumidity > 1.0) {
			errors.add("mossEvolution.degradeHumidity 超出 [0,1]");
		}
		if (spec.mossEvolution.erosionRate < 0.0 || spec.mossEvolution.erosionRate > 1.0) {
			errors.add("mossEvolution.erosionRate 超出 [0,1]");
		}
		if (spec.mossEvolution.maxPerPass < 0) {
			errors.add("mossEvolution.maxPerPass 不能为负");
		}
```

  加私有辅助：
```java
	private static void validatePlantList(List<String> errors, String name, List<String> plants) {
		if (plants == null) {
			return;
		}
		for (String p : plants) {
			if (p == null || p.isBlank()) {
				errors.add(name + " 存在空项");
			}
		}
	}
```

  两个 JSON（默认 + run 配置）加：
```json
	"cave": {
		"enabled": true, "humidityBonus": 0.2, "minHumidity": 0.5, "maxPerChunk": 16,
		"floorPlants": ["minecraft:red_mushroom", "minecraft:brown_mushroom", "minecraft:moss_block"],
		"ceilingPlants": ["minecraft:cave_vines"],
		"wallPlants": ["minecraft:glow_lichen"]
	},
	"mossEvolution": {
		"enabled": true, "erosionHumidity": 0.5, "degradeHumidity": 0.3,
		"erosionRate": 0.02, "maxPerPass": 4
	},
```

- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 洞穴/苔藓演化配置校验与默认值"`。注意 `run/config/weathering/ecosystem.json` gitignored 只改磁盘。

---

## Task 3: plantCategory 加 cave 类别

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/GreenhouseTargetsTest.java`（或新建 `PlantCategoryTest`）

- [ ] **Step 1: 写失败测试** — 新建 `PlantCategoryTest`（纯字符串，不触注册表）：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlantCategoryTest {
	@Test
	void caveBlocksMapToCaveCategory() {
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:red_mushroom"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:brown_mushroom"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:cave_vines"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:cave_vines_plant"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:glow_lichen"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:moss_block"));
	}

	@Test
	void unknownBlockIsNotCave() {
		assertNull(EcosystemEngine.plantCategoryId("minecraft:stone"));
		assertNull(EcosystemEngine.plantCategoryId("minecraft:oak_log"));
	}
}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.PlantCategoryTest"` → FAIL（plantCategoryId 不存在）。
- [ ] **Step 3: 实现** — `EcosystemEngine.plantCategory` 加 cave 分支，并拆纯函数：

```java
	/** 植物类别："flower"/"grass"/"fern"/"vine"/"cactus"/"moss"/"cave"，非植物返回 null。 */
	static String plantCategory(Block block) {
		if (block instanceof FlowerBlock || block instanceof TallFlowerBlock) {
			return "flower";
		}
		if (block == Blocks.SHORT_GRASS || block == Blocks.TALL_GRASS) {
			return "grass";
		}
		if (block == Blocks.FERN || block == Blocks.LARGE_FERN) {
			return "fern";
		}
		if (block == Blocks.VINE) {
			return "vine";
		}
		if (block == Blocks.CACTUS) {
			return "cactus";
		}
		if (block == Blocks.MOSS_CARPET) {
			return "moss";
		}
		return plantCategoryId(BuiltInRegistries.BLOCK.getKey(block).toString());
	}

	/** 纯函数：按块 ID 判类别（洞穴植物统一 cave）。 */
	static String plantCategoryId(String blockId) {
		return switch (blockId) {
			case "minecraft:red_mushroom", "minecraft:brown_mushroom",
			     "minecraft:cave_vines", "minecraft:cave_vines_plant",
			     "minecraft:glow_lichen", "minecraft:moss_block" -> "cave";
			default -> null;
		};
	}
```

- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): plantCategory 增加 cave 类别（洞穴植物统一）"`

---

## Task 4: CaveLifecycle——洞穴 pass + 苔藓块演化

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/eco/CaveLifecycle.java`
- Create: `src/test/java/dev/servercontent/weathering/eco/CaveLifecycleTest.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`（processChunk 调 CaveLifecycle）

- [ ] **Step 1: 写失败测试** — 新建 `CaveLifecycleTest`（纯函数）：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CaveLifecycleTest {
	@Test
	void caveHumidityAddsBonusAndClamps() {
		assertEquals(0.7, CaveLifecycle.caveHumidity(0.5, 0.2), 1e-9);
		assertEquals(1.0, CaveLifecycle.caveHumidity(0.9, 0.2), 1e-9);
		assertEquals(0.0, CaveLifecycle.caveHumidity(0.1, -0.2), 1e-9);
	}

	@Test
	void mossErodableIds() {
		assertTrue(CaveLifecycle.isMossErodableId("minecraft:stone"));
		assertTrue(CaveLifecycle.isMossErodableId("minecraft:cobblestone"));
		assertTrue(CaveLifecycle.isMossErodableId("minecraft:deepslate"));
		assertFalse(CaveLifecycle.isMossErodableId("minecraft:dirt"));
		assertFalse(CaveLifecycle.isMossErodableId("minecraft:oak_log"));
	}
}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.CaveLifecycleTest"` → FAIL（类不存在）。
- [ ] **Step 3: 实现** — 新建 `CaveLifecycle.java`：

```java
package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.MicroClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 洞穴生态 pass：cave_air 检测 + 洞穴植物 + 苔藓块侵蚀/退化。 */
public final class CaveLifecycle {
	private static final int CAVE_SCAN_DEPTH = 32;
	private CaveLifecycle() { }

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                        EcosystemEngine.Budget budget, Random rng) {
		EcoSpec.CaveSpec cave = spec.cave;
		if (cave == null || !cave.enabled || budget.spent()) {
			return 0;
		}
		int changes = 0;
		List<BlockPos> caveFloors = findCaveFloors(level, chunk);
		if (caveFloors.isEmpty()) {
			return 0;
		}
		// 洞穴湿度：取第一个洞穴地板附近的微气候 + bonus
		BlockPos sample = caveFloors.get(0);
		double humidity = caveHumidity(
			MicroClimate.sample(level, sample, spec.climate).biomeHumidity(), cave.humidityBonus);
		if (humidity < cave.minHumidity) {
			return 0; // 干洞不长
		}
		changes += growCavePlants(level, caveFloors, cave, budget, rng);
		if (spec.mossEvolution != null && spec.mossEvolution.enabled) {
			changes += mossEvolution(level, chunk, humidity, spec.mossEvolution, budget, rng);
		}
		return changes;
	}

	/** 纯函数：洞穴湿度 = 基础湿度 + bonus，clamp [0,1]。 */
	static double caveHumidity(double baseHumidity, double bonus) {
		return Math.clamp(baseHumidity + bonus, 0.0, 1.0);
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

	/** 扫描区块每列：向下找第一个 cave_air，其下方实心块即洞穴地板（返回地板表面格）。 */
	private static List<BlockPos> findCaveFloors(ServerLevel level, LevelChunk chunk) {
		List<BlockPos> result = new ArrayList<>();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top; y > top - CAVE_SCAN_DEPTH && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					if (level.getBlockState(cursor).is(Blocks.CAVE_AIR)) {
						cursor.set(minX + x, y - 1, minZ + z);
						if (level.getBlockState(cursor).isSolid()) {
							result.add(new BlockPos(minX + x, y, minZ + z));
						}
						break;
					}
				}
			}
		}
		return result;
	}

	/** 放洞穴植物：地板（蘑菇/苔藓块）、洞顶（cave_vines）、洞壁（glow_lichen）。 */
	private static int growCavePlants(ServerLevel level, List<BlockPos> caveFloors,
	                                  EcoSpec.CaveSpec cave, EcosystemEngine.Budget budget, Random rng) {
		int changes = 0;
		int limit = Math.min(cave.maxPerChunk, caveFloors.size());
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		// 地板植物
		for (int i = 0; i < limit && !budget.spent(); i++) {
			BlockPos floor = caveFloors.get(rng.nextInt(caveFloors.size()));
			if (!cave.floorPlants.isEmpty()) {
				String plantId = cave.floorPlants.get(rng.nextInt(cave.floorPlants.size()));
				Block plant = resolveBlock(plantId);
				if (plant != null) {
					cursor.set(floor);
					BlockState state = plant.defaultBlockState();
					if (level.getBlockState(floor).is(Blocks.CAVE_AIR) && state.canSurvive(level, floor)) {
						level.setBlock(floor, state, Block.UPDATE_CLIENTS);
						budget.add(1);
						changes++;
					}
				}
			}
			// 洞顶 cave_vines：找该列第一个 cave_air 上方的实心格
			if (!cave.ceilingPlants.isEmpty()) {
				String vineId = cave.ceilingPlants.get(rng.nextInt(cave.ceilingPlants.size()));
				Block vine = resolveBlock(vineId);
				if (vine != null && tryPlaceCeiling(level, floor, vine, budget)) {
					changes++;
				}
			}
		}
		// 洞壁 glow_lichen（最多 wallPlants 数量次）
		if (!cave.wallPlants.isEmpty()) {
			String lichenId = cave.wallPlants.get(rng.nextInt(cave.wallPlants.size()));
			Block lichen = resolveBlock(lichenId);
			if (lichen != null) {
				for (int i = 0; i < Math.min(4, limit) && !budget.spent(); i++) {
					BlockPos wall = caveFloors.get(rng.nextInt(caveFloors.size())).above(3);
					cursor.set(wall);
					BlockState state = lichen.defaultBlockState();
					if (state.canSurvive(level, wall) && level.getBlockState(wall).is(Blocks.CAVE_AIR)) {
						level.setBlock(wall, state, Block.UPDATE_CLIENTS);
						budget.add(1);
						changes++;
					}
				}
			}
		}
		return changes;
	}

	private static boolean tryPlaceCeiling(ServerLevel level, BlockPos floor, Block vine, EcosystemEngine.Budget budget) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = floor.getY() + 1; y < floor.getY() + 8; y++) {
			cursor.set(floor.getX(), y, floor.getZ());
			if (level.getBlockState(cursor).isSolid()) {
				BlockPos spot = cursor.below();
				BlockState state = vine.defaultBlockState();
				if (state.canSurvive(level, spot) && level.getBlockState(spot).is(Blocks.CAVE_AIR)) {
					level.setBlock(spot, state, Block.UPDATE_CLIENTS);
					budget.add(1);
					return true;
				}
			}
		}
		return false;
	}

	private static Block resolveBlock(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier == null) {
			return null;
		}
		Block block = BuiltInRegistries.BLOCK.getValue(identifier);
		return block == Blocks.AIR ? null : block;
	}

	/** 苔藓块演化：湿度≥erosionHumidity 时 #moss_replaceable → moss_block；湿度<degradeHumidity 时 moss_block → stone。 */
	private static int mossEvolution(ServerLevel level, LevelChunk chunk, double humidity,
	                                 EcoSpec.MossEvolutionSpec moss, EcosystemEngine.Budget budget, Random rng) {
		int changes = 0;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < moss.maxPerPass && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top; y > top - CAVE_SCAN_DEPTH && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				BlockState state = level.getBlockState(cursor);
				boolean erodable = state.is(BlockTags.MOSS_REPLACEABLE)
					|| isMossErodableId(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
				if (humidity >= moss.erosionHumidity && erodable && rng.nextDouble() < moss.erosionRate) {
					level.setBlock(cursor, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					budget.add(1);
					changes++;
				} else if (humidity < moss.degradeHumidity && state.is(Blocks.MOSS_BLOCK)) {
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

  **注意核实 26.2 API**：`BlockTags.MOSS_REPLACEABLE` 是否存在（`#minecraft:moss_replaceable`）；`Blocks.CAVE_AIR`/`CAVE_VINES`/`CAVE_VINES_PLANT`/`GLOW_LICHEN`/`MOSS_BLOCK`。若有出入，适配为能编译的实现（`isMossErodableId` 兜底）。

  `EcosystemEngine.processChunk` 末尾（CactusLifecycle 之后）加 `changes += CaveLifecycle.apply(level, chunk, cell, spec, budget, rng);`。

- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 洞穴生态 pass（cave_air + 洞穴植物 + 苔藓块演化）"`

---

## Task 5: 温室苔藓看湿度

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/CoverLayers.java`
- Test: 无新纯函数（苔藓逻辑 ServerLevel 依赖，实机验证）

- [ ] **Step 1: 读现状** — `CoverLayers.applyMoss` 当前用 `cell.humidityEnergy >= mossSpec.minHumidityEnergy` 门控生长、`cell.moistureStress >= mossSpec.decayMinStress` 触发消退。温室 spot（密闭+亮）的苔藓应由**局部湿度**决定，而非区块能量。
- [ ] **Step 2: 实现** — 在 `applyMoss` 的生长门控与消退门控里，加温室局部湿度覆盖：

```java
		// 温室 spot：局部湿度决定苔藓（复用 findMossSpot 附近的湿度判定）
		boolean inGreenhouse = false;
		// ... 在找到 spot 后判断是否温室（复用 Reachability.isGreenhouseSpot + light）...
		double effectiveHumidity = inGreenhouse
			? Math.max(cell.humidityEnergy / 1000.0, cell.moistureStress)  // 温室局部湿度近似
			: (cell.humidityEnergy >= mossSpec.minHumidityEnergy ? 1.0 : 0.0);
```

  **简化实现**：温室 spot 的苔藓生长门控改为「局部湿度 ≈ 该列附近水/微气候」——若实现复杂，可先用「温室 spot 湿度 = cell.humidityEnergy + 0.3（温室天然偏湿）」近似，实机调。实现者根据 `applyMoss` 现状做出合理的最小改动，确保：湿温室长苔藓、干温室苔藓消退。`moss.decayRate`/`decayMinStress` 逻辑保留。
- [ ] **Step 3: 编译 + 全量 `./gradlew.bat test`**（预期绿，无新逻辑回归）。
- [ ] **Step 4: 提交**：`git commit -m "feat(eco): 温室苔藓由湿度决定"`

---

## 自审清单

- **规格覆盖**：§3 cave_air→Task 4；§4 湿度加成→Task 4（caveHumidity 纯函数）；§5 cave 类别→Task 3 + Task 4 放置；§6 苔藓演化→Task 4；§7 温室苔藓→Task 5；§8 配置→Task 1/2；§9 校验→Task 2；§10 接线→Task 3/4/5；§11 测试→各任务。无缺口。
- **占位符扫描**：全部步骤含可执行代码。Task 5 苔藓局部湿度实现较开放——标注「实现者合理最小改动」，属有意为之（ServerLevel 依赖 + 实机调）。
- **类型一致性**：`CaveSpec.humidityBonus/minHumidity/maxPerChunk/floorPlants/ceilingPlants/wallPlants`；`MossEvolutionSpec.erosionHumidity/degradeHumidity/erosionRate/maxPerPass`；`CaveLifecycle.caveHumidity(double,double)`/`isMossErodableId(String)`；`EcosystemEngine.plantCategoryId(String)`；`MicroClimate.sample(level,pos,climateSpec)` 返回 `biomeHumidity()`。
