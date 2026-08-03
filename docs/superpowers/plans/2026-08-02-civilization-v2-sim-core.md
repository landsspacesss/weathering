# civilization v2 — 模拟核心（sim 纯逻辑）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 实现 civilization v2 的纯逻辑模拟核心——RimWorld 式优先级分派、资源缺口检测、情绪/个性/技能/社交/饥饿，全在 `dev.servercontent.civilization.sim` 包内，零 MC 依赖、纯 JUnit 可测。

**Architecture:** 本计划只做**纯逻辑"大脑"**（实体无关）。新包 `sim`，每个概念一个类。`VillagerProfile` 是每个村民的大脑聚合体（个性+技能+情绪+优先级+社交+饥饿），后续村民实体接线（mixin/attachment）直接驱动它。调度/缺口检测是静态纯函数。

**Tech Stack:** Java 25（`options.release=25`）、JUnit 5、Fabric-Loom 测试子项目（同 `ResidentMindTest`/`NaturalSitePlannerTest` 风格，纯逻辑、无 MC 注册表）。Gradle 命令需显式 `JAVA_HOME=C:/Program Files/Java/jdk-26.0.1`（仓库根跑，`-p civilization`）。

**后续计划（不在本文件）：** ① 村民实体接线（villager tick 驱动 `VillagerProfile`、mixin 去钟繁殖、persistent attachment、brain goal 干活）② 掠夺者反派 ③ 轻量修/扩建筑 ④ 交易员/流浪商人双向交易。

---

## 测试/构建命令（本计划所有 Task 通用）

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.sim.*"   # 跑 sim 全部测试
.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.sim.WorkTypeTest"  # 单个
```

预期：每个测试先红（类/方法不存在→编译失败），实现后绿。

---

### Task 1: WorkType 枚举

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/WorkType.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/WorkTypeTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkTypeTest {
    @Test void taxonomyCoversCoreRoles() {
        assertTrue(WorkType.values().length >= 17);
        assertNotNull(WorkType.valueOf("FOREST"));
        assertNotNull(WorkType.valueOf("TRADE"));
        assertNotNull(WorkType.valueOf("FIREFIGHT"));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.sim.WorkTypeTest"`
Expected: 编译失败，`WorkType` 不存在。

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

