# 温室实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 玩家建造的密闭空间（温室）能通过内部光照/水源/热源调节微气候，让植物在里面生长（生长随温湿度变化，不改群系大分类）。

**Architecture:** 在 `Reachability` 上叠温室豁免（密闭+光≥阈值→允许生长）；`MicroClimate` 增加热源检测（MC tag）与水源表面积统计，喂给现有 sunEnergy/humidityEnergy，状态机自然迁移。全部数据驱动、可热重载。

**Tech Stack:** Minecraft 26.2 / Fabric（Loom）、Yarn 映射、Gson 配置、JUnit 5。构建命令必须显式设 `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"`。

**前置文档：** 设计规格 `docs/superpowers/specs/2026-08-01-greenhouse-design.md`。

---

## 文件结构

**修改：**
- `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java` — `ReachabilitySpec.greenhouseMinLight` + 新 `ClimateSpec` + `climate` 字段 + `replaceWith`
- `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java` — `greenhouseMinLight`/`climate` 校验
- `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java` — 两处 `MicroClimate.sample` 调用点加 `spec.climate`；`reachabilityBlocked` 加温室豁免
- `src/main/java/dev/servercontent/weathering/MicroClimate.java` — 热源检测 + 水源表面积 + `ClimateSpec` 参数 + 纯函数
- `src/main/java/dev/servercontent/weathering/eco/Reachability.java` — `isGreenhouseSpot` 纯函数
- `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json` — `greenhouseMinLight` + `climate` 段

**测试（修改/新建）：**
- `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java` — 温室/气候配置解析
- `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java` — 校验
- `src/test/java/dev/servercontent/weathering/eco/ReachabilityTest.java` — `isGreenhouseSpot`
- `src/test/java/dev/servercontent/weathering/MicroClimateTest.java`（新建）— 热源/水面纯函数

---

## Task 1: EcoSpec——greenhouseMinLight + ClimateSpec

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 加：

```java
	@Test
	void parsesGreenhouseAndClimateConfig() {
		String json = """
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "reachability": {"enabled": true, "floodRadius": 10, "greenhouseMinLight": 9},
			 "climate": {"heatTags": ["#minecraft:campfires"], "heatBonus": 0.2,
			             "waterPerBlockHumidity": 0.1, "waterRadius": 6}}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertEquals(9, spec.reachability.greenhouseMinLight);
		assertEquals("#minecraft:campfires", spec.climate.heatTags.get(0));
		assertEquals(0.2, spec.climate.heatBonus, 1e-9);
		assertEquals(0.1, spec.climate.waterPerBlockHumidity, 1e-9);
		assertEquals(6, spec.climate.waterRadius);
	}
```

  同时在 `parsesMinimalConfigFromJson` 末尾追加 `assertNull(spec.climate, "缺省的可选节应为 null");`

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoSpecTest"` → FAIL（字段不存在）。
- [ ] **Step 3: 实现** — `EcoSpec.ReachabilitySpec` 加：

```java
	public static final class ReachabilitySpec {
		public boolean enabled = true;
		public int floodRadius = 10;
		public int greenhouseMinLight = 7;
	}
```

  `EcoSpec` 末尾新增（`AnimalsSpec` 之后）：

```java
	public static final class ClimateSpec {
		public List<String> heatTags = new ArrayList<>();
		public double heatBonus = 0.15;
		public double heatBonusMax = 0.6;
		public int heatRadius = 4;
		public double waterPerBlockHumidity = 0.05;
		public double waterHumidityMax = 0.30;
		public int waterRadius = 4;
	}
```

  顶层加字段 `public ClimateSpec climate;`（与 animals 等可选节并列），`replaceWith` 加 `this.climate = next.climate;`。

- [ ] **Step 4: 运行确认通过**（同 Step 2，Expected: BUILD SUCCESSFUL）。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 温室/气候配置段（greenhouseMinLight + ClimateSpec）"`

---

## Task 2: EcoConfig 校验 + 默认配置

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoConfigTest 加：

