package dev.servercontent.weathering.stealth;

/** 怪物索敌概率纯函数：发现概率 = 距离 × 植被遮挡 × 玩家噪音。无注册表依赖，可单测。 */
public final class StealthModel {
	private StealthModel() {
	}

	/**
	 * 发现概率。近身（&le; closeLockRange）必锁定；否则植被遮挡降低概率、噪音削弱遮挡。
	 * 结果 clamp 到 [minDetectChance, 1.0]。
	 */
	public static double detectChance(double distance, double coverage, double noise,
			double closeLockRange, double camoStrength, double noiseImpact, double minDetectChance) {
		if (distance <= closeLockRange) {
			return 1.0;
		}
		// 噪音削弱遮挡收益：effectiveCamo 越小（噪音越大）→ 发现概率越高
		double effectiveCamo = coverage * camoStrength * (1.0 - noise * noiseImpact);
		double base = 1.0 - effectiveCamo;
		return Math.clamp(base, minDetectChance, 1.0);
	}

	/** 玩家噪音 0~1：潜行=0，跑动=1，否则按移动速度线性 ×0.5。 */
	public static double noise(double speed, boolean sneaking, boolean sprinting) {
		if (sneaking) {
			return 0.0;
		}
		if (sprinting) {
			return 1.0;
		}
		return Math.clamp(speed, 0.0, 1.0) * 0.5;
	}

	/** 遮挡度 0~1：路径命中植被数 / 采样数。 */
	public static double coverage(int vegetationHits, int sampleCount) {
		if (sampleCount <= 0) {
			return 0.0;
		}
		return Math.clamp((double) vegetationHits / sampleCount, 0.0, 1.0);
	}
}
