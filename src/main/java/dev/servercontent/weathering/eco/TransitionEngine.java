package dev.servercontent.weathering.eco;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class TransitionEngine {
	private TransitionEngine() {
	}

	/**
	 * 纯函数：在满足条件的规则中按 priority 取最高档，同级按 rate 用给定 rng 掷骰。
	 * 返回目标状态 id；无规则满足返回 null。结果仅依赖入参与 rng，可复现。
	 */
	public static String evaluate(
		EcoSpec spec,
		String currentState,
		String archetypeId,
		double sunEnergy,
		double humidityEnergy,
		double moistureStress,
		long stayTicks,
		Random rng
	) {
		List<EcoSpec.TransitionRule> applicable = new ArrayList<>();
		for (EcoSpec.TransitionRule rule : spec.transitions) {
			if (!rule.from.equals(currentState)) {
				continue;
			}
			if (!rule.archetypes.isEmpty() && !rule.archetypes.contains(archetypeId)) {
				continue;
			}
			if (stayTicks < rule.minStayTicks) {
				continue;
			}
			EcoSpec.Requirement req = rule.requires;
			if (sunEnergy < req.minSunEnergy) {
				continue;
			}
			if (humidityEnergy < req.minHumidityEnergy) {
				continue;
			}
			if (req.maxMoistureStress >= 0.0 && moistureStress > req.maxMoistureStress) {
				continue;
			}
			if (req.minMoistureStress >= 0.0 && moistureStress < req.minMoistureStress) {
				continue;
			}
			applicable.add(rule);
		}
		if (applicable.isEmpty()) {
			return null;
		}
		applicable.sort(Comparator.comparingInt((EcoSpec.TransitionRule rule) -> rule.priority).reversed());
		int top = applicable.get(0).priority;
		for (EcoSpec.TransitionRule rule : applicable) {
			if (rule.priority != top) {
				break;
			}
			if (rng.nextDouble() < rule.rate) {
				return rule.to;
			}
		}
		return null;
	}
}
