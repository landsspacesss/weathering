package dev.servercontent.weathering.animal.goal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HuntGoalTest {
	@Test
	void babyExcluded() {
		assertTrue(HuntGoal.shouldTarget(false));  // 成年可猎
		assertFalse(HuntGoal.shouldTarget(true));  // 幼崽不猎
	}
}
