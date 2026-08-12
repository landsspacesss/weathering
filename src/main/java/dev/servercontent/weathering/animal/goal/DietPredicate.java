package dev.servercontent.weathering.animal.goal;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 预解析物种饮食，单遍匹配（免每方块字符串分配）。 */
public final class DietPredicate {
	private final Set<Block> pseudoBlocks = new HashSet<>();
	private final List<TagKey<Block>> vanillaTags = new ArrayList<>();
	private boolean berryNeedsAge;

	public DietPredicate(List<String> diet) {
		for (String entry : diet) {
			if (DietMatcher.isWeatheringPseudoTag(entry)) {
				if ("weathering:grass".equals(entry)) {
					pseudoBlocks.add(Blocks.SHORT_GRASS);
					pseudoBlocks.add(Blocks.TALL_GRASS);
					pseudoBlocks.add(Blocks.FERN);
					pseudoBlocks.add(Blocks.LARGE_FERN);
					pseudoBlocks.add(Blocks.MOSS_CARPET);
				} else if ("weathering:berry".equals(entry)) {
					pseudoBlocks.add(Blocks.SWEET_BERRY_BUSH);
					berryNeedsAge = true;
				}
			} else {
				vanillaTags.add(TagKey.create(Registries.BLOCK, Identifier.parse(entry)));
			}
		}
	}

	public boolean matches(BlockState state) {
		if (pseudoBlocks.contains(state.getBlock())) {
			if (berryNeedsAge && state.is(Blocks.SWEET_BERRY_BUSH)) {
				return state.getValue(SweetBerryBushBlock.AGE) >= 3;
			}
			return true;
		}
		for (TagKey<Block> tag : vanillaTags) {
			if (state.is(tag)) {
				return true;
			}
		}
		return false;
	}
}
