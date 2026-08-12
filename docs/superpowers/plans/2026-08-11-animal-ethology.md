# 动物行为学扩展（寿命+饮食分化+捕食链）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给 weathering 加三块动物行为学：A 寿命系统（新 longevity 基因，老死，驯服豁免）、B 物种饮食分化（原版标签错开觅食）、C 捕食链改进（补狐狸、不猎幼崽、群体狩猎）。

**Architecture:** 照现有三件套（AnimalData 持久 → AnimalGenetics 纯函数 → 各 goal/mixin 生效）。A 用新 `LifespanModel` 纯函数类承载可测逻辑，`AnimalBehavior.tick` 驱动；B 用新 `DietMatcher` 纯函数 + `ForageGoal` 过滤；C 改 `HuntGoal`。全部配置走 `ecosystem.json` + 热重载。

**Tech Stack:** Java 26 / Fabric / Gson / JUnit。`JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat`。

**参考 spec:** `docs/superpowers/specs/2026-08-11-animal-ethology-design.md`

---

## Part A: 寿命系统

### Task A1: AnimalData 新增 longevity 基因 + lifeTicks

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalData.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/AnimalDataNbtTest.java`

- [ ] **Step 1: 写失败测试**（在 `AnimalDataNbtTest.java` 加）
```java
	@Test
	void longevityAndLifeTicksRoundTrip() {
		AnimalData data = new AnimalData();
		data.longevityA = 0.9; data.longevityB = 0.3;
		data.lifeTicks = 12345.0;
		AnimalData loaded = AnimalData.fromNbt(data.toNbt());
		assertEquals(0.9, loaded.longevityA, 1e-9);
		assertEquals(0.3, loaded.longevityB, 1e-9);
		assertEquals(12345.0, loaded.lifeTicks, 1e-9);
	}

	@Test
	void oldSaveWithoutLongevityDefaults() {
		CompoundTag old = new CompoundTag(); // 只有旧基因键
		old.putDouble("satiety", 0.5);
		old.putDouble("sizeA", 0.5); old.putDouble("sizeB", 0.5);
		AnimalData loaded = AnimalData.fromNbt(old);
		assertEquals(0.5, loaded.longevityA, 1e-9);
		assertEquals(0.0, loaded.lifeTicks, 1e-9);
	}
```

- [ ] **Step 2: 运行确认失败**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.AnimalDataNbtTest"
```

- [ ] **Step 3: 实现** —— 在 `AnimalData.java` 现有 `sensesA/B` 后加：
```java
	public double longevityA = 0.5, longevityB = 0.5;
	/** 已存活 tick（寿命计数）。 */
	public double lifeTicks = 0.0;
```
在 `sensesPhenotype()` 后加：
```java
	public double longevityPhenotype() { return (longevityA + longevityB) / 2.0; }
```
`toNbt()` 加 `tag.putDouble("longevityA", longevityA); tag.putDouble("longevityB", longevityB); tag.putDouble("lifeTicks", lifeTicks);`
`fromNbt()` 加 `data.longevityA = tag.getDoubleOr("longevityA", data.longevityA); data.longevityB = tag.getDoubleOr("longevityB", data.longevityB); data.lifeTicks = tag.getDoubleOr("lifeTicks", data.lifeTicks);`

- [ ] **Step 4: 运行确认通过**
- [ ] **Step 5: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/AnimalData.java src/test/java/dev/servercontent/weathering/animal/AnimalDataNbtTest.java && git commit -m "feat(weathering): AnimalData 新增 longevity 基因 + lifeTicks 寿命计数"
```

---

### Task A2: AnimalGenetics longevity 遗传 + 表型公式

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalGenetics.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/AnimalGeneticsTest.java`