```java
	@Test
	void invalidClimateFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "climate": {"heatBonus": -0.1}}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidGreenhouseLightFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "reachability": {"enabled": true, "floodRadius": 10, "greenhouseMinLight": 16}}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.EcoConfigTest"` → FAIL（未校验）。
- [ ] **Step 3: 实现** — `EcoConfig.validate` 加（reachability 校验处附近加 greenhouseMinLight；末尾加 climate）：

```java
		if (spec.reachability != null) {
			if (spec.reachability.greenhouseMinLight < 0 || spec.reachability.greenhouseMinLight > 15) {
				errors.add("reachability.greenhouseMinLight 超出 [0,15]");
			}
		}
		if (spec.climate == null) {
			spec.climate = new EcoSpec.ClimateSpec();
		}
		if (spec.climate.heatBonus < 0.0) {
			errors.add("climate.heatBonus 不能为负");
		}
		if (spec.climate.heatBonusMax < 0.0) {
			errors.add("climate.heatBonusMax 不能为负");
		}
		if (spec.climate.heatRadius < 1) {
			errors.add("climate.heatRadius 至少为 1");
		}
		if (spec.climate.waterPerBlockHumidity < 0.0) {
			errors.add("climate.waterPerBlockHumidity 不能为负");
		}
		if (spec.climate.waterHumidityMax < 0.0) {
			errors.add("climate.waterHumidityMax 不能为负");
		}
		if (spec.climate.waterRadius < 1) {
			errors.add("climate.waterRadius 至少为 1");
		}
		if (spec.climate.heatTags != null) {
			for (String tag : spec.climate.heatTags) {
				if (tag == null || tag.isBlank()) {
					errors.add("climate.heatTags 存在空项");
				}
			}
		}
```

  两个 JSON（默认 + run 配置）：
  - `"reachability"` 改为 `{ "enabled": true, "floodRadius": 10, "greenhouseMinLight": 7 }`
  - 新增顶层 `"climate"` 段：
  ```json
  "climate": {
    "heatTags": ["#minecraft:campfires", "#minecraft:fire", "#minecraft:lanterns", "#minecraft:torches"],
    "heatBonus": 0.15, "heatBonusMax": 0.6, "heatRadius": 4,
    "waterPerBlockHumidity": 0.05, "waterHumidityMax": 0.30, "waterRadius": 4
  },
  ```

- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`（`EcosystemDefaultTest` 验证默认配置）。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 温室/气候配置校验与默认值"`。注意 `run/config/weathering/ecosystem.json` gitignored，只改磁盘不提交。

---

## Task 3: MicroClimate——热源 + 水源表面积 + ClimateSpec 参数

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/MicroClimate.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`（两处 `MicroClimate.sample` 调用点）
- Create: `src/test/java/dev/servercontent/weathering/MicroClimateTest.java`

- [ ] **Step 1: 写失败测试** — 新建 `MicroClimateTest`：

```java
package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoSpec;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MicroClimateTest {
	private static EcoSpec.ClimateSpec climate() {
		return new EcoSpec.ClimateSpec();
	}

	@Test
	void heatBonusTotalCapsAtMax() {
		EcoSpec.ClimateSpec c = climate();
		c.heatBonus = 0.15;
		c.heatBonusMax = 0.6;
		assertEquals(0.0, MicroClimate.heatBonusTotal(0, c), 1e-9);
		assertEquals(0.45, MicroClimate.heatBonusTotal(3, c), 1e-9);
		assertEquals(0.6, MicroClimate.heatBonusTotal(10, c), 1e-9);
		assertEquals(0.0, MicroClimate.heatBonusTotal(3, null), 1e-9);
	}

	@Test
	void waterHumidityScalesWithSurfaceAreaAndCaps() {
		EcoSpec.ClimateSpec c = climate();
		c.waterPerBlockHumidity = 0.05;
		c.waterHumidityMax = 0.30;
		assertEquals(0.0, MicroClimate.waterHumidity(0, c), 1e-9);
		assertEquals(0.25, MicroClimate.waterHumidity(5, c), 1e-9);
		assertEquals(0.30, MicroClimate.waterHumidity(10, c), 1e-9);
		assertEquals(0.0, MicroClimate.waterHumidity(5, null), 1e-9);
	}
}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.MicroClimateTest"` → FAIL（方法不存在）。
- [ ] **Step 3: 实现** — 重写 `MicroClimate.java`：

