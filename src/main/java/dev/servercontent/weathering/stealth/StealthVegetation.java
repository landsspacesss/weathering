package dev.servercontent.weathering.stealth;

import dev.servercontent.weathering.WeatheringMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 植被判定与路径遮挡采样。条目支持 "#tag" 或 "namespace:id" 两种写法。 */
public final class StealthVegetation {
	private static Set<Block> resolved;
	private static boolean resolvedFlag;

	private StealthVegetation() {
	}

	/** 条目是否为标签写法（以 # 开头）。纯函数，可单测。 */
	public static boolean isTagEntry(String entry) {
		return entry != null && entry.startsWith("#");
	}

	/** 取条目实际资源 ID（去掉 # 前缀）。纯函数，可单测。 */
	public static String idOf(String entry) {
		return entry != null && entry.startsWith("#") ? entry.substring(1) : entry;
	}

	/** 解析植被条目到 Block 集合（懒加载缓存一次）。 */
	public static Set<Block> resolve(List<String> entries) {
		if (!resolvedFlag) {
			resolvedFlag = true;
			Set<Block> blocks = new HashSet<>();
			if (entries != null) {
				for (String entry : entries) {
					if (isTagEntry(entry)) {
						Identifier tagId = Identifier.tryParse(idOf(entry));
						if (tagId == null) {
							WeatheringMod.LOGGER.warn("未知植被标签，跳过：{}", entry);
							continue;
						}
						TagKey<Block> tag = TagKey.create(Registries.BLOCK, tagId);
						for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(tag)) {
							blocks.add(holder.value());
						}
					} else {
						Identifier id = Identifier.tryParse(idOf(entry));
						if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
							blocks.add(BuiltInRegistries.BLOCK.getValue(id));
						} else {
							WeatheringMod.LOGGER.warn("未知植被方块，跳过：{}", entry);
						}
					}
				}
			}
			resolved = blocks;
		}
		return resolved;
	}

	/** 配置热重载后清缓存，使下次采样按新配置重新解析植被集合。 */
	public static void clearCache() {
		resolvedFlag = false;
		resolved = null;
	}

	private static boolean isVegetation(BlockState state) {
		return state != null && resolved.contains(state.getBlock());
	}

	/** 从眼位到眼位按步长采样路径，返回遮挡度 0~1（命中植被 / 采样数）。 */
	public static double sampleCoverage(Level level, Vec3 from, Vec3 to, int step) {
		if (step <= 0) {
			step = 2;
		}
		Vec3 delta = to.subtract(from);
		double len = delta.length();
		if (len <= 0.0) {
			return 0.0;
		}
		Vec3 dir = delta.normalize();
		int samples = (int) (len / step);
		int hits = 0;
		for (int i = 1; i <= samples; i++) {
			Vec3 p = from.add(dir.scale(i * step));
			BlockPos pos = new BlockPos((int) Math.floor(p.x()), (int) Math.floor(p.y()), (int) Math.floor(p.z()));
			if (isVegetation(level.getBlockState(pos))) {
				hits++;
			}
		}
		return StealthModel.coverage(hits, samples);
	}
}
