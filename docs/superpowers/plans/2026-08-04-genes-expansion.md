# 基因系统扩展实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在现有 4 个被动基因（size/vitality/fecundity/produce）之上新增 6 个基因（speed/jump/growth/color/appetite/senses），覆盖外观/运动/成长/性格，全部原版机制 Geyser 安全。

**Architecture:** 现有基因系统是「AnimalData(双等位持久) → AnimalGenetics(纯函数遗传/表型) → 各生效点(mixin/goal)」三件套。新增基因沿同一模式：AnimalData 加 6 组等位 → AnimalGenetics 加 wild/inherit + 6 个表型公式 → 属性类基因走 AnimalBehavior 现有 `addOrReplacePermanentModifier` 幂等模式（照 `applyVitality`），行为类基因（appetite/senses）在对应 Goal 里调制阈值/半径，color 在 initialize 与后代出生处映射原版变体。

**Tech Stack:** Java 26 / Fabric / Gson（配置自动绑定）/ JUnit 5 / Gradle（`.\gradlew.bat`，需 `JAVA_HOME=C:/Program Files/Java/jdk-26.0.1`）。纯函数测试避免触碰 Minecraft 注册表（防 `ExceptionInInitializerError`）。

**关键环境**：Gradle 命令从仓库根 `/d/servercontent` 运行，必须显式设 `JAVA_HOME`。测试命令 `JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "..."`。

---

