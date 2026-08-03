package dev.servercontent.weathering.eco;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EcoCellTest {
	@Test
	void nbtRoundTripPreservesAllFields() {
		EcoCell cell = new EcoCell();
		cell.state = "meadow";
		cell.transitionProgress = 0.4;
		cell.moistureStress = 0.3;
		cell.grazingStress = 0.1;
		cell.pollination = 0.35;
		cell.cowPressure = 0.12;
		cell.sunEnergy = 12.5;
		cell.humidityEnergy = 9.25;
		cell.mossCoverage = 0.2;
		cell.aquaticCoverage = 0.0;
		cell.protectionHeat = 0.7;
		cell.settlementHeat = 0.5;
		cell.fertility = 0.6;
		cell.since = 123456L;
		cell.lastPassTick = 654321L;

		CompoundTag tag = cell.toNbt();
		EcoCell copy = EcoCell.fromNbt(tag);

		assertEquals(cell.state, copy.state);
		assertEquals(cell.transitionProgress, copy.transitionProgress, 1e-9);
		assertEquals(cell.moistureStress, copy.moistureStress, 1e-9);
		assertEquals(cell.grazingStress, copy.grazingStress, 1e-9);
		assertEquals(cell.pollination, copy.pollination, 1e-9);
		assertEquals(cell.cowPressure, copy.cowPressure, 1e-9);
		assertEquals(cell.sunEnergy, copy.sunEnergy, 1e-9);
		assertEquals(cell.humidityEnergy, copy.humidityEnergy, 1e-9);
		assertEquals(cell.mossCoverage, copy.mossCoverage, 1e-9);
		assertEquals(cell.aquaticCoverage, copy.aquaticCoverage, 1e-9);
		assertEquals(cell.protectionHeat, copy.protectionHeat, 1e-9);
		assertEquals(cell.settlementHeat, copy.settlementHeat, 1e-9);
		assertEquals(cell.fertility, copy.fertility, 1e-9);
		assertEquals(cell.since, copy.since);
		assertEquals(cell.lastPassTick, copy.lastPassTick);
	}

	@Test
	void missingKeysDefaultToFieldInitializers() {
		EcoCell loaded = EcoCell.fromNbt(new CompoundTag());
		assertEquals("grassland", loaded.state);
		assertEquals(1.0, loaded.transitionProgress, 1e-9);
	}

	@Test
	void ecologyFieldsRoundTripWithDefaults() {
		EcoCell cell = new EcoCell();
		assertEquals(1.0, cell.pastureHealth, 1e-9);
		cell.predatorPressure = 0.4;
		cell.herdDensity = 0.6;
		cell.trampling = 0.2;
		cell.rooting = 0.1;
		cell.pastureHealth = 0.3;
		EcoCell back = EcoCell.fromNbt(cell.toNbt());
		assertEquals(0.4, back.predatorPressure, 1e-9);
		assertEquals(0.6, back.herdDensity, 1e-9);
		assertEquals(0.2, back.trampling, 1e-9);
		assertEquals(0.1, back.rooting, 1e-9);
		assertEquals(0.3, back.pastureHealth, 1e-9);
	}

	@Test
	void newCellDefaultsPastureHealthToOne() {
		EcoCell cell = new EcoCell();
		assertEquals(1.0, cell.pastureHealth, 1e-9);
		assertEquals(0.0, cell.predatorPressure, 1e-9);
	}

	@Test
	void oldNbtMissingEcologyFieldsDefaults() {
		CompoundTag tag = new CompoundTag();
		tag.putString("state", "grassland");
		EcoCell back = EcoCell.fromNbt(tag);
		assertEquals(1.0, back.pastureHealth, 1e-9);
		assertEquals(0.0, back.predatorPressure, 1e-9);
	}
}
