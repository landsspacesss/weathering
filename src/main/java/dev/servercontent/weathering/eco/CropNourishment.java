package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public final class CropNourishment {
	private CropNourishment() {
	}

	/** 作物滋养：将滋养值（保护热/聚落热与肥力的加权平均）低于阈值时跳过；
	 *  否则在区块地表带内随机采样，命中非成熟作物时推进 1 龄。
	 *  开放农田按群系 crop 倍率概率推进（沙漠/雪原几乎不涨）；密闭空间内（温室）不受群系气候限制。
	 *  种子混入 now，使每次 pass 采样位置随 tick 变化，避免固定方块被反复滋养。 */
	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget, long now,
	                        EcoSpec.Archetype archetype) {
		if (spec.crops == null || !spec.crops.enabled || budget.spent()) {
			return 0;
		}
		// 滋养值：保护热/聚落热反映照料与人类活动，肥力反映土壤条件，各占一半，夹紧到 [0,1]。
		double nourish = Math.clamp(
			0.5 * (cell.protectionHeat + cell.settlementHeat) + 0.5 * cell.fertility,
			0.0, 1.0
		);
		if (nourish < spec.crops.minNourish) {
			return 0;
		}
		// 群系气候：开放农田的生长倍率（密闭空间/温室内不受影响）。沙漠/雪原 crop≈0 → 几乎不涨。
		double cropScale = archetype.scale.getOrDefault("crop", 1.0);
		Set<Block> crops = new HashSet<>();
		for (String id : spec.crops.blocks) {
			Block block = BuiltInRegistries.BLOCK.getValue(Identifier.tryParse(id));
			if (block != null && block != Blocks.AIR) {
				crops.add(block);
			}
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ now ^ 0x85EBCA6BL);
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int done = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		java.util.Map<Long, Boolean> reachCache = new java.util.HashMap<>();
		for (int attempt = 0; attempt < 32 && done < spec.crops.maxPerPass && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			// 地表带采样：作物长在表面附近，只在地表上下 ±2 格范围内随机，避免整列高度采样命中率过低。
			int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			int y = surfaceY + rng.nextInt(4) - 2;
			cursor.set(x, y, z);
			BlockState state = level.getBlockState(cursor);
			if (!crops.contains(state.getBlock()) || !(state.getBlock() instanceof CropBlock crop)) {
				continue;
			}
			if (crop.isMaxAge(state)) {
				continue;
			}
			// 密闭空间内（温室）不受群系气候限制，照常滋养；开放农田按群系 crop 倍率概率推进。
			double factor = sealedCrop(level, cursor, spec, reachCache) ? 1.0 : cropScale;
			if (factor <= 0.0 || (factor < 1.0 && rng.nextDouble() >= factor)) {
				continue;
			}
			int nextAge = crop.getAge(state) + 1;
			level.setBlock(cursor, crop.getStateForAge(nextAge), Block.UPDATE_CLIENTS);
			budget.add(1);
			done++;
		}
		return done;
	}

	/** 作物是否在密闭空间内（温室）：洪泛到不了露天 → 密闭。同列结果 pass 内缓存。 */
	private static boolean sealedCrop(ServerLevel level, BlockPos pos, EcoSpec spec,
	                                  java.util.Map<Long, Boolean> reachCache) {
		if (spec.reachability == null || !spec.reachability.enabled) {
			return false;
		}
		long key = Reachability.key(pos.getX(), pos.getZ());
		Boolean cached = reachCache.get(key);
		if (cached != null) {
			return cached;
		}
		boolean reachable = Reachability.isReachable(level, pos, spec.reachability.floodRadius);
		reachCache.put(key, reachable);
		return !reachable;
	}
}
