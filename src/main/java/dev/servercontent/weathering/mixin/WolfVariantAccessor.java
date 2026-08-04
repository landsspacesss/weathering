package dev.servercontent.weathering.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfVariant;
import net.minecraft.world.item.DyeColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 Wolf 私有的 setVariant(Holder<WolfVariant>) 与 setCollarColor(DyeColor) 供颜色基因使用。 */
@Mixin(Wolf.class)
public interface WolfVariantAccessor {
	@Invoker("setVariant")
	void weathering$invokeSetVariant(Holder<WolfVariant> variant);

	@Invoker("setCollarColor")
	void weathering$invokeSetCollarColor(DyeColor color);
}
