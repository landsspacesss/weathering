package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 捕食：捕食者追杀配置的猎物。 */
public final class HuntGoal extends NearestAttackableTargetGoal<LivingEntity> {
	/** 预解析的猎物类型集合（构造时解析一次，选择器 lambda 共享同一引用）。 */
	private final Set<EntityType<?>> preyTypes;

	public HuntGoal(Animal predator, List<String> preyIds) {
		this(predator, resolvePreyTypes(preyIds));
	}

	private HuntGoal(Animal predator, Set<EntityType<?>> preyTypes) {
		super(predator, LivingEntity.class, 10, true, false,
			(target, level) -> preyTypes.contains(target.getType())
				&& shouldTarget(target instanceof net.minecraft.world.entity.AgeableMob am && am.isBaby()));
		this.preyTypes = preyTypes;
	}

	@Override
	public void start() {
		super.start();
		// 群体狩猎：通知半径内同类捕食者一起追同一猎物（狼群）
		LivingEntity huntTarget = mob.getTarget();
		if (huntTarget != null && huntTarget.isAlive() && this.mob instanceof Animal predator) {
			EcoSpec.BehaviorSpec b = BehaviorContext.get(predator.level().getServer());
			if (b != null && b.huntHerding) {
				double r = 12.0;
				List<Animal> pack = mob.level().getEntities(
					EntityTypeTest.forClass(Animal.class),
					mob.getBoundingBox().inflate(r),
					e -> e != mob && e.getType() == mob.getType());
				for (Animal ally : pack) {
					if (ally instanceof Mob am && am.getTarget() == null && am.isAlive()) {
						am.setTarget(huntTarget);
					}
				}
			}
		}
	}

	@Override
	public boolean canUse() {
		// 不饿不捕：捕食者饱食足够高时跳过捕猎（不消耗目标选择预算）
		if (this.mob instanceof Animal predator) {
			EcoSpec.BehaviorSpec b = BehaviorContext.get(predator.level().getServer());
			if (b != null && b.predatorMeat != null && b.predatorMeat.enabled) {
				AnimalData data = AnimalDataStorage.get(predator);
				if (data.satiety >= b.predatorMeat.huntSatiety) {
					return false; // 不饿不捕
				}
			}
		}
		return super.canUse();
	}

	@Override
	public double getFollowDistance() {
		double base = super.getFollowDistance();
		if (this.mob instanceof Animal predator) {
			EcoSpec.BehaviorSpec b = BehaviorContext.get(predator.level().getServer());
			if (b != null && b.genetics.enabled) {
				base += AnimalGenetics.sensesBonus(
					AnimalDataStorage.get(predator).sensesPhenotype(), b.genetics.sensesRadiusMax);
			}
		}
		return base;
	}

	/** 捕食者不猎幼崽：target 为幼年则排除。 */
	static boolean shouldTarget(boolean isBaby) {
		return !isBaby;
	}

	private static Set<EntityType<?>> resolvePreyTypes(List<String> preyIds) {
		Set<EntityType<?>> types = new HashSet<>();
		for (String id : preyIds) {
			Identifier identifier = Identifier.tryParse(id);
			if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
				types.add(BuiltInRegistries.ENTITY_TYPE.getValue(identifier));
			}
		}
		return types;
	}
}
