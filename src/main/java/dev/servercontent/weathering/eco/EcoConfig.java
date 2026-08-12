package dev.servercontent.weathering.eco;

import com.google.gson.JsonParseException;
import dev.servercontent.weathering.WeatheringMod;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EcoConfig {
	private EcoConfig() {
	}

	/** 读取配置；不存在则写内置默认；损坏则隔离并回退；校验失败保留旧配置由调用方处理。 */
	public static EcoSpec load(Path path) {
		if (!Files.isRegularFile(path)) {
			try {
				Files.createDirectories(path.getParent());
				try (var in = EcoConfig.class.getResourceAsStream("/weathering/ecosystem-default.json")) {
					if (in != null) {
						Files.copy(in, path);
					}
				}
			} catch (IOException exception) {
				WeatheringMod.LOGGER.error("无法写入默认生态配置：{}", path, exception);
			}
		}
		if (Files.isRegularFile(path)) {
			try {
				EcoSpec spec = EcoSpec.fromJson(Files.readString(path));
				if (EcoConfig.validate(spec).isEmpty()) {
					return spec;
				}
				WeatheringMod.LOGGER.error("生态配置校验失败，保留旧配置：{}", EcoConfig.validate(spec));
			} catch (IOException | JsonParseException exception) {
				Path corrupt = path.resolveSibling(path.getFileName() + ".corrupt-" + System.currentTimeMillis());
				try {
					Files.move(path, corrupt);
					WeatheringMod.LOGGER.error("生态配置损坏，已隔离到 {}，使用默认配置", corrupt);
				} catch (IOException moveException) {
					WeatheringMod.LOGGER.error("生态配置损坏且无法隔离：{}", path, exception);
				}
			}
		}
		EcoSpec fallback = EcoSpec.fromJson("{}");
		EcoConfig.validate(fallback);
		return fallback;
	}

	public static List<String> validate(EcoSpec spec) {
		List<String> errors = new ArrayList<>();
		if (spec.states == null)               spec.states = new ArrayList<>();
		if (spec.transitions == null)          spec.transitions = new ArrayList<>();
		if (spec.archetypes == null)           spec.archetypes = new ArrayList<>();
		if (spec.removedStateFallback == null) spec.removedStateFallback = "";
		if (spec.performance == null)          spec.performance = new EcoSpec.PerformanceSpec();
		if (spec.states.isEmpty()) {
			errors.add("states 不能为空");
		}
		Set<String> stateIds = new HashSet<>();
		for (EcoSpec.EcoState state : spec.states) {
			if (state.id == null || state.id.isBlank()) {
				errors.add("存在缺 id 的状态");
				continue;
			}
			if (!stateIds.add(state.id)) {
				errors.add("重复的状态 id：" + state.id);
			}
		}
		if (!stateIds.contains(spec.removedStateFallback)
				&& !spec.removedStateFallback.isBlank()
				&& !stateIds.isEmpty()) {
			errors.add("removedStateFallback 不是合法状态：" + spec.removedStateFallback);
		}
		for (EcoSpec.TransitionRule rule : spec.transitions) {
			if (rule.requires == null) {
				errors.add("迁移 requires 不能为 null：" + rule.from + "->" + rule.to);
				rule.requires = new EcoSpec.Requirement();
			}
			if (rule.archetypes == null) {
				errors.add("迁移 archetypes 不能为 null：" + rule.from + "->" + rule.to);
				rule.archetypes = new ArrayList<>();
			}
			if (!stateIds.contains(rule.from)) {
				errors.add("迁移 from 引用未知状态：" + rule.from);
			}
			if (!stateIds.contains(rule.to)) {
				errors.add("迁移 to 引用未知状态：" + rule.to);
			}
			if (rule.rate < 0.0 || rule.rate > 1.0) {
				errors.add("迁移 rate 超出 [0,1]：" + rule.from + "->" + rule.to);
			}
			if (rule.minStayTicks < 0) {
				errors.add("minStayTicks 不能为负：" + rule.from + "->" + rule.to);
			}
		}
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			if (archetype.id == null || archetype.id.isBlank()) {
				errors.add("存在缺 id 的群系原型");
				continue;
			}
			if (archetype.naturalDefault != null && !stateIds.contains(archetype.naturalDefault)) {
				errors.add("原型 " + archetype.id + " 的 naturalDefault 未知：" + archetype.naturalDefault);
			}
			if (archetype.allowedStates != null) {
				for (String state : archetype.allowedStates) {
					if (!stateIds.contains(state)) {
						errors.add("原型 " + archetype.id + " 的 allowedStates 含未知状态：" + state);
					}
				}
			}
			if (archetype.scale != null) {
				for (var entry : archetype.scale.entrySet()) {
					if (entry.getValue() == null || entry.getValue() < 0.0) {
						errors.add("原型 " + archetype.id + " 的 scale." + entry.getKey() + " 不能为负");
					}
				}
			}
		}
		if (spec.moss != null) {
			if (spec.moss.decayRate < 0.0) {
				errors.add("moss.decayRate 不能为负");
			}
			if (spec.moss.decayMinStress < 0.0 || spec.moss.decayMinStress > 1.0) {
				errors.add("moss.decayMinStress 超出 [0,1]");
			}
		}
		if (spec.decay != null) {
			if (spec.decay.ambientChance < 0.0 || spec.decay.ambientChance > 1.0) {
				errors.add("decay.ambientChance 超出 [0,1]");
			}
			if (spec.decay.ambientPerPlant < 0.0 || spec.decay.ambientPerPlant > 1.0) {
				errors.add("decay.ambientPerPlant 超出 [0,1]");
			}
		}
		if (spec.performance.tickBudgetMicros <= 0) {
			errors.add("performance.tickBudgetMicros 必须为正");
		}
		if (spec.performance.maxBlocksPerTick < 0 || spec.performance.maxChunksPerTick < 0) {
			errors.add("performance 数量上限不能为负");
		}
		if (spec.performance.processingRadiusChunks < 0) {
			errors.add("performance.processingRadiusChunks 不能为负");
		}
		if (spec.performance.mspResumeThreshold > spec.performance.mspPauseThreshold) {
			errors.add("performance.mspResumeThreshold 不能高于 mspPauseThreshold");
		}
		if (spec.animals == null) {
			spec.animals = new EcoSpec.AnimalsSpec();
		}
		EcoSpec.AnimalsSpec animals = spec.animals;
		if (animals.sampleIntervalTicks <= 0) {
			errors.add("animals.sampleIntervalTicks 必须为正");
		}
		if (animals.sampleRadiusChunks < 0) {
			errors.add("animals.sampleRadiusChunks 不能为负");
		}
		if (animals.grazing == null)      animals.grazing = new EcoSpec.GrazingSpec();
		if (animals.fertilizing == null)  animals.fertilizing = new EcoSpec.FertilizingSpec();
		if (animals.pollination == null)  animals.pollination = new EcoSpec.PollinationSpec();
		validateAnimalWeights(errors, "grazing", animals.grazing.entities);
		validateAnimalWeights(errors, "fertilizing", animals.fertilizing.entities);
		validateAnimalWeights(errors, "pollination", animals.pollination.entities);
		if (animals.grazing.maxStress <= 0.0 || animals.grazing.maxStress > 1.0) {
			errors.add("animals.grazing.maxStress 超出 (0,1]");
		}
		if (animals.grazing.decayRate < 0.0) {
			errors.add("animals.grazing.decayRate 不能为负");
		}
		if (animals.grazing.growthSuppression < 0.0 || animals.grazing.growthSuppression > 1.0) {
			errors.add("animals.grazing.growthSuppression 超出 [0,1]");
		}
		if (animals.grazing.minStressToDecay < 0.0 || animals.grazing.minStressToDecay > 1.0) {
			errors.add("animals.grazing.minStressToDecay 超出 [0,1]");
		}
		if (animals.grazing.eatRate < 0.0 || animals.grazing.eatRate > 1.0) {
			errors.add("animals.grazing.eatRate 超出 [0,1]");
		}
		if (animals.grazing.maxRemovals < 1) {
			errors.add("animals.grazing.maxRemovals 至少为 1");
		}
		if (animals.fertilizing.maxFertilityBonus < 0.0 || animals.fertilizing.maxFertilityBonus > 1.0) {
			errors.add("animals.fertilizing.maxFertilityBonus 超出 [0,1]");
		}
		if (animals.fertilizing.dungRate < 0.0) {
			errors.add("animals.fertilizing.dungRate 不能为负");
		}
		if (animals.pollination.maxPollination <= 0.0 || animals.pollination.maxPollination > 1.0) {
			errors.add("animals.pollination.maxPollination 超出 (0,1]");
		}
		if (animals.pollination.decayRate < 0.0) {
			errors.add("animals.pollination.decayRate 不能为负");
		}
		if (animals.pollination.flowerDensityBonus < 1.0) {
			errors.add("animals.pollination.flowerDensityBonus 必须 ≥ 1");
		}
		if (spec.ecology == null) {
			spec.ecology = new EcoSpec.EcologySpec();
		}
		EcoSpec.EcologySpec ecology = spec.ecology;
		if (ecology.sampleIntervalTicks <= 0) {
			errors.add("ecology.sampleIntervalTicks 必须为正");
		}
		if (ecology.sampleRadiusChunks < 0) {
			errors.add("ecology.sampleRadiusChunks 不能为负");
		}
		if (ecology.predators == null) ecology.predators = new EcoSpec.PredatorSpec();
		if (ecology.density == null) ecology.density = new EcoSpec.DensitySpec();
		if (ecology.niche == null) ecology.niche = new EcoSpec.NicheSpec();
		if (ecology.pasture == null) ecology.pasture = new EcoSpec.PastureSpec();
		if (ecology.circadian == null) ecology.circadian = new EcoSpec.CircadianSpec();
		validateAnimalWeights(errors, "ecology.predators.predators", ecology.predators.predators);
		validateAnimalWeights(errors, "ecology.predators.prey", ecology.predators.prey);
		validateAnimalWeights(errors, "ecology.density.herbivores", ecology.density.herbivores);
		validateAnimalWeights(errors, "ecology.niche.trampling", ecology.niche.trampling);
		validateAnimalWeights(errors, "ecology.niche.rooting", ecology.niche.rooting);
		if (ecology.predators.maxPressure <= 0.0 || ecology.predators.maxPressure > 1.0) {
			errors.add("ecology.predators.maxPressure 超出 (0,1]");
		}
		if (ecology.predators.decayRate < 0.0 || ecology.density.decayRate < 0.0 || ecology.niche.decayRate < 0.0) {
			errors.add("ecology 衰减率不能为负");
		}
		if (ecology.predators.grazeSuppression < 0.0 || ecology.predators.grazeSuppression > 1.0) {
			errors.add("ecology.predators.grazeSuppression 超出 [0,1]");
		}
		if (ecology.predators.panicTrampling < 0.0 || ecology.predators.panicTrampling > 1.0) {
			errors.add("ecology.predators.panicTrampling 超出 [0,1]");
		}
		if (ecology.density.carryingCapacity <= 0.0) {
			errors.add("ecology.density.carryingCapacity 必须为正");
		}
		if (ecology.density.maxDensity <= 0.0 || ecology.density.maxDensity > 1.0) {
			errors.add("ecology.density.maxDensity 超出 (0,1]");
		}
		if (ecology.density.competitionStress < 0.0 || ecology.density.competitionStress > 1.0) {
			errors.add("ecology.density.competitionStress 超出 [0,1]");
		}
		if (ecology.niche.maxTrampling <= 0.0 || ecology.niche.maxTrampling > 1.0
			|| ecology.niche.maxRooting <= 0.0 || ecology.niche.maxRooting > 1.0) {
			errors.add("ecology.niche.maxTrampling/maxRooting 超出 (0,1]");
		}
		if (ecology.niche.tramplingSuppression < 0.0 || ecology.niche.tramplingSuppression > 1.0) {
			errors.add("ecology.niche.tramplingSuppression 超出 [0,1]");
		}
		if (ecology.niche.rootingFertility < 0.0 || ecology.niche.rootingMossErosion < 0.0) {
			errors.add("ecology.niche.rooting 参数不能为负");
		}
		if (ecology.pasture.eatRate < 0.0 || ecology.pasture.recoverRate < 0.0) {
			errors.add("ecology.pasture 速率不能为负");
		}
		if (ecology.pasture.minHealth < 0.0 || ecology.pasture.maxHealth < ecology.pasture.minHealth) {
			errors.add("ecology.pasture 区间非法");
		}
		validateEntitySet(errors, "ecology.circadian.diurnal", ecology.circadian.diurnal);
		validateEntitySet(errors, "ecology.circadian.nocturnal", ecology.circadian.nocturnal);
		validateEntitySet(errors, "ecology.circadian.crepuscular", ecology.circadian.crepuscular);
		if (spec.behavior == null) {
			spec.behavior = new EcoSpec.BehaviorSpec();
		}
		EcoSpec.BehaviorSpec behavior = spec.behavior;
		if (behavior.forage == null) behavior.forage = new EcoSpec.ForageSpec();
		if (behavior.flee == null) behavior.flee = new EcoSpec.FleeSpec();
		if (behavior.flock == null) behavior.flock = new EcoSpec.FlockSpec();
		if (behavior.autoBreed == null) behavior.autoBreed = new EcoSpec.AutoBreedSpec();
		if (behavior.beeSwarm == null) behavior.beeSwarm = new EcoSpec.BeeSwarmSpec();
		if (behavior.satiety == null) behavior.satiety = new EcoSpec.SatietySpec();
		if (behavior.genetics == null) behavior.genetics = new EcoSpec.GeneticsSpec();
		if (behavior.favor == null) behavior.favor = new EcoSpec.FavorSpec();
		if (behavior.lifespan == null) behavior.lifespan = new EcoSpec.LifespanSpec();
		if (behavior.diet == null) behavior.diet = new EcoSpec.DietSpec();
		if (behavior.foragers == null) behavior.foragers = new ArrayList<>();
		if (behavior.herders == null) behavior.herders = new ArrayList<>();
		if (behavior.breeders == null) behavior.breeders = new ArrayList<>();
		validateAnimalWeights(errors, "behavior.predation", flattenPredation(behavior.predation));
		validateEntitySet(errors, "behavior.foragers", new java.util.HashSet<>(behavior.foragers));
		validateEntitySet(errors, "behavior.herders", new java.util.HashSet<>(behavior.herders));
		validateEntitySet(errors, "behavior.breeders", new java.util.HashSet<>(behavior.breeders));
		validateEntitySet(errors, "behavior.diet", behavior.diet.foods.keySet());
		if (behavior.forage.scanIntervalTicks <= 0 || behavior.flee.scanIntervalTicks <= 0
			|| behavior.flock.scanIntervalTicks <= 0 || behavior.autoBreed.scanIntervalTicks <= 0) {
			errors.add("behavior 各扫描间隔必须为正");
		}
		if (behavior.forage.radius < 1 || behavior.flee.radius < 1 || behavior.flock.radius < 1 || behavior.autoBreed.radius < 1) {
			errors.add("behavior 各半径至少为 1");
		}
		if (behavior.forage.eatThreshold < 0.0 || behavior.forage.eatThreshold > 1.0) {
			errors.add("behavior.forage.eatThreshold 超出 [0,1]");
		}
		if (behavior.forage.eatRestore < 0.0 || behavior.forage.eatRestore > 1.0) {
			errors.add("behavior.forage.eatRestore 超出 [0,1]");
		}
		if (behavior.forage.cooldownTicks < 0) {
			errors.add("behavior.forage.cooldownTicks 不能为负");
		}
		if (behavior.flee.walkSpeed <= 0.0 || behavior.flee.sprintSpeed <= 0.0 || behavior.flee.safeDistance <= 0.0) {
			errors.add("behavior.flee 速度/安全距离必须为正");
		}
		if (behavior.flock.minDist < 0.0 || behavior.flock.maxDist < behavior.flock.minDist) {
			errors.add("behavior.flock 距离区间非法");
		}
		if (behavior.autoBreed.satietyThreshold < 0.0 || behavior.autoBreed.satietyThreshold > 1.0) {
			errors.add("behavior.autoBreed.satietyThreshold 超出 [0,1]");
		}
		if (behavior.autoBreed.maxHerdDensity < 0.0 || behavior.autoBreed.maxHerdDensity > 1.0) {
			errors.add("behavior.autoBreed.maxHerdDensity 超出 [0,1]");
		}
		if (behavior.autoBreed.speciesCooldownMultiplier == null) {
			behavior.autoBreed.speciesCooldownMultiplier = new java.util.HashMap<>();
		}
		if (behavior.autoBreed.cooldownMultiplier <= 0.0) {
			errors.add("behavior.autoBreed.cooldownMultiplier 必须为正");
		}
		for (var e : behavior.autoBreed.speciesCooldownMultiplier.entrySet()) {
			if (e.getValue() == null || e.getValue() <= 0.0) {
				errors.add("behavior.autoBreed.speciesCooldownMultiplier[" + e.getKey() + "] 必须为正");
			}
		}
		if (behavior.beeSwarm.minBees < 1) {
			errors.add("behavior.beeSwarm.minBees 至少为 1");
		}
		if (behavior.beeSwarm.radius < 1) {
			errors.add("behavior.beeSwarm.radius 至少为 1");
		}
		if (behavior.beeSwarm.chancePerSample <= 0.0 || behavior.beeSwarm.chancePerSample > 1.0) {
			errors.add("behavior.beeSwarm.chancePerSample 超出 (0,1]");
		}
		if (behavior.beeSwarm.maxNests < 1) {
			errors.add("behavior.beeSwarm.maxNests 至少为 1");
		}
		if (behavior.beeSwarm.migrateCount < 1 || behavior.beeSwarm.migrateCount > 3) {
			errors.add("behavior.beeSwarm.migrateCount 超出 [1,3]");
		}
		if (behavior.satiety.decayPerSecond < 0.0) {
			errors.add("behavior.satiety.decayPerSecond 不能为负");
		}
		if (behavior.satiety.breedingCost < 0.0 || behavior.satiety.breedingCost > 1.0) {
			errors.add("behavior.satiety.breedingCost 超出 [0,1]");
		}
		if (behavior.satiety.feedRestore < 0.0 || behavior.satiety.feedRestore > 1.0) {
			errors.add("behavior.satiety.feedRestore 超出 [0,1]");
		}
		if (behavior.satiety.growthSpeedMin < 0.0 || behavior.satiety.growthSpeedMax < behavior.satiety.growthSpeedMin) {
			errors.add("behavior.satiety 生长速度区间非法");
		}
		if (behavior.satiety.starvationDamagePerSecond < 0.0) {
			errors.add("behavior.satiety.starvationDamagePerSecond 不能为负");
		}
		if (behavior.genetics.mutationRate < 0.0 || behavior.genetics.mutationRate > 1.0) {
			errors.add("behavior.genetics.mutationRate 超出 [0,1]");
		}
		if (behavior.genetics.mutationMagnitude < 0.0) {
			errors.add("behavior.genetics.mutationMagnitude 不能为负");
		}
		if (behavior.genetics.wildAlleleMin < 0.0 || behavior.genetics.wildAlleleMax > 1.0
			|| behavior.genetics.wildAlleleMin > behavior.genetics.wildAlleleMax) {
			errors.add("behavior.genetics.wildAllele 区间非法");
		}
		if (behavior.genetics.sizeLootMin <= 0.0 || behavior.genetics.sizeLootMax < behavior.genetics.sizeLootMin) {
			errors.add("behavior.genetics.sizeLoot 区间非法");
		}
		if (behavior.genetics.cooldownMin <= 0.0 || behavior.genetics.cooldownMax < behavior.genetics.cooldownMin) {
			errors.add("behavior.genetics.cooldown 区间非法");
		}
		if (behavior.genetics.speedMin > behavior.genetics.speedMax) {
			errors.add("behavior.genetics.speed 区间非法");
		}
		if (behavior.genetics.jumpMin > behavior.genetics.jumpMax) {
			errors.add("behavior.genetics.jump 区间非法");
		}
		if (behavior.genetics.growthMin > behavior.genetics.growthMax) {
			errors.add("behavior.genetics.growth 区间非法");
		}
		if (behavior.genetics.appetiteMin > behavior.genetics.appetiteMax) {
			errors.add("behavior.genetics.appetite 区间非法");
		}
		if (behavior.genetics.sensesRadiusMax < 0) {
			errors.add("behavior.genetics.sensesRadiusMax 不能为负");
		}
		if (behavior.genetics.sizeScaleMin > behavior.genetics.sizeScaleMax) {
			errors.add("behavior.genetics.sizeScale 区间非法");
		}
		if (behavior.favor.feedAmount < 0.0 || behavior.favor.feedAmount > 1.0) {
			errors.add("behavior.favor.feedAmount 超出 [0,1]");
		}
		if (behavior.queryItem == null || behavior.queryItem.isBlank()
			|| behavior.queryItem.indexOf(':') < 0 || Identifier.tryParse(behavior.queryItem) == null) {
			errors.add("behavior.queryItem 必须为 namespace:path 完整形式");
		}
		if (behavior.predatorMeat == null) {
			behavior.predatorMeat = new EcoSpec.PredatorMeatSpec();
		}
		if (behavior.predatorMeat.huntSatiety < 0.0 || behavior.predatorMeat.huntSatiety > 1.0) {
			errors.add("behavior.predatorMeat.huntSatiety 超出 [0,1]");
		}
		if (behavior.predatorMeat.eatSatiety < 0.0 || behavior.predatorMeat.eatSatiety > 1.0) {
			errors.add("behavior.predatorMeat.eatSatiety 超出 [0,1]");
		}
		if (behavior.predatorMeat.eatRestore < 0.0 || behavior.predatorMeat.eatRestore > 1.0) {
			errors.add("behavior.predatorMeat.eatRestore 超出 [0,1]");
		}
		if (behavior.predatorMeat.radius < 1) {
			errors.add("behavior.predatorMeat.radius 至少为 1");
		}
		if (behavior.predatorMeat.scanIntervalTicks <= 0) {
			errors.add("behavior.predatorMeat.scanIntervalTicks 必须为正");
		}
		if (behavior.predatorMeat.items != null) {
			for (String item : behavior.predatorMeat.items) {
				if (item == null || item.isBlank()) {
					errors.add("behavior.predatorMeat.items 存在空项");
					continue;
				}
				String target = item.startsWith("#") ? item.substring(1) : item;
				if (target.indexOf(':') < 0 || Identifier.tryParse(target) == null) {
					errors.add("behavior.predatorMeat.items 物品 ID 必须为 namespace:path 完整形式（或 #namespace:tag）：" + item);
				}
			}
		}
		if (behavior.eggHatch == null) {
			behavior.eggHatch = new EcoSpec.EggHatchSpec();
		}
		if (behavior.eggHatch.minAgeTicks <= 0) {
			errors.add("behavior.eggHatch.minAgeTicks 必须为正");
		}
		if (behavior.eggHatch.chance < 0.0 || behavior.eggHatch.chance > 1.0) {
			errors.add("behavior.eggHatch.chance 超出 [0,1]");
		}
		if (behavior.population != null) {
			if (behavior.population.intervalTicks < 0)
				errors.add("behavior.population.intervalTicks 不能为负");
			if (behavior.population.herbivoreDensityThreshold < 0.0 || behavior.population.herbivoreDensityThreshold > 1.0)
				errors.add("behavior.population.herbivoreDensityThreshold 超出 [0,1]");
			if (behavior.population.wolfChancePerSample < 0.0 || behavior.population.wolfChancePerSample > 1.0)
				errors.add("behavior.population.wolfChancePerSample 超出 [0,1]");
			if (behavior.population.wolfTargetPerArea < 0)
				errors.add("behavior.population.wolfTargetPerArea 不能为负");
			if (behavior.population.predatorMaxPerArea < 0)
				errors.add("behavior.population.predatorMaxPerArea 不能为负");
		}
		if (behavior.lifespan != null) {
			if (behavior.lifespan.baseTicks < 1)
				errors.add("behavior.lifespan.baseTicks 必须 ≥1");
			if (behavior.lifespan.longevityMin > behavior.lifespan.longevityMax)
				errors.add("behavior.lifespan.longevity 区间非法");
			if (behavior.lifespan.oldFraction < 0.0 || behavior.lifespan.oldFraction > 1.0)
				errors.add("behavior.lifespan.oldFraction 超出 [0,1]");
			if (behavior.lifespan.oldHpDrainPerSecond < 0)
				errors.add("behavior.lifespan.oldHpDrainPerSecond 不能为负");
			if (behavior.lifespan.oldProduceFactor < 0.0 || behavior.lifespan.oldProduceFactor > 1.0)
				errors.add("behavior.lifespan.oldProduceFactor 超出 [0,1]");
		}
		if (spec.reachability == null) {
			spec.reachability = new EcoSpec.ReachabilitySpec();
		}
		if (spec.reachability.floodRadius < 1) {
			errors.add("reachability.floodRadius 至少为 1");
		}
		if (spec.cactus == null) {
			spec.cactus = new EcoSpec.CactusSpec();
		}
		if (spec.cactus.maxPerChunk < 0) {
			errors.add("cactus.maxPerChunk 不能为负");
		}
		if (spec.cactus.growthChance < 0.0 || spec.cactus.growthChance > 1.0) {
			errors.add("cactus.growthChance 超出 [0,1]");
		}
		if (spec.cactus.flowerChance < 0.0 || spec.cactus.flowerChance > 1.0) {
			errors.add("cactus.flowerChance 超出 [0,1]");
		}
		if (spec.cactus.maxFlowersPerChunk < 0) {
			errors.add("cactus.maxFlowersPerChunk 不能为负");
		}
		if (spec.cactus.maxHeight < 1) {
			errors.add("cactus.maxHeight 至少为 1");
		}
		if (spec.climate == null) {
			spec.climate = new EcoSpec.ClimateSpec();
		}
		if (spec.climate.heatBonus < 0.0) {
			errors.add("climate.heatBonus 不能为负");
		}
		if (spec.climate.heatBonusMax < 0.0) {
			errors.add("climate.heatBonusMax 不能为负");
		}
		if (spec.climate.heatRadius < 1) {
			errors.add("climate.heatRadius 至少为 1");
		}
		if (spec.climate.waterPerBlockHumidity < 0.0) {
			errors.add("climate.waterPerBlockHumidity 不能为负");
		}
		if (spec.climate.waterHumidityMax < 0.0) {
			errors.add("climate.waterHumidityMax 不能为负");
		}
		if (spec.climate.waterRadius < 1) {
			errors.add("climate.waterRadius 至少为 1");
		}
		if (spec.climate.heatTags != null) {
			for (String tag : spec.climate.heatTags) {
				if (tag == null || tag.isBlank()) {
					errors.add("climate.heatTags 存在空项");
				}
			}
		}
		if (spec.enclosedSpace == null) {
			spec.enclosedSpace = new EcoSpec.EnclosedSpaceSpec();
		}
		EcoSpec.EnclosedSpaceSpec es = spec.enclosedSpace;
		if (es.minLight < 0 || es.minLight > 15) {
			errors.add("enclosedSpace.minLight 超出 [0,15]");
		}
		if (es.maxPerChunk < 0) {
			errors.add("enclosedSpace.maxPerChunk 不能为负");
		}
		if (es.humidityBonus < 0.0 || es.humidityBonus > 1.0) {
			errors.add("enclosedSpace.humidityBonus 超出 [0,1]");
		}
		if (es.patterns != null) {
			for (EcoSpec.EnclosedSpaceSpec.PatternSpec p : es.patterns) {
				if (p == null) {
					errors.add("enclosedSpace.patterns 存在空项");
					continue;
				}
				if (p.id == null || p.id.isBlank()) {
					errors.add("enclosedSpace.patterns 存在缺 id 的图案");
				}
				if (p.minLight >= 0 && p.minLight > 15) {
					errors.add("enclosedSpace.patterns." + p.id + ".minLight 超出 [0,15]");
				}
				if (p.maxLight >= 0 && p.maxLight > 15) {
					errors.add("enclosedSpace.patterns." + p.id + ".maxLight 超出 [0,15]");
				}
				if (p.minHumidity >= 0.0 && p.minHumidity > 1.0) {
					errors.add("enclosedSpace.patterns." + p.id + ".minHumidity 超出 [0,1]");
				}
				if (p.maxHumidity >= 0.0 && p.maxHumidity > 1.0) {
					errors.add("enclosedSpace.patterns." + p.id + ".maxHumidity 超出 [0,1]");
				}
				validatePlantList(errors, "enclosedSpace.patterns." + p.id + ".floor", p.floor);
				validatePlantList(errors, "enclosedSpace.patterns." + p.id + ".ceiling", p.ceiling);
				validatePlantList(errors, "enclosedSpace.patterns." + p.id + ".wall", p.wall);
			}
		}
		if (es.mossEvolution == null) {
			es.mossEvolution = new EcoSpec.EnclosedSpaceSpec.MossEvolutionSpec();
		}
		EcoSpec.EnclosedSpaceSpec.MossEvolutionSpec esMoss = es.mossEvolution;
		if (esMoss.erosionHumidity < 0.0 || esMoss.erosionHumidity > 1.0) {
			errors.add("enclosedSpace.mossEvolution.erosionHumidity 超出 [0,1]");
		}
		if (esMoss.degradeHumidity < 0.0 || esMoss.degradeHumidity > 1.0) {
			errors.add("enclosedSpace.mossEvolution.degradeHumidity 超出 [0,1]");
		}
		if (esMoss.erosionRate < 0.0 || esMoss.erosionRate > 1.0) {
			errors.add("enclosedSpace.mossEvolution.erosionRate 超出 [0,1]");
		}
		if (esMoss.maxPerPass < 0) {
			errors.add("enclosedSpace.mossEvolution.maxPerPass 不能为负");
		}
		return errors;
	}

	private static void validatePlantList(List<String> errors, String name, List<String> plants) {
		if (plants == null) {
			return;
		}
		for (String p : plants) {
			if (p == null || p.isBlank()) {
				errors.add(name + " 存在空项");
			}
		}
	}

	/** 把 predation 的 Map<捕食者,List<猎物>> 展开成 Map<实体ID,权重>（捕食者与猎物都校验）供 validateAnimalWeights 校验。 */
	private static Map<String, Double> flattenPredation(Map<String, List<String>> predation) {
		Map<String, Double> flat = new java.util.LinkedHashMap<>();
		if (predation == null) {
			return flat;
		}
		for (var entry : predation.entrySet()) {
			if (entry.getKey() == null || entry.getKey().isBlank()) {
				continue;
			}
			flat.put(entry.getKey(), 1.0);
			if (entry.getValue() != null) {
				for (String prey : entry.getValue()) {
					if (prey != null && !prey.isBlank()) {
						flat.put(prey, 1.0);
					}
				}
			}
		}
		return flat;
	}

	private static void validateAnimalWeights(List<String> errors, String section, Map<String, Double> entities) {
		if (entities == null || entities.isEmpty()) {
			return; // 空 = 该互动禁用，合法
		}
		for (var entry : entities.entrySet()) {
			if (entry.getKey() == null || entry.getKey().isBlank()) {
				errors.add("animals." + section + " 存在空实体 ID");
				continue;
			}
			// Identifier.tryParse 对无冒号的字符串会默认补 minecraft: 前缀而放行，
			// 这里强制要求显式 namespace:path 完整形式，才能拦下 "not-a-valid-id" 这类配置。
			if (entry.getKey().indexOf(':') < 0 || Identifier.tryParse(entry.getKey()) == null) {
				errors.add("animals." + section + " 实体 ID 必须为 namespace:path 完整形式（如 minecraft:sheep）：" + entry.getKey());
			}
			if (entry.getValue() == null || entry.getValue() <= 0.0) {
				errors.add("animals." + section + " 权重必须为正：" + entry.getKey());
			}
		}
	}

	private static void validateEntitySet(List<String> errors, String name, Set<String> ids) {
		if (ids == null) {
			return;
		}
		for (String id : ids) {
			if (id == null || id.isBlank()) {
				errors.add(name + " 存在空实体 ID");
				continue;
			}
			if (id.indexOf(':') < 0 || Identifier.tryParse(id) == null) {
				errors.add(name + " 实体 ID 必须为 namespace:path 完整形式：" + id);
			}
		}
	}
}