```java
package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.Set;

public record MicroClimate(
	double temperature,
	double biomeHumidity,
	int light,
	boolean raining,
	int waterSurfaceArea,
	double longTermHumidity
) {
	private static final int DEFAULT_RADIUS = 4;

	public static MicroClimate sample(ServerLevel level, BlockPos pos, EcoSpec.ClimateSpec climate) {
		Biome biome = level.getBiome(pos).value();
		double altitudeCooling = Math.max(0, pos.getY() - (level.getSeaLevel() + 17)) * 0.00125;
		double heat = heatBonusTotal(countHeat(level, pos, climate), climate);
		double temperature = Math.clamp(biome.getBaseTemperature() - altitudeCooling + heat, -0.5, 2.0);
		boolean raining = level.isRainingAt(pos);
		int waterSurface = waterSurfaceArea(level, pos, waterRadius(climate));
		double biomeHumidity = biome.hasPrecipitation() ? 0.58 : 0.14;
		biomeHumidity -= Math.max(0.0, temperature - 0.9) * 0.18;
		if (raining) {
			biomeHumidity += 0.30;
		}
		biomeHumidity += waterHumidity(waterSurface, climate);
		int light = Math.max(level.getBrightness(LightLayer.SKY, pos), level.getBrightness(LightLayer.BLOCK, pos));
		double longTermHumidity = biome.hasPrecipitation() ? 0.55 : 0.12;
		return new MicroClimate(
			temperature,
			Math.clamp(biomeHumidity, 0.0, 1.0),
			light,
			raining,
			waterSurface,
			longTermHumidity
		);
	}

	/** 纯函数：热源总加成（封顶）。 */
	static double heatBonusTotal(int heatCount, EcoSpec.ClimateSpec climate) {
		if (climate == null || heatCount <= 0) {
			return 0.0;
		}
		return Math.min(climate.heatBonusMax, heatCount * climate.heatBonus);
	}

	/** 纯函数：水面表面积湿度加成（封顶）。 */
	static double waterHumidity(int surfaceArea, EcoSpec.ClimateSpec climate) {
		if (climate == null || surfaceArea <= 0) {
			return 0.0;
		}
		return Math.min(climate.waterHumidityMax, surfaceArea * climate.waterPerBlockHumidity);
	}

	private static int waterRadius(EcoSpec.ClimateSpec climate) {
		return climate != null && climate.waterRadius > 0 ? climate.waterRadius : DEFAULT_RADIUS;
	}

	/** 统计半径内热源方块数（heatTags 解析为方块集合）。 */
	private static int countHeat(ServerLevel level, BlockPos origin, EcoSpec.ClimateSpec climate) {
		if (climate == null || climate.heatTags == null || climate.heatTags.isEmpty()) {
			return 0;
		}
		int radius = climate.heatRadius > 0 ? climate.heatRadius : DEFAULT_RADIUS;
		Set<Block> heatBlocks = resolveHeatBlocks(climate);
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dy = -radius; dy <= radius; dy++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > radius) {
						continue;
					}
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					if (heatBlocks.contains(level.getBlockState(cursor).getBlock())) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 解析 heatTags：`#tag` 前缀按 tag 展开，否则按块 ID。 */
	private static Set<Block> resolveHeatBlocks(EcoSpec.ClimateSpec climate) {
		Set<Block> result = new HashSet<>();
		for (String ref : climate.heatTags) {
			if (ref == null || ref.isBlank()) {
				continue;
			}
			if (ref.startsWith("#")) {
				Identifier id = Identifier.tryParse(ref.substring(1));
				if (id != null) {
					BuiltInRegistries.BLOCK.getTag(TagKey.create(Registry.BLOCK_REGISTRY, id))
						.ifPresent(tag -> tag.forEach(result::add));
				}
			} else {
				Identifier id = Identifier.tryParse(ref);
				if (id != null) {
					Block block = BuiltInRegistries.BLOCK.getValue(id);
					if (block != Blocks.AIR) {
						result.add(block);
					}
				}
			}
		}
		return result;
	}

	/** 统计半径内暴露的水面格数（水方块上方是空气）。 */
	private static int waterSurfaceArea(ServerLevel level, BlockPos origin, int radius) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (Math.abs(dx) + Math.abs(dz) > radius) {
					continue;
				}
				int x = origin.getX() + dx;
				int z = origin.getZ() + dz;
				for (int y = origin.getY() + radius; y >= origin.getY() - radius; y--) {
					cursor.set(x, y, z);
					if (level.getFluidState(cursor).is(FluidTags.WATER)) {
						if (level.getBlockState(cursor.above()).isAir()) {
							count++;
						}
						break; // 每列最多一格
					}
				}
			}
		}
		return count;
	}
}
```

  **注意核实 26.2 API**：`TagKey.create`、`Registry.BLOCK_REGISTRY`、`BuiltInRegistries.BLOCK.getTag(...)` 返回 `Optional<Tag<Block>>`（`Tag` 可 `forEach`/迭代）。若有出入，适配为能编译的实现。`nearWater` 字段删除、`waterSurfaceArea` 取代——先 grep 确认 `MicroClimate` 的 `nearWater` 无外部引用；若有，同步改。

  `EcosystemEngine` 两处调用点改：`MicroClimate.sample(level, center, spec.climate)`（line 138）与 `MicroClimate.sample(level, center, spec.climate).longTermHumidity()`（line 109）。`spec` 是引擎字段，直接可用。

- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): MicroClimate 热源检测 + 水源表面积 + climate 参数"`

