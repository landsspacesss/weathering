# civilization v2 — 村民接线垂直切片实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把已完成的纯逻辑大脑（`dev.servercontent.civilization.sim.VillagerProfile`）接到原版村民实体上，形成第一个**端到端垂直切片**：村民 profile 经 Fabric Attachment 持久化、每 tick 驱动（饥饿/情绪）、并有一个真实工作行为（伐木）走通 `Brain.addActivity`、干活 + 赚技能 XP + 补种树苗。

**Architecture:** 复用 sim 纯逻辑。持久化用 Fabric Attachment API（`AttachmentRegistry.createPersistent` + `((AttachmentTarget) entity)`，实体附件自动随实体 NBT 序列化，无需手动 markUnsaved）。每 tick 用 mixin `@Inject` 进 `Villager.tick` 驱动 profile 并写回附件。工作行为 `extends Behavior<Villager>`，经 `Brain.addActivity` 注入（26.2 brain 数据驱动，须显式 addActivity）。

**Tech Stack:** Java 25（`options.release=25`）、Fabric-Loom、MC 26.2、Fabric Attachment API。Gradle 需 `JAVA_HOME=C:/Program Files/Java/jdk-26.0.1`，仓库根跑 `-p civilization`。**本计划大部分任务只能编译验证（`compileJava`），运行验证需用户的 dev 服务器**（subagent 无法运行 Minecraft server）——运行验证步骤明确标注「实机」。

## ⚠️ 映射警示（重要）

civilization 子项目用 loom **默认 Yarn 映射**，**不是 Mojang 映射**。下面的签名来自对 Mojang-mapped merged jar 的 javap，方法名/字段名与 Yarn 不同（实测：NBT 用 `getIntOr`/`getStringOr`/`getCompoundOrEmpty`/`getListOrEmpty`/`contains(String)`/`StringTag.value()`，而非 Mojang 的 `getInt`/`getList(key,type)`/`Tag.getAsString()`）。**Task 3/4 的代码按 Yarn 名改写**，实现时用 `javap` 对照 Yarn 命名或编译报错修正。Task 1 的 codec 已按 Yarn 适配并绿。

## 已确认的 MC 26.2 API（javap 反编译 merged jar，Mojang 名，供对照转 Yarn）

- 村民类 `net.minecraft.world.entity.npc.villager.Villager`，`tick()` public。
- `Behavior<E extends LivingEntity>`：protected `start/tick/stop(ServerLevel,E,long)`、`canStillUse(ServerLevel,E,long)`、`checkExtraStartConditions(ServerLevel,E)`（**仅两参**）、`hasRequiredMemories(E)`。框架自动管理 RUNNING/STOPPED，子类 `tick()` 只管做事。构造：`(Map<MemoryModuleType<?>,MemoryStatus>)` 或 `(…,int,int maxDuration)`。
- `Brain.addActivity(Activity, ImmutableList<? extends Pair<Integer,? extends BehaviorControl<? super E>>>, Set<Pair<MemoryModuleType<?>,MemoryStatus>>, Set<MemoryModuleType<?>>)` —— **26.2 只有这一个重载**，后两参可为空集。`Activity` 在 `net.minecraft.world.entity.schedule.Activity`。
- 导航：`Mob.getNavigation()` → `PathNavigation`；**无 `moveTo(BlockPos,speed)` 重载**，用 `nav.moveTo(x,y,z,speed)`。
- 附件：`AttachmentRegistry.createPersistent(Identifier, CompoundTag.CODEC)`；实体是 `AttachmentTarget`（Fabric EntityMixin 实现），持久附件自动随实体 NBT 存读。参考主 mod `EcoChunkStorage`。
- mixin：新类加进 `civilization/src/main/resources/civilization.mixins.json` 的 `server` 数组即可（fabric.mod.json 不用改）。

## 测试/构建命令

```powershell
export JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat -p civilization compileJava --offline      # 编译主代码
.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.wiring.*" --offline  # 跑接线单元测试
```

