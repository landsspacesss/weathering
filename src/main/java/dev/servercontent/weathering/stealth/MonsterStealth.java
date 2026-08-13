package dev.servercontent.weathering.stealth;

import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

/** 植被遮蔽运行时：决定一次锁敌是否被植被遮挡拦截。 */
public final class MonsterStealth {
	private MonsterStealth() {
	}

	/**
	 * 该次锁敌是否应被植被遮挡拦截（返回 true = 怪物本次看不到玩家）。
	 * 非玩家目标 / 未开启 / 非作用域 / 近身 / 无植被 → false（走原版）。
	 */
	public static boolean shouldBlockTarget(ServerLevel level, Mob mob, ServerPlayer player) {
		EcoSpec.StealthSpec s = StealthContext.get(level.getServer());
		if (s == null || !s.enabled || !s.vegetationCamoEnabled) {
			return false;
		}
		if (!inScope(mob, s.targetScope)) {
			return false;
		}
		if (player.isSpectator() || !player.isAlive()) {
			return false;
		}
		double dist = mob.distanceTo(player);
		if (dist <= s.closeLockRange) {
			return false; // 近身必锁定，不遮蔽
		}
		// 确保植被集合已按配置解析（懒加载缓存）
		StealthVegetation.resolve(s.vegetationBlocks);
		double coverage = StealthVegetation.sampleCoverage(level,
				mob.getEyePosition(), player.getEyePosition(), s.pathSampleStep);
		if (coverage <= 0.0) {
			return false; // 路径无植被，不遮蔽
		}
		double noise = StealthModel.noise(
				player.getDeltaMovement().horizontalDistance(),
				player.isShiftKeyDown(), player.isSprinting());
		double chance = StealthModel.detectChance(dist, coverage, noise,
				s.closeLockRange, s.camoStrength, s.noiseImpact, s.minDetectChance);
		// 未命中 → 返回 true 拦截（怪物本次看不见玩家）
		return level.getRandom().nextFloat() >= chance;
	}

	/** 作用域：all=所有能反击的；否则仅敌对（Enemy 接口）。 */
	public static boolean inScope(Mob mob, String scope) {
		return "all".equals(scope) || mob instanceof Enemy;
	}
}