---

## Task 4: 温室豁免（reachabilityBlocked + isGreenhouseSpot）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/Reachability.java`、`src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Test: `src/test/java/dev/servercontent/weathering/eco/ReachabilityTest.java`

- [ ] **Step 1: 写失败测试** — ReachabilityTest 加：

```java
	@Test
	void greenhouseSpotRequiresEnclosedAndLit() {
		assertTrue(Reachability.isGreenhouseSpot(false, 10, 7));
		assertFalse(Reachability.isGreenhouseSpot(false, 3, 7));
		assertFalse(Reachability.isGreenhouseSpot(true, 10, 7));
		assertFalse(Reachability.isGreenhouseSpot(true, 3, 7));
	}
```

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.ReachabilityTest"` → FAIL（方法不存在）。
- [ ] **Step 3: 实现** — `Reachability` 加：

```java
	/** 温室判定：密闭（洪泛失败）+ 光照 ≥ minLight → 温室（允许生长）。 */
	public static boolean isGreenhouseSpot(boolean floodReachable, int light, int minLight) {
		return !floodReachable && light >= minLight;
	}
```

  `EcosystemEngine.reachabilityBlocked` 改为：

```java
	/** 可达性检查：密封结构（房子）内的生长点不可达则阻止放置；密闭但光照充足的温室豁免。同列洪泛结果 pass 内缓存。 */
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
		if (reachable) {
			return false;
		}
		// 密闭空间：光照充足 → 温室 → 允许生长
		int minLight = spec.reachability.greenhouseMinLight;
		if (minLight <= 0) {
			return true;
		}
		int light = Math.max(
			level.getBrightness(net.minecraft.world.level.LightLayer.SKY, spot),
			level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, spot)
		);
		return !Reachability.isGreenhouseSpot(reachable, light, minLight);
	}
```

- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 温室豁免（密闭+亮→允许生长）"`

---

### Task 5: 温室绕过状态机（方案 C，greenhousePattern）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`、`src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`、`src/main/java/dev/servercontent/weathering/eco/EcosystemEngine.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`、`run/config/weathering/ecosystem.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcoSpecTest.java`、`src/test/java/dev/servercontent/weathering/eco/EcoConfigTest.java`