- [ ] **Step 1: 写失败测试**（`AnimalGeneticsTest.java` 加）
```java
	@Test
	void longevityWildAndInherit() {
		AnimalData data = new AnimalData();
		AnimalGenetics.wild(data, RandomSource.create(42), 0.2, 0.8);
		assertTrue(data.longevityA >= 0.2 && data.longevityA <= 0.8);
		assertTrue(data.longevityB >= 0.2 && data.longevityB <= 0.8);
		AnimalData mother = new AnimalData(); mother.longevityA = 0.9; mother.longevityB = 0.9;
		AnimalData father = new AnimalData(); father.longevityA = 0.1; father.longevityB = 0.1;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(1), 0.0, 0.0);
		assertTrue(child.longevityA == 0.9 || child.longevityA == 0.1);
	}

	@Test
	void longevityScale() {
		assertEquals(0.5, AnimalGenetics.longevityScale(0.0, 0.5, 1.5), 1e-9);
		assertEquals(1.0, AnimalGenetics.longevityScale(0.5, 0.5, 1.5), 1e-9);
		assertEquals(1.5, AnimalGenetics.longevityScale(1.0, 0.5, 1.5), 1e-9);
	}
```

- [ ] **Step 2: 运行确认失败**
- [ ] **Step 3: 实现** —— `wild()` 末尾加 `data.longevityA = rand(rng,min,max); data.longevityB = rand(rng,min,max);`；`inherit()` 末尾加 `child.longevityA = allele(mother.longevityA,father.longevityA,rng,mutationRate,mutationMagnitude); child.longevityB = allele(mother.longevityB,father.longevityB,rng,mutationRate,mutationMagnitude);`；`sensesBonus` 后加：
```java
	/** 长寿基因 → 寿命倍率（0 长寿→min，1→max）。 */
	public static double longevityScale(double longevity, double min, double max) {
		return min + (max - min) * Math.clamp(longevity, 0.0, 1.0);
	}
```
- [ ] **Step 4: 运行确认通过**
- [ ] **Step 5: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/AnimalGenetics.java src/test/java/dev/servercontent/weathering/animal/AnimalGeneticsTest.java && git commit -m "feat(weathering): AnimalGenetics 新增 longevity 遗传 + longevityScale 公式"
```

---

### Task A3: LifespanModel 纯函数 + LifespanSpec 配置

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/animal/LifespanModel.java`
- Create: `src/test/java/dev/servercontent/weathering/animal/LifespanModelTest.java`
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`（BehaviorSpec 加 lifespan）
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoConfig.java`（校验）
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/LifespanSpecTest.java`

- [ ] **Step 1: 写失败测试**
新建 `src/test/java/dev/servercontent/weathering/animal/LifespanModelTest.java`：
```java
package dev.servercontent.weathering.animal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LifespanModelTest {
	@Test
	void maxTicksFromBaseAndScale() {
		assertEquals(60000L, LifespanModel.maxTicks(60000, 1.0));
		assertEquals(90000L, LifespanModel.maxTicks(60000, 1.5));
		assertEquals(30000L, LifespanModel.maxTicks(60000, 0.5));
	}

	@Test
	void isOldAtOldFraction() {
		long max = 60000L;
		assertFalse(LifespanModel.isOld(0, max, 0.8));
		assertFalse(LifespanModel.isOld(47000, max, 0.8));
		assertTrue(LifespanModel.isOld(48000, max, 0.8));
		assertTrue(LifespanModel.isOld(60000, max, 0.8));
	}

	@Test
	void lifespanReached() {
		assertFalse(LifespanModel.lifespanReached(59999, 60000));
		assertTrue(LifespanModel.lifespanReached(60000, 60000));
	}
}
```
新建 `src/test/java/dev/servercontent/weathering/eco/LifespanSpecTest.java`：
```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LifespanSpecTest {
	@Test
	void defaultsPresent() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec);
		assertEquals(true, spec.behavior.lifespan.enabled);
		assertEquals(60000L, spec.behavior.lifespan.baseTicks);
		assertEquals(0.5, spec.behavior.lifespan.longevityMin, 1e-9);
		assertEquals(1.5, spec.behavior.lifespan.longevityMax, 1e-9);
		assertEquals(true, spec.behavior.lifespan.tamedExempt);
		assertEquals(0.8, spec.behavior.lifespan.oldFraction, 1e-9);
		assertEquals(0.2, spec.behavior.lifespan.oldHpDrainPerSecond, 1e-9);
	}

	@Test
	void jsonOverrides() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"lifespan\":{\"baseTicks\":120000,\"longevityMax\":2.0}}}");
		EcoConfig.validate(spec);
		assertEquals(120000L, spec.behavior.lifespan.baseTicks);
		assertEquals(2.0, spec.behavior.lifespan.longevityMax, 1e-9);
		assertEquals(0.5, spec.behavior.lifespan.longevityMin, 1e-9); // 未覆盖保默认
	}
}

