package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnimalDataTest {
	@Test
	void nbtRoundTripPreservesAllFields() {
		AnimalData data = new AnimalData();
		data.satiety = 0.3;
		data.sizeA = 0.2; data.sizeB = 0.8;
		data.vitalityA = 0.4; data.vitalityB = 0.6;
		data.fecundityA = 0.5; data.fecundityB = 0.5;
		data.produceA = 0.9; data.produceB = 0.1;
		data.favor.put(UUID.fromString("00000000-0000-0000-0000-000000000001"), 0.4);

		AnimalData back = AnimalData.fromNbt(data.toNbt());
		assertEquals(0.3, back.satiety, 1e-9);
		assertEquals(0.2, back.sizeA, 1e-9);
		assertEquals(0.8, back.sizeB, 1e-9);
		assertEquals(0.5, back.fecundityA, 1e-9);
		assertEquals(0.9, back.produceA, 1e-9);
		assertEquals(0.4, back.favor.get(UUID.fromString("00000000-0000-0000-0000-000000000001")), 1e-9);
	}

	@Test
	void phenotypeIsAverageOfAlleles() {
		AnimalData data = new AnimalData();
		data.sizeA = 0.2; data.sizeB = 0.8;
		assertEquals(0.5, data.sizePhenotype(), 1e-9);
	}

	@Test
	void missingNbtDefaults() {
		AnimalData back = AnimalData.fromNbt(new CompoundTag());
		assertEquals(0.7, back.satiety, 1e-9);
		assertEquals(0.5, back.sizePhenotype(), 1e-9);
		assertEquals(0, back.favor.size());
	}
}