### Task 1: AnimalData 新增 6 个基因等位 + NBT

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalData.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/AnimalDataNbtTest.java` (新建)

- [ ] **Step 1: 写失败测试（NBT 往返 + 旧存档默认兼容）**

新建 `src/test/java/dev/servercontent/weathering/animal/AnimalDataNbtTest.java`：

```java
package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AnimalDataNbtTest {
	@Test
	void defaultNewGenesSurviveRoundTrip() {
		AnimalData data = new AnimalData();
		data.speedA = 0.9; data.speedB = 0.2;
		data.jumpA = 0.7; data.jumpB = 0.3;
		data.growthA = 0.6; data.growthB = 0.4;
		data.colorA = 0.8; data.colorB = 0.5;
		data.appetiteA = 0.4; data.appetiteB = 0.4;
		data.sensesA = 0.9; data.sensesB = 0.9;
		AnimalData loaded = AnimalData.fromNbt(data.toNbt());
		assertEquals(0.9, loaded.speedA, 1e-9);
		assertEquals(0.2, loaded.speedB, 1e-9);
		assertEquals(0.7, loaded.jumpA, 1e-9);
		assertEquals(0.6, loaded.growthA, 1e-9);
		assertEquals(0.8, loaded.colorA, 1e-9);
		assertEquals(0.4, loaded.appetiteA, 1e-9);
		assertEquals(0.9, loaded.sensesA, 1e-9);
	}

	@Test
	void oldSaveWithoutNewKeysDefaultsToHalf() {
		CompoundTag old = new CompoundTag(); // 模拟旧存档：只有旧 4 基因键
		old.putDouble("satiety", 0.5);
		old.putDouble("sizeA", 0.5); old.putDouble("sizeB", 0.5);
		old.putDouble("vitalityA", 0.5); old.putDouble("vitalityB", 0.5);
		old.putDouble("fecundityA", 0.5); old.putDouble("fecundityB", 0.5);
		old.putDouble("produceA", 0.5); old.putDouble("produceB", 0.5);
		AnimalData loaded = AnimalData.fromNbt(old);
		assertEquals(0.5, loaded.speedA, 1e-9);
		assertEquals(0.5, loaded.jumpB, 1e-9);
		assertEquals(0.5, loaded.growthA, 1e-9);
		assertEquals(0.5, loaded.colorB, 1e-9);
		assertEquals(0.5, loaded.appetiteA, 1e-9);
		assertEquals(0.5, loaded.sensesB, 1e-9);
	}
}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.AnimalDataNbtTest"
```
Expected: 编译失败，`AnimalData` 无 `speedA` 字段（字段不存在错误）。

- [ ] **Step 3: 实现 — AnimalData 加字段 + 表型 + NBT**

在 `AnimalData.java` 中，现有 4 基因字段（`sizeA/B`…`produceA/B`）之后加：

```java
public double speedA = 0.5, speedB = 0.5;
public double jumpA = 0.5, jumpB = 0.5;
public double growthA = 0.5, growthB = 0.5;
public double colorA = 0.5, colorB = 0.5;
public double appetiteA = 0.5, appetiteB = 0.5;
public double sensesA = 0.5, sensesB = 0.5;
```

在 `producePhenotype()` 之后加 6 个表型方法：

```java
public double speedPhenotype() { return (speedA + speedB) / 2.0; }
public double jumpPhenotype() { return (jumpA + jumpB) / 2.0; }
public double growthPhenotype() { return (growthA + growthB) / 2.0; }
public double colorPhenotype() { return (colorA + colorB) / 2.0; }
public double appetitePhenotype() { return (appetiteA + appetiteB) / 2.0; }
public double sensesPhenotype() { return (sensesA + sensesB) / 2.0; }
```

在 `toNbt()` 的 `produceB` 之后（`favorTag` 之前）加序列化：

```java
tag.putDouble("speedA", speedA);
tag.putDouble("speedB", speedB);
tag.putDouble("jumpA", jumpA);
tag.putDouble("jumpB", jumpB);
tag.putDouble("growthA", growthA);
tag.putDouble("growthB", growthB);
tag.putDouble("colorA", colorA);
tag.putDouble("colorB", colorB);
tag.putDouble("appetiteA", appetiteA);
tag.putDouble("appetiteB", appetiteB);
tag.putDouble("sensesA", sensesA);
tag.putDouble("sensesB", sensesB);
```

在 `fromNbt()` 的 `produceB` 行之后加反序列化（沿用 `getDoubleOr(key, data.x)` 默认值模式）：

```java
data.speedA = tag.getDoubleOr("speedA", data.speedA);
data.speedB = tag.getDoubleOr("speedB", data.speedB);
data.jumpA = tag.getDoubleOr("jumpA", data.jumpA);
data.jumpB = tag.getDoubleOr("jumpB", data.jumpB);
data.growthA = tag.getDoubleOr("growthA", data.growthA);
data.growthB = tag.getDoubleOr("growthB", data.growthB);
data.colorA = tag.getDoubleOr("colorA", data.colorA);
data.colorB = tag.getDoubleOr("colorB", data.colorB);
data.appetiteA = tag.getDoubleOr("appetiteA", data.appetiteA);
data.appetiteB = tag.getDoubleOr("appetiteB", data.appetiteB);
data.sensesA = tag.getDoubleOr("sensesA", data.sensesA);
data.sensesB = tag.getDoubleOr("sensesB", data.sensesB);
```

- [ ] **Step 4: 运行确认通过**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.AnimalDataNbtTest"
```
Expected: PASS（2 个测试）。

- [ ] **Step 5: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/AnimalData.java src/test/java/dev/servercontent/weathering/animal/AnimalDataNbtTest.java && git commit -m "feat(weathering): AnimalData 新增 6 基因等位 + NBT 序列化"
```

---

### Task 2: AnimalGenetics 遗传 + 6 个表型公式

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalGenetics.java`
- Test: `src/test/java/dev/servercontent/weathering/animal/AnimalGeneticsTest.java`

- [ ] **Step 1: 写失败测试（在 AnimalGeneticsTest.java 追加）**

