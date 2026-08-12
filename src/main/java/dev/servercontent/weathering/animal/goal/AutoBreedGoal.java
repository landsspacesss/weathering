package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.LifespanModel;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 野生自主繁殖：成年+吃饱+不拥挤+附近有同种伙伴 → 双方自动发情，交配交给原版 BreedGoal。 */
public final class AutoBreedGoal extends Goal {
	/** 野生发情中的动物：UUID → 到期 gameTime。繁殖冷却按物种倍率缩放时据此区分野生/玩家喂食。 */
	private static final Map<UUID, Long> WILD_BREEDING = new HashMap<>();

	private final Animal animal;
	private Animal partner;
	private int scanTimer;

	public AutoBreedGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		// 顺带清理过期发情标记（发情后未交配/死亡会留脏条目，量级受控）
		if (WILD_BREEDING.size() > 64) {
			long now = animal.level().getGameTime();
			WILD_BREEDING.entrySet().removeIf(e -> e.getValue() < now);
		}
		if (animal.isBaby() || animal.isInLove() || animal.getAge() != 0) {
			return false;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		if (b.lifespan.enabled && LifespanModel.isOld(data, b.lifespan)) {
			return false; // 老年不繁殖
		}
		if (data.satiety < b.autoBreed.satietyThreshold) {
			return false;
		}
		EcoCell cell = EcoChunkStorage.get(animal.level().getChunkAt(animal.blockPosition()));
		if (cell.herdDensity >= b.autoBreed.maxHerdDensity) {
			return false;
		}
		if (--scanTimer > 0) {
			return partner != null && partner.isAlive();
		}
		scanTimer = b.autoBreed.scanIntervalTicks;
		partner = findPartner(b, b.autoBreed.radius, b.autoBreed.satietyThreshold);
		return partner != null;
	}

	@Override
	public void tick() {
		if (partner == null || !partner.isAlive() || !animal.isAlive()) {
			return;
		}
		animal.setInLoveTime(600);
		partner.setInLoveTime(600);
		long expiry = animal.level().getGameTime() + 600;
		WILD_BREEDING.put(animal.getUUID(), expiry);
		WILD_BREEDING.put(partner.getUUID(), expiry);
	}

	/** 消耗野生发情标记：标记有效（未过期）时返回 true 且只返回一次，供繁殖冷却按物种倍率缩放。 */
	public static boolean consumeWildBreeding(UUID uuid, long gameTime) {
		Long expiry = WILD_BREEDING.get(uuid);
		if (expiry == null) {
			return false;
		}
		WILD_BREEDING.remove(uuid);
		return expiry >= gameTime;
	}

	private Animal findPartner(EcoSpec.BehaviorSpec b, int radius, double threshold) {
		AABB box = animal.getBoundingBox().inflate(radius);
		List<? extends Animal> found = animal.level().getEntities(
			EntityTypeTest.forClass(animal.getClass()), box,
			e -> e != animal && !e.isBaby() && !e.isInLove() && e.getAge() == 0
				&& isEligiblePartner(b, AnimalDataStorage.get(e), threshold));
		Animal nearest = null;
		double best = Double.MAX_VALUE;
		for (Animal e : found) {
			double d = animal.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}

	/** 能否作为野生繁殖配偶：老年（lifespan 启用时）排除，且饱食达标。与 canUse 入口同一老年判定（LifespanModel.isOld）。 */
	private static boolean isEligiblePartner(EcoSpec.BehaviorSpec b, AnimalData data, double threshold) {
		if (b.lifespan.enabled && LifespanModel.isOld(data, b.lifespan)) {
			return false; // 老年不作为配偶
		}
		return data.satiety >= threshold;
	}
}