- [ ] **Step 2: 运行确认失败**（类不存在/字段不存在）
- [ ] **Step 3: 实现 LifespanModel**
```java
package dev.servercontent.weathering.animal;

/** 寿命纯函数：maxTicks / 老年判定 / 到寿判定。 */
public final class LifespanModel {
	private LifespanModel() {
	}

	/** 实际寿命 tick = baseTicks × longevity 倍率。 */
	public static long maxTicks(long baseTicks, double scale) {
		return Math.max(1L, (long) (baseTicks * scale));
	}

	/** 是否已入老年期（lifeTicks 达 maxTicks × oldFraction）。 */
	public static boolean isOld(double lifeTicks, long maxTicks, double oldFraction) {
		return lifeTicks >= maxTicks * Math.clamp(oldFraction, 0.0, 1.0);
	}

	/** 是否已到寿（应自然死亡）。 */
	public static boolean lifespanReached(double lifeTicks, long maxTicks) {
		return lifeTicks >= maxTicks;
	}
}
```
- [ ] **Step 4: 实现 LifespanSpec** —— `EcoSpec.BehaviorSpec` 加 `public LifespanSpec lifespan = new LifespanSpec();`，嵌套类：
```java
	/** 寿命系统。 */
	public static final class LifespanSpec {
		public boolean enabled = true;
		/** 通用基础寿命（tick，约 50 分钟现实）。 */
		public long baseTicks = 60000;
		public double longevityMin = 0.5;
		public double longevityMax = 1.5;
		/** 驯服宠物豁免老死。 */
		public boolean tamedExempt = true;
		/** 存活超此比例入老年期。 */
		public double oldFraction = 0.8;
		/** 老年期每秒掉血。 */
		public double oldHpDrainPerSecond = 0.2;
	}
```
- [ ] **Step 5: EcoConfig 校验**（behavior 区加）：
```java
		if (behavior.lifespan != null) {
			if (behavior.lifespan.baseTicks < 1)
				errors.add("behavior.lifespan.baseTicks 必须 ≥1");
			if (behavior.lifespan.longevityMin > behavior.lifespan.longevityMax)
				errors.add("behavior.lifespan.longevity 区间非法");
			if (behavior.lifespan.oldFraction < 0.0 || behavior.lifespan.oldFraction > 1.0)
				errors.add("behavior.lifespan.oldFraction 超出 [0,1]");
		}
```
- [ ] **Step 6: ecosystem-default.json** behavior 段加 `"lifespan": { "enabled": true, "baseTicks": 60000, "longevityMin": 0.5, "longevityMax": 1.5, "tamedExempt": true, "oldFraction": 0.8, "oldHpDrainPerSecond": 0.2 }`
- [ ] **Step 7: 运行确认通过**
- [ ] **Step 8: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/LifespanModel.java src/test/java/dev/servercontent/weathering/animal/LifespanModelTest.java src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/main/java/dev/servercontent/weathering/eco/EcoConfig.java src/main/resources/weathering/ecosystem-default.json src/test/java/dev/servercontent/weathering/eco/LifespanSpecTest.java && git commit -m "feat(weathering): LifespanModel 纯函数 + LifespanSpec 配置"
```

---

### Task A4: AnimalBehavior 寿命 tick（计数/老年/老死）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java`

> 说明：本文件已有 `tick(Animal, b)`（每 20 tick 跑 satiety 衰减等）和 `applyVitality` 等。加寿命逻辑到 `tick()` 末尾。老死伤害源用 `damageSources().genericKill()`（javap 确认 26.2 存在；若不存在用 `starve()` 兜底）。