- [ ] **Step 1: 写失败测试** — EcoSpecTest 加断言：`parsesGreenhouseAndClimateConfig` 里加 `assertArrayEquals(new String[]{"grass","flower","fern"}, spec.reachability.greenhousePattern.toArray());`。EcoConfigTest 加 `blankGreenhousePatternFails`（`greenhousePattern: [""]` → 非空）。新建 `GreenhouseTargetsTest`（放 `eco` 包）：

```java
package dev.servercontent.weathering.eco;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class GreenhouseTargetsTest {
	@Test
	void resolveSelectorsToDefaultBlocks() {
		List<Block> targets = EcosystemEngine.resolveGreenhouseTargets(List.of("grass", "flower", "fern"));
		assertEquals(3, targets.size());
		assertTrue(targets.contains(Blocks.SHORT_GRASS));
		assertTrue(targets.contains(Blocks.POPPY));
		assertTrue(targets.contains(Blocks.FERN));
	}

	@Test
	void specificIdsResolve() {
		List<Block> targets = EcosystemEngine.resolveGreenhouseTargets(List.of("minecraft:red_mushroom"));
		assertEquals(1, targets.size());
		assertEquals(Blocks.RED_MUSHROOM, targets.get(0));
	}
}
```

  注意：`Blocks.POPPY`/`Blocks.RED_MUSHROOM` 在纯 JUnit 可能触发注册表初始化异常——若报 `ExceptionInInitializerError`，改用纯逻辑测试：`resolveGreenhouseTargets` 拆出 `greenhouseSelectorBlock(String selector)` 返回 String（块 ID），测试断言字符串映射（`"grass"→"minecraft:short_grass"` 等），不触注册表。