/** 村民可执行的工作类型（RimWorld 式）。不绑定实体。 */
public enum WorkType {
    FOREST, MINE, BUILD, GUARD, FORAGE, FARM, FISH, HERD,
    BUTCHER, SMITH, MASON, ALCHEMY, CARTOGRAPHY, FLETCH, LEATHER, TRADE, FIREFIGHT
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.sim.WorkTypeTest"`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/WorkType.java civilization/src/test/java/dev/servercontent/civilization/sim/WorkTypeTest.java
git commit -m "feat(civilization): sim.WorkType 工作类型枚举"
```

---

### Task 2: ResourceType 枚举

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/ResourceType.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/ResourceTypeTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResourceTypeTest {
    @Test void taxonomyCoversSurvivalResources() {
        assertNotNull(ResourceType.valueOf("FOOD"));
        assertNotNull(ResourceType.valueOf("LEATHER"));
        assertNotNull(ResourceType.valueOf("WOOL"));
        assertNotNull(ResourceType.valueOf("IRON"));
        assertNotNull(ResourceType.valueOf("NETHER_MATERIALS"));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**（同上命令，`ResourceType` 不存在）

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

/** 聚落资源清单（缺口检测的需求域）。 */
public enum ResourceType {
    FOOD, WOOD, STONE, LEATHER, WOOL, IRON, TOOLS, WEAPONS,
    BEDS, BOOKS, POTIONS, ARROWS, NETHER_MATERIALS, SEEDS
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/ResourceType.java civilization/src/test/java/dev/servercontent/civilization/sim/ResourceTypeTest.java
git commit -m "feat(civilization): sim.ResourceType 资源清单枚举"
```

---

### Task 3: Skill（单技能记录）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/Skill.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/SkillTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SkillTest {
    @Test void startsAtLevelOne() {
        Skill s = new Skill(WorkType.FOREST);
        assertEquals(1, s.level());
        assertEquals(0, s.xp());
    }
    @Test void addXpRaisesLevelAcrossThresholds() {
        Skill s = new Skill(WorkType.FOREST);
        Skill grown = s.addXp(550, 1.0);
        assertTrue(grown.level() >= 3, "550xp 应跨过 lvl1→2(100) 与 lvl2→3(200)");
    }
    @Test void multiplierScalesXp() {
        Skill base = new Skill(WorkType.MINE).addXp(100, 1.0);
        Skill lazy = new Skill(WorkType.MINE).addXp(100, 0.5);
        assertTrue(base.xp() > lazy.xp());
    }
    @Test void levelCappedAtFive() {
        Skill s = new Skill(WorkType.GUARD).addXp(100_000, 1.0);
        assertEquals(5, s.level());
    }
    @Test void rejectsOutOfRange() {
        assertThrows(IllegalArgumentException.class, () -> new Skill(WorkType.BUILD, 6, 0));
        assertThrows(IllegalArgumentException.class, () -> new Skill(WorkType.BUILD, 1, -5));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

/** 单工作类型的技能等级+XP。等级 1–5，升级所需 XP = level*100。 */
public record Skill(WorkType work, int level, int xp) {
    public Skill {
        if (level < 1 || level > 5) throw new IllegalArgumentException("level " + level);
        if (xp < 0) throw new IllegalArgumentException("xp " + xp);
    }
    public Skill(WorkType work) { this(work, 1, 0); }

    /** 累加（经个性倍率缩放后）经验并结算升级，返回新 Skill。 */
    public Skill addXp(int amount, double multiplier) {
        int total = xp + (int) Math.round(amount * multiplier);
        int lvl = level;
        int remainder = total;
        while (lvl < 5 && remainder >= xpForNext(lvl)) { remainder -= xpForNext(lvl); lvl++; }
        return new Skill(work, lvl, remainder);
    }
    public static int xpForNext(int level) { return level * 100; }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/Skill.java civilization/src/test/java/dev/servercontent/civilization/sim/SkillTest.java
git commit -m "feat(civilization): sim.Skill 技能等级+XP"
```

---

### Task 4: Skills（村民全技能表）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/Skills.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/SkillsTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SkillsTest {
    @Test void allWorkTypesDefaultLevelOne() {
        Skills skills = new Skills();
        for (WorkType w : WorkType.values()) assertEquals(1, skills.level(w));
    }
    @Test void addXpRaisesOnlyTargetWork() {
        Skills skills = new Skills();
        skills.addXp(WorkType.FOREST, 550, 1.0);
        assertTrue(skills.level(WorkType.FOREST) >= 3);
        assertEquals(1, skills.level(WorkType.MINE));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.EnumMap;
import java.util.Map;

/** 一个村民所有工作类型的技能。默认各 1 级。 */
public final class Skills {
    private final Map<WorkType, Skill> byWork = new EnumMap<>(WorkType.class);
    public Skills() { for (WorkType w : WorkType.values()) byWork.put(w, new Skill(w)); }
    public int level(WorkType w) { return byWork.get(w).level(); }
    public void addXp(WorkType w, int amount, double multiplier) { byWork.put(w, byWork.get(w).addXp(amount, multiplier)); }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/Skills.java civilization/src/test/java/dev/servercontent/civilization/sim/SkillsTest.java
git commit -m "feat(civilization): sim.Skills 村民全技能表"
```

---

### Task 5: EmotionSentiment + EmotionEvent

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/EmotionSentiment.java`
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/EmotionEvent.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/EmotionEventTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmotionEventTest {
    @Test void sentimentEnumHasBothPolarities() {
        assertEquals(2, EmotionSentiment.values().length);
        assertNotNull(EmotionSentiment.valueOf("POSITIVE"));
        assertNotNull(EmotionSentiment.valueOf("NEGATIVE"));
    }
    @Test void eventValidatesMagnitude() {
        assertDoesNotThrow(() -> new EmotionEvent(EmotionSentiment.POSITIVE, 5));
        assertThrows(IllegalArgumentException.class, () -> new EmotionEvent(EmotionSentiment.POSITIVE, 0));
        assertThrows(IllegalArgumentException.class, () -> new EmotionEvent(EmotionSentiment.POSITIVE, 11));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

/** 情绪事件情感极性。 */
public enum EmotionSentiment { POSITIVE, NEGATIVE }
```

```java
package dev.servercontent.civilization.sim;

/** 带情感标签的情绪事件（"想法环"的元素）。magnitude 1–10。 */
public record EmotionEvent(EmotionSentiment sentiment, int magnitude) {
    public EmotionEvent {
        if (magnitude < 1 || magnitude > 10) throw new IllegalArgumentException("magnitude " + magnitude);
    }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/EmotionSentiment.java civilization/src/main/java/dev/servercontent/civilization/sim/EmotionEvent.java civilization/src/test/java/dev/servercontent/civilization/sim/EmotionEventTest.java
git commit -m "feat(civilization): sim 情绪事件与情感极性"
```

---

### Task 6: Mood（情绪模型）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/Mood.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/MoodTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MoodTest {
    @Test void initialBandIsSatisfied() {
        Mood mood = new Mood();
        assertEquals(Mood.MoodBand.SATISFIED, mood.band());
    }
    @Test void positivePushesTowardHappy() {
        Mood mood = new Mood();
        mood.apply(new EmotionEvent(EmotionSentiment.POSITIVE, 6), 1.0);
        mood.apply(new EmotionEvent(EmotionSentiment.POSITIVE, 6), 1.0);
        assertEquals(Mood.MoodBand.HAPPY, mood.band());
    }
    @Test void negativePushesTowardFurious() {
        Mood mood = new Mood();
        for (int i = 0; i < 8; i++) mood.apply(new EmotionEvent(EmotionSentiment.NEGATIVE, 6), 1.0);
        assertEquals(Mood.MoodBand.FURIOUS, mood.band());
    }
    @Test void magnitudeAndMultiplierAffectDelta() {
        Mood a = new Mood(); a.apply(new EmotionEvent(EmotionSentiment.POSITIVE, 10), 1.0);
        Mood b = new Mood(); b.apply(new EmotionEvent(EmotionSentiment.POSITIVE, 10), 0.6);
        assertTrue(a.value() > b.value());
    }
    @Test void clampedToRange() {
        Mood mood = new Mood();
        mood.apply(new EmotionEvent(EmotionSentiment.NEGATIVE, 10), 5.0);
        assertEquals(0, mood.value());
    }
    @Test void thoughtsRingCappedAtEight() {
        Mood mood = new Mood();
        for (int i = 0; i < 20; i++) mood.apply(new EmotionEvent(EmotionSentiment.POSITIVE, 1), 1.0);
        assertEquals(8, mood.thoughts().size());
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** 情绪模型：0–100 + 最近 8 条想法环。 */
public final class Mood {
    public static final int INITIAL = 70;
    private static final int THOUGHTS_CAPACITY = 8;
    private int value = INITIAL;
    private final Deque<EmotionEvent> thoughts = new ArrayDeque<>();

    public enum MoodBand { HAPPY, SATISFIED, UNHAPPY, FURIOUS }

    public int value() { return value; }
    public List<EmotionEvent> thoughts() { return List.copyOf(thoughts); }
    public MoodBand band() {
        if (value >= 80) return MoodBand.HAPPY;
        if (value >= 60) return MoodBand.SATISFIED;
        if (value >= 30) return MoodBand.UNHAPPY;
        return MoodBand.FURIOUS;
    }
    public void apply(EmotionEvent event, double personalityMultiplier) {
        int signed = event.sentiment() == EmotionSentiment.POSITIVE ? event.magnitude() : -event.magnitude();
        int delta = (int) Math.round(signed * personalityMultiplier);
        value = Math.max(0, Math.min(100, value + delta));
        thoughts.addLast(event);
        while (thoughts.size() > THOUGHTS_CAPACITY) thoughts.removeFirst();
    }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/Mood.java civilization/src/test/java/dev/servercontent/civilization/sim/MoodTest.java
git commit -m "feat(civilization): sim.Mood 情绪模型"
```

---

### Task 7: Trait 枚举

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/Trait.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/TraitTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TraitTest {
    @Test void coversTenTraits() {
        assertEquals(10, Trait.values().length);
        assertNotNull(Trait.valueOf("LAZY"));
        assertNotNull(Trait.valueOf("TIMID"));
        assertNotNull(Trait.valueOf("LONER"));
        assertNotNull(Trait.valueOf("MOODY"));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

/** 个性特质（模拟核心版；与 v1 的 dev.servercontent.civilization.Trait 无关）。 */
public enum Trait {
    DILIGENT, LAZY, BRAVE, TIMID, SOCIAL, LONER, GREEDY, CALM, MOODY, STOIC
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/Trait.java civilization/src/test/java/dev/servercontent/civilization/sim/TraitTest.java
git commit -m "feat(civilization): sim.Trait 个性特质枚举"
```

---

### Task 8: Personality（个性行为调制）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/Personality.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/PersonalityTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.*;

class PersonalityTest {
    private static Personality p(Trait... traits) { return new Personality(EnumSet.copyOf(java.util.List.of(traits))); }

    @Test void diligentBoostsXp() {
        assertEquals(1.25, p(Trait.DILIGENT).xpMultiplier(WorkType.FOREST));
        assertEquals(0.75, p(Trait.LAZY).xpMultiplier(WorkType.FOREST));
        assertEquals(1.0, p().xpMultiplier(WorkType.FOREST));
    }
    @Test void moodyAmplifiesCalmDamps() {
        assertEquals(1.5, p(Trait.MOODY).moodMultiplier(EmotionSentiment.POSITIVE));
        assertEquals(0.6, p(Trait.CALM).moodMultiplier(EmotionSentiment.POSITIVE));
    }
    @Test void stoicDampsNegativeMood() {
        Personality stoic = p(Trait.STOIC);
        assertEquals(0.5, stoic.moodMultiplier(EmotionSentiment.NEGATIVE)); // 1.0 base * 0.5
        assertEquals(1.0, p().moodMultiplier(EmotionSentiment.NEGATIVE));
    }
    @Test void socialMultiplier() {
        assertEquals(1.5, p(Trait.SOCIAL).socialMultiplier());
        assertEquals(0.5, p(Trait.LONER).socialMultiplier());
        assertEquals(1.0, p().socialMultiplier());
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.EnumSet;

/** 个性：一组特质 + 各行为调制系数。 */
public final class Personality {
    private final EnumSet<Trait> traits;
    public Personality(EnumSet<Trait> traits) { this.traits = traits.clone(); }
    public boolean has(Trait t) { return traits.contains(t); }

    public double xpMultiplier(WorkType work) {
        if (has(Trait.DILIGENT)) return 1.25;
        if (has(Trait.LAZY)) return 0.75;
        return 1.0;
    }
    public double moodMultiplier(EmotionSentiment sentiment) {
        double base = has(Trait.MOODY) ? 1.5 : has(Trait.CALM) ? 0.6 : 1.0;
        if (sentiment == EmotionSentiment.NEGATIVE && has(Trait.STOIC)) base *= 0.5;
        return base;
    }
    public double socialMultiplier() {
        if (has(Trait.SOCIAL)) return 1.5;
        if (has(Trait.LONER)) return 0.5;
        return 1.0;
    }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/Personality.java civilization/src/test/java/dev/servercontent/civilization/sim/PersonalityTest.java
git commit -m "feat(civilization): sim.Personality 个性行为调制"
```

---

### Task 9: WorkPriority（RimWorld 优先级 1–4）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/WorkPriority.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/WorkPriorityTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkPriorityTest {
    @Test void defaultIsLowPriority() {
        WorkPriority wp = new WorkPriority(4);
        assertEquals(4, wp.priority(WorkType.FOREST));
    }
    @Test void setAndRead() {
        WorkPriority wp = new WorkPriority(4);
        wp.set(WorkType.FOREST, 1);
        assertEquals(1, wp.priority(WorkType.FOREST));
        assertEquals(4, wp.priority(WorkType.MINE));
    }
    @Test void rejectsOutOfRange() {
        WorkPriority wp = new WorkPriority(4);
        assertThrows(IllegalArgumentException.class, () -> wp.set(WorkType.FOREST, 0));
        assertThrows(IllegalArgumentException.class, () -> wp.set(WorkType.FOREST, 5));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.EnumMap;
import java.util.Map;

/** 每个工作类型的优先级（1 最优先，4 关闭）。 */
public final class WorkPriority {
    private final Map<WorkType, Integer> priority = new EnumMap<>(WorkType.class);
    public WorkPriority(int all) { for (WorkType w : WorkType.values()) priority.put(w, all); }
    public void set(WorkType w, int p) {
        if (p < 1 || p > 4) throw new IllegalArgumentException("priority " + p);
        priority.put(w, p);
    }
    public int priority(WorkType w) { return priority.get(w); }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/WorkPriority.java civilization/src/test/java/dev/servercontent/civilization/sim/WorkPriorityTest.java
git commit -m "feat(civilization): sim.WorkPriority 优先级表"
```

---

### Task 10: FoodNeed（全民吃饭）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/FoodNeed.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/FoodNeedTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodNeedTest {
    @Test void startsFullAndDecays() {
        FoodNeed f = new FoodNeed();
        assertEquals(100, f.hunger());
        f.decay();
        assertEquals(99, f.hunger());
    }
    @Test void starvingAtZero() {
        FoodNeed f = new FoodNeed();
        for (int i = 0; i < 120; i++) f.decay();
        assertEquals(0, f.hunger());
        assertTrue(f.starving());
    }
    @Test void eatRefills() {
        FoodNeed f = new FoodNeed();
        for (int i = 0; i < 40; i++) f.decay();
        f.eat();
        assertEquals(100, f.hunger());
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

/** 全民吃饭硬需求：每个村民独立饥饿度。 */
public final class FoodNeed {
    private int hunger = 100;
    public int hunger() { return hunger; }
    public boolean starving() { return hunger <= 0; }
    public void decay() { hunger = Math.max(0, hunger - 1); }
    public void eat() { hunger = 100; }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/FoodNeed.java civilization/src/test/java/dev/servercontent/civilization/sim/FoodNeedTest.java
git commit -m "feat(civilization): sim.FoodNeed 饥饿度"
```

---

### Task 11: RelationshipGraph（社交亲密度）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/RelationshipGraph.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/RelationshipGraphTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class RelationshipGraphTest {
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    @Test void startsNeutral() { assertEquals(0, new RelationshipGraph().affinity(b)); }
    @Test void adjustAndClamp() {
        RelationshipGraph g = new RelationshipGraph();
        g.adjust(b, 60, 1.0);
        assertEquals(60, g.affinity(b));
        assertTrue(g.isFriend(b));
        g.adjust(b, 200, 1.0);
        assertEquals(100, g.affinity(b));
    }
    @Test void rival() {
        RelationshipGraph g = new RelationshipGraph();
        g.adjust(b, -50, 1.0);
        assertTrue(g.isRival(b));
    }
    @Test void socialMultiplierScales() {
        RelationshipGraph g = new RelationshipGraph();
        g.adjust(b, 10, 1.5);
        assertEquals(15, g.affinity(b));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 一个村民对聚落内其他村民的两两亲密度图。 */
public final class RelationshipGraph {
    private final Map<UUID, Integer> affinity = new HashMap<>();
    public int affinity(UUID other) { return affinity.getOrDefault(other, 0); }
    public void adjust(UUID other, int delta, double multiplier) {
        int value = Math.max(-100, Math.min(100, affinity(other) + (int) Math.round(delta * multiplier)));
        affinity.put(other, value);
    }
    public boolean isFriend(UUID other) { return affinity(other) >= 40; }
    public boolean isRival(UUID other) { return affinity(other) <= -40; }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/RelationshipGraph.java civilization/src/test/java/dev/servercontent/civilization/sim/RelationshipGraphTest.java
git commit -m "feat(civilization): sim.RelationshipGraph 亲密度图"
```

---

### Task 12: DispatchEngine（RimWorld 优先级×技能分派）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/DispatchEngine.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/DispatchEngineTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class DispatchEngineTest {
    @Test void picksHighestPriorityWork() {
        WorkPriority wp = new WorkPriority(4);
        wp.set(WorkType.FOREST, 1);
        wp.set(WorkType.MINE, 2);
        Skills skills = new Skills();
        assertEquals(WorkType.FOREST, DispatchEngine.choose(wp, skills, EnumSet.of(WorkType.FOREST, WorkType.MINE)));
    }
    @Test void higherSkillBreaksTieAtSamePriority() {
        WorkPriority wp = new WorkPriority(4);
        wp.set(WorkType.FOREST, 1);
        wp.set(WorkType.MINE, 1);
        Skills skills = new Skills();
        skills.addXp(WorkType.MINE, 550, 1.0);
        assertEquals(WorkType.MINE, DispatchEngine.choose(wp, skills, EnumSet.of(WorkType.FOREST, WorkType.MINE)));
    }
    @Test void nullWhenNothingDemanded() {
        WorkPriority wp = new WorkPriority(4);
        Skills skills = new Skills();
        assertNull(DispatchEngine.choose(wp, skills, Set.of()));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.Set;

/** 优先级分派：一个村民从需求集里选最高分的工作。分 = (5-优先级) × (0.5+技能0.5)。 */
public final class DispatchEngine {
    private DispatchEngine() {}
    public static WorkType choose(WorkPriority priorities, Skills skills, Set<WorkType> demanded) {
        WorkType best = null;
        double bestScore = 0;
        for (WorkType w : demanded) {
            double score = (5 - priorities.priority(w)) * (0.5 + skills.level(w) * 0.5);
            if (score > bestScore) { bestScore = score; best = w; }
        }
        return best;
    }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/DispatchEngine.java civilization/src/test/java/dev/servercontent/civilization/sim/DispatchEngineTest.java
git commit -m "feat(civilization): sim.DispatchEngine 优先级×技能分派"
```

---

### Task 13: Production + DependencyGraph（生产依赖图）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/Production.java`
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/DependencyGraph.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/DependencyGraphTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.*;

class DependencyGraphTest {
    @Test void registersAndFindsProducers() {
        DependencyGraph g = new DependencyGraph();
        g.register(new Production(WorkType.FOREST, EnumSet.of(ResourceType.WOOD), EnumSet.noneOf(ResourceType.class)));
        assertTrue(g.producers(ResourceType.WOOD).contains(WorkType.FOREST));
        assertTrue(g.producers(ResourceType.LEATHER).isEmpty());
    }
    @Test void butcherProducesLeatherFromCows() {
        DependencyGraph g = new DependencyGraph();
        g.register(new Production(WorkType.BUTCHER, EnumSet.of(ResourceType.FOOD, ResourceType.LEATHER), EnumSet.noneOf(ResourceType.class)));
        assertTrue(g.producers(ResourceType.LEATHER).contains(WorkType.BUTCHER));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.Set;

/** 一个工作类型的输入/输出。 */
public record Production(WorkType work, Set<ResourceType> outputs, Set<ResourceType> inputs) {}
```

```java
package dev.servercontent.civilization.sim;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** 生产依赖图：注册各工作类型的产出，供缺口检测反向查找生产者。 */
public final class DependencyGraph {
    private final Map<WorkType, Production> productions = new EnumMap<>(WorkType.class);
    public void register(Production p) { productions.put(p.work(), p); }
    public Set<WorkType> producers(ResourceType resource) {
        Set<WorkType> result = EnumSet.noneOf(WorkType.class);
        for (Production p : productions.values()) if (p.outputs().contains(resource)) result.add(p.work());
        return result;
    }
    public Production production(WorkType w) { return productions.get(w); }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/Production.java civilization/src/main/java/dev/servercontent/civilization/sim/DependencyGraph.java civilization/src/test/java/dev/servercontent/civilization/sim/DependencyGraphTest.java
git commit -m "feat(civilization): sim 生产依赖图"
```

---

### Task 14: GapDetector（资源缺口检测）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/GapReport.java`
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/GapDetector.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/GapDetectorTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class GapDetectorTest {
    private static DependencyGraph graph() {
        DependencyGraph g = new DependencyGraph();
        g.register(new Production(WorkType.FOREST, EnumSet.of(ResourceType.WOOD), EnumSet.noneOf(ResourceType.class)));
        g.register(new Production(WorkType.BUTCHER, EnumSet.of(ResourceType.FOOD, ResourceType.LEATHER), EnumSet.noneOf(ResourceType.class)));
        return g;
    }
    @Test void leatherGapWhenNoButcherStaffed() {
        Set<ResourceType> demanded = EnumSet.of(ResourceType.LEATHER);
        Set<WorkType> staffed = EnumSet.of(WorkType.FOREST);
        List<ResourceType> gaps = GapDetector.gaps(demanded, graph(), staffed);
        assertEquals(List.of(ResourceType.LEATHER), gaps);
    }
    @Test void noGapWhenProducerStaffed() {
        Set<ResourceType> demanded = EnumSet.of(ResourceType.LEATHER);
        Set<WorkType> staffed = EnumSet.of(WorkType.BUTCHER);
        assertTrue(GapDetector.gaps(demanded, graph(), staffed).isEmpty());
    }
    @Test void noProducerMeansExternalSourceNeeded() {
        assertFalse(GapDetector.hasAnyProducer(ResourceType.NETHER_MATERIALS, graph()));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.List;

/** 一个资源缺口的检测结果。 */
public record GapReport(ResourceType resource, boolean hasProducer, boolean staffed) {
    public boolean needsExternal() { return !hasProducer; }
    public boolean needsStaffing() { return hasProducer && !staffed; }
}
```

```java
package dev.servercontent.civilization.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 从需求反向沿依赖图找生产者；某物被需要但无在岗生产者即缺口。 */
public final class GapDetector {
    private GapDetector() {}
    public static List<GapReport> detect(Set<ResourceType> demanded, DependencyGraph graph, Set<WorkType> staffed) {
        List<GapReport> reports = new ArrayList<>();
        for (ResourceType r : demanded) {
            boolean hasProducer = !graph.producers(r).isEmpty();
            boolean staffedProducer = graph.producers(r).stream().anyMatch(staffed::contains);
            if (!hasProducer || !staffedProducer) reports.add(new GapReport(r, hasProducer, staffedProducer));
        }
        return reports;
    }
    public static boolean hasAnyProducer(ResourceType r, DependencyGraph graph) { return !graph.producers(r).isEmpty(); }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/GapReport.java civilization/src/main/java/dev/servercontent/civilization/sim/GapDetector.java civilization/src/test/java/dev/servercontent/civilization/sim/GapDetectorTest.java
git commit -m "feat(civilization): sim 资源缺口检测"
```

---

### Task 15: VillagerProfile（大脑聚合体 + 集成测试）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/sim/VillagerProfile.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/sim/VillagerProfileTest.java`

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.sim;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class VillagerProfileTest {
    @Test void aggregatesBrainState() {
        VillagerProfile v = new VillagerProfile(UUID.randomUUID(),
            new Personality(EnumSet.of(Trait.DILIGENT)), new WorkPriority(4));
        assertEquals(70, v.mood().value());
        assertEquals(100, v.food().hunger());
        assertEquals(1, v.skills().level(WorkType.FOREST));
    }
    @Test void diligentMoodBoostAndXp() {
        VillagerProfile v = new VillagerProfile(UUID.randomUUID(),
            new Personality(EnumSet.of(Trait.DILIGENT)), new WorkPriority(4));
        v.mood().apply(new EmotionEvent(EmotionSentiment.POSITIVE, 6), v.personality().moodMultiplier(EmotionSentiment.POSITIVE));
        assertEquals(76, v.mood().value()); // 70 + 6（DILIGENT 不调制心情，倍率 1.0）
        v.skills().addXp(WorkType.FOREST, 100, v.personality().xpMultiplier(WorkType.FOREST));
        assertEquals(2, v.skills().level(WorkType.FOREST)); // 125xp → 跨过 lvl1→2(100)，余 25
    }
    @Test void socialAdjustGoesThroughGraph() {
        VillagerProfile v = new VillagerProfile(UUID.randomUUID(),
            new Personality(EnumSet.of(Trait.SOCIAL)), new WorkPriority(4));
        UUID other = UUID.randomUUID();
        v.social().adjust(other, 20, v.personality().socialMultiplier());
        assertEquals(30, v.social().affinity(other));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.sim;

import java.util.UUID;

/** 每个村民的完整大脑状态聚合体：个性+技能+情绪+优先级+社交+饥饿。 */
public final class VillagerProfile {
    private final UUID id;
    private final Personality personality;
    private final Skills skills = new Skills();
    private final Mood mood = new Mood();
    private final WorkPriority priorities;
    private final RelationshipGraph social = new RelationshipGraph();
    private final FoodNeed food = new FoodNeed();

    public VillagerProfile(UUID id, Personality personality, WorkPriority priorities) {
        this.id = id;
        this.personality = personality;
        this.priorities = priorities;
    }
    public UUID id() { return id; }
    public Personality personality() { return personality; }
    public Skills skills() { return skills; }
    public Mood mood() { return mood; }
    public WorkPriority priorities() { return priorities; }
    public RelationshipGraph social() { return social; }
    public FoodNeed food() { return food; }
}
```

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 跑全 sim 测试集确认无回归**

Run: `.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.sim.*"`
Expected: 全绿。

- [ ] **Step 6: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/sim/VillagerProfile.java civilization/src/test/java/dev/servercontent/civilization/sim/VillagerProfileTest.java
git commit -m "feat(civilization): sim.VillagerProfile 大脑聚合体"
```

---

## 收尾

全部 15 个 Task 完成后，`sim` 包提供一套零 MC 依赖、可纯 JUnit 验证的模拟核心：工作类型/资源、技能成长、情绪模型、个性调制、RimWorld 优先级分派、生产依赖图 + 缺口检测、社交亲密度、全民饥饿、大脑聚合体。

**后续计划（另立文档）**：
1. **村民实体接线**：villager tick 驱动 `VillagerProfile`；persistent attachment 持久化；mixin 去钟繁殖；brain goal 把 `DispatchEngine.choose` 的产出接到真实方块操作。
2. **掠夺者反派**：自主 raid 调度 + 抢夺值钱入哨站箱 + 储粮。
3. **轻量修/扩建筑**：原版结构模板加载 + 逐块放置。
4. **交易员/流浪商人**：双向交易。