- [ ] **Step 1: 实现** —— 在 `AnimalBehavior.tick()` 末尾（饥饿粒子/饿死块之后）加：
```java
		// 寿命系统：计数 + 老年期 + 老死（驯服/亡灵豁免）
		if (b.lifespan.enabled && !animal.isInvertedHealAndHarm()) {
			AnimalData d = AnimalDataStorage.get(animal);
			if (d.lifeTicks < Long.MAX_VALUE) {
				d.lifeTicks += 1.0; // 本方法每 20 tick ≈ 1 秒调用一次
			}
			boolean tamedExempt = b.lifespan.tamedExempt
				&& animal instanceof net.minecraft.world.entity.TamableAnimal ta && ta.isTame();
			if (!tamedExempt) {
				double scale = AnimalGenetics.longevityScale(
					d.longevityPhenotype(), b.lifespan.longevityMin, b.lifespan.longevityMax);
				long maxTicks = LifespanModel.maxTicks(b.lifespan.baseTicks, scale);
				if (LifespanModel.lifespanReached(d.lifeTicks, maxTicks)) {
					// 到寿：持续掉血老死（非瞬间）
					animal.hurtServer((ServerLevel) animal.level(), animal.damageSources().genericKill(),
						(float) b.lifespan.oldHpDrainPerSecond);
				} else if (LifespanModel.isOld(d.lifeTicks, maxTicks, b.lifespan.oldFraction)) {
					// 老年期：也持续掉血（缓慢衰老）
					animal.hurtServer((ServerLevel) animal.level(), animal.damageSources().genericKill(),
						(float) (b.lifespan.oldHpDrainPerSecond * 0.5));
				}
			}
			AnimalDataStorage.put(animal, d);
		}
```
  注意：`data` 变量在 `tick()` 开头已声明（`AnimalData data = AnimalDataStorage.get(animal);`），复用那个变量，不要重复声明 —— 若用 `data`，把上述 `AnimalData d = ...` 改为复用开头已有的 `data`（删掉 `d`，用 `data`）。

- [ ] **Step 2: 编译检查**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava
```
若 `TamableAnimal`/`isTame()`/`genericKill()` 在 26.2 不存在，`javap` 核实并适配（`isTame()` 在 `TamableAnimal`；驯服判断也可用 `wolf.isTame()` 特判 + cat 等，最简用 `TamableAnimal.isTame()`，否则回退为 `false` 不豁免）。

- [ ] **Step 3: 全量测试**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
- [ ] **Step 4: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java && git commit -m "feat(weathering): 寿命 tick - 计数/老年掉血/老死(驯服+亡灵豁免)"
```

---

### Task A5: 老年期禁繁殖 + 减产

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/AutoBreedGoal.java`
- Modify: `src/main/java/dev/servercontent/weathering/mixin/ProduceMixin.java`

- [ ] **Step 1: AutoBreedGoal 老年禁繁殖** —— 在 `AutoBreedGoal.canUse()` 的 `if (animal.isBaby() ...)` 前加：
```java
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b != null && b.lifespan.enabled) {
			AnimalData d = AnimalDataStorage.get(animal);
			long maxTicks = LifespanModel.maxTicks(b.lifespan.baseTicks,
				AnimalGenetics.longevityScale(d.longevityPhenotype(), b.lifespan.longevityMin, b.lifespan.longevityMax));
			if (LifespanModel.isOld(d.lifeTicks, maxTicks, b.lifespan.oldFraction)) {
				return false; // 老年不繁殖
			}
		}
```
  （`canUse` 开头已有 `b`，复用。需要 import `dev.servercontent.weathering.animal.AnimalData`/`AnimalDataStorage`/`AnimalGenetics`/`LifespanModel`，多数已有。）
- [ ] **Step 2: ProduceMixin 老年减产** —— 在羊毛/蛋/奶的倍率计算处加老年系数（`ProduceMixin` 里对 `factor`/`bonus` 乘一个 `oldFactor`，老年 = 0.3）。先看 ProduceMixin 结构：`produceWoolScale(...)`/`produceEggSpeed(...)`/`produceMilkBonus(...)` 调用处。在每处取得动物数据后加：
```java
			double oldFactor = 1.0;
			EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
			if (b != null && b.lifespan.enabled) {
				AnimalData d = AnimalDataStorage.get(animal);
				long maxTicks = LifespanModel.maxTicks(b.lifespan.baseTicks,
					AnimalGenetics.longevityScale(d.longevityPhenotype(), b.lifespan.longevityMin, b.lifespan.longevityMax));
				if (LifespanModel.isOld(d.lifeTicks, maxTicks, b.lifespan.oldFraction)) {
					oldFactor = 0.3;
				}
			}
			factor *= oldFactor; // 或对 bonus 处理