```java
	@Test
	void wildNewGenesStayInRange() {
		AnimalData data = new AnimalData();
		AnimalGenetics.wild(data, RandomSource.create(42), 0.2, 0.8);
		assertTrue(data.speedA >= 0.2 && data.speedA <= 0.8);
		assertTrue(data.jumpB >= 0.2 && data.jumpB <= 0.8);
		assertTrue(data.growthA >= 0.2 && data.growthA <= 0.8);
		assertTrue(data.colorB >= 0.2 && data.colorB <= 0.8);
		assertTrue(data.appetiteA >= 0.2 && data.appetiteA <= 0.8);
		assertTrue(data.sensesA >= 0.2 && data.sensesA <= 0.8);
	}

	@Test
	void inheritNewGenesPickAndClamp() {
		AnimalData mother = new AnimalData();
		mother.speedA = 0.9; mother.speedB = 0.9;
		AnimalData father = new AnimalData();
		father.speedA = 0.1; father.speedB = 0.1;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(1), 0.0, 0.0);
		assertTrue(child.speedA == 0.9 || child.speedA == 0.1);
		assertTrue(child.speedB == 0.9 || child.speedB == 0.1);
	}

	@Test
	void newFormulasScale() {
		assertEquals(0.8, AnimalGenetics.speedScale(0.0, 0.8, 1.3), 1e-9);
		assertEquals(1.3, AnimalGenetics.speedScale(1.0, 0.8, 1.3), 1e-9);
		assertEquals(1.0, AnimalGenetics.jumpScale(0.0, 1.0, 2.0), 1e-9);
		assertEquals(2.0, AnimalGenetics.jumpScale(1.0, 1.0, 2.0), 1e-9);
		assertEquals(1.0, AnimalGenetics.growthScale(0.0, 1.0, 2.0), 1e-9);
		assertEquals(2.0, AnimalGenetics.growthScale(1.0, 1.0, 2.0), 1e-9);
		assertEquals(0, AnimalGenetics.colorIndex(0.0, 8));
		assertEquals(4, AnimalGenetics.colorIndex(0.5, 8));
		assertEquals(0, AnimalGenetics.colorIndex(1.0, 8)); // 1.0 → 8%8=0
		assertEquals(0.8, AnimalGenetics.appetiteThreshold(0.0, 0.3, 0.8), 1e-9); // 不贪→阈值高
		assertEquals(0.3, AnimalGenetics.appetiteThreshold(1.0, 0.3, 0.8), 1e-9); // 贪→阈值低
		assertEquals(0.0, AnimalGenetics.sensesRadius(0.0, 8.0), 1e-9);
		assertEquals(4.0, AnimalGenetics.sensesRadius(0.5, 8.0), 1e-9);
	}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.AnimalGeneticsTest"
```
Expected: 编译失败，找不到 `speedScale`/`jumpScale` 等符号。

- [ ] **Step 3: 实现 — AnimalGenetics**

在 `wild()` 末尾（`produceB` 行后）加：

```java
data.speedA = rand(rng, min, max);
data.speedB = rand(rng, min, max);
data.jumpA = rand(rng, min, max);
data.jumpB = rand(rng, min, max);
data.growthA = rand(rng, min, max);
data.growthB = rand(rng, min, max);
data.colorA = rand(rng, min, max);
data.colorB = rand(rng, min, max);
data.appetiteA = rand(rng, min, max);
data.appetiteB = rand(rng, min, max);
data.sensesA = rand(rng, min, max);
data.sensesB = rand(rng, min, max);
```

在 `inherit()` 末尾（`produceB` 行后）加：

```java
child.speedA = allele(mother.speedA, father.speedA, rng, mutationRate, mutationMagnitude);
child.speedB = allele(mother.speedB, father.speedB, rng, mutationRate, mutationMagnitude);
child.jumpA = allele(mother.jumpA, father.jumpA, rng, mutationRate, mutationMagnitude);
child.jumpB = allele(mother.jumpB, father.jumpB, rng, mutationRate, mutationMagnitude);
child.growthA = allele(mother.growthA, father.growthA, rng, mutationRate, mutationMagnitude);
child.growthB = allele(mother.growthB, father.growthB, rng, mutationRate, mutationMagnitude);
child.colorA = allele(mother.colorA, father.colorA, rng, mutationRate, mutationMagnitude);
child.colorB = allele(mother.colorB, father.colorB, rng, mutationRate, mutationMagnitude);
child.appetiteA = allele(mother.appetiteA, father.appetiteA, rng, mutationRate, mutationMagnitude);
child.appetiteB = allele(mother.appetiteB, father.appetiteB, rng, mutationRate, mutationMagnitude);
child.sensesA = allele(mother.sensesA, father.sensesA, rng, mutationRate, mutationMagnitude);
child.sensesB = allele(mother.sensesB, father.sensesB, rng, mutationRate, mutationMagnitude);
```

在 `produceMilkBonus` 方法后加表型公式（放在 `private static double allele` 之前）：

