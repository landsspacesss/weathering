package dev.servercontent.weathering.stealth;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class StealthModelTest {

	@Test
	void closeRangeAlwaysLocks() {
		assertEquals(1.0, StealthModel.detectChance(2.0, 1.0, 0.0, 3.0, 0.55, 0.4, 0.35));
		assertEquals(1.0, StealthModel.detectChance(3.0, 0.5, 1.0, 3.0, 0.55, 0.4, 0.35));
	}

	@Test
	void moreCoverageReducesChance() {
		double noCamo = StealthModel.detectChance(10.0, 0.0, 0.0, 3.0, 0.55, 0.4, 0.35);
		double heavyCamo = StealthModel.detectChance(10.0, 1.0, 0.0, 3.0, 0.55, 0.4, 0.35);
		assertTrue(heavyCamo < noCamo, "遮挡越厚概率应越低");
	}

	@Test
	void moreNoiseIncreasesChance() {
		double quiet = StealthModel.detectChance(10.0, 1.0, 0.0, 3.0, 0.55, 0.4, 0.35);
		double loud = StealthModel.detectChance(10.0, 1.0, 1.0, 3.0, 0.55, 0.4, 0.35);
		assertTrue(loud > quiet, "噪音越高概率应越高");
	}

	@Test
	void chanceClampedToMinDetect() {
		double p = StealthModel.detectChance(50.0, 1.0, 0.0, 3.0, 0.55, 0.4, 0.35);
		assertTrue(p >= 0.35 && p <= 1.0, "概率应在 [minDetectChance, 1.0]");
	}

	@Test
	void noiseMapping() {
		assertEquals(0.0, StealthModel.noise(1.0, true, false), "潜行噪音为 0");
		assertEquals(1.0, StealthModel.noise(0.0, false, true), "跑动噪音为 1");
		assertEquals(0.5, StealthModel.noise(1.0, false, false), "步行速度满=0.5");
		assertEquals(0.0, StealthModel.noise(0.0, false, false), "静止噪音为 0");
	}

	@Test
	void coverageClamped() {
		assertEquals(0.0, StealthModel.coverage(0, 10));
		assertEquals(0.5, StealthModel.coverage(5, 10));
		assertEquals(1.0, StealthModel.coverage(20, 10));
		assertEquals(0.0, StealthModel.coverage(3, 0), "采样数为 0 时无遮挡");
	}
}
