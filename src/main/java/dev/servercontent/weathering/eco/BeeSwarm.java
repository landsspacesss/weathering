package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.animal.BehaviorContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 蜂群分蜂：蜂群（飞蜂 + 巢内蜜蜂）≥ minBees 时，按 chancePerSample 概率在附近树上挂一个新蜂巢，
 * 并把部分飞蜂真正存进新巢（addOccupant）。新巢靠原版蜂巢机制继续繁衍，种群受 maxNests 限制。
 */
public final class BeeSwarm {
	private static final TagKey<Block> LOGS_TAG = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("minecraft", "logs"));
	private static final TagKey<Block> LEAVES_TAG = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("minecraft", "leaves"));
	private static Set<Block> logBlocks;
	private static Set<Block> leafBlocks;
	private static boolean logsResolved;

	private BeeSwarm() {
	}

	public static void trySwarm(ServerLevel level, List<Entity> found) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
		if (b == null || !b.enabled || b.beeSwarm == null || !b.beeSwarm.enabled) {
			return;
		}
		EcoSpec.BeeSwarmSpec s = b.beeSwarm;
		BlockPos anchor = null;
		for (Entity e : found) {
			if (e.getType() == EntityTypes.BEE) {
				anchor = e.blockPosition();
				break;
			}
		}
		if (anchor == null) {
			// 无飞蜂（蜂群可能在巢里休眠）：以附近玩家位置作锚点，数巢内蜜蜂触发
			var players = level.players();
			if (players.isEmpty()) {
				return;
			}
			anchor = players.get(0).blockPosition();
		}
		if (level.getRandom().nextFloat() >= s.chancePerSample) {
			return;
		}
		ColonyScan scan = scanColony(level, anchor, s.radius);
		if (scan.flyingBees() + scan.nestOccupants() < s.minBees) {
			return;
		}
		if (scan.nestCount() >= s.maxNests) {
			return;
		}
		NestSpot spot = findSpot(level, anchor, s.radius, s.maxNests);
		if (spot == null) {
			return;
		}
		level.setBlock(spot.pos(), Blocks.BEE_NEST.defaultBlockState()
			.setValue(BeehiveBlock.FACING, spot.facing())
			.setValue(BeehiveBlock.HONEY_LEVEL, 0), Block.UPDATE_CLIENTS);
		// 从拥挤的旧巢驱赶蜜蜂指向新巢：它们自己飞过去进巢（看得见的自然分蜂）
		if (scan.sourceHive() instanceof BeehiveEvictable evictable) {
			evictable.weathering$evictBees(level, spot.pos(), s.migrateCount);
		}
	}

	/** 数蜂群：半径内飞蜂 + 附近蜂巢的巢内蜜蜂，同时统计蜂巢数并记下最挤的巢（驱赶来源）。 */
	private static ColonyScan scanColony(ServerLevel level, BlockPos anchor, int radius) {
		AABB box = new AABB(
			anchor.getX() - radius, anchor.getY() - 12, anchor.getZ() - radius,
			anchor.getX() + radius + 1, anchor.getY() + 13, anchor.getZ() + radius + 1
		);
		List<Bee> bees = level.getEntities(EntityTypeTest.forClass(Bee.class), box, e -> true);
		int nestCount = 0;
		int occupants = 0;
		BeehiveBlockEntity sourceHive = null;
		int sourceCount = 0;
		int minY = anchor.getY() - 12;
		int maxY = anchor.getY() + 13;
		// 遍历半径内各 chunk 的方块实体（蜂巢/巢都是 BeehiveBlockEntity），避免全立方 getBlockState
		int minCX = (anchor.getX() - radius) >> 4;
		int maxCX = (anchor.getX() + radius) >> 4;
		int minCZ = (anchor.getZ() - radius) >> 4;
		int maxCZ = (anchor.getZ() + radius) >> 4;
		for (int cx = minCX; cx <= maxCX; cx++) {
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (var entry : chunk.getBlockEntities().entrySet()) {
					BlockPos pos = entry.getKey();
					int dx = pos.getX() - anchor.getX();
					int dz = pos.getZ() - anchor.getZ();
					if (pos.getY() < minY || pos.getY() > maxY
						|| dx < -radius || dx > radius || dz < -radius || dz > radius) {
						continue;
					}
					if (entry.getValue() instanceof BeehiveBlockEntity hive) {
						nestCount++;
						occupants += hive.getOccupantCount();
						if (hive.getOccupantCount() > sourceCount) {
							sourceCount = hive.getOccupantCount();
							sourceHive = hive;
						}
					}
				}
			}
		}
		return new ColonyScan(bees, nestCount, occupants, sourceHive);
	}

	/** 找挂巢点：范围内已有蜂巢 ≥ maxNests 返回 null；否则找原木-树叶交叉处的悬空挂点。 */
	private static NestSpot findSpot(ServerLevel level, BlockPos anchor, int radius, int maxNests) {
		Set<Block> logs = logsTag();
		if (logs.isEmpty()) {
			return null;
		}
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int nestCount = 0;
		for (int dy = -4; dy <= 10; dy++) {
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					cursor.set(anchor.getX() + dx, anchor.getY() + dy, anchor.getZ() + dz);
					BlockState state = level.getBlockState(cursor);
					Block block = state.getBlock();
					if (block == Blocks.BEE_NEST || block == Blocks.BEEHIVE) {
						if (++nestCount >= maxNests) {
							return null;
						}
						continue;
					}
					if (!logs.contains(block)) {
						continue;
					}
					// 优先原木正下方（像天然蜂巢挂在枝下）
					BlockPos below = cursor.below();
					if (isHangingSpot(level, below)) {
						return new NestSpot(below.immutable(), Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()));
					}
					// 其次侧边
					for (Direction dir : Direction.Plane.HORIZONTAL) {
						BlockPos side = cursor.relative(dir);
						if (isHangingSpot(level, side)) {
							return new NestSpot(side.immutable(), dir.getOpposite());
						}
					}
				}
			}
		}
		return null;
	}

	/**
	 * 挂点要求：落点空气、下方再空一格（悬空不落地），且 2 格内有树叶（原木-树叶交叉面）。
	 * 若 leaves 标签为空则跳过树叶检查（退化为纯悬空）。
	 */
	private static boolean isHangingSpot(ServerLevel level, BlockPos pos) {
		if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).isAir()) {
			return false;
		}
		Set<Block> leaves = leafBlocks;
		if (leaves == null || leaves.isEmpty()) {
			return true;
		}
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dy = -2; dy <= 2; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					cursor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
					if (leaves.contains(level.getBlockState(cursor).getBlock())) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** 懒解析 #logs 与 #leaves 到块集合（注册表在游戏运行后已就绪，缓存一次即可）。 */
	private static Set<Block> logsTag() {
		if (!logsResolved) {
			logsResolved = true;
			Set<Block> logs = new HashSet<>();
			for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(LOGS_TAG)) {
				logs.add(holder.value());
			}
			logBlocks = logs;
			Set<Block> leaves = new HashSet<>();
			for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(LEAVES_TAG)) {
				leaves.add(holder.value());
			}
			leafBlocks = leaves;
		}
		return logBlocks;
	}

	private record ColonyScan(List<Bee> bees, int nestCount, int nestOccupants, BeehiveBlockEntity sourceHive) {
		int flyingBees() {
			return bees.size();
		}
	}

	private record NestSpot(BlockPos pos, Direction facing) {
	}
}
