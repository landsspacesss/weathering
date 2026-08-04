package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationControllerTest {
	@Test
	void herbivoreOverDensityShouldCull() {
		assertTrue(PopulationController.shouldCullHerbivores(0.9, 0.9));   // 达阈值
		assertTrue(PopulationController.shouldCullHerbivores(1.0, 0.9));   // 超阈值
		assertFalse(PopulationController.shouldCullHerbivores(0.5, 0.9));  // 未到
	}

	@Test
	void predatorOverLimitShouldCull() {
		assertTrue(PopulationController.shouldCullPredators(5, 4));
		assertFalse(PopulationController.shouldCullPredators(4, 4));
		assertFalse(PopulationController.shouldCullPredators(2, 4));
	}

	@Test
	void wolfBiomeTarget() {
		assertTrue(PopulationController.isWolfBiome("minecraft:plains", List.of("minecraft:plains", "minecraft:meadow")));
		assertFalse(PopulationController.isWolfBiome("minecraft:forest", List.of("minecraft:plains", "minecraft:meadow")));
	}

	@Test
	void cullCandidateIsHerbivoreNotPredator() {
		Map<String, Double> herb = Map.of("minecraft:cow", 1.0, "minecraft:sheep", 1.0);
		Map<String, Double> pred = Map.of("minecraft:wolf", 1.0);
		assertTrue(PopulationController.isCullCandidate("minecraft:cow", herb, pred));
		assertFalse(PopulationController.isCullCandidate("minecraft:wolf", herb, pred));
		assertFalse(PopulationController.isCullCandidate("minecraft:pig", herb, pred)); // 不在清理名单
	}
}