```java
	/** 速度基因 → 移动速度倍率（0 速度→min，1 速度→max）。 */
	public static double speedScale(double speed, double min, double max) {
		return min + (max - min) * Math.clamp(speed, 0.0, 1.0);
	}

	/** 跳跃基因 → 跳跃强度倍率。 */
	public static double jumpScale(double jump, double min, double max) {
		return min + (max - min) * Math.clamp(jump, 0.0, 1.0);
	}

	/** 生长基因 → 幼体成长倍率。 */
	public static double growthScale(double growth, double min, double max) {
		return min + (max - min) * Math.clamp(growth, 0.0, 1.0);
	}

	/** 颜色基因 → 原版变体索引（0 起，环绕）。纯函数，不触注册表。 */
	public static int colorIndex(double color, int count) {
		return (int) (Math.clamp(color, 0.0, 1.0) * count) % Math.max(1, count);
	}

	/** 贪吃基因 → 觅食触发饱食阈值（贪吃 phenotype 高→阈值低→更勤吃）。 */
	public static double appetiteThreshold(double appetite, double min, double max) {
		return max - (max - min) * Math.clamp(appetite, 0.0, 1.0);
	}

	/** 感知基因 → 侦测半径加成（格，0~maxBonus）。 */
	public static double sensesRadius(double senses, double maxBonus) {
		return Math.clamp(senses, 0.0, 1.0) * maxBonus;
	}

	/** 感知基因 → 侦测半径加成（整格，给 Goal 用）。 */
	public static int sensesBonus(double senses, int maxBonus) {
		return (int) Math.round(sensesRadius(senses, maxBonus));
	}
```

- [ ] **Step 4: 运行确认通过**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.animal.AnimalGeneticsTest"
```
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/AnimalGenetics.java src/test/java/dev/servercontent/weathering/animal/AnimalGeneticsTest.java && git commit -m "feat(weathering): AnimalGenetics 新增 6 基因遗传 + 6 表型公式"
```

---

### Task 3: GeneticsSpec 配置扩展

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/eco/EcoSpec.java`（`GeneticsSpec` 类，~L360-374）
- Test: `src/test/java/dev/servercontent/weathering/eco/GeneticsSpecTest.java` (新建)

- [ ] **Step 1: 写失败测试**

新建 `src/test/java/dev/servercontent/weathering/eco/GeneticsSpecTest.java`：

```java
package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GeneticsSpecTest {
	@Test
	void newGeneDefaultsPresent() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		assertEquals(0.8, spec.genetics.speedMin, 1e-9);
		assertEquals(1.3, spec.genetics.speedMax, 1e-9);
		assertEquals(1.0, spec.genetics.jumpMin, 1e-9);
		assertEquals(2.0, spec.genetics.jumpMax, 1e-9);
		assertEquals(1.0, spec.genetics.growthMin, 1e-9);
		assertEquals(2.0, spec.genetics.growthMax, 1e-9);
		assertEquals(0.3, spec.genetics.appetiteMin, 1e-9);
		assertEquals(0.8, spec.genetics.appetiteMax, 1e-9);
		assertEquals(8, spec.genetics.sensesRadiusMax);
		assertEquals(true, spec.genetics.colorEnabled);
		assertEquals(0.0, spec.genetics.legendChance, 1e-9);
	}

	@Test
	void jsonOverridesNewGenes() {
		EcoSpec spec = EcoSpec.fromJson("{\"genetics\":{\"speedMax\":1.7,\"sensesRadiusMax\":16}}");
		assertEquals(1.7, spec.genetics.speedMax, 1e-9);
		assertEquals(16, spec.genetics.sensesRadiusMax);
		assertEquals(0.8, spec.genetics.speedMin, 1e-9); // 未覆盖的保默认
	}
}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.GeneticsSpecTest"
```
Expected: 编译失败，`GeneticsSpec` 无 `speedMin` 字段。

- [ ] **Step 3: 实现 — GeneticsSpec 加字段**

在 `GeneticsSpec` 类（`produceCow` 字段后）加：

```java
	public double speedMin = 0.8;
	public double speedMax = 1.3;
	public double jumpMin = 1.0;
	public double jumpMax = 2.0;
	public double growthMin = 1.0;
	public double growthMax = 2.0;
	public double appetiteMin = 0.3;
	public double appetiteMax = 0.8;
	public int sensesRadiusMax = 8;
	public boolean colorEnabled = true;
	/** 稀有/传说基因概率（本次预留，暂不消费）。 */
	public double legendChance = 0.0;
