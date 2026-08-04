package dev.servercontent.weathering.mixin;

import net.minecraft.world.entity.animal.fox.Fox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 Fox 私有的 setVariant(Fox$Variant) 供颜色基因使用。 */
@Mixin(Fox.class)
public interface FoxVariantAccessor {
	@Invoker("setVariant")
	void weathering$invokeSetVariant(Fox.Variant variant);
}
