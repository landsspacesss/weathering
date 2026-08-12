package dev.servercontent.weathering.animal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LifespanModelTest {
	@Test
	void maxTicksFromBaseAndScale() {
		assertEquals(60000L, LifespanModel.maxTicks(60000, 1.0));
		assertEquals(90000L, LifespanModel.maxTicks(60000, 1.5));
		assertEquals(30000L, LifespanModel.maxTicks(60000, 0.5));
	}

	@Test
	void isOldAtOldFraction() {
		long max = 60000L;
		assertFalse(LifespanModel.isOld(0, max, 0.8));
		assertFalse(LifespanModel.isOld(47000, max, 0.8));
		assertTrue(LifespanModel.isOld(48000, max, 0.8));
		assertTrue(LifespanModel.isOld(60000, max, 0.8));
	}

	@Test
	void lifespanReached() {
		assertFalse(LifespanModel.lifespanReached(59999, 60000));
		assertTrue(LifespanModel.lifespanReached(60000, 60000));
	}

	@Test
	void oldFractionClampedOutsideRange() {
		long max = 60000L;
		// oldFraction > 1.0 夹到 1.0 → 只在到寿时才入老年
		assertFalse(LifespanModel.isOld(59999, max, 1.5));
		assertTrue(LifespanModel.isOld(60000, max, 1.5));
		// oldFraction < 0.0 夹到 0.0 → 立即入老年
		assertTrue(LifespanModel.isOld(0, max, -1.0));
	}

	@Test
	void maxTicksFloorsAtOne() {
		assertEquals(1L, LifespanModel.maxTicks(60000, 0.0));
		assertEquals(1L, LifespanModel.maxTicks(60000, -2.0));
	}
}
