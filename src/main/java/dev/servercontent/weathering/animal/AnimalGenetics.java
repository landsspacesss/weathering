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