```

- [ ] **Step 4: 运行确认通过**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test --tests "dev.servercontent.weathering.eco.GeneticsSpecTest"
```
Expected: PASS（2 个测试）。

- [ ] **Step 5: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/eco/EcoSpec.java src/test/java/dev/servercontent/weathering/eco/GeneticsSpecTest.java && git commit -m "feat(weathering): GeneticsSpec 新增 6 基因配置段 + legendChance 预留"
```

---

### Task 4: 属性类基因生效（speed/jump/growth）— AnimalBehavior

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java`

- [ ] **Step 1: 实现 — 加速度/跳跃/成长**

在 `AnimalBehavior.java`：
- 常量区（`VITALITY_ID`/`HUNGER_SPEED_ID` 旁）加两个固定 id：
```java
private static final Identifier SPEED_GENE_ID = Identifier.fromNamespaceAndPath("weathering", "speed_gene");
private static final Identifier JUMP_GENE_ID = Identifier.fromNamespaceAndPath("weathering", "jump_gene");
```
- 在 `applyVitality` 方法后新增 `applySpeed`/`applyJump`（照 applyVitality 的 addOrReplacePermanentModifier 幂等模式）：
```java
	/** 速度基因 → 移动速度倍率修饰符（固定 id，幂等）。 */
	public static void applySpeed(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		double scale = AnimalGenetics.speedScale(data.speedPhenotype(), b.genetics.speedMin, b.genetics.speedMax);
		AttributeInstance attr = animal.getAttribute(Attributes.MOVEMENT_SPEED);
		if (attr != null) {
			attr.addOrReplacePermanentModifier(new AttributeModifier(
				SPEED_GENE_ID, scale - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** 跳跃基因 → 跳跃强度倍率修饰符（固定 id，幂等）。 */
	public static void applyJump(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		double scale = AnimalGenetics.jumpScale(data.jumpPhenotype(), b.genetics.jumpMin, b.genetics.jumpMax);
		AttributeInstance attr = animal.getAttribute(Attributes.JUMP_STRENGTH);
		if (attr != null) {
			attr.addOrReplacePermanentModifier(new AttributeModifier(
				JUMP_GENE_ID, scale - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
```
- 在 `initialize()` 的 `if (b.genetics.enabled)` 块里，`applyVitality(animal, b);` 之后加：
```java
			applySpeed(animal, b);
			applyJump(animal, b);
```
- 在 `tick()` 末尾（饿死逻辑前/后均可）加成长加速（每 20 tick ≈ 1 秒）：
```java
		// 生长基因：幼体加速成长（每 20 tick 按倍率多推进成长）
		if (animal.isBaby() && b.genetics.enabled) {
			double g = AnimalGenetics.growthScale(data.growthPhenotype(), b.genetics.growthMin, b.genetics.growthMax);
			int extra = (int) Math.round((g - 1.0) * 20.0);
			if (extra > 0 && animal.getAge() < 0) {
				animal.setAge(Math.min(0, animal.getAge() + extra));
			}
		}
```
  注意：`tick()` 末尾已在 `AnimalDataStorage.put(animal, data)` 之后，`data` 变量作用域覆盖整个方法，`animal.getAge()`/`setAge()` 来自 `AgeableMob`（Animal 父类）。

- [ ] **Step 2: 编译检查**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava
```
Expected: BUILD SUCCESSFUL。若 `Attributes.JUMP_STRENGTH` 或 `AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL` 在本版本不存在，用 `javap -p` 查 `Attributes` 的字段名（26.2 可能为 `Attributes.JUMP_STRENGTH`；若无则跳过跳跃属性，改用 Jump Boost 效果，见 Task 4 备注）。

> **备注（跳跃属性不存在时的替代）：** 若 `Attributes` 无跳跃强度字段，`applyJump` 改为在 `tick()` 里给动物 `addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 40, 0, false, false, false))`（每 20 tick 续一次，防消失）。二选一即可，优先属性。

- [ ] **Step 3: 运行全量测试确认无回归**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
Expected: 全部 PASS（含既有 94+ 测试）。

- [ ] **Step 4: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java && git commit -m "feat(weathering): speed/jump 属性修饰符 + growth 幼体成长加速"
```