---

### Task 1: VillagerProfileCodec（profile ↔ NBT，可 TDD）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/wiring/VillagerProfileCodec.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/wiring/VillagerProfileCodecTest.java`

纯逻辑序列化：把 `VillagerProfile` 全状态编进 `CompoundTag`（纯 NBT，可离机测）。`VillagerProfile` 现有 getter：`id()`、`personality().has(Trait)`、`skills()`（无 getter 遍历——下面 codec 用 `skills().level(WorkType)`）、`mood().value()`/`thoughts()`、`priorities().priority(WorkType)`、`social().affinity(UUID)`（无遍历 getter）、`food().hunger()`。

因 `RelationshipGraph`/`Skills` 缺少遍历 getter，codec 需能拿到全部 state。为不重写 sim 类，本 codec 用**已知 WorkType/Trait 全集 + 已知社交对端列表（由外部传入）**。为保持简单，社交亲密度本切片**暂不持久化**（社交已在本片外，见 Task 5 注）。

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.wiring;

import dev.servercontent.civilization.sim.*;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class VillagerProfileCodecTest {
    @Test void roundTripsCoreState() {
        UUID id = UUID.randomUUID();
        Personality personality = new Personality(EnumSet.of(Trait.DILIGENT, Trait.BRAVE));
        WorkPriority priorities = new WorkPriority(4);
        priorities.set(WorkType.FOREST, 1);
        VillagerProfile v = new VillagerProfile(id, personality, priorities);
        v.mood().apply(new EmotionEvent(EmotionSentiment.NEGATIVE, 4), v.personality().moodMultiplier(EmotionSentiment.NEGATIVE));
        v.food().decay(); v.food().decay();
        v.skills().addXp(WorkType.FOREST, 550, v.personality().xpMultiplier(WorkType.FOREST));

        CompoundTag tag = VillagerProfileCodec.encode(v);
        VillagerProfile decoded = VillagerProfileCodec.decode(tag);

        assertEquals(id, decoded.id());
        assertTrue(decoded.personality().has(Trait.DILIGENT));
        assertTrue(decoded.personality().has(Trait.BRAVE));
        assertEquals(1, decoded.priorities().priority(WorkType.FOREST));
        assertEquals(4, decoded.priorities().priority(WorkType.MINE));
        assertEquals(v.mood().value(), decoded.mood().value());
        assertEquals(v.food().hunger(), decoded.food().hunger());
        assertTrue(decoded.skills().level(WorkType.FOREST) >= 3);
    }
    @Test void defaultsWhenTagMissing() {
        VillagerProfile decoded = VillagerProfileCodec.decode(new CompoundTag());
        assertEquals(70, decoded.mood().value());
        assertEquals(100, decoded.food().hunger());
        assertEquals(4, decoded.priorities().priority(WorkType.FOREST));
    }
}
```

注意：`CompoundTag` 属 Minecraft，但**纯数据可离机构造**（不碰注册表），故可 JUnit。若 `CompoundTag` 在纯 JUnit 触发 `ExceptionInInitializerError`（同主项目 `Blocks.POPPY` 陷阱），则改用 `net.minecraft.nbt.NbtOps`/纯 Map 兜底——先试 `CompoundTag`。

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat -p civilization test --tests "dev.servercontent.civilization.wiring.VillagerProfileCodecTest" --offline`
Expected: 编译失败，`VillagerProfileCodec` 不存在。

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.wiring;

import dev.servercontent.civilization.sim.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import java.util.UUID;

/** VillagerProfile ↔ CompoundTag 编解码（持久化用；社交亲密度本片不持久化）。 */
public final class VillagerProfileCodec {
    private VillagerProfileCodec() { }