- [ ] **Step 2: 运行确认失败**：`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.GreenhouseTargetsTest"` → FAIL（方法不存在）。
- [ ] **Step 3: 实现** —
  - `EcoSpec.ReachabilitySpec` 加 `public List<String> greenhousePattern = new ArrayList<>(List.of("grass", "flower", "fern"));`（`java.util.List` 已 import）。
  - `EcoConfig.validate`：greenhousePattern 每项非空：
  ```java
  		if (spec.reachability != null && spec.reachability.greenhousePattern != null) {
  			for (String p : spec.reachability.greenhousePattern) {
  				if (p == null || p.isBlank()) {
  					errors.add("reachability.greenhousePattern 存在空项");
  				}
  			}
  		}
  ```
  - `EcosystemEngine` 加静态纯函数：
  ```java
  	/** 解析温室图案：类选择器映射默认方块，具体 ID 直接解析。 */
  	static List<Block> resolveGreenhouseTargets(List<String> pattern) {
  		List<Block> result = new ArrayList<>();
  		if (pattern == null) {
  			return result;
  		}
  		for (String id : pattern) {
  			Block block = switch (id) {
  				case "grass" -> Blocks.SHORT_GRASS;
  				case "flower" -> Blocks.POPPY;
  				case "fern" -> Blocks.FERN;
  				case "vine" -> Blocks.VINE;
  				case "cactus" -> Blocks.CACTUS;
  				case "moss" -> Blocks.MOSS_CARPET;
  				default -> {
  					Identifier identifier = Identifier.tryParse(id);
  					yield identifier != null ? BuiltInRegistries.BLOCK.getValue(identifier) : null;
  				}
  			};
  			if (block != null && block != Blocks.AIR) {
  				result.add(block);
  			}
  		}
  		return result;
  	}
  ```
  - `applyVegetation` 重构：循环里每个 spot 先判断是否温室（密闭+亮），是则用 `greenhouseTargets`（resolveGreenhouseTargets(spec.reachability.greenhousePattern)），否则用区块状态 targets + `reachabilityBlocked`。关键改动：
  ```java
  		List<Block> greenhouseTargets = spec.reachability != null && spec.reachability.greenhousePattern != null
  			? resolveGreenhouseTargets(spec.reachability.greenhousePattern) : List.of();
  		...
  		for (int attempt = 0; attempt < 8 && !budget.spent(); attempt++) {
  			int x = minX + rng.nextInt(16);
  			int z = minZ + rng.nextInt(16);
  			BlockPos spot;
  			boolean spotHasFlora = false;
  			if (overBudget) {
  				spot = findExistingFlora(level, chunk, x, z, floraFilter);
  				spotHasFlora = spot != null;
  			} else {
  				spot = findGrowthSpot(level, x, z, dirtSurface);
  			}
  			if (spot == null) continue;
  			// 温室 spot：密闭+亮 → 用温室图案，绕过状态机
  			if (isGreenhouseSpot(level, spot, reachCache)) {
  				if (greenhouseTargets.isEmpty()) continue;
  				Block targetBlock = greenhouseTargets.get(rng.nextInt(greenhouseTargets.size()));
  				cursor.set(spot);
  				if (placeTarget(level, cursor, targetBlock, budget)) {
  					changes++;
  				}
  				continue;
  			}
  			if (reachabilityBlocked(level, spot, reachCache)) continue;
  			GrowthMode mode = decideGrowth(existing, densityTarget, spotHasFlora);
  			if (mode == GrowthMode.SKIP) continue;
  			Block targetBlock = pickTarget(targets, archetype.scale, rng);
  			cursor.set(spot);
  			if (placeTarget(level, cursor, targetBlock, budget)) {
  				if (mode == GrowthMode.ADD) existing++;
  				if (existing >= densityTarget) overBudget = true;
  				changes++;
  			}
  		}
  ```
  - 加私有 `isGreenhouseSpot(level, spot, reachCache)`：密闭（洪泛失败，复用 reachCache）+ 光 ≥ greenhouseMinLight：
  ```java
  	/** 温室 spot：密闭（洪泛失败）+ 光 ≥ minLight。复用 reachCache 的洪泛结果。 */
  	private boolean isGreenhouseSpot(ServerLevel level, BlockPos spot, java.util.Map<Long, Boolean> reachCache) {
  		if (spec.reachability == null || !spec.reachability.enabled) {
  			return false;
  		}
  		int minLight = spec.reachability.greenhouseMinLight;
  		if (minLight <= 0) {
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
  		if (reachable) {
  			return false;
  		}
  		int light = Math.max(
  			level.getBrightness(net.minecraft.world.level.LightLayer.SKY, spot),
  			level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, spot)
  		);
  		return Reachability.isGreenhouseSpot(reachable, light, minLight);
  	}
  ```
  现有的 `reachabilityBlocked` 保持不变（它也做同样的密闭+光检查并返回是否拦截）。`greenhouseTargets` 不参与 `existing`/密度计数（温室绕过密度模型，由 8 attempts/pass 自然限界）。
  - 两个 JSON：reachability 加 `"greenhousePattern": ["grass", "flower", "fern"]`。
- [ ] **Step 4: 运行确认通过**（同 Step 2）+ 全量 `./gradlew.bat test`。
- [ ] **Step 5: 提交**：`git commit -m "feat(eco): 温室绕过状态机（greenhousePattern 生长）"`。注意 `run/config/weathering/ecosystem.json` gitignored 只改磁盘。

---

## 自审清单

- **规格覆盖**：§2.1 温室判定→Task 4；§3 热源→Task 3；§4 水源表面积→Task 3；§5 配置→Task 1/2；§6 校验→Task 2；§7 接线→Task 3/4；§8 测试→各任务。无缺口。
- **占位符扫描**：全部步骤含可执行代码。
- **类型一致性**：`isGreenhouseSpot(boolean,int,int)`；`MicroClimate.sample(level,pos,ClimateSpec)`；`MicroClimate.heatBonusTotal(int,ClimateSpec)`/`waterHumidity(int,ClimateSpec)`；`ReachabilitySpec.greenhouseMinLight`；`ClimateSpec.heatTags/heatBonus/heatBonusMax/heatRadius/waterPerBlockHumidity/waterHumidityMax/waterRadius`。
