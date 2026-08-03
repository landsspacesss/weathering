package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.bee.Bee;

/** 行为层每 tick 逻辑：初始化（饱食+野生基因+活力）、饱食衰减、饥饿粒子/减速。 */
public final class AnimalBehavior {
	private static final Identifier VITALITY_ID = Identifier.fromNamespaceAndPath("weathering", "vitality");
	private static final Identifier HUNGER_SPEED_ID = Identifier.fromNamespaceAndPath("weathering", "hunger_slow");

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

	/** 每 20 tick：饱食衰减 + 减速 + 饥饿粒子。 */
	public static void tick(Animal animal, EcoSpec.BehaviorSpec b) {
		AnimalData data = AnimalDataStorage.get(animal);
		data.satiety = SatietyModel.decay(data.satiety, b.satiety.decayPerSecond, 1.0);
		// 蜜蜂采蜜即进食：携带花粉时饱食拉满，为自然繁殖提供饱食来源
		if (animal instanceof Bee bee && bee.hasNectar()) {
			data.satiety = 1.0;
		}
		AnimalDataStorage.put(animal, data);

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
			ServerLevel level = (ServerLevel) animal.level();
			level.sendParticles(
				new DustParticleOptions(ARGB.color(80, 110, 60), 0.7f),
				animal.getX(), animal.getY() + 0.4, animal.getZ(),
				1, 0.1, 0.05, 0.1, 0.0);
		}
		// 饿死：饱食降到 0 持续扣血（本方法每 20 tick≈1 秒跑一次）
		if (data.satiety <= 0.0 && b.satiety.starvationEnabled && animal.isAlive()) {
			animal.hurtServer((ServerLevel) animal.level(), animal.damageSources().starve(),
				(float) b.satiety.starvationDamagePerSecond);
		}
	}
}
