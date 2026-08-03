package dev.servercontent.weathering.eco;

/** 动物生态被动层（v1.2）纯函数：捕食/密度/生态位/牧场/昼夜。 */
public final class AnimalEcologyEffects {
	private AnimalEcologyEffects() {
	}

	public enum PeriodKind {
		DIURNAL, NOCTURNAL, CREPUSCULAR, ALWAYS
	}

	/** 营养级联：捕食者在场 → 猎物停食 → 啃食压力降低。 */
	public static double trophicGrazing(double grazingStress, double predatorPressure, double grazeSuppression) {
		return Math.max(0.0, grazingStress * (1.0 - predatorPressure * grazeSuppression));
	}

	/** 牧场丰度缩放：枯竭 → 生长上限下降。 */
	public static double pastureMultiplier(double pastureHealth) {
		return Math.clamp(pastureHealth, 0.0, 1.0);
	}

	/** 踏草板结：密度上限随践踏下降。 */
	public static double tramplingSuppression(double density, double trampling, double suppression) {
		return Math.max(0.0, density * (1.0 - trampling * suppression));
	}

	/** 拱土增肥：肥力 + rooting × 上限，夹紧到 [0,1]。 */
	public static double fertilityWithRooting(double base, double rooting, double rootingFertility) {
		return Math.clamp(base + rooting * rootingFertility, 0.0, 1.0);
	}

	/** 牧场连续更新：消耗（啃食+践踏+竞争）×（1+恐慌）− 恢复 ×（1−拥挤），夹紧 [0,1]。 */
	public static double stepPasture(double pastureHealth, double grazingStress, double trampling,
	                                 double herdDensity, double competitionStress, double panicTrampling,
	                                 double predatorPressure, double eatRate, double recoverRate, double seconds) {
		double eat = grazingStress + trampling + herdDensity * competitionStress;
		double consumption = eatRate * eat * (1.0 + panicTrampling * predatorPressure) * seconds;
		double recovery = recoverRate * (1.0 - herdDensity) * seconds;
		return Math.clamp(pastureHealth - consumption + recovery, 0.0, 1.0);
	}

	/** 采样 lerp 向目标。 */
	public static double lerpToward(double current, double target, double k) {
		return current + (target - current) * k;
	}

	/** 昼夜活跃权重 [0,1]。 */
	public static double circadianFactor(long dayTime, PeriodKind kind) {
		long t = dayTime % 24000L;
		switch (kind) {
			case DIURNAL: return t < 12000 ? 1.0 : 0.0;
			case NOCTURNAL: return t >= 12000 ? 1.0 : 0.0;
			case CREPUSCULAR: return dawnRamp(t) + duskRamp(t);
			default: return 1.0;
		}
	}

	/** 黎明 0~600 线性升起。 */
	private static double dawnRamp(long t) {
		return t < 600 ? t / 600.0 : 0.0;
	}

	/** 黄昏 11500~12500 线性回落。 */
	private static double duskRamp(long t) {
		return t >= 11500 && t < 12500 ? (12500 - t) / 1000.0 : 0.0;
	}
}
