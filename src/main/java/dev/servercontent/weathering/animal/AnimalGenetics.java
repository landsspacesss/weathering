package dev.servercontent.weathering.animal;

import net.minecraft.util.RandomSource;

/** 轻量遗传纯函数：野生等位、双亲继承+变异、表型公式。 */
public final class AnimalGenetics {
	private AnimalGenetics() {
	}

	/** 野生生成：等位基因随机落在 [min,max]，给选择育种留空间。 */
	public static void wild(AnimalData data, RandomSource rng, double min, double max) {
		data.sizeA = rand(rng, min, max);
		data.sizeB = rand(rng, min, max);
		data.vitalityA = rand(rng, min, max);
		data.vitalityB = rand(rng, min, max);
		data.fecundityA = rand(rng, min, max);
		data.fecundityB = rand(rng, min, max);
		data.produceA = rand(rng, min, max);
		data.produceB = rand(rng, min, max);
		data.speedA = rand(rng, min, max);
		data.speedB = rand(rng, min, max);
		data.jumpA = rand(rng, min, max);
		data.jumpB = rand(rng, min, max);
		data.growthA = rand(rng, min, max);
		data.growthB = rand(rng, min, max);
		data.colorA = rand(rng, min, max);
		data.colorB = rand(rng, min, max);
		data.appetiteA = rand(rng, min, max);
		data.appetiteB = rand(rng, min, max);
		data.sensesA = rand(rng, min, max);
		data.sensesB = rand(rng, min, max);
		data.longevityA = rand(rng, min, max);
		data.longevityB = rand(rng, min, max);
	}

	/** 后代继承：每个等位基因从双亲对应等位随机取一，叠加小变异，夹紧 [0,1]。 */
	public static void inherit(AnimalData child, AnimalData mother, AnimalData father, RandomSource rng,
	                           double mutationRate, double mutationMagnitude) {
		child.sizeA = allele(mother.sizeA, father.sizeA, rng, mutationRate, mutationMagnitude);
		child.sizeB = allele(mother.sizeB, father.sizeB, rng, mutationRate, mutationMagnitude);
		child.vitalityA = allele(mother.vitalityA, father.vitalityA, rng, mutationRate, mutationMagnitude);
		child.vitalityB = allele(mother.vitalityB, father.vitalityB, rng, mutationRate, mutationMagnitude);
		child.fecundityA = allele(mother.fecundityA, father.fecundityA, rng, mutationRate, mutationMagnitude);
		child.fecundityB = allele(mother.fecundityB, father.fecundityB, rng, mutationRate, mutationMagnitude);
		child.produceA = allele(mother.produceA, father.produceA, rng, mutationRate, mutationMagnitude);
		child.produceB = allele(mother.produceB, father.produceB, rng, mutationRate, mutationMagnitude);
		child.speedA = allele(mother.speedA, father.speedA, rng, mutationRate, mutationMagnitude);
		child.speedB = allele(mother.speedB, father.speedB, rng, mutationRate, mutationMagnitude);
		child.jumpA = allele(mother.jumpA, father.jumpA, rng, mutationRate, mutationMagnitude);
		child.jumpB = allele(mother.jumpB, father.jumpB, rng, mutationRate, mutationMagnitude);
		child.growthA = allele(mother.growthA, father.growthA, rng, mutationRate, mutationMagnitude);
		child.growthB = allele(mother.growthB, father.growthB, rng, mutationRate, mutationMagnitude);
		child.colorA = allele(mother.colorA, father.colorA, rng, mutationRate, mutationMagnitude);
		child.colorB = allele(mother.colorB, father.colorB, rng, mutationRate, mutationMagnitude);
		child.appetiteA = allele(mother.appetiteA, father.appetiteA, rng, mutationRate, mutationMagnitude);
		child.appetiteB = allele(mother.appetiteB, father.appetiteB, rng, mutationRate, mutationMagnitude);
		child.sensesA = allele(mother.sensesA, father.sensesA, rng, mutationRate, mutationMagnitude);
		child.sensesB = allele(mother.sensesB, father.sensesB, rng, mutationRate, mutationMagnitude);
		child.longevityA = allele(mother.longevityA, father.longevityA, rng, mutationRate, mutationMagnitude);
		child.longevityB = allele(mother.longevityB, father.longevityB, rng, mutationRate, mutationMagnitude);
	}

