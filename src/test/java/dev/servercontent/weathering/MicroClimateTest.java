package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoSpec;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MicroClimateTest {
	private static EcoSpec.ClimateSpec climate() {
		return new EcoSpec.ClimateSpec();
	}

	@Test
	void heatBonusTotalCapsAtMax() {
		EcoSpec.ClimateSpec c = climate();
		c.heatBonus = 0.15;
		c.heatBonusMax = 0.6;
		assertEquals(0.0, MicroClimate.heatBonusTotal(0, c), 1e-9);
		assertEquals(0.45, MicroClimate.heatBonusTotal(3, c), 1e-9);
		assertEquals(0.6, MicroClimate.heatBonusTotal(10, c), 1e-9);
		assertEquals(0.0, MicroClimate.heatBonusTotal(3, null), 1e-9);
	}

	@Test
	void waterHumidityScalesWithSurfaceAreaAndCaps() {
		EcoSpec.ClimateSpec c = climate();
		c.waterPerBlockHumidity = 0.05;
		c.waterHumidityMax = 0.30;
		assertEquals(0.0, MicroClimate.waterHumidity(0, c), 1e-9);
		assertEquals(0.25, MicroClimate.waterHumidity(5, c), 1e-9);
		assertEquals(0.30, MicroClimate.waterHumidity(10, c), 1e-9);
		assertEquals(0.0, MicroClimate.waterHumidity(5, null), 1e-9);
	}
}
