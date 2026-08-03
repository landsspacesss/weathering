package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/** 头羊带路羊群：无头羊的同种成年当领头，其余跟随；头羊太远/死亡则重新选。 */
public final class FlockFollowGoal extends Goal {
	private final Animal animal;
	private LivingEntity leader;
	private int scanTimer;

	public FlockFollowGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		if (data.flockLeaderId != null) {
			// 有头羊：跟随，若头羊存活/同种/在 2×radius 内
			LivingEntity current = findEntity(data.flockLeaderId);
			if (current != null && current.isAlive() && current.getType() == animal.getType()
				&& animal.distanceToSqr(current) < (b.flock.radius * 2.0) * (b.flock.radius * 2.0)) {
				this.leader = current;
				return animal.distanceToSqr(leader) > b.flock.minDist * b.flock.minDist;
			}
			data.flockLeaderId = null; // 头羊没了/太远，重新选
			AnimalDataStorage.put(animal, data);
		}
		if (--scanTimer > 0) {
			return leader != null && leader.isAlive() && data.flockLeaderId != null;
		}
		scanTimer = b.flock.scanIntervalTicks;
		EcoCell cell = EcoChunkStorage.get(animal.level().getChunkAt(animal.blockPosition()));
		if (cell.herdDensity > 0.5) {
			leader = null;
			return false;
		}
		leader = findHead(b.flock.radius, data);
		if (leader != null) {
			data.flockLeaderId = leader.getUUID();
			AnimalDataStorage.put(animal, data);
			return animal.distanceToSqr(leader) > b.flock.minDist * b.flock.minDist;
		}
		return false; // 附近没有可跟的头羊 → 自己当头羊（保持游荡）
	}

	@Override
	public void tick() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || leader == null || !leader.isAlive()) {
			return;
		}
		double d = animal.distanceToSqr(leader);
		if (d > b.flock.maxDist * b.flock.maxDist) {
			animal.getNavigation().moveTo(leader, 1.0);
		} else if (d < b.flock.minDist * b.flock.minDist) {
			animal.getNavigation().stop();
		}
	}

	/** 找附近"头羊"（同种成年且自己无头羊）跟随；找不到则自己当头羊。 */
	private LivingEntity findHead(int radius, AnimalData data) {
		AABB box = animal.getBoundingBox().inflate(radius);
		List<? extends Animal> found = animal.level().getEntities(
			EntityTypeTest.forClass(animal.getClass()), box,
			e -> e != animal && !e.isBaby() && e.getType() == animal.getType()
				&& AnimalDataStorage.get(e).flockLeaderId == null);
		LivingEntity nearest = null;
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

	/** 按 UUID 找实体（Level.getEntity）。 */
	private LivingEntity findEntity(UUID uuid) {
		var entity = animal.level().getEntity(uuid);
		return entity instanceof LivingEntity living ? living : null;
	}
}
