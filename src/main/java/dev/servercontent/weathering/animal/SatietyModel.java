package dev.servercontent.weathering.animal;

/** 温和饱食纯函数：衰减/恢复/繁殖成本/生长缩放，全部夹紧。 */
public final class SatietyModel {
	private SatietyModel() {
	}

	public static double clamp01(double v) {
		return Math.clamp(v, 0.0, 1.0);
	}

	public static double decay(double satiety, double decayPerSecond, double seconds) {
		return Math.max(0.0, satiety - decayPerSecond * seconds);
	}

	public static double restore(double satiety, double amount) {
		return clamp01(satiety + amount);
	}

	public static double afterBreeding(double satiety, double breedingCost) {
		return Math.max(0.0, satiety - breedingCost);
	}

	/** 饱食 0~1 线性映射到 [min,max] 的生长速度因子。 */
	public static double growthFactor(double satiety, double min, double max) {
		return min + (max - min) * clamp01(satiety);
	}
}
