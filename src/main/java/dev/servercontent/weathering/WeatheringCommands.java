package dev.servercontent.weathering;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.servercontent.weathering.animal.AnimalQuery;
import dev.servercontent.weathering.eco.EcoBiomes;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoSpec;
import dev.servercontent.weathering.eco.Reachability;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class WeatheringCommands {
	private WeatheringCommands() {
	}

	public static void initialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("weathering")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(context -> status(context.getSource()))
				.then(Commands.literal("status")
					.executes(context -> status(context.getSource()))
					.then(Commands.argument("position", BlockPosArgument.blockPos())
						.executes(context -> inspect(
							context.getSource(),
							BlockPosArgument.getLoadedBlockPos(context, "position")
						))))
				.then(Commands.literal("reload").executes(context -> reload(context.getSource())))
				.then(Commands.literal("stats").executes(context -> stats(context.getSource())))
				.then(
					Commands.literal("rate")
						.then(
							Commands.argument("multiplier", DoubleArgumentType.doubleArg(0.0, 10.0))
								.executes(context -> setRate(
									context.getSource(),
									DoubleArgumentType.getDouble(context, "multiplier")
								))
						)
				)
				.then(
					Commands.literal("scheduler")
						.then(Commands.argument("enabled", BoolArgumentType.bool())
							.executes(context -> setScheduler(
								context.getSource(),
								BoolArgumentType.getBool(context, "enabled")
							)))
				)
				.then(
					Commands.literal("force")
						.then(
							Commands.argument("position", BlockPosArgument.blockPos())
								.then(
									Commands.argument("state", StringArgumentType.word())
										.executes(context -> force(
											context.getSource(),
											BlockPosArgument.getLoadedBlockPos(context, "position"),
											StringArgumentType.getString(context, "state")
										))
								)
						)
				)
				.then(Commands.literal("genes")
					.executes(context -> genes(context.getSource())))
		);
	}

	private static WeatheringRuntime runtime(CommandSourceStack source) {
		WeatheringRuntime runtime = WeatheringMod.runtime(source.getServer());
		if (runtime == null) {
			source.sendFailure(Component.literal("风化生态系统尚未启动"));
		}
		return runtime;
	}

	private static int status(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		source.sendSuccess(() -> Component.literal(String.format(
			Locale.ROOT,
			"风化：全局速度 %.2f；调度器 %s；补算队列 %d",
			runtime.state().settings.globalRate,
			runtime.state().settings.schedulerEnabled ? "开启" : "关闭",
			runtime.scheduler().queueSize()
		)), false);
		return 1;
	}

	private static int reload(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		if (runtime.reloadConfig()) {
			source.sendSuccess(() -> Component.literal("生态配置已重新加载"), true);
		} else {
			source.sendFailure(Component.literal("生态配置校验失败，保留旧配置"));
		}
		return 1;
	}

	private static int stats(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		source.sendSuccess(() -> Component.literal(
			"补算队列长度：" + runtime.scheduler().queueSize()
		), false);
		return 1;
	}

	private static int inspect(CommandSourceStack source, BlockPos pos) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		ServerLevel level = source.getLevel();
		if (level.dimension() != Level.OVERWORLD) {
			source.sendFailure(Component.literal("风化 v1 只模拟主世界"));
			return 0;
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			source.sendFailure(Component.literal("区块未加载"));
			return 0;
		}
		EcoCell cell = EcoChunkStorage.get(chunk);
		source.sendSuccess(() -> Component.literal(String.format(
			Locale.ROOT,
			"位置 %d %d %d：状态 %s，迁移进度 %.2f，湿度能量 %.1f，阳光能量 %.1f，干旱 %.2f，苔藓覆盖 %.2f，水生覆盖 %.2f，保护热 %.2f，聚落热 %.2f，肥力 %.2f，啃食 %.2f，授粉 %.2f，牛肥 %.2f，捕食 %.2f，密度 %.2f，践踏 %.2f，拱土 %.2f，牧场 %.2f",
			pos.getX(), pos.getY(), pos.getZ(),
			cell.state,
			cell.transitionProgress,
			cell.humidityEnergy,
			cell.sunEnergy,
			cell.moistureStress,
			cell.mossCoverage,
			cell.aquaticCoverage,
			cell.protectionHeat,
			cell.settlementHeat,
			cell.fertility,
			cell.grazingStress,
			cell.pollination,
			cell.cowPressure,
			cell.predatorPressure,
			cell.herdDensity,
			cell.trampling,
			cell.rooting,
			cell.pastureHealth
		)), false);
		source.sendSuccess(() -> {
			int sky = level.getBrightness(LightLayer.SKY, pos);
			int block = level.getBrightness(LightLayer.BLOCK, pos);
			EcoSpec.EnclosedSpaceSpec es = runtime.spec().enclosedSpace;
			EcoSpec.ReachabilitySpec r = runtime.spec().reachability;
			int radius = r != null ? r.floodRadius : 10;
			int minLight = es != null ? es.minLight : 0;
			boolean reachable = Reachability.isReachable(level, pos, radius);
			boolean enclosedBright = es != null && es.enabled
				&& Reachability.isEnclosedBright(reachable, Math.max(sky, block), minLight);
			Holder<Biome> holder = level.getBiome(pos);
			Biome biome = holder.value();
			String biomeId = holder.unwrapKey().map(k -> k.identifier().toString()).orElse("unknown");
			Set<String> tags = new HashSet<>();
			holder.tags().forEach(t -> tags.add(t.location().toString()));
			MicroClimate mc = MicroClimate.sample(level, pos, runtime.spec().climate);
			EcoSpec.Archetype archetype = EcoBiomes.resolve(
				runtime.spec(), biomeId, tags, biome.getBaseTemperature(), mc.longTermHumidity());
			return Component.literal(String.format(Locale.ROOT,
				"调试：群系 %s（原型 %s），天空光 %d，方块光 %d，密闭 %s，密闭亮 %s（minLight %d%s）",
				biomeId, archetype != null ? archetype.id : "null",
				sky, block, reachable ? "否" : "是", enclosedBright ? "是" : "否",
				minLight, es != null && es.enabled ? "" : "，enclosedSpace 关闭"));
		}, false);
		return 1;
	}

	private static int force(CommandSourceStack source, BlockPos pos, String state) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		ServerLevel level = source.getLevel();
		if (level.dimension() != Level.OVERWORLD) {
			source.sendFailure(Component.literal("风化 v1 只模拟主世界"));
			return 0;
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			source.sendFailure(Component.literal("区块未加载"));
			return 0;
		}
		boolean known = runtime.spec().states.stream().anyMatch(s -> s.id.equals(state));
		if (!known) {
			source.sendFailure(Component.literal("未知状态：" + state));
			return 0;
		}
		EcoCell cell = EcoChunkStorage.get(chunk);
		cell.state = state;
		cell.transitionProgress = 0.0;
		cell.since = level.getGameTime();
		EcoChunkStorage.put(chunk, cell);
		source.sendSuccess(() -> Component.literal("已将区块设置为 " + state), true);
		return 1;
	}

	private static int setRate(CommandSourceStack source, double multiplier) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		runtime.setGlobalRate(multiplier);
		source.sendSuccess(() -> Component.literal("全局速度倍率已设为 " + multiplier), true);
		return 1;
	}

	private static int setScheduler(CommandSourceStack source, boolean enabled) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		runtime.state().settings.schedulerEnabled = enabled;
		runtime.state().changed();
		runtime.saveNow();
		source.sendSuccess(() -> Component.literal("主动区块轮询已" + (enabled ? "开启" : "关闭")), true);
		return 1;
	}

	private static int genes(CommandSourceStack source) {
		WeatheringRuntime runtime = runtime(source);
		if (runtime == null) {
			return 0;
		}
		if (!(source.getEntity() instanceof ServerPlayer player)) {
			source.sendFailure(Component.literal("该命令需要玩家执行"));
			return 0;
		}
		Animal animal = findLookedAtAnimal(player, 10);
		if (animal == null) {
			source.sendFailure(Component.literal("没有看向任何动物（10 格内）"));
			return 0;
		}
		AnimalQuery.send(player, animal);
		return 1;
	}

	/** 找玩家视线方向 10 格内最近的动物。 */
	private static Animal findLookedAtAnimal(ServerPlayer player, double range) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition(1.0F);
		net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
		AABB box = new AABB(eye, eye.add(look.scale(range))).inflate(3.0);
		List<Animal> animals = player.level().getEntities(EntityTypeTest.forClass(Animal.class), box, e -> !e.isRemoved());
		Animal best = null;
		double bestDot = Double.NEGATIVE_INFINITY;
		for (Animal a : animals) {
			net.minecraft.world.phys.Vec3 to = a.getEyePosition(1.0F).subtract(eye).normalize();
			double dot = to.dot(look);
			if (dot > 0.5 && dot > bestDot) {
				bestDot = dot;
				best = a;
			}
		}
		return best;
	}
}
