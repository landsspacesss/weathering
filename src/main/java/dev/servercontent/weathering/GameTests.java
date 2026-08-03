package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoConfig;
import dev.servercontent.weathering.eco.EcoSpec;
import dev.servercontent.weathering.eco.EcosystemEngine;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Fabric GameTest 基础用例（经 /gametest 在测试世界运行，非 JUnit）。
 *
 * <p>本类放在 src/main 而非 src/test：fabric-gametest 入口类必须位于 dev 服务器
 * 的运行时类路径上（Loom 的 runServer 不包含 test 输出，否则启动时 EntrypointException）。
 * 生产环境（非 dev）下 Fabric 的 gametest 初始化器会提前返回，因此随 jar 分发无副作用。
 */
public class GameTests {
	private static final String EMPTY_STRUCTURE = "fabric-gametest-api-v1:empty";

	@GameTest(structure = EMPTY_STRUCTURE, maxTicks = 100)
	public void playerPlacedBlockIsNotReplaced(GameTestHelper helper) {
		BlockPos diamond = new BlockPos(2, 1, 2);
		helper.setBlock(diamond, Blocks.DIAMOND_BLOCK);

		// 调度器在测试环境不会运行（scheduler 需要玩家区块、catch-up 需要 6000 tick 间隔），
		// 因此直接对测试区块执行一次 engine pass：v1 只做添加型变化，天然不会替换方块。
		ServerLevel level = helper.getLevel();
		LevelChunk chunk = level.getChunkAt(helper.absolutePos(diamond));
		EcoSpec spec = EcoConfig.load(FabricLoader.getInstance().getConfigDir()
			.resolve("weathering").resolve("ecosystem.json"));
		EcosystemEngine engine = new EcosystemEngine(spec);
		EcoCell cell = EcoChunkStorage.get(chunk);
		long now = level.getGameTime() + 20L;
		cell.lastPassTick = now - 20L; // 强制 dt > 0，确保 engine 实际执行一次 pass
		engine.processChunk(level, chunk, cell,
			new EcosystemEngine.Budget(spec.performance.maxBlocksPerTick, new int[1]),
			now);
		EcoChunkStorage.put(chunk, cell);

		helper.succeedWhenBlockPresent(Blocks.DIAMOND_BLOCK, diamond);
	}

	@GameTest(structure = EMPTY_STRUCTURE, maxTicks = 100)
	public void timeDiffIsNeverNegative(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Holder<WorldClock> clock = level.registryAccess()
			.lookupOrThrow(Registries.WORLD_CLOCK)
			.getOrThrow(WorldClocks.OVERWORLD);
		helper.startSequence()
			.thenExecute(() -> level.clockManager().setTotalTicks(clock, 0L))
			.thenExecuteAfter(20, () -> {
				if (level.clockManager().getTotalTicks(clock) < 0) {
					helper.fail("世界时钟出现负值");
				}
			})
			.thenSucceed();
	}
}