---

### Task 5: 颜色基因应用（原版变体）

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java`
- Modify: `src/main/java/dev/servercontent/weathering/mixin/AnimalBreedingMixin.java`

> **先确认变体 setter 的准确方法名**（26.2 的 API 可能与常识不同）。对每种动物，用 javap 或反编译确认存在的方法，再按下列骨架填入正确调用。变体索引用 Task 2 的 `colorIndex` 纯函数，不触注册表。

- [ ] **Step 1: 确认变体 setter API（javap）**

运行（对每种要支持的动物类查变体相关 setter，示例查兔子）：
```bash
cd /d/servercontent && javap -classpath "$(ls run/mods/*.jar 2>/dev/null | head -1)" net.minecraft.world.entity.animal.Rabbit 2>/dev/null | grep -i "variant\|setVariant\|getVariant" | head
```
Expected: 输出 `setVariant`/`getVariant` 或类似方法签名（不同类不同）。确认后记录：
- `Rabbit`: `setVariant(Rabbit.Variant)`（若 26.2 为此）
- `Sheep`: `setColor(DyeColor)`
- `Fox`: `setVariant(Fox.Type)`
- `Parrot`: `setVariant(Parrot.Variant)`
- `Cat`: `setVariant(Holder<CatVariant>)`（cat 变体在注册表 `Registries.CAT_VARIANT`）
- `Wolf`（已驯服）: `setCollarColor(DyeColor)`
若某些 setter 名称不同，按 javap 实际结果替换。**个别类（如 cat 的 Holder 签名）若过于复杂，可仅对 Rabbit/Sheep/Fox/Parrot 实现，cat/wolf 留 TODO 注释跳过，不阻塞。**

- [ ] **Step 2: 实现 — AnimalBehavior 加 applyColor**

在 `AnimalBehavior.java` 新增（放在 applyJump 之后）：

```java
	/** 颜色基因 → 原版变体（仅支持有变体的动物；无变体动物仅存基因值）。 */
	public static void applyColor(Animal animal, EcoSpec.BehaviorSpec b) {
		if (!b.genetics.enabled || !b.genetics.colorEnabled) {
			return;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		int idx = AnimalGenetics.colorIndex(data.colorPhenotype(), variantCount(animal));
		if (animal instanceof net.minecraft.world.entity.animal.Rabbit rabbit) {
			// 按 javap 确认的 setter 设置 Rabbit.Variant.values()[idx]
		} else if (animal instanceof net.minecraft.world.entity.animal.Sheep sheep) {
			// sheep.setColor(net.minecraft.world.item.DyeColor.byId(idx % 16))
		} else if (animal instanceof net.minecraft.world.entity.animal.fox.Fox fox) {
			// 按 javap 确认的 setter 设置 Fox.Type
		} else if (animal instanceof net.minecraft.world.entity.animal.Parrot parrot) {
			// 按 javap 确认的 setter 设置 Parrot.Variant
		}
	}

	private static int variantCount(Animal animal) {
		if (animal instanceof net.minecraft.world.entity.animal.Rabbit) return 8;
		if (animal instanceof net.minecraft.world.entity.animal.Sheep) return 16;
		if (animal instanceof net.minecraft.world.entity.animal.fox.Fox) return 2;
		if (animal instanceof net.minecraft.world.entity.animal.Parrot) return 5;
		return 1;
	}
```
  把每个分支里 `// 按 javap 确认...` 的占位注释替换为 Step 1 确认的真实调用。

- [ ] **Step 3: 接线 — initialize 首次数据后应用颜色**

在 `AnimalBehavior.initialize()` 的 `if (b.genetics.enabled) { applyVitality(...); applySpeed(...); applyJump(...); }` 块里追加：
```java
			applyColor(animal, b);
```

- [ ] **Step 4: 接线 — 后代出生时应用颜色**

在 `AnimalBreedingMixin.weathering$onBreed`（`finalizeSpawnChildFromBreeding`）里 `childData.satiety = ...` 之前加：
```java
		AnimalBehavior.applyColor(offspring, b);
```
  需在 `AnimalBreedingMixin` 顶部 import `dev.servercontent.weathering.animal.AnimalBehavior`（已 import AnimalData/Storage/Genetics 等，补这一个）。

- [ ] **Step 5: 编译检查 + 全量测试**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
Expected: BUILD SUCCESSFUL + 全 PASS。

- [ ] **Step 6: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/AnimalBehavior.java src/main/java/dev/servercontent/weathering/mixin/AnimalBreedingMixin.java && git commit -m "feat(weathering): 颜色基因映射原版变体（兔子/绵羊/狐狸/鹦鹉）"
```

---

### Task 6: 行为类基因生效（appetite/senses）— Goals

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java`
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/FleePredatorGoal.java`
- Modify: `src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java`

- [ ] **Step 1: 实现 — ForageGoal 贪吃阈值 + 感知半径**

在 `ForageGoal.canUse()`，把第 54 行
```java
			if (data.satiety >= b.forage.eatThreshold) {
				return false;
			}
```
改为：
```java
			double eatThreshold = b.forage.eatThreshold;
			if (b.genetics.enabled) {
				eatThreshold = AnimalGenetics.appetiteThreshold(
					data.appetitePhenotype(), b.genetics.appetiteMin, b.genetics.appetiteMax);
			}
			if (data.satiety >= eatThreshold) {
				return false;
			}
```
  在 `canUse()` 的 `target = findPlant(b.forage.radius);` 处，改为按感知半径扫描：
```java
			int radius = b.forage.radius;
			if (b.genetics.enabled) {
				radius += AnimalGenetics.sensesBonus(data.sensesPhenotype(), b.genetics.sensesRadiusMax);
			}
			target = findPlant(radius);
```
  在文件 import 区加 `import dev.servercontent.weathering.animal.AnimalGenetics;`（已在同一包 `goal`，需 import）。

- [ ] **Step 2: 实现 — FleePredatorGoal 感知半径**

在 `FleePredatorGoal.canUse()`，把第 67 行
```java
			threat = resolveThreat(b.flee.radius);
```
改为：
```java
			int radius = b.flee.radius;
			if (b.genetics.enabled) {
				radius += AnimalGenetics.sensesBonus(
					AnimalDataStorage.get(mob).sensesPhenotype(), b.genetics.sensesRadiusMax);
			}
			threat = resolveThreat(radius);
```
  在文件 import 区加 `import dev.servercontent.weathering.animal.AnimalGenetics;` 与 `import dev.servercontent.weathering.animal.AnimalDataStorage;`（AnimalDataStorage 可能未 import，补上）。

- [ ] **Step 3: 实现 — HuntGoal 感知跟随距离**

在 `HuntGoal` 类加方法（覆写 `NearestAttackableTargetGoal.getFollowDistance`）：
```java
	@Override
	public double getFollowDistance() {
		double base = super.getFollowDistance();
		if (this.mob instanceof Animal predator) {
			EcoSpec.BehaviorSpec b = BehaviorContext.get(predator.level().getServer());
			if (b != null && b.genetics != null && b.genetics.enabled) {
				base += AnimalGenetics.sensesBonus(
					AnimalDataStorage.get(predator).sensesPhenotype(), b.genetics.sensesRadiusMax);
			}
		}
		return base;
	}
```
  需 import `dev.servercontent.weathering.animal.AnimalGenetics;`（AnimalDataStorage/BehaviorContext 已 import）。

- [ ] **Step 4: 编译检查 + 全量测试**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat test
```
Expected: BUILD SUCCESSFUL + 全 PASS。

- [ ] **Step 5: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/goal/ForageGoal.java src/main/java/dev/servercontent/weathering/animal/goal/FleePredatorGoal.java src/main/java/dev/servercontent/weathering/animal/goal/HuntGoal.java && git commit -m "feat(weathering): appetite 贪吃阈值 + senses 感知半径接入 觅食/逃天敌/狩猎"
```

---

### Task 7: AnimalQuery 显示 10 基因

**Files:**
- Modify: `src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java`

- [ ] **Step 1: 实现 — 查询消息扩到 10 基因**

在 `AnimalQuery.send`，把现有 `Component.literal(String.format(...))` 的格式串和实参扩为：
```java
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"%s 饱食 %.0f%% 好感 %.0f%% | 体型 %.2f 活力 %.2f 产仔 %.2f 产量 %.2f"
				+ " 速度 %.2f 跳跃 %.2f 生长 %.2f 颜色 %.2f 贪吃 %.2f 感知 %.2f",
			id, data.satiety * 100.0, FavorModel.maxFavor(data.favor) * 100.0,
			data.sizePhenotype(), data.vitalityPhenotype(), data.fecundityPhenotype(), data.producePhenotype(),
			data.speedPhenotype(), data.jumpPhenotype(), data.growthPhenotype(), data.colorPhenotype(),
			data.appetitePhenotype(), data.sensesPhenotype())));
