package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class GrowthModeTest {
	@Test
	void underBudgetAlwaysAdds() {
		assertEquals(EcosystemEngine.GrowthMode.ADD, EcosystemEngine.decideGrowth(10, 15, false));
		assertEquals(EcosystemEngine.GrowthMode.ADD, EcosystemEngine.decideGrowth(10, 15, true));
	}

	@Test
	void overBudgetReplacesFloraOrSkipsEmpty() {
		assertEquals(EcosystemEngine.GrowthMode.REPLACE, EcosystemEngine.decideGrowth(20, 15, true));
		assertEquals(EcosystemEngine.GrowthMode.SKIP, EcosystemEngine.decideGrowth(20, 15, false));
	}

	@Test
	void atCapCountsAsOverBudget() {
		assertEquals(EcosystemEngine.GrowthMode.REPLACE, EcosystemEngine.decideGrowth(15, 15, true));
	}

	@Test
	void weightedPickBiasesTowardHighWeight() {
		Random rng = new Random(42);
		int high = 0;
		for (int i = 0; i < 1000; i++) {
			if (EcosystemEngine.pickWeighted(new double[] { 1.5, 0.2 }, rng) == 0) {
				high++;
			}
		}
		assertTrue(high > 500, "expected bias toward index 0, got " + high);
	}

	@Test
	void weightedPickZeroTotalFallsBackToZero() {
		assertEquals(0, EcosystemEngine.pickWeighted(new double[] { 0.0, 0.0 }, new Random(1)));
	}

	@Test
	void weightedPickEmptyWeightsFallsBackToZero() {
		assertEquals(0, EcosystemEngine.pickWeighted(new double[] {}, new Random(1)));
	}
}
