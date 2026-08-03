package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.Set;

public record MicroClimate(
	double temperature,
	double biomeHumidity,
	int light,
	boolean raining,
	int waterSurfaceArea,
	double longTermHumidity
) {
	private static final int DEFAULT_RADIUS = 4;

	public static MicroClimate sample(ServerLevel level, BlockPos pos, EcoSpec.ClimateSpec climate) {
		Biome biome = level.getBiome(pos).value();
		double altitudeCooling = Math.max(0, pos.getY() - (level.getSeaLevel() + 17)) * 0.00125;
		double heat = heatBonusTotal(countHeat(level, pos, climate), climate);
		double temperature = Math.clamp(biome.getBaseTemperature() - altitudeCooling + heat, -0.5, 2.0);
		boolean raining = level.isRainingAt(pos);
		int waterSurface = waterSurfaceArea(level, pos, waterRadius(climate));
		double biomeHumidity = biome.hasPrecipitation() ? 0.58 : 0.14;
		biomeHumidity -= Math.max(0.0, temperature - 0.9) * 0.18;
		if (raining) {
			biomeHumidity += 0.30;
		}
		biomeHumidity += waterHumidity(waterSurface, climate);
		int light = Math.max(level.getBrightness(LightLayer.SKY, pos), level.getBrightness(LightLayer.BLOCK, pos));
		double longTermHumidity = biome.hasPrecipitation() ? 0.55 : 0.12;
		return new MicroClimate(
			temperature,
			Math.clamp(biomeHumidity, 0.0, 1.0),
			light,
			raining,
			waterSurface,
			longTermHumidity
		);
	}

	/** 纯函数：热源总加成（封顶）。 */
	static double heatBonusTotal(int heatCount, EcoSpec.ClimateSpec climate) {
		if (climate == null || heatCount <= 0) {
			return 0.0;
		}
		return Math.min(climate.heatBonusMax, heatCount * climate.heatBonus);
	}

	/** 纯函数：水面表面积湿度加成（封顶）。 */
	static double waterHumidity(int surfaceArea, EcoSpec.ClimateSpec climate) {
		if (climate == null || surfaceArea <= 0) {
			return 0.0;
		}
		return Math.min(climate.waterHumidityMax, surfaceArea * climate.waterPerBlockHumidity);
	}

	private static int waterRadius(EcoSpec.ClimateSpec climate) {
		return climate != null && climate.waterRadius > 0 ? climate.waterRadius : DEFAULT_RADIUS;
	}

	/** 统计半径内热源方块数（heatTags 解析为方块集合）。 */
	private static int countHeat(ServerLevel level, BlockPos origin, EcoSpec.ClimateSpec climate) {
		if (climate == null || climate.heatTags == null || climate.heatTags.isEmpty()) {
			return 0;
		}
		int radius = climate.heatRadius > 0 ? climate.heatRadius : DEFAULT_RADIUS;
		Set<Block> heatBlocks = resolveHeatBlocks(climate);
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dy = -radius; dy <= radius; dy++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > radius) {
						continue;
					}
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					if (heatBlocks.contains(level.getBlockState(cursor).getBlock())) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 解析 heatTags：`#tag` 前缀按 tag 展开，否则按块 ID。 */
	private static Set<Block> resolveHeatBlocks(EcoSpec.ClimateSpec climate) {
		Set<Block> result = new HashSet<>();
		for (String ref : climate.heatTags) {
			if (ref == null || ref.isBlank()) {
				continue;
			}
			if (ref.startsWith("#")) {
				Identifier id = Identifier.tryParse(ref.substring(1));
				if (id != null) {
					TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, id);
					for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(tagKey)) {
						result.add(holder.value());
					}
				}
			} else {
				Identifier id = Identifier.tryParse(ref);
				if (id != null) {
					Block block = BuiltInRegistries.BLOCK.getValue(id);
					if (block != Blocks.AIR) {
						result.add(block);
					}
				}
			}
		}
		return result;
	}

	/** 统计半径内暴露的水面格数（水方块上方是空气）。 */
	private static int waterSurfaceArea(ServerLevel level, BlockPos origin, int radius) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (Math.abs(dx) + Math.abs(dz) > radius) {
					continue;
				}
				int x = origin.getX() + dx;
				int z = origin.getZ() + dz;
				for (int y = origin.getY() + radius; y >= origin.getY() - radius; y--) {
					cursor.set(x, y, z);
					if (level.getFluidState(cursor).is(FluidTags.WATER)) {
						if (level.getBlockState(cursor.above()).isAir()) {
							count++;
						}
						break; // 每列最多一格
					}
				}
			}
		}
		return count;
	}
}