```
  注：需先读 ProduceMixin 确认 factor 变量名与三处调用结构，按实机适配；若某处是 int bonus（奶），老年时 `bonus = 0`。

- [ ] **Step 3: 编译 + 全量测试**
- [ ] **Step 4: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/AutoBreedGoal.java src/main/java/dev/servercontent/weathering/mixin/ProduceMixin.java && git commit -m "feat(weathering): 老年期禁自主繁殖 + 减产(羊毛/蛋/奶)"
```

---

### Task A6: AnimalQuery 显示 11 基因

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java`

- [ ] **Step 1: 实现** —— 查询字符串加 longevity：
```java
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"%s 饱食 %.0f%% 好感 %.0f%% | 体型 %.2f 活力 %.2f 产仔 %.2f 产量 %.2f"
				+ " 速度 %.2f 跳跃 %.2f 生长 %.2f 颜色 %.2f 贪吃 %.2f 感知 %.2f 长寿 %.2f",
			id, data.satiety * 100.0, FavorModel.maxFavor(data.favor) * 100.0,
			data.sizePhenotype(), data.vitalityPhenotype(), data.fecundityPhenotype(), data.producePhenotype(),
			data.speedPhenotype(), data.jumpPhenotype(), data.growthPhenotype(), data.colorPhenotype(),
			data.appetitePhenotype(), data.sensesPhenotype(), data.longevityPhenotype())));
```
- [ ] **Step 2: 编译 + 全量测试**
- [ ] **Step 3: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java && git commit -m "feat(weathering): /weathering genes 显示 11 基因(含长寿)"
```

---

## Part B: 物种饮食分化

### Task B1: DietSpec 配置

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/DietSpecTest.java`

- [ ] **Step 1: 写失败测试**
新建 `src/test/java/dev/servercontent/weathering/eco/DietSpecTest.java`：
```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DietSpecTest {
	@Test
	void defaultDietForSheep() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec);
		List<String> sheep = spec.behavior.diet.diet.get("minecraft:sheep");
		assertTrue(sheep != null && sheep.contains("weathering:grass"));
	}

	@Test
	void jsonOverridesDiet() {
		EcoSpec spec = EcoSpec.fromJson(
			"{\"behavior\":{\"diet\":{\"diet\":{\"minecraft:fox\":[\"weathering:berry\"]}}}}");
		EcoConfig.validate(spec);
		assertTrue(spec.behavior.diet.diet.get("minecraft:fox").contains("weathering:berry"));
		assertTrue(spec.behavior.diet.diet.get("minecraft:sheep") == null); // 覆盖后默认无
	}
}
```
- [ ] **Step 2: 运行确认失败**
- [ ] **Step 3: 实现** —— `EcoSpec.BehaviorSpec` 加 `public DietSpec diet = new DietSpec();`，嵌套类：
```java
	/** 物种饮食分化：每物种 → 可食食物条目（原版方块标签 或 weathering 伪标签）。 */
	public static final class DietSpec {
		public boolean enabled = true;
		public Map<String, List<String>> diet = new java.util.HashMap<>();
		{
			diet.put("minecraft:cow", List.of("weathering:grass", "minecraft:flowers"));
			diet.put("minecraft:sheep", List.of("weathering:grass", "minecraft:small_flowers"));
			diet.put("minecraft:pig", List.of("weathering:grass", "minecraft:crops", "minecraft:moss_blocks"));
			diet.put("minecraft:chicken", List.of("minecraft:crops"));
			diet.put("minecraft:rabbit", List.of("weathering:grass", "minecraft:small_flowers"));
			diet.put("minecraft:horse", List.of("weathering:grass", "minecraft:crops"));
			diet.put("minecraft:donkey", List.of("weathering:grass", "minecraft:crops"));
			diet.put("minecraft:mule", List.of("weathering:grass", "minecraft:crops"));
			diet.put("minecraft:llama", List.of("weathering:grass"));
			diet.put("minecraft:trader_llama", List.of("weathering:grass"));
			diet.put("minecraft:goat", List.of("weathering:grass", "minecraft:flowers"));
			diet.put("minecraft:camel", List.of("weathering:grass"));
			diet.put("minecraft:fox", List.of("weathering:berry", "minecraft:small_flowers"));
		}
	}