```

- [ ] **Step 2: 编译检查**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat compileJava
```
Expected: BUILD SUCCESSFUL。

- [ ] **Step 3: 提交**

```bash
cd /d/servercontent && git add src/main/java/dev/servercontent/weathering/animal/AnimalQuery.java && git commit -m "feat(weathering): /weathering genes 显示 10 基因"
```

---

### Task 8: 实机验证

**Files:** 无（仅运行）

- [ ] **Step 1: 启动 dev 服务器**

```bash
cd /d/servercontent && JAVA_HOME="C:/Program Files/Java/jdk-26.0.1" ./gradlew.bat runServer
```
（后台运行，等日志出现 `Done` 即就绪；游戏端口 25575，RCON 25576 密码 `eco_test_2026`）

- [ ] **Step 2: RCON 验证**

用 `%TEMP%\rcon_query.py "weathering genes" out.txt` 读出（UTF-8），确认动物查询行含 `速度 跳跃 生长 颜色 贪吃 感知` 10 项。

- [ ] **Step 3: 行为/外观验证**（游戏内管理员 `landspace`）
- 兔子/绵羊/狐狸/鹦鹉：基因 color 高低的个体应显示不同原版变体
- 高 speed 个体跑动明显更快；高 jump 个体跳得更高
- 幼体 growth 高的更快长大
- 贪吃个体更频繁低头吃草；感知个体更早察觉远处天敌
- 喂食繁殖出后代，`/weathering genes` 看后代基因继承 + 颜色变体遗传