    public static CompoundTag encode(VillagerProfile profile) {
        CompoundTag root = new CompoundTag();
        root.putString("id", profile.id().toString());
        ListTag traits = new ListTag();
        for (Trait t : Trait.values()) if (profile.personality().has(t)) traits.add(StringTag.valueOf(t.name()));
        root.put("traits", traits);
        CompoundTag priorities = new CompoundTag();
        for (WorkType w : WorkType.values()) priorities.putInt(w.name(), profile.priorities().priority(w));
        root.put("priorities", priorities);
        CompoundTag skills = new CompoundTag();
        for (WorkType w : WorkType.values()) skills.putInt(w.name(), profile.skills().level(w));
        root.put("skills", skills);
        root.putInt("mood", profile.mood().value());
        root.putInt("hunger", profile.food().hunger());
        return root;
    }

    public static VillagerProfile decode(CompoundTag root) {
        UUID id = root.contains("id") ? UUID.fromString(root.getString("id")) : UUID.randomUUID();
        EnumSet<Trait> traitSet = EnumSet.noneOf(Trait.class);
        if (root.contains("traits", Tag.TAG_LIST)) for (Tag tag : root.getList("traits", Tag.TAG_STRING)) traitSet.add(Trait.valueOf(tag.getAsString()));
        Personality personality = new Personality(traitSet);
        WorkPriority priorities = new WorkPriority(4);
        if (root.contains("priorities")) {
            CompoundTag p = root.getCompound("priorities");
            for (WorkType w : WorkType.values()) if (p.contains(w.name())) priorities.set(w, p.getInt(w.name()));
        }
        VillagerProfile profile = new VillagerProfile(id, personality, priorities);
        if (root.contains("skills")) {
            CompoundTag s = root.getCompound("skills");
            for (WorkType w : WorkType.values()) {
                if (!s.contains(w.name())) continue;
                int level = s.getInt(w.name());
                for (int i = 1; i < level; i++) profile.skills().addXp(w, Skill.xpForNext(i), 1.0);
            }
        }
        if (root.contains("mood")) for (int i = 70; i < root.getInt("mood"); i++) profile.mood().apply(new EmotionEvent(EmotionSentiment.POSITIVE, 1), 1.0);
        if (root.contains("hunger")) for (int i = 100; i > root.getInt("hunger"); i--) profile.food().decay();
        return profile;
    }
}
```

说明：skills 只存**等级**（还原时用 `addXp(xpForNext(i))` 逐级补 XP 到目标级）；mood/hunger 用事件/衰减**单调逼近**还原值（本片够用，精确值留待接线细化）。

- [ ] **Step 4: 跑测试确认通过**（若 `CompoundTag` 触发 `ExceptionInInitializerError`，把 codec 改用纯 `Map<String,?>/List` 中转，测试相应改，并在 Step 5 提交里注明）

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/wiring/VillagerProfileCodec.java civilization/src/test/java/dev/servercontent/civilization/wiring/VillagerProfileCodecTest.java
git commit -m "feat(civilization): wiring.VillagerProfileCodec profile↔NBT 编解码"
```

---

### Task 2: VillagerProfileAttachment（附件注册 + profile 存取）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/wiring/VillagerProfileAttachment.java`
- Test: `civilization/src/test/java/dev/servercontent/civilization/wiring/VillagerProfileAttachmentTest.java`（对 codec 包一层，纯逻辑可测）

把 attachment 注册 + profile 从实体存取封装成单一入口，供 mixin 调用。

- [ ] **Step 1: 写失败测试**

```java
package dev.servercontent.civilization.wiring;

import dev.servercontent.civilization.sim.*;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class VillagerProfileAttachmentTest {
    @Test void createNewProfileWhenAbsent() {
        VillagerProfile p = VillagerProfileAttachment.decodeTag(new CompoundTag(), UUID.randomUUID());
        assertEquals(70, p.mood().value());
    }
    @Test void reencodeRoundTrips() {
        UUID id = UUID.randomUUID();
        VillagerProfile v = new VillagerProfile(id, new Personality(EnumSet.of(Trait.DILIGENT)), new WorkPriority(4));
        v.skills().addXp(WorkType.FOREST, 550, 1.0);
        CompoundTag tag = VillagerProfileAttachment.encodeTag(v);
        VillagerProfile back = VillagerProfileAttachment.decodeTag(tag, id);
        assertTrue(back.skills().level(WorkType.FOREST) >= 3);
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

- [ ] **Step 3: 实现**

```java
package dev.servercontent.civilization.wiring;

