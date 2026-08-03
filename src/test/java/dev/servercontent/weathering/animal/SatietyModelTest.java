package dev.servercontent.weathering.animal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SatietyModelTest {
	@Test
	void decayIsLinearAndFloorsAtZero() {
		assertEquals(0.5, SatietyModel.decay(0.5, 0.001, 0.0), 1e-9);
		assertEquals(0.49, SatietyModel.decay(0.5, 0.001, 10.0), 1e-9);
		assertEquals(0.0, SatietyModel.decay(0.1, 0.01, 100.0), 1e-9);
	}

	@Test
	void restoreClampsToOne() {
		assertEquals(0.8, SatietyModel.restore(0.6, 0.2), 1e-9);
		assertEquals(1.0, SatietyModel.restore(0.9, 0.2), 1e-9);
	}

	@Test
	void breedingCostFloorsAtZero() {
		assertEquals(0.4, SatietyModel.afterBreeding(0.7, 0.3), 1e-9);
		assertEquals(0.0, SatietyModel.afterBreeding(0.2, 0.3), 1e-9);
	}

	@Test
	void growthFactorMapsSatietyLinearly() {
		assertEquals(0.8, SatietyModel.growthFactor(0.0, 0.8, 1.2), 1e-9);
		assertEquals(1.2, SatietyModel.growthFactor(1.0, 0.8, 1.2), 1e-9);
		assertEquals(1.0, SatietyModel.growthFactor(0.5, 0.8, 1.2), 1e-9);
	}
}
