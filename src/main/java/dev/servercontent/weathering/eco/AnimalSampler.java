package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.WeatheringMod;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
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

/**
 * 动物区块采样：每 sampleIntervalTicks 扫描玩家附近已加载区块，按类型统计
 * 羊/兔/牛/蜂并写入 EcoCell（grazingStress / cowPressure / pollination）。
 * 批量采样，无事件回调；权重与上限全部来自 animals 配置段。
 */
public final class AnimalSampler {
	private final EcoSpec.AnimalsSpec animals;
	private final Map<EntityType<?>, String> typeIds = new HashMap<>();
	private final Set<EntityType<?>> fertilizingTypes = new HashSet<>();

	public AnimalSampler(EcoSpec spec) {
		this.animals = spec.animals;
		if (animals == null) {
			return;
		}
		Set<String> ids = new HashSet<>();
		if (animals.grazing != null)      ids.addAll(animals.grazing.entities.keySet());
		if (animals.fertilizing != null)  ids.addAll(animals.fertilizing.entities.keySet());
		if (animals.pollination != null)  ids.addAll(animals.pollination.entities.keySet());
		for (String id : ids) {
			EntityType<?> type = parseEntityType(id);
			if (type == null) {
				continue;
			}
			typeIds.put(type, id);
			if (animals.fertilizing != null && animals.fertilizing.entities.containsKey(id)) {
				fertilizingTypes.add(type);
			}
		}
	}

	private static EntityType<?> parseEntityType(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier != null && BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
			return BuiltInRegistries.ENTITY_TYPE.getValue(identifier);
		}
		WeatheringMod.LOGGER.warn("未知动物实体 ID，跳过：{}", id);
		return null;
	}

	/** 每轮采样：玩家区块 ± radius 范围内所有已加载区块去重后各处理一次。 */
	public void sample(ServerLevel level) {
		if (animals == null || typeIds.isEmpty()) {
			return;
		}
		int radius = Math.max(0, animals.sampleRadiusChunks);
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
					e -> typeIds.containsKey(e.getType()));
			Map<String, Integer> counts = new HashMap<>();
			found.forEach(e -> counts.merge(typeIds.get(e.getType()), 1, Integer::sum));
			// 即使 counts 为空也应用采样：cowPressure 的唯一衰减通道就是这里对目标的 lerp，
			// 跳过会导致牛群离开后肥力加成永久残留（与 sampleSettlements 行为对齐）。
			// applyToCell 对无变化返回 false，不会产生多余落盘。
			EcoCell cell = EcoChunkStorage.get(chunk);
			if (applyToCell(cell, counts, animals)) {
				EcoChunkStorage.put(chunk, cell);
			}
			emitDung(level, found, animals);
			// 蜂群分蜂：拥挤时在附近树上建新蜂巢（行为层配置门控）
			BeeSwarm.trySwarm(level, found);
		}
	}

	/** 向牛/触发施肥实体发射棕色 dust 粒子（纯表现，不影响肥力）。 */
	private void emitDung(ServerLevel level, List<Entity> found, EcoSpec.AnimalsSpec animals) {
		EcoSpec.FertilizingSpec fertilizing = animals.fertilizing;
		if (fertilizing == null || fertilizing.dungRate <= 0.0 || fertilizingTypes.isEmpty()) {
			return;
		}
		int interval = Math.max(1, animals.sampleIntervalTicks);
		for (Entity e : found) {
			if (!fertilizingTypes.contains(e.getType())) {
				continue;
			}
			int count = AnimalEffects.dungParticlesPerSample(fertilizing.dungRate, interval, 1);
			if (count <= 0) {
				continue;
			}
			// 棕色 dust 颜色 ≈ (0.42, 0.26, 0.13) × 255；dy 为负让粒子下落。
			level.sendParticles(
				new DustParticleOptions(ARGB.color(107, 66, 33), 1.0f),
				e.getX(), e.getY() + 0.8, e.getZ(), count,
				0.3, -0.4, 0.3, 0.5
			);
		}
	}

	/** 纯函数：把实体计数应用到 EcoCell，返回是否有变化（有变化才落盘）。 */
	static boolean applyToCell(EcoCell cell, Map<String, Integer> counts, EcoSpec.AnimalsSpec animals) {
		if (animals.grazing == null || animals.pollination == null || animals.fertilizing == null) {
			return false;
		}
		double grazingStress = Math.min(animals.grazing.maxStress, cell.grazingStress + sumWeighted(counts, animals.grazing.entities));
		double pollination = Math.min(animals.pollination.maxPollination, cell.pollination + sumWeighted(counts, animals.pollination.entities));
		double target = Math.min(animals.fertilizing.maxFertilityBonus, sumWeighted(counts, animals.fertilizing.entities));
		double cowPressure = cell.cowPressure + (target - cell.cowPressure) * 0.3;
		boolean changed = grazingStress != cell.grazingStress
			|| pollination != cell.pollination
			|| Math.abs(cowPressure - cell.cowPressure) > 1e-9;
		if (changed) {
			cell.grazingStress = grazingStress;
			cell.pollination = pollination;
			cell.cowPressure = cowPressure;
		}
		return changed;
	}

	private static double sumWeighted(Map<String, Integer> counts, Map<String, Double> weights) {
		double total = 0.0;
		for (var entry : counts.entrySet()) {
			Double weight = weights.get(entry.getKey());
			if (weight != null) {
				total += weight * entry.getValue();
			}
		}
		return total;
	}
}
