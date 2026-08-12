package dev.servercontent.weathering.animal;

import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimalGeneticsTest {
	@Test
	void wildAllelesStayInRange() {
		AnimalData data = new AnimalData();
		AnimalGenetics.wild(data, RandomSource.create(42), 0.2, 0.8);
		assertTrue(data.sizeA >= 0.2 && data.sizeA <= 0.8);
		assertTrue(data.produceB >= 0.2 && data.produceB <= 0.8);
	}

	@Test
	void inheritPicksFromParentsAndClamps() {
		AnimalData mother = new AnimalData();
		mother.sizeA = 0.9; mother.sizeB = 0.9;
		AnimalData father = new AnimalData();
		father.sizeA = 0.1; father.sizeB = 0.1;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(1), 0.0, 0.0);
		// 无变异时只能取 0.9 或 0.1
		assertTrue(child.sizeA == 0.9 || child.sizeA == 0.1);
		assertTrue(child.sizeB == 0.9 || child.sizeB == 0.1);
	}

	@Test
	void mutationStaysInBounds() {
		AnimalData mother = new AnimalData();
		mother.fecundityA = 0.99; mother.fecundityB = 0.99;
		AnimalData father = new AnimalData();
		father.fecundityA = 0.99; father.fecundityB = 0.99;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(7), 1.0, 0.05);
		assertTrue(child.fecundityA <= 1.0 && child.fecundityA >= 0.0);
	}

	@Test
	void formulaScales() {
		assertEquals(0.7, AnimalGenetics.sizeLootMultiplier(0.0, 0.7, 1.6), 1e-9);
		assertEquals(1.6, AnimalGenetics.sizeLootMultiplier(1.0, 0.7, 1.6), 1e-9);
		assertEquals(0.0, AnimalGenetics.vitalityBonus(0.0, 6.0), 1e-9);
		assertEquals(12.0, AnimalGenetics.vitalityBonus(1.0, 6.0), 1e-9);
		assertEquals(1.4, AnimalGenetics.cooldownScale(0.0, 0.6, 1.4), 1e-9);
		assertEquals(0.6, AnimalGenetics.cooldownScale(1.0, 0.6, 1.4), 1e-9);
		assertEquals(1.3, AnimalGenetics.produceWoolScale(1.0), 1e-9);
		assertEquals(1.0, AnimalGenetics.produceEggSpeed(0.0), 1e-9);
		assertEquals(1, AnimalGenetics.produceMilkBonus(1.0));
		assertEquals(0, AnimalGenetics.produceMilkBonus(0.5));
	}

	@Test
	void wildNewGenesStayInRange() {
		AnimalData data = new AnimalData();
		AnimalGenetics.wild(data, RandomSource.create(42), 0.2, 0.8);
		assertTrue(data.speedA >= 0.2 && data.speedA <= 0.8);
		assertTrue(data.jumpB >= 0.2 && data.jumpB <= 0.8);
		assertTrue(data.growthA >= 0.2 && data.growthA <= 0.8);
		assertTrue(data.colorB >= 0.2 && data.colorB <= 0.8);
		assertTrue(data.appetiteA >= 0.2 && data.appetiteA <= 0.8);
		assertTrue(data.sensesA >= 0.2 && data.sensesA <= 0.8);
	}

	@Test
	void inheritNewGenesPickAndClamp() {
		AnimalData mother = new AnimalData();
		mother.speedA = 0.9; mother.speedB = 0.9;
		AnimalData father = new AnimalData();
		father.speedA = 0.1; father.speedB = 0.1;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(1), 0.0, 0.0);
		assertTrue(child.speedA == 0.9 || child.speedA == 0.1);
		assertTrue(child.speedB == 0.9 || child.speedB == 0.1);
	}

	@Test
	void newFormulasScale() {
		assertEquals(0.8, AnimalGenetics.speedScale(0.0, 0.8, 1.3), 1e-9);
		assertEquals(1.3, AnimalGenetics.speedScale(1.0, 0.8, 1.3), 1e-9);
		assertEquals(1.0, AnimalGenetics.jumpScale(0.0, 1.0, 2.0), 1e-9);
		assertEquals(2.0, AnimalGenetics.jumpScale(1.0, 1.0, 2.0), 1e-9);
		assertEquals(1.0, AnimalGenetics.growthScale(0.0, 1.0, 2.0), 1e-9);
		assertEquals(2.0, AnimalGenetics.growthScale(1.0, 1.0, 2.0), 1e-9);
		assertEquals(0, AnimalGenetics.colorIndex(0.0, 8));
		assertEquals(4, AnimalGenetics.colorIndex(0.5, 8));
		assertEquals(0, AnimalGenetics.colorIndex(1.0, 8)); // 1.0 → 8%8=0
		assertEquals(0.3, AnimalGenetics.appetiteThreshold(0.0, 0.3, 0.8), 1e-9); // 不贪→阈值低（较懒）
		assertEquals(0.8, AnimalGenetics.appetiteThreshold(1.0, 0.3, 0.8), 1e-9); // 贪→阈值高（更勤）
		assertEquals(0.0, AnimalGenetics.sensesRadius(0.0, 8.0), 1e-9);
		assertEquals(4.0, AnimalGenetics.sensesRadius(0.5, 8.0), 1e-9);
		assertEquals(4, AnimalGenetics.sensesBonus(0.5, 8));
	}

	@Test
	void weightedColorIndexProportionalForEqualWeights() {
		assertEquals(0, AnimalGenetics.weightedColorIndex(0.0, new int[]{1, 1, 1}));
		assertEquals(1, AnimalGenetics.weightedColorIndex(0.5, new int[]{1, 1, 1}));
		assertEquals(2, AnimalGenetics.weightedColorIndex(0.99, new int[]{1, 1, 1}));
	}

	@Test
	void weightedColorIndexBiasedTowardHeavierFirst() {
		// 权重 100:1 → 索引 0 占 100/101≈99% 区间，仅接近顶端才落到索引 1
		assertEquals(0, AnimalGenetics.weightedColorIndex(0.5, new int[]{100, 1}));
		assertEquals(1, AnimalGenetics.weightedColorIndex(1.0, new int[]{100, 1}));
	}

	@Test
	void longevityWildAndInherit() {
		AnimalData data = new AnimalData();
		AnimalGenetics.wild(data, RandomSource.create(42), 0.2, 0.8);
		assertTrue(data.longevityA >= 0.2 && data.longevityA <= 0.8);
		assertTrue(data.longevityB >= 0.2 && data.longevityB <= 0.8);
		AnimalData mother = new AnimalData(); mother.longevityA = 0.9; mother.longevityB = 0.9;
		AnimalData father = new AnimalData(); father.longevityA = 0.1; father.longevityB = 0.1;
		AnimalData child = new AnimalData();
		AnimalGenetics.inherit(child, mother, father, RandomSource.create(1), 0.0, 0.0);
		assertTrue(child.longevityA == 0.9 || child.longevityA == 0.1);
		assertTrue(child.longevityB == 0.9 || child.longevityB == 0.1);
	}

	@Test
	void longevityScale() {
		assertEquals(0.5, AnimalGenetics.longevityScale(0.0, 0.5, 1.5), 1e-9);
		assertEquals(1.0, AnimalGenetics.longevityScale(0.5, 0.5, 1.5), 1e-9);
		assertEquals(1.5, AnimalGenetics.longevityScale(1.0, 0.5, 1.5), 1e-9);
	}
}
