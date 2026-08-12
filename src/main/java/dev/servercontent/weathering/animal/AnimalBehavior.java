package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.eco.EcoSpec;
import java.util.Arrays;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import dev.servercontent.weathering.mixin.FoxVariantAccessor;
import dev.servercontent.weathering.mixin.ParrotVariantAccessor;
import dev.servercontent.weathering.mixin.RabbitVariantAccessor;
import dev.servercontent.weathering.mixin.WolfVariantAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/** 行为层每 tick 逻辑：初始化（饱食+野生基因+活力）、饱食衰减、饥饿粒子/减速。 */
public final class AnimalBehavior {
	private static final Identifier VITALITY_ID = Identifier.fromNamespaceAndPath("weathering", "vitality");
	private static final Identifier HUNGER_SPEED_ID = Identifier.fromNamespaceAndPath("weathering", "hunger_slow");
	private static final Identifier SPEED_GENE_ID = Identifier.fromNamespaceAndPath("weathering", "speed_gene");
	private static final Identifier JUMP_GENE_ID = Identifier.fromNamespaceAndPath("weathering", "jump_gene");
	private static final Identifier SIZE_GENE_ID = Identifier.fromNamespaceAndPath("weathering", "size_gene");

	/** 自然染料权重（按 DyeColor.values() 顺序；自然色更常见）。绵羊毛色与驯狼项圈色共用。 */
	private static final int[] NATURAL_DYE_WEIGHTS = {
		40,  // WHITE
		4,   // ORANGE
		1,   // MAGENTA
		3,   // LIGHT_BLUE
		4,   // YELLOW
		2,   // LIME
		2,   // PINK
		10,  // GRAY
		15,  // LIGHT_GRAY
		2,   // CYAN
		1,   // PURPLE
		3,   // BLUE
		12,  // BROWN
		3,   // GREEN
		5,   // RED
		8    // BLACK
	};

	private AnimalBehavior() {
	}

