package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.WeatheringMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 种群自然控制：草原刷狼 + 承载量清理。
 * 纯函数（清理判定/刷狼群系）可单测；实体操作（discard/create/addFreshEntity）只在主线程 tick 上下文调用。
 * 周期由 WeatheringRuntime 按 behavior.population.intervalTicks 调度。
 */
public final class PopulationController {
	private final EcoSpec.PopulationSpec pop;
	private final Set<EntityType<?>> herbivoreTypes = new HashSet<>();
	private final Set<EntityType<?>> predatorTypes = new HashSet<>();
	private final EntityType<?> wolfType;
	private final boolean enabled;

	public PopulationController(EcoSpec spec) {
		this.pop = spec.behavior.population;
		if (pop == null || !pop.enabled) {
			this.wolfType = null;
			this.enabled = false;
			return;
		}
		this.enabled = true;
		this.wolfType = parseType("minecraft:wolf");
		EcoSpec.EcologySpec e = spec.ecology;
		if (e != null) {
			Map<String, Double> predators = e.predators != null ? e.predators.predators : Map.of();
			if (e.density != null) {
				for (String id : e.density.herbivores.keySet()) {
					// 捕食者若同时列入食草名单则排除，避免被食草+捕食者重复清理
					if (isCullCandidate(id, e.density.herbivores, predators)) {
						addIfKnown(herbivoreTypes, id);
					}
				}
			}
			for (String id : predators.keySet()) {
				addIfKnown(predatorTypes, id);
			}
		}
	}

	/** 周期入口：先清食草动物+捕食者超限，再补草原狼（清理独立于刷狼是否可用）。 */
	public void sample(ServerLevel level) {
		if (!enabled) {
			return;
		}
		cull(level);
		if (pop.wolfSpawnEnabled && wolfType != null) {
			wolfSpawn(level);
		}
	}

	/** 承载量清理：食草动物 herdDensity 达阈值则清，捕食者区域内数量超上限则清。 */
	private void cull(ServerLevel level) {
		int radius = Math.max(0, pop.wolfRadiusChunks);
		for (ChunkPos pos : playerArea(level, radius)) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			AABB bounds = chunkBounds(level, pos);
			EcoCell cell = EcoChunkStorage.get(chunk);
			if (shouldCullHerbivores(cell.herdDensity, pop.herbivoreDensityThreshold)
					&& !herbivoreTypes.isEmpty()) {
				discard(level, bounds, herbivoreTypes, pop.herbivoreMaxPerPass);
			}
			int predatorCount = count(level, bounds, predatorTypes);
			if (shouldCullPredators(predatorCount, pop.predatorMaxPerArea)) {
				discard(level, bounds, predatorTypes, pop.predatorMaxPerPass);
			}
		}
	}

	/** 草原刷狼：目标群系、区块狼数低于目标且随机命中时，在实心顶面生成一只狼。 */
	private void wolfSpawn(ServerLevel level) {
		int radius = Math.max(0, pop.wolfRadiusChunks);
		for (ChunkPos pos : playerArea(level, radius)) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			AABB bounds = chunkBounds(level, pos);
			BlockPos center = new BlockPos(pos.getMiddleBlockX(), 0, pos.getMiddleBlockZ());
			String biomeId = level.getBiome(center)
					.unwrapKey().map(k -> k.identifier().toString()).orElse(null);
			if (biomeId == null || !isWolfBiome(biomeId, pop.wolfBiomes)) {
				continue;
			}
			if (count(level, bounds, Set.of(wolfType)) >= pop.wolfTargetPerArea) {
				continue;
			}
			if (level.getRandom().nextFloat() >= pop.wolfChancePerSample) {
				continue;
			}
			BlockPos spawn = findSpawnPos(level, center.getX(), center.getZ());
			if (spawn == null) {
				continue;
			}
			Entity wolf = wolfType.create(level, EntitySpawnReason.NATURAL);
			if (wolf == null) {
				continue;
			}
			// 26.2: Entity 无 moveTo，改用 setPos + 角度 setter。
			wolf.setPos(spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 0.5); // +1 站到方块顶面
			wolf.setYRot(level.getRandom().nextFloat() * 360.0f);
			wolf.setXRot(0.0f);
			level.addFreshEntity(wolf);
		}
	}

	/** 玩家 ±radius 区块（跨玩家去重）。 */
	private static Set<ChunkPos> playerArea(ServerLevel level, int radius) {
		Set<ChunkPos> positions = new HashSet<>();
		for (var player : level.players()) {
			ChunkPos center = player.chunkPosition();
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					positions.add(new ChunkPos(center.x() + dx, center.z() + dz));
				}
			}
		}
		return positions;
	}

	private static AABB chunkBounds(ServerLevel level, ChunkPos pos) {
		return new AABB(
			pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
			pos.getMaxBlockX() + 1.0, level.getMaxY() + 1.0, pos.getMaxBlockZ() + 1.0
		);
	}

	private static int count(ServerLevel level, AABB bounds, Set<EntityType<?>> types) {
		return level.getEntities(EntityTypeTest.forClass(Entity.class), bounds,
				e -> types.contains(e.getType())).size();
	}

	/** 从区域内指定类型实体中最多丢弃 max 只。 */
	private static void discard(ServerLevel level, AABB bounds, Set<EntityType<?>> types, int max) {
		List<Entity> found = level.getEntities(EntityTypeTest.forClass(Entity.class), bounds,
				e -> types.contains(e.getType()));
		int removed = 0;
		for (Entity e : found) {
			if (removed >= max) {
				break;
			}
			e.discard();
			removed++;
		}
	}

	/** 从表面高度向下找非流体、上方空气的实心顶面作为生成位。 */
	private static BlockPos findSpawnPos(ServerLevel level, int x, int z) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockPos pos = new BlockPos(x, y, z);
		while (pos.getY() > level.getMinY()) {
			var state = level.getBlockState(pos);
			var above = level.getBlockState(pos.above());
			if (!state.isAir() && !state.liquid() && above.isAir()) {
				return pos;
			}
			pos = pos.below();
		}
		return null;
	}

	private static void addIfKnown(Set<EntityType<?>> target, String id) {
		EntityType<?> type = parseType(id);
		if (type != null) {
			target.add(type);
		}
	}

	private static EntityType<?> parseType(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
			return BuiltInRegistries.ENTITY_TYPE.getValue(identifier);
		}
		WeatheringMod.LOGGER.warn("未知实体 ID，跳过：{}", id);
		return null;
	}

	/** 食草动物清理：herdDensity 达阈值则清理。 */
	public static boolean shouldCullHerbivores(double herdDensity, double threshold) {
		return herdDensity >= threshold;
	}

	/** 捕食者清理：区域内数量超上限则清理。 */
	public static boolean shouldCullPredators(int count, int maxPerArea) {
		return count > maxPerArea;
	}

	/** 该群系是否为刷狼目标群系。 */
	public static boolean isWolfBiome(String biomeId, Collection<String> targets) {
		return targets.contains(biomeId);
	}

	/** 该实体 id 是否为清理候选（在食草名单内且不在捕食者名单）。 */
	public static boolean isCullCandidate(String id, Map<String, Double> herbivores, Map<String, Double> predators) {
		return herbivores.containsKey(id) && !predators.containsKey(id);
	}
}
