package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.eco.EcoSpec;

/** 寿命纯函数：maxTicks / 老年判定 / 到寿判定。 */
public final class LifespanModel {
	private LifespanModel() {
	}

	/** 实际寿命 tick = baseTicks × longevity 倍率。 */
	public static long maxTicks(long baseTicks, double scale) {
		return Math.max(1L, (long) (baseTicks * scale));
	}

	/** 由 AnimalData + LifespanSpec 计算实际寿命（DRY：多处共用）。 */
	private static long maxTicks(AnimalData data, EcoSpec.LifespanSpec spec) {
		return maxTicks(spec.baseTicks,
			AnimalGenetics.longevityScale(data.longevityPhenotype(), spec.longevityMin, spec.longevityMax));
	}

	/** 由 AnimalData + LifespanSpec 计算是否已入老年期（DRY：繁殖/减产共用）。 */
	public static boolean isOld(AnimalData data, EcoSpec.LifespanSpec spec) {
		return isOld(data.lifeTicks, maxTicks(data, spec), spec.oldFraction);
	}

	/** 是否已入老年期（lifeTicks 达 maxTicks × oldFraction）。 */
	public static boolean isOld(double lifeTicks, long maxTicks, double oldFraction) {
		return lifeTicks >= maxTicks * Math.clamp(oldFraction, 0.0, 1.0);
	}

	/** 由 AnimalData + LifespanSpec 计算是否已到寿（应自然死亡）。 */
	public static boolean lifespanReached(AnimalData data, EcoSpec.LifespanSpec spec) {
		return lifespanReached(data.lifeTicks, maxTicks(data, spec));
	}

	/** 是否已到寿（应自然死亡）。 */
	public static boolean lifespanReached(double lifeTicks, long maxTicks) {
		return lifeTicks >= maxTicks;
	}

	/** 老年期产出系数：老年 → spec.oldProduceFactor，否则 1.0。 */
	public static double oldProduceFactor(AnimalData data, EcoSpec.LifespanSpec spec) {
		return isOld(data, spec) ? spec.oldProduceFactor : 1.0;
	}
}
