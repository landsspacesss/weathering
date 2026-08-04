package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 躲避威胁：捕食者（半径内，无需视线=群体感知）或近期伤害源 → 稳定方向逃远。
 *  群体传染：附近同种动物正在逃跑则跟着逃，形成集体跑（一整群一起跑）。 */
public final class FleePredatorGoal extends Goal {
	/** 群体传染：正在逃跑的动物 UUID → 开始逃跑的 tick（用于清理过期项）。 */
	private static final Map<UUID, Long> FLEEING = new HashMap<>();
	/** 传染查询半径。 */
	private static final double CONTAGION_RADIUS = 12.0;
	/** 逃跑登记有效期（tick），过期自动清理。 */
	private static final long FLEE_EXPIRE = 100L;

	private final PathfinderMob mob;
	private final Set<EntityType<?>> predatorTypes = new HashSet<>();
	private LivingEntity threat;
	private Vec3 fleePos;
	private int scanTimer;
	private boolean contagion;

	public FleePredatorGoal(Animal animal, List<String> predatorIds) {
		this.mob = animal;
		for (String id : predatorIds) {
			Identifier identifier = Identifier.tryParse(id);
			if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
				predatorTypes.add(BuiltInRegistries.ENTITY_TYPE.getValue(identifier));
			}
		}
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		double safe = contagion ? CONTAGION_RADIUS * 2.0 : b.flee.safeDistance;
		if (--scanTimer > 0) {
			// 间隔分支也要求威胁在安全距离内，否则会重启又立刻停（卡住不动）
			return threat != null && threat.isAlive()
				&& mob.distanceToSqr(threat) <= safe * safe;
		}
		scanTimer = b.flee.scanIntervalTicks;
		int radius = b.flee.radius;
		if (b.genetics.enabled) {
			radius += AnimalGenetics.sensesBonus(
				AnimalDataStorage.get(mob).sensesPhenotype(), b.genetics.sensesRadiusMax);
		}
		threat = resolveThreat(radius);
		if (threat == null) {
			// 无直接威胁：群体传染——附近同种正在逃跑则跟着逃（集体跑）
			threat = findContagionSource();
			if (threat == null) {
				return false;
			}
			contagion = true;
			fleePos = computeFleePos(threat, 16);
		} else {
			contagion = false;
			fleePos = computeFleePos(threat, 20);
		}
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || threat == null || !threat.isAlive()) {
			return false;
		}
		if (contagion) {
			// 传染逃跑：同伴还在逃且不太远则继续
			return FLEEING.containsKey(threat.getUUID())
				&& mob.distanceToSqr(threat) <= (CONTAGION_RADIUS * 2.0) * (CONTAGION_RADIUS * 2.0);
		}
		double safe = b.flee.safeDistance;
		return mob.distanceToSqr(threat) <= safe * safe;
	}

	@Override
	public void start() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b != null && fleePos != null) {
			FLEEING.put(mob.getUUID(), mob.level().getGameTime());
			mob.getNavigation().moveTo(fleePos.x, fleePos.y, fleePos.z, b.flee.sprintSpeed);
		}
	}

	@Override
	public void stop() {
		FLEEING.remove(mob.getUUID());
		mob.getNavigation().stop();
	}

	@Override
	public void tick() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || threat == null || !threat.isAlive() || fleePos == null) {
			return;
		}
		double safe = contagion ? CONTAGION_RADIUS * 2.0 : b.flee.safeDistance;
		if (mob.distanceToSqr(threat) > safe * safe) {
			return;
		}
		if (mob.getNavigation().isDone()) {
			fleePos = computeFleePos(threat, contagion ? 16 : 20);
			mob.getNavigation().moveTo(fleePos.x, fleePos.y, fleePos.z, b.flee.sprintSpeed);
		}
	}

	/** 计算逃跑位置：优先原版可走的"远离威胁"位置；找不到则沿远离方向直接跑（保证一定动）。 */
	private Vec3 computeFleePos(LivingEntity source, int maxDist) {
		Vec3 pos = DefaultRandomPos.getPosAway(mob, maxDist, 7, source.position());
		if (pos != null) {
			return pos;
		}
		Vec3 dir = mob.position().subtract(source.position()).normalize().scale(maxDist);
		return mob.position().add(dir);
	}

	/** 威胁解析：配置捕食者（半径内最近，无需视线）或近期伤害源。 */
	private LivingEntity resolveThreat(int radius) {
		LivingEntity predator = findPredator(radius);
		if (predator != null) {
			return predator;
		}
		LivingEntity attacker = mob.getLastHurtByMob();
		if (attacker != null && attacker.isAlive()
			&& mob.distanceToSqr(attacker) < 16.0 * 16.0
			&& mob.level().getGameTime() - mob.getLastHurtByMobTimestamp() < 200L) {
			return attacker;
		}
		return null;
	}

	/** 找半径内最近的配置捕食者（无需视线——群体感知，让整群一起跑）。 */
	private LivingEntity findPredator(int radius) {
		if (predatorTypes.isEmpty()) {
			return null;
		}
		AABB box = mob.getBoundingBox().inflate(radius);
		List<LivingEntity> found = mob.level().getEntities(
			EntityTypeTest.forClass(LivingEntity.class), box,
			e -> predatorTypes.contains(e.getType()));
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : found) {
			double d = mob.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}

	/** 群体传染：找附近正在逃跑的同种动物（作为传染源）；顺带清理过期登记。 */
	private LivingEntity findContagionSource() {
		if (FLEEING.isEmpty()) {
			return null;
		}
		long now = mob.level().getGameTime();
		Iterator<Map.Entry<UUID, Long>> it = FLEEING.entrySet().iterator();
		while (it.hasNext()) {
			if (now - it.next().getValue() > FLEE_EXPIRE) {
				it.remove();
			}
		}
		AABB box = mob.getBoundingBox().inflate(CONTAGION_RADIUS);
		List<Animal> found = mob.level().getEntities(
			EntityTypeTest.forClass(Animal.class), box,
			e -> e != mob && e.getType() == mob.getType() && FLEEING.containsKey(e.getUUID()));
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (Animal e : found) {
			double d = mob.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}
}
