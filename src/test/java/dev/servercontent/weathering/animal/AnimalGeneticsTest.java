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
}
