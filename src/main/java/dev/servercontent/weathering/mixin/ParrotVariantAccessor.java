package dev.servercontent.weathering.mixin;

import net.minecraft.world.entity.animal.parrot.Parrot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 Parrot 私有的 setVariant(Parrot$Variant) 供颜色基因使用。 */
@Mixin(Parrot.class)
public interface ParrotVariantAccessor {
	@Invoker("setVariant")
	void weathering$invokeSetVariant(Parrot.Variant variant);
}