import dev.servercontent.civilization.sim.VillagerProfile;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** 村民 profile 附件：注册 + 实体存取封装。 */
public final class VillagerProfileAttachment {
    private VillagerProfileAttachment() { }
    public static CompoundTag encodeTag(VillagerProfile profile) { return VillagerProfileCodec.encode(profile); }
    public static VillagerProfile decodeTag(CompoundTag tag, UUID id) { return VillagerProfileCodec.decode(tag); }
}
```

（本类主要做"注册/接线"，真正 `AttachmentType` 在 Task 3 的 runtime 里 `createPersistent` 注册；此处 encode/decode 薄封装供测试与 mixin 共用。若你希望注册也纯逻辑可测，可把 `Identifier` 常量放这里。）

- [ ] **Step 4: 跑测试确认通过**

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/wiring/VillagerProfileAttachment.java civilization/src/test/java/dev/servercontent/civilization/wiring/VillagerProfileAttachmentTest.java
git commit -m "feat(civilization): wiring 附件封装"
```

---

### Task 3: VillagerTickMixin（驱动 profile + 持久化）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/wiring/VillagerWiringRuntime.java`
- Create: `civilization/src/main/java/dev/servercontent/civilization/mixin/VillagerTickMixin.java`
- Modify: `civilization/src/main/resources/civilization.mixins.json`（server 数组加 `VillagerTickMixin`）
- Test: 无（需实机）

- [ ] **Step 1: 实现 runtime 附件注册**（`compileJava` 验证编译）

```java
package dev.servercontent.civilization.wiring;

import dev.servercontent.civilization.sim.VillagerProfile;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;

/** 村民 profile 附件注册与 tick 驱动。 */
public final class VillagerWiringRuntime {
    private static final Identifier PROFILE_ID = Identifier.fromNamespaceAndPath("civilization", "v2_profile");
    private static final AttachmentType<CompoundTag> PROFILE = AttachmentRegistry.createPersistent(PROFILE_ID, CompoundTag.CODEC);

    private VillagerWiringRuntime() { }

    /** 取某村民的 profile（无则新建）。 */
    public static VillagerProfile profile(Villager villager) {
        AttachmentTarget target = (AttachmentTarget) villager;
        CompoundTag tag = target.getAttached(PROFILE);
        if (tag == null) { tag = new CompoundTag(); target.setAttached(PROFILE, tag); }
        return VillagerProfileAttachment.decodeTag(tag, villager.getUUID());
    }

    /** 把 profile 写回附件（实体持久附件自动随实体 NBT 保存）。 */
    public static void save(Villager villager, VillagerProfile profile) {
        ((AttachmentTarget) villager).setAttached(PROFILE, VillagerProfileAttachment.encodeTag(profile));
    }

    /** 每 tick 驱动：饥饿衰减 + 情绪输入 + 回写。 */
    public static void tick(Villager villager) {
        if (villager.level().isClientSide()) return;
        VillagerProfile profile = profile(villager);
        profile.food().decay();
        if (profile.food().hunger() < 20) profile.mood().apply(new dev.servercontent.civilization.sim.EmotionEvent(dev.servercontent.civilization.sim.EmotionSentiment.NEGATIVE, 1), profile.personality().moodMultiplier(dev.servercontent.civilization.sim.EmotionSentiment.NEGATIVE));
        save(villager, profile);
    }
}
```

- [ ] **Step 2: 实现 mixin 注入 tick**（`compileJava` 验证）