```
  注：需 `import java.util.Map; import java.util.List;`（EcoSpec 顶部已有 `java.util.List`；补 `Map`）。
- [ ] **Step 4: ecosystem-default.json** behavior 段加 `"diet": { "enabled": true, "diet": { "minecraft:cow": ["weathering:grass","minecraft:flowers"], ... } }`（照上面的表）。
- [ ] **Step 5: 运行确认通过**
- [ ] **Step 6: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/main/resources/weathering/ecosystem-default.json src/test/java/dev/servercontent/weathering/eco/DietSpecTest.java && git commit -m "feat(weathering): DietSpec 物种饮食配置(原版标签)"
```

---

### Task B2: DietMatcher 纯函数（标签/伪标签匹配）

**Files:**
- Create: `src/main/java/dev/servercontent/weathering/animal/goal/DietMatcher.java`
- Create: `src/test/java/dev/servercontent/weathering/animal/goal/DietMatcherTest.java`

- [ ] **Step 1: 写失败测试**
新建 `src/test/java/dev/servercontent/weathering/animal/goal/DietMatcherTest.java`：
```java
package dev.servercontent.weathering.animal.goal;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DietMatcherTest {
	@Test
	void grassKindIncludesPlantsAndMossCarpet() {
		assertTrue(DietMatcher.matchesGrassKind("minecraft:short_grass"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:tall_grass"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:fern"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:large_fern"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:moss_carpet")); // 归草
		assertFalse(DietMatcher.matchesGrassKind("minecraft:moss_block"));  // 不归草
	}

	@Test
	void berryKindIsSweetBerryBush() {
		assertTrue(DietMatcher.matchesBerryKind("minecraft:sweet_berry_bush"));
		assertFalse(DietMatcher.matchesBerryKind("minecraft:short_grass"));
	}

	@Test
	void entryClassifies() {
		assertTrue(DietMatcher.isWeatheringPseudoTag("weathering:grass"));
		assertFalse(DietMatcher.isWeatheringPseudoTag("minecraft:flowers"));
	}
}
```
- [ ] **Step 2: 运行确认失败**
- [ ] **Step 3: 实现**
```java
package dev.servercontent.weathering.animal.goal;

import java.util.Set;

/** 饮食标签匹配纯函数：weathering 伪标签（grass/berry）判定。原版标签用 BlockState.is(TagKey) 在 ForageGoal 侧判断。 */
public final class DietMatcher {
	private DietMatcher() {
	}

	private static final Set<String> GRASS_BLOCKS = Set.of(
		"minecraft:short_grass", "minecraft:tall_grass",
		"minecraft:fern", "minecraft:large_fern", "minecraft:moss_carpet");

	private static final Set<String> BERRY_BLOCKS = Set.of("minecraft:sweet_berry_bush");

	public static boolean matchesGrassKind(String blockId) {
		return GRASS_BLOCKS.contains(blockId);
	}

	public static boolean matchesBerryKind(String blockId) {
		return BERRY_BLOCKS.contains(blockId);
	}

	/** 该条目是否为 weathering 伪标签（非原版方块标签）。 */
	public static boolean isWeatheringPseudoTag(String entry) {
		return entry.startsWith("weathering:");
	}
}
```
- [ ] **Step 4: 运行确认通过**
- [ ] **Step 5: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/DietMatcher.java src/test/java/dev/servercontent/weathering/animal/goal/DietMatcherTest.java && git commit -m "feat(weathering): DietMatcher 饮食标签匹配纯函数"
```

---

### Task B3: ForageGoal 按物种饮食过滤

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java`

