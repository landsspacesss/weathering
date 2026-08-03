package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** 夜息：夜晚站定休息，偶尔小幅挪动（休息但不僵硬）；夜行动物（nocturnal）跳过。 */
public final class NightRestGoal extends Goal {
	private final PathfinderMob mob;
	private int shuffleTimer;

	public NightRestGoal(PathfinderMob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.noneOf(Goal.Flag.class));
	}

	@Override
	public boolean canUse() {
		if (mob.level().getOverworldClockTime() % 24000L < 13000L) {
			return false;
		}
		EcoSpec spec = BehaviorContext.getSpec(mob.level().getServer());
		if (spec != null && spec.ecology != null && spec.ecology.circadian != null && spec.ecology.circadian.enabled) {
			String id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
			if (spec.ecology.circadian.nocturnal.contains(id)) {
				return false; // 夜行动物（狼/狐狸/猫）夜晚活动，不休
			}
		}
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public void start() {
		mob.getNavigation().stop();
	}

	@Override
	public void tick() {
		// 偶尔小幅挪动（休息但不僵硬）
		if (++shuffleTimer >= 100) {
			shuffleTimer = 0;
			Vec3 spot = DefaultRandomPos.getPos(mob, 3, 2);
			if (spot != null) {
				mob.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.5);
			}
		}
	}
}