```java
package dev.servercontent.civilization.mixin;

import dev.servercontent.civilization.wiring.VillagerWiringRuntime;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerTickMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void civilization$driveProfile(CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        VillagerWiringRuntime.tick(self);
    }
}
```

- [ ] **Step 3: 注册到 mixins 配置**

`civilization/src/main/resources/civilization.mixins.json` 的 `server` 数组改为：
```json
"server": ["PlayerListMixin", "VillagerTickMixin"]
```

- [ ] **Step 4: 编译 + 实机验证**

Run: `.\gradlew.bat -p civilization compileJava --offline` → BUILD SUCCESSFUL。
**实机（需用户 dev 服务器）**：`.\gradlew.bat -p civilization runServer`，观察村民每 tick 被驱动（附件正常存取、不崩、村民仍正常活动）。

- [ ] **Step 5: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/wiring/VillagerWiringRuntime.java civilization/src/main/java/dev/servercontent/civilization/mixin/VillagerTickMixin.java civilization/src/main/resources/civilization.mixins.json
git commit -m "feat(civilization): 村民 tick 驱动 profile + 附件持久化"
```

---

### Task 4: LumberjackBehavior（真实干活 + XP + 补种）

**Files:**
- Create: `civilization/src/main/java/dev/servercontent/civilization/wiring/LumberjackBehavior.java`
- Test: 无（需实机；纯逻辑部分如"找最近原木"可抽纯函数测）

自定义 `Behavior<Villager>`：找附近原木 → 走过去 → 破坏 → 赚 FOREST XP → 补种树苗。

- [ ] **Step 1: 实现 Behavior**（`compileJava` 验证）

```java
package dev.servercontent.civilization.wiring;

import dev.servercontent.civilization.sim.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Map;

/** 伐木：找最近原木→破坏→FOREST XP→补种树苗。 */
public final class LumberjackBehavior extends Behavior<Villager> {
    private static final int RADIUS = 24;
    private BlockPos target;
    private int breakTicks;

    public LumberjackBehavior() {
        super(Map.of(), 60, 120);
    }

    @Override protected boolean checkExtraStartConditions(ServerLevel level, Villager villager) {
        return findTree(level, villager) != null;
    }

    @Override protected void start(ServerLevel level, Villager villager, long time) {
        this.target = findTree(level, villager);
        this.breakTicks = 0;
    }