	/** 体型 → 死亡掉落量乘子（0 体型→min，1 体型→max）。 */
	public static double sizeLootMultiplier(double size, double min, double max) {
		return min + (max - min) * Math.clamp(size, 0.0, 1.0);
	}

	/** 活力 → 最大生命加成（HP 点数；1 心 = 2 HP）。 */
	public static double vitalityBonus(double vitality, double maxHearts) {
		return Math.clamp(vitality, 0.0, 1.0) * maxHearts * 2.0;
	}

	/** 产仔 → 繁殖冷却缩放（高产仔→短冷却：fecundity 1→min，0→max）。 */
	public static double cooldownScale(double fecundity, double min, double max) {
		double f = Math.clamp(fecundity, 0.0, 1.0);
		return max - (max - min) * f;
	}

	/** 产量 → 羊毛量乘子。 */
	public static double produceWoolScale(double produce) {
		return 0.7 + 0.6 * Math.clamp(produce, 0.0, 1.0);
	}

	/** 产量 → 下蛋频率乘子（≥1）。 */
	public static double produceEggSpeed(double produce) {
		return 1.0 + 0.8 * Math.clamp(produce, 0.0, 1.0);
	}

	/** 产量 → 挤奶额外桶数（满产量给 1 桶额外）。 */
	public static int produceMilkBonus(double produce) {
		return produce >= 1.0 ? 1 : 0;
	}

	/** 速度基因 → 移动速度倍率（0 速度→min，1 速度→max）。 */
	public static double speedScale(double speed, double min, double max) {
		return min + (max - min) * Math.clamp(speed, 0.0, 1.0);
	}

	/** 跳跃基因 → 跳跃强度倍率。 */
	public static double jumpScale(double jump, double min, double max) {
		return min + (max - min) * Math.clamp(jump, 0.0, 1.0);
	}

	/** 生长基因 → 幼体成长倍率。 */
	public static double growthScale(double growth, double min, double max) {
		return min + (max - min) * Math.clamp(growth, 0.0, 1.0);
	}

	/** 颜色基因 → 原版变体索引（0 起，环绕）。纯函数，不触注册表。 */
	public static int colorIndex(double color, int count) {
		return (int) (Math.clamp(color, 0.0, 1.0) * count) % Math.max(1, count);
	}

	/** 加权颜色索引：按权重表从 color (0..1) 挑一档（常见色权重大→更常见）。纯函数。 */
	public static int weightedColorIndex(double color, int[] weights) {
		int total = 0;
		for (int w : weights) {
			total += w;
		}
		if (total <= 0) {
			return 0;
		}
		double target = Math.clamp(color, 0.0, 1.0) * total;
		int acc = 0;
		for (int i = 0; i < weights.length; i++) {
			acc += weights[i];
			if (target < acc) {
				return i;
			}
		}
		return weights.length - 1;
	}

	/** 贪吃基因 → 觅食触发饱食阈值（贪吃 phenotype 高→阈值高→更早开始吃）。 */
	public static double appetiteThreshold(double appetite, double min, double max) {
		return min + (max - min) * Math.clamp(appetite, 0.0, 1.0);
	}

	/** 感知基因 → 侦测半径加成（格，0~maxBonus）。 */
	public static double sensesRadius(double senses, double maxBonus) {
		return Math.clamp(senses, 0.0, 1.0) * maxBonus;
	}

	/** 感知基因 → 侦测半径加成（整格，给 Goal 用）。 */
	public static int sensesBonus(double senses, int maxBonus) {
		return (int) Math.round(sensesRadius(senses, maxBonus));
	}

	/** 长寿基因 → 寿命倍率（0 长寿→min，1→max）。 */
	public static double longevityScale(double longevity, double min, double max) {
		return min + (max - min) * Math.clamp(longevity, 0.0, 1.0);
	}

	private static double allele(double a, double b, RandomSource rng, double rate, double mag) {
		double base = rng.nextBoolean() ? a : b;
		if (rng.nextDouble() < rate) {
			base += (rng.nextDouble() * 2.0 - 1.0) * mag;
		}
		return Math.clamp(base, 0.0, 1.0);
	}

	private static double rand(RandomSource rng, double min, double max) {
		return min + rng.nextDouble() * (max - min);
	}
}