	/** 首 tick：无数据则写入初始饱食+野生基因；应用活力属性。 */
	public static void initialize(Animal animal) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		if (!AnimalDataStorage.contains(animal)) {
			AnimalData data = AnimalDataStorage.get(animal);
			data.satiety = b.satiety.initial;
			if (b.genetics.enabled) {
				AnimalGenetics.wild(data, animal.getRandom(), b.genetics.wildAlleleMin, b.genetics.wildAlleleMax);
			}
			AnimalDataStorage.put(animal, data);
		}
		if (b.genetics.enabled) {
			applyVitality(animal, b);
			applySpeed(animal, b);
			applyJump(animal, b);
			applySize(animal, b);
			applyColor(animal, b);
		}
	}

	/** 活力基因 → 最大生命修正（addOrReplace 幂等，固定 id）。 */
	public static void applyVitality(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		double bonus = AnimalGenetics.vitalityBonus(data.vitalityPhenotype(), b.genetics.vitalityMaxHearts);
		AttributeInstance attr = animal.getAttribute(Attributes.MAX_HEALTH);
		if (attr != null) {
			attr.addOrReplacePermanentModifier(
				new AttributeModifier(VITALITY_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
		}
	}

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

	/** 体型基因 → 可见体型缩放（SCALE 属性修饰符，固定 id 幂等）。 */
	public static void applySize(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		double scale = AnimalGenetics.speedScale(data.sizePhenotype(), b.genetics.sizeScaleMin, b.genetics.sizeScaleMax);
		AttributeInstance attr = animal.getAttribute(Attributes.SCALE);
		if (attr != null) {
			attr.addOrReplacePermanentModifier(new AttributeModifier(
				SIZE_GENE_ID, scale - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** 该位置是否为寒冷/降雪生物群系（雪狐/雪狼的群系判定）。 */
	private static boolean isColdBiome(Level level, BlockPos pos) {
		return level.getBiome(pos).value().getPrecipitationAt(pos, 0) == Biome.Precipitation.SNOW;
	}

	/** 颜色基因 → 原版变体。绵羊公开 setColor(DyeColor)；兔子/狐狸/鹦鹉经 accessor mixin 调用私有 setVariant（26.2 数据驱动实体）。无变体动物仅存基因值。 */
	public static void applyColor(Animal animal, EcoSpec.BehaviorSpec b) {
		if (!b.genetics.enabled || !b.genetics.colorEnabled) {
			return;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		Level level = animal.level();
		if (animal instanceof Sheep sheep) {
			int idx = AnimalGenetics.weightedColorIndex(data.colorPhenotype(), NATURAL_DYE_WEIGHTS);
			sheep.setColor(DyeColor.values()[idx]);
		} else if (animal instanceof Rabbit rabbit) {
			// 颜色池排除敌对 killer bunny（EVIL，8 HP 攻击玩家），只取良性变体
			Rabbit.Variant[] variants = Arrays.stream(Rabbit.Variant.values())
				.filter(v -> v != Rabbit.Variant.EVIL)
				.toArray(Rabbit.Variant[]::new);
			int idx = AnimalGenetics.colorIndex(data.colorPhenotype(), variants.length);
			((RabbitVariantAccessor) rabbit).weathering$invokeSetVariant(variants[idx]);
		} else if (animal instanceof Fox fox) {
			Fox.Variant biomeCoat = isColdBiome(level, fox.blockPosition())
				? Fox.Variant.SNOW : Fox.Variant.RED;
			// 基因次级偏移：dev(0~1，极端基因→1) × 0.4 = 翻到相反毛色的概率，群系仍主导
			double dev = Math.abs(data.colorPhenotype() - 0.5) * 2.0;
			boolean flip = level.getRandom().nextFloat() < (float) (dev * 0.4);
			Fox.Variant target = flip
				? (biomeCoat == Fox.Variant.SNOW ? Fox.Variant.RED : Fox.Variant.SNOW)
				: biomeCoat;
			((FoxVariantAccessor) fox).weathering$invokeSetVariant(target);
		} else if (animal instanceof Wolf wolf) {
			// 群系主导：vanilla 刷出时已按群系选好毛色变体，基因仅作次级偏移。
			// dev(0~1，极端基因→1) × 0.3 = 偶发覆盖为随机注册表变体（稀有基因 freak），群系仍主导
			double dev = Math.abs(data.colorPhenotype() - 0.5) * 2.0;
			if (level.getRandom().nextFloat() < (float) (dev * 0.3)) {
				level.registryAccess().lookup(Registries.WOLF_VARIANT)
					.flatMap(reg -> reg.getRandom(level.getRandom()))
					.ifPresent(holder -> ((WolfVariantAccessor) wolf).weathering$invokeSetVariant(holder));
			}
			// 驯服后项圈色随颜色基因（与绵羊同套加权常见色）
			if (wolf.isTame()) {
				int idx = AnimalGenetics.weightedColorIndex(data.colorPhenotype(), NATURAL_DYE_WEIGHTS);
				((WolfVariantAccessor) wolf).weathering$invokeSetCollarColor(DyeColor.values()[idx]);
			}
		} else if (animal instanceof Parrot parrot) {
			Parrot.Variant[] variants = Parrot.Variant.values();
			int idx = AnimalGenetics.colorIndex(data.colorPhenotype(), variants.length);
			((ParrotVariantAccessor) parrot).weathering$invokeSetVariant(variants[idx]);
		}
	}

	/** 每 20 tick：饱食衰减 + 减速 + 饥饿粒子。 */
	public static void tick(Animal animal, EcoSpec.BehaviorSpec b) {
		ServerLevel level = (ServerLevel) animal.level();
		// 弱加载守卫：非全量 tick（生物无法正常行动/寻路觅食）时不衰减饱食、不饿死，
		// 避免弱加载区块生物被 tick 计时但够不到食物而集体饿死。
		if (!level.isPositionEntityTicking(animal.blockPosition())) {
			return;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		data.satiety = SatietyModel.decay(data.satiety, b.satiety.decayPerSecond, 1.0);
		// 蜜蜂采蜜即进食：携带花粉时饱食拉满，为自然繁殖提供饱食来源
		if (animal instanceof Bee bee && bee.hasNectar()) {
			data.satiety = 1.0;
		}

		AttributeInstance speed = animal.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			// 越饿越慢（连续）：饱食从 lowSpeedSatiety 起线性减速，空饱食 -40%
			double slow = Math.clamp(1.0 - data.satiety / b.satiety.lowSpeedSatiety, 0.0, 1.0) * 0.4;
			if (slow > 0.001) {
				speed.addOrReplacePermanentModifier(
					new AttributeModifier(HUNGER_SPEED_ID, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				speed.removeModifier(HUNGER_SPEED_ID);
			}
		}
		if (data.satiety < b.satiety.lowParticleSatiety && animal.getRandom().nextFloat() < 0.2f) {
			level.sendParticles(
				new DustParticleOptions(ARGB.color(80, 110, 60), 0.7f),
				animal.getX(), animal.getY() + 0.4, animal.getZ(),
				1, 0.1, 0.05, 0.1, 0.0);
		}
		// 饿死：饱食降到 0 持续扣血（本方法每 20 tick≈1 秒跑一次）
		if (data.satiety <= 0.0 && b.satiety.starvationEnabled && animal.isAlive()) {
			animal.hurtServer(level, animal.damageSources().starve(),
				(float) b.satiety.starvationDamagePerSecond);
		}
		// 生长基因：幼体加速成长（每 20 tick 按倍率多推进成长）
		if (animal.isBaby() && b.genetics.enabled) {
			double g = AnimalGenetics.growthScale(data.growthPhenotype(), b.genetics.growthMin, b.genetics.growthMax);
			int extra = (int) Math.round((g - 1.0) * 20.0);
			if (extra > 0 && animal.getAge() < 0) {
				animal.setAge(Math.min(0, animal.getAge() + extra));
			}
		}
		// 寿命系统：计数 + 到寿老死（驯服/亡灵豁免；老年期行为由 AutoBreed/Produce 处理）
		if (b.lifespan.enabled && !animal.isInvertedHealAndHarm() && animal.isAlive()) {
			data.lifeTicks += 20.0; // 本方法每 20 游戏 tick 跑一次，累计到游戏 tick
			boolean tamedExempt = b.lifespan.tamedExempt
				&& animal instanceof TamableAnimal ta && ta.isTame();
			// 提前门控：低于最小可能寿命（longevityMin）× 老年比例，任何个体都未到寿/未入老年，跳过重算
			if (!tamedExempt && data.lifeTicks >= b.lifespan.baseTicks * b.lifespan.longevityMin * b.lifespan.oldFraction) {
				double scale = AnimalGenetics.longevityScale(
					data.longevityPhenotype(), b.lifespan.longevityMin, b.lifespan.longevityMax);
				long maxTicks = LifespanModel.maxTicks(b.lifespan.baseTicks, scale);
				if (LifespanModel.lifespanReached(data.lifeTicks, maxTicks)) {
					animal.hurtServer(level, animal.damageSources().genericKill(),
						(float) b.lifespan.oldHpDrainPerSecond);
				}
			}
		}
		// 整块 data（含 lifeTicks 递增）最后统一持久化
		AnimalDataStorage.put(animal, data);
	}
}