- [ ] **Step 1: 实现** —— `findPlant(radius, eatsMoss)` 改为取该物种 diet，`matches()` 按 diet 过滤。设计：
  - `findPlant` 开头取 `List<String> diet = b.diet.enabled ? b.diet.diet.get(speciesId) : null`。
  - 物种有 diet → 遍历 diet 条目，用 `scanForDiet(level, cursor, origin, radius, entry)` 找目标（对每个条目扫一次，命中即返回）。
  - 物种无 diet → 回退旧逻辑（eatsMoss? MOSS : 跳过 + GRASS + FLOWER）。
  - `scanForDiet`：对 entry 分两类——
    - `weathering:grass` → 扫 `DietMatcher.matchesGrassKind(blockId)`（用 `BuiltInRegistries.BLOCK.getKey(block).toString()`）
    - `weathering:berry` → 扫 `DietMatcher.matchesBerryKind` + 成熟丛（`SweetBerryBushBlock.AGE >= 3`）
    - 其它（原版标签如 `minecraft:flowers`/`minecraft:crops`/`minecraft:moss_blocks`）→ 用 `TagKey.create(Registries.BLOCK, Identifier.parse(entry))` + `state.is(tagKey)` 匹配
  - 沿用随机扫描起点 `wrapOffset`。

  具体改动：
  - `findPlant(int radius, boolean eatsMoss)` 签名加 `List<String> diet` 参数（或从 BehaviorContext 内取）。建议从 `canUse()` 传入 `b.diet`。
  - 新增 `private BlockPos scanForDiet(ServerLevel level, BlockPos.MutableBlockPos cursor, BlockPos origin, int radius, String entry)` 和 `private boolean matchesDiet(BlockState state, String entry)`。
  - `matchesDiet`：
```java
	private static boolean matchesDiet(BlockState state, String entry) {
		String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		if (DietMatcher.isWeatheringPseudoTag(entry)) {
			if ("weathering:grass".equals(entry)) return DietMatcher.matchesGrassKind(id);
			if ("weathering:berry".equals(entry)) {
				return DietMatcher.matchesBerryKind(id)
					&& state.getValue(SweetBerryBushBlock.AGE) >= 3;
			}
			return false;
		}
		// 原版方块标签
		var tagKey = net.minecraft.tags.TagKey.create(
			net.minecraft.core.registries.Registries.BLOCK,
			net.minecraft.resources.Identifier.parse(entry));
		return state.is(tagKey);
	}
```
  注：需 import `java.util.List`、`net.minecraft.tags.TagKey`、`net.minecraft.core.registries.Registries`、`net.minecraft.resources.Identifier`（部分已有）。
- [ ] **Step 2: 编译 + 全量测试**
```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
若 `TagKey.create`/`Identifier.parse` 签名不同，`javap` 核实适配。
- [ ] **Step 3: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java && git commit -m "feat(weathering): ForageGoal 按物种饮食过滤(原版标签+伪标签)"
```

---

## Part C: 捕食链改进

### Task C1: 补狐狸捕食 + 狐狸吃肉

**Files:**
- Modify: `src/main/resources/weathering/ecosystem-default.json`
- Test: `src/test/java/dev/servercontent/weathering/eco/EcosystemDefaultTest.java`（若存在默认一致性断言）

- [ ] **Step 1: 实现** —— default json `behavior.predation` 加 `"minecraft:fox": ["minecraft:rabbit", "minecraft:chicken"]`；`behavior.predatorMeat` 加狐狸能吃肉（若 `#minecraft:wolf_food` 已含狐狸所需，则仅确保 fox 有 `EatMeatGoal`——`BehaviorGoals` 里 `preyList` 非空才会加 EatMeatGoal，fox 加了 predation 即有）。`predatorMeat.items` 保持 `#minecraft:wolf_food`（狐狸吃同肉）。
- [ ] **Step 2: 编译 + 全量测试**（确认默认 json 与代码一致）
- [ ] **Step 3: 提交**
```bash
git add src/main/resources/weathering/ecosystem-default.json && git commit -m "feat(weathering): 狐狸加入捕食链(猎兔/鸡) + 吃肉"
```

---

### Task C2: 捕食者不猎幼崽

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/goal/HuntGoalTest.java`

- [ ] **Step 1: 写失败测试（纯函数：幼崽排除判定）**
新建 `src/test/java/dev/servercontent/weathering/animal/goal/HuntGoalTest.java`：
```java
package dev.servercontent.weathering.animal.goal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HuntGoalTest {
	@Test
	void babyExcluded() {
		assertTrue(HuntGoal.shouldTarget(false));  // 成年可猎
		assertFalse(HuntGoal.shouldTarget(true));  // 幼崽不猎
	}
}
```
- [ ] **Step 2: 运行确认失败**
- [ ] **Step 3: 实现** —— HuntGoal 加纯函数 + 目标 Predicate 加幼崽排除：
```java
	/** 捕食者不猎幼崽：target 为幼年则排除。 */
	static boolean shouldTarget(boolean isBaby) {
		return !isBaby;
	}