    @Override protected void tick(ServerLevel level, Villager villager, long time) {
        if (target == null) return;
        double speed = 0.8;
        villager.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), speed);
        if (villager.blockPosition().distSqr(target) > 9) return;
        if (++breakTicks >= 20) {
            BlockState state = level.getBlockState(target);
            level.destroyBlock(target, true, villager);
            VillagerProfile profile = VillagerWiringRuntime.profile(villager);
            profile.skills().addXp(WorkType.FOREST, 5, profile.personality().xpMultiplier(WorkType.FOREST));
            VillagerWiringRuntime.save(villager, profile);
            maybePlantSapling(level, villager, state);
            target = null;
        }
    }

    @Override protected void stop(ServerLevel level, Villager villager, long time) { this.target = null; }

    private BlockPos findTree(ServerLevel level, Villager villager) {
        BlockPos base = villager.blockPosition();
        for (int x = -RADIUS; x <= RADIUS; x++) for (int y = -4; y <= 8; y++) for (int z = -RADIUS; z <= RADIUS; z++) {
            BlockPos pos = base.offset(x, y, z);
            if (isLog(level.getBlockState(pos).getBlock())) return pos;
        }
        return null;
    }
    private static boolean isLog(Block b) { return b == Blocks.OAK_LOG || b == Blocks.BIRCH_LOG || b == Blocks.SPRUCE_LOG || b == Blocks.JUNGLE_LOG; }
    private void maybePlantSapling(ServerLevel level, Villager villager, BlockState felled) {
        Block sapling = switch (felled.getBlock()) {
            case Blocks oak -> Blocks.OAK_SAPLING;
            case Blocks birch -> Blocks.BIRCH_SAPLING;
            case Blocks spruce -> Blocks.SPRUCE_SAPLING;
            case Blocks jungle -> Blocks.JUNGLE_SAPLING;
            default -> null;
        };
        if (sapling == null) return;
        BlockPos below = target == null ? villager.blockPosition().below() : null;
        // 在原木原位置下方补种
        if (below != null && level.getBlockState(below).isAir()) level.setBlock(below, sapling.defaultBlockState(), 3);
    }
}
```

注：`case Blocks oak` 写法在 Java 21+ 支持 enum switch pattern；若 26.2 的 `Blocks` 是枚举/常量需调整（编译期确认）。`maybePlantSapling` 中 `below` 取法在 `target=null` 时退化为村民脚下一格，作为保底——若逻辑可简化（直接在 `target` 原坐标放树苗），实现者可改成更干净的写法（不影响契约：**破树后补种一棵树苗**）。

- [ ] **Step 2: 注入到 villager brain**

在 `VillagerWiringRuntime` 加一个注入入口，用 `addActivity` 把 `LumberjackBehavior` 挂到某 Activity。在 Task 3 的 mixin 或 runtime 里调用。确认 `Brain.addActivity(Activity, ImmutableList.of(Pair.of(优先级int, behavior)), Set.of(), Set.of())`。实现者须 javap 确认 `net.minecraft.core.particles.Pair`（是 `Pair.of(int, X)`）与 `ImmutableList` 导入。

```java
import net.minecraft.core.particles.Pair;  // 或 net.minecraft.util.Pair? — 实现者 javap 确认
import com.google.common.collect.ImmutableList;
import net.minecraft.world.entity.schedule.Activity;
// 在 VillagerWiringRuntime 加：
public static void injectWorkBehaviors(Villager villager) {
    villager.getBrain().addActivity(Activity.WORK,
        ImmutableList.of(Pair.of(5, new LumberjackBehavior())),
        Set.of(), Set.of());
}
```

注：`Activity.WORK` 常量存在性由实现者 javap 确认（可能为 `Activity` 常量或从 schedule 取）。`Pair` 的实际类（`com.mojang.datafixers.util.Pair` 或 `net.minecraft.util` 的）实现者用 javap/编译确认。

- [ ] **Step 3: 编译 + 实机验证**

Run: `.\gradlew.bat -p civilization compileJava --offline` → BUILD SUCCESSFUL。
**实机**：村民在树附近时走过去砍树、赚 XP、补种树苗；`/civ status` 或调试输出可见 FOREST 技能增长。

- [ ] **Step 4: 提交**

```bash
git add civilization/src/main/java/dev/servercontent/civilization/wiring/LumberjackBehavior.java
git commit -m "feat(civilization): 伐木行为走通 brain（砍树+XP+补种）"
```

---

## 收尾

本计划打通第一个端到端切片：`VillagerProfile` 持久化（Attachment）+ 每 tick 驱动（饥饿/情绪）+ 一个真实工作行为（伐木）通过 `Brain.addActivity` 注入并赚 XP。`LumberjackBehavior` 的纯逻辑部分（findTree/isLog）可抽纯函数后补单测。

**后续计划（另立文档）**：
1. **角色分派接线**：把 `DispatchEngine.choose`（缺口检测驱动的优先级×技能）接到每村民，按缺口自动分配 FOREST/MINE/... 给对应村民，多行为注入。
2. **掠夺者反派**：自主 raid + 抢夺值钱入哨站箱 + 储粮。
3. **去钟繁殖**：注入自定义繁殖行为，绕开数据驱动门槛（床 POI 人口上限）。
4. **轻量修/扩 + 交易员/流浪商人**。

**实机验证依赖**：Task 3/4 的运行验证需用户的 dev 服务器（`runServer`）；subagent 只能编译验证，实机步骤由用户在服务器上跑。
