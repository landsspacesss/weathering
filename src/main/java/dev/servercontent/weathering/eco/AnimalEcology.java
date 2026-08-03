package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.WeatheringMod;
import dev.servercontent.weathering.eco.AnimalEcologyEffects.PeriodKind;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 动物生态被动层采样器：低频扫玩家 ±radius 区块，按类型统计捕食/密度/生态位信号写入 EcoCell。 */
public final class AnimalEcology {
	private final EcoSpec.EcologySpec ecology;
	private final Set<EntityType<?>> predatorTypes = new HashSet<>();
	private final Set<EntityType<?>> preyTypes = new HashSet<>();
	private final Map<EntityType<?>, String> herbivoreIds = new HashMap<>();
	private final Map<EntityType<?>, String> trampleIds = new HashMap<>();
	private final Map<EntityType<?>, String> rootIds = new HashMap<>();
	/** 是否配置了任意关注实体类型；空配置（无 predator/prey/herbivore/trampling/rooting）时不采样。 */
	private boolean hasAnyTypes;

	public AnimalEcology(EcoSpec spec) {
		this.ecology = spec.ecology;
		if (ecology == null) {
			return;
		}
		Set<String> ids = new HashSet<>();
		if (ecology.predators != null) {
			ids.addAll(ecology.predators.predators.keySet());
			ids.addAll(ecology.predators.prey.keySet());
		}
		if (ecology.density != null) ids.addAll(ecology.density.herbivores.keySet());
		if (ecology.niche != null) {
			ids.addAll(ecology.niche.trampling.keySet());
			ids.addAll(ecology.niche.rooting.keySet());
		}
		for (String id : ids) {
			EntityType<?> type = parseEntityType(id);
			if (type == null) {
				continue;
			}
			if (ecology.predators != null && ecology.predators.predators.containsKey(id)) predatorTypes.add(type);
			if (ecology.predators != null && ecology.predators.prey.containsKey(id)) preyTypes.add(type);
			if (ecology.density != null && ecology.density.herbivores.containsKey(id)) herbivoreIds.put(type, id);
			if (ecology.niche != null && ecology.niche.trampling.containsKey(id)) trampleIds.put(type, id);
			if (ecology.niche != null && ecology.niche.rooting.containsKey(id)) rootIds.put(type, id);
		}
		hasAnyTypes = !predatorTypes.isEmpty() || !preyTypes.isEmpty() || !herbivoreIds.isEmpty()
			|| !trampleIds.isEmpty() || !rootIds.isEmpty();
	}

	private static EntityType<?> parseEntityType(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
			return BuiltInRegistries.ENTITY_TYPE.getValue(identifier);
		}
		WeatheringMod.LOGGER.warn("未知实体 ID，跳过：{}", id);
		return null;
	}

	public void sample(ServerLevel level) {
		if (ecology == null || !hasAnyTypes) {
			return;
		}
		int radius = Math.max(0, ecology.sampleRadiusChunks);
		Set<ChunkPos> positions = new HashSet<>();
		for (var player : level.players()) {
			ChunkPos center = player.chunkPosition();
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					positions.add(new ChunkPos(center.x() + dx, center.z() + dz));
				}
			}
		}
		for (ChunkPos pos : positions) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			AABB bounds = new AABB(
				pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
				pos.getMaxBlockX() + 1.0, level.getMaxY() + 1.0, pos.getMaxBlockZ() + 1.0
			);
			List<Entity> found = level.getEntities(EntityTypeTest.forClass(Entity.class), bounds,
				e -> predatorTypes.contains(e.getType()) || preyTypes.contains(e.getType())
					|| herbivoreIds.containsKey(e.getType()) || trampleIds.containsKey(e.getType())
					|| rootIds.containsKey(e.getType()));
			Map<String, Integer> counts = new HashMap<>();
			for (Entity e : found) {
				String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
				counts.merge(id, 1, Integer::sum);
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			if (applyToCell(cell, counts, ecology, level.getOverworldClockTime())) {
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	/** 纯函数：把实体计数按昼夜权重应用到 EcoCell。 */
	static boolean applyToCell(EcoCell cell, Map<String, Integer> counts, EcoSpec.EcologySpec ecology, long dayTime) {
		if (ecology.predators == null || ecology.density == null || ecology.niche == null) {
			return false;
		}
		double predatorWeight = weighted(counts, ecology.predators.predators, ecology, dayTime);
		double preyWeight = weighted(counts, ecology.predators.prey, ecology, dayTime);
		double predatorTarget = predatorWeight > 0 && preyWeight > 0
			? Math.min(ecology.predators.maxPressure, predatorWeight) : 0.0;
		double herbCount = weighted(counts, ecology.density.herbivores, ecology, dayTime);
		double densityTarget = Math.clamp(
			(herbCount - ecology.density.carryingCapacity) / ecology.density.carryingCapacity,
			0.0, ecology.density.maxDensity);
		double trampleTarget = Math.min(ecology.niche.maxTrampling, weighted(counts, ecology.niche.trampling, ecology, dayTime));
		double rootTarget = Math.min(ecology.niche.maxRooting, weighted(counts, ecology.niche.rooting, ecology, dayTime));
		double np = AnimalEcologyEffects.lerpToward(cell.predatorPressure, predatorTarget, 0.3);
		double nd = AnimalEcologyEffects.lerpToward(cell.herdDensity, densityTarget, 0.3);
		double nt = AnimalEcologyEffects.lerpToward(cell.trampling, trampleTarget, 0.3);
		double nr = AnimalEcologyEffects.lerpToward(cell.rooting, rootTarget, 0.3);
		boolean changed = Math.abs(np - cell.predatorPressure) > 1e-9
			|| Math.abs(nd - cell.herdDensity) > 1e-9
			|| Math.abs(nt - cell.trampling) > 1e-9
			|| Math.abs(nr - cell.rooting) > 1e-9;
		if (changed) {
			cell.predatorPressure = np;
			cell.herdDensity = nd;
			cell.trampling = nt;
			cell.rooting = nr;
		}
		return changed;
	}

	/** 按物种昼夜活跃权重缩放计数贡献。 */
	private static double weighted(Map<String, Integer> counts, Map<String, Double> weights,
	                               EcoSpec.EcologySpec ecology, long dayTime) {
		double total = 0.0;
		for (var entry : weights.entrySet()) {
			Integer count = counts.get(entry.getKey());
			if (count == null) {
				continue;
			}
			total += entry.getValue() * count * circadianFor(entry.getKey(), ecology, dayTime);
		}
		return total;
	}

	/** 该物种当前时刻的昼夜权重。 */
	private static double circadianFor(String id, EcoSpec.EcologySpec ecology, long dayTime) {
		EcoSpec.CircadianSpec c = ecology.circadian;
		if (c == null || !c.enabled) {
			return 1.0;
		}
		PeriodKind kind = c.nocturnal.contains(id) ? PeriodKind.NOCTURNAL
			: c.crepuscular.contains(id) ? PeriodKind.CREPUSCULAR
			: c.diurnal.contains(id) ? PeriodKind.DIURNAL : PeriodKind.ALWAYS;
		return AnimalEcologyEffects.circadianFactor(dayTime, kind);
	}
}
