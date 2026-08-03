package dev.servercontent.weathering.eco;

public final class LogisticGrowth {
	private LogisticGrowth() {
	}

	/** 渐进接近 target，永不超调：new = target - (target-old)*exp(-rate*dt)。 */
	public static double step(double current, double target, double rate, double dt) {
		if (current >= target) {
			return target;
		}
		return target - (target - current) * Math.exp(-rate * dt);
	}

	/** 逻辑斯蒂密度因子：密度趋近容量时趋零，防止无限增殖。 */
	public static double growthRate(double density, double capacity) {
		if (capacity <= 0.0) {
			return 0.0;
		}
		return Math.max(0.0, 1.0 - density / capacity);
	}

	/** 半衰衰减：经过 elapsedTicks 后 value 乘以 (1/2)^(elapsed/halfLife)。 */
	public static double halfLifeDecay(double value, long elapsedTicks, long halfLifeTicks) {
		if (halfLifeTicks <= 0 || elapsedTicks <= 0) {
			return value;
		}
		return value * Math.pow(0.5, (double) elapsedTicks / halfLifeTicks);
	}
}
