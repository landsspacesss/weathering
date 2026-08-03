package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/** 生长点可达性：密封结构（房子）内不长。快路径=上方无实心非叶天花板；慢路径=有界洪泛 BFS。 */
public final class Reachability {
	private static final int[][] DIRS = { {0,1}, {1,0}, {0,-1}, {-1,0} };
	private static final long SKY_SCAN_LIMIT = 24L;
	private Reachability() { }

	/** 上方是否露天：从 y+1 向上扫到高度图（最多 SKY_SCAN_LIMIT），遇实心非叶方块则封闭；树叶/藤蔓不算墙。 */
	static boolean isSkyOpen(ServerLevel level, int x, int y, int z) {
		// 未加载区块列一律视为封闭（保守），避免跨区块边界读到空气而"泄漏"露天。
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return false;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		long limit = Math.min(top, (long) y + SKY_SCAN_LIMIT);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int yy = y + 1; yy <= limit; yy++) {
			cursor.set(x, yy, z);
			BlockState state = level.getBlockState(cursor);
			if (state.isSolid() && !isCanopy(state)) {
				return false;
			}
		}
		return true;
	}

	private static boolean isCanopy(BlockState state) {
		return state.is(BlockTags.LEAVES) || state.is(Blocks.VINE);
	}

	/** 该格是否可通行：本格与上格均为空气/可替换/树叶。 */
	static boolean isPassable(ServerLevel level, int x, int y, int z) {
		// 未加载区块列一律视为不可通行（保守），避免跨区块边界读到空气而"泄漏"露天。
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return false;
		}
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		cursor.set(x, y, z);
		BlockState at = level.getBlockState(cursor);
		cursor.set(x, y + 1, z);
		BlockState above = level.getBlockState(cursor);
		return walkable(at) && walkable(above);
	}

	private static boolean walkable(BlockState state) {
		return state.isAir() || state.canBeReplaced() || state.is(BlockTags.LEAVES);
	}

	/** 生长点可达性：快路径 isSkyOpen；否则有界洪泛能否到达露天格。 */
	public static boolean isReachable(ServerLevel level, BlockPos spot, int radius) {
		if (isSkyOpen(level, spot.getX(), spot.getY(), spot.getZ())) {
			return true;
		}
		int y = spot.getY();
		return floodReachesSky(
			(x, z) -> isPassable(level, x, y, z),
			(x, z) -> isSkyOpen(level, x, y, z),
			spot.getX(), spot.getZ(), radius
		);
	}

	/** 纯 BFS：在 passable/skyOpen 谓词网格上，从 (startX,startZ) 起能在 radius 内到达 skyOpen 格即 true。 */
	static boolean floodReachesSky(BiPredicate<Integer, Integer> passable, BiPredicate<Integer, Integer> skyOpen,
	                               int startX, int startZ, int radius) {
		Set<Long> visited = new HashSet<>();
		ArrayDeque<Long> queue = new ArrayDeque<>();
		long start = pack(startX, startZ);
		queue.add(start);
		visited.add(start);
		while (!queue.isEmpty()) {
			long cur = queue.poll();
			int x = (int) (cur >> 32);
			int z = (int) (cur & 0xFFFFFFFFL);
			if (skyOpen.test(x, z)) {
				return true;
			}
			for (int[] d : DIRS) {
				int nx = x + d[0], nz = z + d[1];
				if (Math.max(Math.abs(nx - startX), Math.abs(nz - startZ)) > radius) {
					continue;
				}
				if (!passable.test(nx, nz)) {
					continue;
				}
				long np = pack(nx, nz);
				if (visited.add(np)) {
					queue.add(np);
				}
			}
		}
		return false;
	}

	private static long pack(int x, int z) {
		return ((long) x << 32) | (z & 0xFFFFFFFFL);
	}

	/** 密闭亮判定：密闭（洪泛失败）+ 光照 ≥ minLight → 密闭亮空间（温室/洞穴口等可生长）。 */
	public static boolean isEnclosedBright(boolean floodReachable, int light, int minLight) {
		return !floodReachable && light >= minLight;
	}

	/** 列缓存键（按 x,z 块坐标打包）。 */
	public static long key(int x, int z) {
		return pack(x, z);
	}
}
