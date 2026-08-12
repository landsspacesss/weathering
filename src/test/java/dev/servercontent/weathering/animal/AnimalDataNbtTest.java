package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AnimalDataNbtTest {
	@Test
	void defaultNewGenesSurviveRoundTrip() {
		AnimalData data = new AnimalData();
		data.speedA = 0.9; data.speedB = 0.2;
		data.jumpA = 0.7; data.jumpB = 0.3;
		data.growthA = 0.6; data.growthB = 0.4;
		data.colorA = 0.8; data.colorB = 0.5;
		data.appetiteA = 0.4; data.appetiteB = 0.4;
		data.sensesA = 0.9; data.sensesB = 0.9;
		AnimalData loaded = AnimalData.fromNbt(data.toNbt());
		assertEquals(0.9, loaded.speedA, 1e-9);
		assertEquals(0.2, loaded.speedB, 1e-9);
		assertEquals(0.7, loaded.jumpA, 1e-9);
		assertEquals(0.6, loaded.growthA, 1e-9);
		assertEquals(0.8, loaded.colorA, 1e-9);
		assertEquals(0.4, loaded.appetiteA, 1e-9);
		assertEquals(0.9, loaded.sensesA, 1e-9);
	}

	@Test
	void oldSaveWithoutNewKeysDefaultsToHalf() {
		CompoundTag old = new CompoundTag(); // 模拟旧存档：只有旧 4 基因键
		old.putDouble("satiety", 0.5);
		old.putDouble("sizeA", 0.5); old.putDouble("sizeB", 0.5);
		old.putDouble("vitalityA", 0.5); old.putDouble("vitalityB", 0.5);
		old.putDouble("fecundityA", 0.5); old.putDouble("fecundityB", 0.5);
		old.putDouble("produceA", 0.5); old.putDouble("produceB", 0.5);
		AnimalData loaded = AnimalData.fromNbt(old);
		assertEquals(0.5, loaded.speedA, 1e-9);
		assertEquals(0.5, loaded.jumpB, 1e-9);
		assertEquals(0.5, loaded.growthA, 1e-9);
		assertEquals(0.5, loaded.colorB, 1e-9);
		assertEquals(0.5, loaded.appetiteA, 1e-9);
		assertEquals(0.5, loaded.sensesB, 1e-9);
	}

	@Test
	void longevityAndLifeTicksRoundTrip() {
		AnimalData data = new AnimalData();
		data.longevityA = 0.9; data.longevityB = 0.3;
		data.lifeTicks = 12345.0;
		AnimalData loaded = AnimalData.fromNbt(data.toNbt());
		assertEquals(0.9, loaded.longevityA, 1e-9);
		assertEquals(0.3, loaded.longevityB, 1e-9);
		assertEquals(12345.0, loaded.lifeTicks, 1e-9);
	}

	@Test
	void oldSaveWithoutLongevityDefaults() {
		CompoundTag old = new CompoundTag(); // 只有旧基因键
		old.putDouble("satiety", 0.5);
		old.putDouble("sizeA", 0.5); old.putDouble("sizeB", 0.5);
		AnimalData loaded = AnimalData.fromNbt(old);
		assertEquals(0.5, loaded.longevityA, 1e-9);
		assertEquals(0.0, loaded.lifeTicks, 1e-9);
	}
}
