package dev.servercontent.weathering.mixin;

import net.minecraft.world.entity.animal.rabbit.Rabbit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 Rabbit 私有的 setVariant(Rabbit$Variant) 供颜色基因使用。 */
@Mixin(Rabbit.class)
public interface RabbitVariantAccessor {
	@Invoker("setVariant")
	void weathering$invokeSetVariant(Rabbit.Variant variant);
}
