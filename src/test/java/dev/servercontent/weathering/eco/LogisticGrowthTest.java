package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LogisticGrowthTest {
	@Test
	void stepApproachesTargetAsymptotically() {
		double value = 0.0;
		for (int i = 0; i < 1000; i++) {
			value = LogisticGrowth.step(value, 1.0, 0.05, 1.0);
		}
		assertEquals(1.0, value, 1e-6);
	}

	@Test
	void stepNeverOvershoots() {
		double value = 0.95;
		double result = LogisticGrowth.step(value, 1.0, 0.1, 1.0);
		assertTrue(result <= 1.0);
		assertTrue(result > value);
	}

	@Test
	void growthRateDropsToZeroAtCapacity() {
		assertEquals(1.0, LogisticGrowth.growthRate(0.0, 10.0), 1e-9);
		assertEquals(0.0, LogisticGrowth.growthRate(10.0, 10.0), 1e-9);
		assertEquals(0.5, LogisticGrowth.growthRate(5.0, 10.0), 1e-9);
	}

	@Test
	void halfLifeDecayHalvesAfterHalfLife() {
		assertEquals(0.5, LogisticGrowth.halfLifeDecay(1.0, 100, 100), 1e-9);
		assertEquals(0.25, LogisticGrowth.halfLifeDecay(1.0, 200, 100), 1e-9);
		assertEquals(1.0, LogisticGrowth.halfLifeDecay(1.0, 0, 100), 1e-9);
	}
}
