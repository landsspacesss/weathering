package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Random;

/**
 * 仙人掌生命周期：严格控量繁殖/腐化 + 随机开花。仅 cactus-native 群系原型生效。
 *
 * <p>26.2 API 适配：cactus_flower 是独立方块（CactusFlowerBlock），不是 CactusBlock 的状态属性；
 * 因此开花一律在仙人掌顶部放置 cactus_flower，不计 FLOWER 属性分支。</p>
 */
public final class CactusLifecycle {
	private CactusLifecycle() { }

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                        EcosystemEngine.Budget budget, EcoSpec.Archetype archetype, Random rng) {
		EcoSpec.CactusSpec cactus = spec.cactus;
		if (cactus == null || !cactus.enabled || budget.spent()) {
			return 0;
		}
		if (!archetype.nativePlants.contains("cactus")) {
			return 0;
		}
		int count = countCacti(level, chunk);
		int changes = 0;
		int excess = removalsOverCap(count, cactus.maxPerChunk);
		if (excess > 0) {
			changes += removeExcess(level, chunk, excess, budget, rng);
		} else if (shouldGrow(count, cactus.maxPerChunk)
				&& cactus.growthChance > 0 && rng.nextDouble() < cactus.growthChance) {
			changes += growOne(level, chunk, budget, rng);
		}
		if (cactus.flowerChance > 0 && rng.nextDouble() < cactus.flowerChance
				&& countFlowers(level, chunk) < cactus.maxFlowersPerChunk) {
			changes += bloomOne(level, chunk, budget, rng);
		}
		return changes;
	}

	/** 超出每区块上限的数量（纯函数）。 */
	static int removalsOverCap(int count, int maxPerChunk) {
		return Math.max(0, count - maxPerChunk);
	}

	/** 未达到上限时允许生长（纯函数）。 */
	static boolean shouldGrow(int count, int maxPerChunk) {
		return count < maxPerChunk;
	}

	private static int countCacti(ServerLevel level, LevelChunk chunk) {
		return countInSurfaceBand(level, chunk, Blocks.CACTUS);
	}

	private static int countFlowers(ServerLevel level, LevelChunk chunk) {
		return countInSurfaceBand(level, chunk, Blocks.CACTUS_FLOWER);
	}

	private static int countInSurfaceBand(ServerLevel level, LevelChunk chunk, Block target) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top + 1; y >= top - 8 && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					if (level.getBlockState(cursor).is(target)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 生长一株：随机列找沙地支撑位，若上方安全则放 cactus。 */
	private static int growOne(ServerLevel level, LevelChunk chunk, EcosystemEngine.Budget budget, Random rng) {
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		BlockPos spot = EcosystemEngine.findGrowthSpot(level, minX + rng.nextInt(16), minZ + rng.nextInt(16),
			state -> state.is(BlockTags.SAND));
		if (spot == null) {
			return 0;
		}
		BlockState cactus = Blocks.CACTUS.defaultBlockState();
		if (cactus.canSurvive(level, spot)) {
			level.setBlock(spot, cactus, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}

	/** 腐化：超出上限时逐株移除（先找顶部块，最多 excess 株）。 */
	private static int removeExcess(ServerLevel level, LevelChunk chunk, int excess,
	                                EcosystemEngine.Budget budget, Random rng) {
		int removed = 0;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int i = 0; i < excess && !budget.spent(); i++) {
			BlockPos victim = findCactusTop(level, chunk, minX, minZ, rng);
			if (victim == null) {
				break;
			}
			level.setBlock(victim, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			budget.add(1);
			removed++;
		}
		return removed;
	}

	/** 随机找一株仙人掌的顶部块（其上方非 cactus）。 */
	private static BlockPos findCactusTop(ServerLevel level, LevelChunk chunk, int minX, int minZ, Random rng) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < 32; attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top + 2; y >= top - 8 && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				if (!level.getBlockState(cursor).is(Blocks.CACTUS)) {
					continue;
				}
				if (!level.getBlockState(cursor.above()).is(Blocks.CACTUS)) {
					return cursor.immutable();
				}
			}
		}
		return null;
	}

	/** 开花：随机找一株仙人掌顶部，在顶部上方放 cactus_flower（26.2 中它是独立方块）。 */
	private static int bloomOne(ServerLevel level, LevelChunk chunk, EcosystemEngine.Budget budget, Random rng) {
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		BlockPos top = findCactusTop(level, chunk, minX, minZ, rng);
		if (top == null) {
			return 0;
		}
		BlockPos flowerSpot = top.above();
		BlockState flower = Blocks.CACTUS_FLOWER.defaultBlockState();
		if (flower.canSurvive(level, flowerSpot) && level.getBlockState(flowerSpot).isAir()) {
			level.setBlock(flowerSpot, flower, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}
}
