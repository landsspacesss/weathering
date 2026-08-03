package dev.servercontent.weathering.eco;

public final class AnimalEffects {
	private AnimalEffects() {
	}

	/** 啃食压制：过牧区承载上限下降，夹紧到 ≥ 0。 */
	public static double suppressedDensity(double base, double grazingStress, double suppression) {
		return Math.max(0.0, base * (1.0 - grazingStress * suppression));
	}

	/** 授粉加成：花密度上限随授粉值放大。 */
	public static double flowerBonusDensity(double base, double pollination, double flowerDensityBonus) {
		return base * (1.0 + pollination * (flowerDensityBonus - 1.0));
	}

	/** 肥力 = 气候基础 + 牛压力，夹紧到 [0,1]。 */
	public static double fertilityWithManure(double baseFertility, double cowPressure) {
		return Math.clamp(baseFertility + cowPressure, 0.0, 1.0);
	}

	/** 压力随秒数线性衰减，不为负。 */
	public static double decayStress(double stress, double decayRate, double seconds) {
		return Math.max(0.0, stress - decayRate * seconds);
	}

	/** 牛粪粒子数：每头牛每采样轮的粒子数，随采样间隔自适应（真实时间速率恒定）。 */
	public static int dungParticlesPerSample(double dungRate, int sampleIntervalTicks, int cowCount) {
		return (int) Math.round(dungRate * (sampleIntervalTicks / 20.0) * cowCount);
	}
}