```
  在 `HuntGoal` 构造的 Predicate `(target, level) -> preyTypes.contains(target.getType())` 改为：
```java
			(target, level) -> preyTypes.contains(target.getType())
				&& shouldTarget(target instanceof net.minecraft.world.entity.AgeableMob am && am.isBaby())
```
  `NearestAttackableTargetGoal` 的 Predicate 参数类型为 `(LivingEntity, ServerLevel)`，`target` 是 `LivingEntity`。确认 `target instanceof AgeableMob` 判断。若 Predicate 签名是 `Predicate<LivingEntity>` 单参，适配。
- [ ] **Step 4: 编译 + 全量测试**
- [ ] **Step 5: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java src/test/java/dev/servercontent/weathering/animal/goal/HuntGoalTest.java && git commit -m "feat(weathering): 捕食者不猎幼崽"
```

---

### Task C3: 群体狩猎（herding）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`（BehaviorSpec 加 huntHerding）
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java`
- Modify: `src/main/resources/weathering/ecosystem-default.json`

- [ ] **Step 1: 配置** —— `EcoSpec.BehaviorSpec` 加 `public boolean huntHerding = true;`（或 `PredatorMeatSpec` 里）。default json behavior 加 `"huntHerding": true`。
- [ ] **Step 2: 实现 HuntGoal herding** —— 覆写 `start()`：
```java
	@Override
	public void start() {
		super.start();
		// 群体狩猎：通知半径内同类捕食者一起追同一目标
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b != null && b.huntHerding && this.target != null && this.mob instanceof Animal predator) {
			double r = 12.0;
			java.util.List<Animal> pack = mob.level().getEntities(
				net.minecraft.world.level.entity.EntityTypeTest.forClass(Animal.class),
				mob.getBoundingBox().inflate(r),
				e -> e != mob && e.getType() == mob.getType()
					&& e instanceof net.minecraft.world.entity.NeutralMob == false);
			for (Animal ally : pack) {
				// 同种且也有 HuntGoal 的：设同一目标
				if (ally instanceof net.minecraft.world.entity.Mob m && m.getTarget() == null) {
					m.setTarget(this.target);
				}
			}
		}
	}
```
  注：`NearestAttackableTargetGoal` 的 `target` 字段名可能是 `target`（在 `NearestAttackableTargetGoal` 里受保护）。确认字段名（可能为 `target` 或 `this.target`）。若父类字段不可达，改用 `this.mob.getTarget()` 获取。按 javap/源码适配。
- [ ] **Step 3: 编译 + 全量测试**
- [ ] **Step 4: 提交**
```bash
git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java src/main/resources/weathering/ecosystem-default.json && git commit -m "feat(weathering): 狼群群体狩猎(herding 通知同类)"
```

---

## 自检对照（spec → plan）

| Spec 需求 | Task |
|-----------|------|
| AnimalData longevity 基因 + lifeTicks + NBT | A1 |
| AnimalGenetics longevity wild/inherit + 公式 | A2 |
| LifespanModel 纯函数 + LifespanSpec 配置 | A3 |
| AnimalBehavior 寿命 tick（计数/老年/老死/驯服豁免）| A4 |
| 老年期禁繁殖 + 减产 | A5 |
| /weathering genes 11 基因 | A6 |
| DietSpec 配置（原版标签饮食表）| B1 |
| DietMatcher 伪标签匹配 | B2 |
| ForageGoal 按物种饮食过滤 | B3 |
| 补狐狸捕食 + 吃肉 | C1 |
| 不猎幼崽 | C2 |
| 群体狩猎 herding | C3 |

**明确不做**（spec 已声明）：特殊动物饮食（熊猫竹/嗅探兽/海龟/肉食植物）、grass_block→dirt、捕食链 chance/sight 参数、孕期/口渴/逃玩家/粪/亲和等参考 mod 其它特性。