- [ ] **Step 4: 回归确认**
- 普通动物（牛/猪/鸡，无变体）颜色基因不报错、外观不变
- 蜜蜂（无 baby 阶段）成长基因不报错
- 关掉 `genetics.enabled` 后 `/weathering reload`，动物回退旧行为（无速度/跳跃/贪吃调制），确认 Gate 生效

- [ ] **Step 5: 收尾**（无代码改动则跳过提交）

如果验证发现问题，回到对应 Task 修复后重跑编译；全部通过后此 Task 完成。

---

## 自检对照（spec → plan）

| Spec 要求 | Plan Task |
|-----------|-----------|
| AnimalData 加 6 基因等位 + 表型 + NBT | Task 1 |
| AnimalGenetics wild/inherit + 6 表型公式 | Task 2 |
| GeneticsSpec 加 6 配置 + legendChance 预留 | Task 3 |
| speed/jump 属性修饰符（applyVitality 模式）| Task 4 |
| growth 幼体成长加速 | Task 4 |
| color 映射原版变体（仅变体动物）+ 后代遗传 | Task 5 |
| appetite 贪吃阈值 + senses 感知半径 | Task 6 |
| /weathering genes 显示 10 基因 | Task 7 |
| 实机验证 + Geyser 安全回归 | Task 8 |

**明确不做**（spec 已声明）：ferocity / docile / luck / resilience / glow 独立基因、可见体型缩放、成就系统。稀有基因层仅 Task 3 预留 `legendChance` 字段，不消费。
