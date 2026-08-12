package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.LifespanModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 产量基因：羊毛量 / 下蛋频率 / 牛奶量。三个子 mixin 全部 require=0 软注入。 */
public final class ProduceMixin {
	private ProduceMixin() {
	}

	/** 老年期减产系数（非老年/未启用 = 1.0；老年 = 配置 oldProduceFactor）。 */
	private static double oldProduceFactor(Animal animal, EcoSpec.BehaviorSpec b) {
		if (b == null || !b.lifespan.enabled) {
			return 1.0;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		if (LifespanModel.isOld(data, b.lifespan)) {
			return b.lifespan.oldProduceFactor;
		}
		return 1.0;
	}

	/** 羊：剪切后按 produce 追加额外羊毛（不碰原掉落）。 */
	@Mixin(Sheep.class)
	public abstract static class SheepMixin {
		@Inject(method = "shear", at = @At("TAIL"), require = 0)
		private void weathering$extraWool(ServerLevel level, SoundSource soundSource, ItemStack tool, CallbackInfo ci) {
			Sheep sheep = (Sheep) (Object) this;
			EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
			if (b == null || !b.enabled || !b.genetics.enabled || !b.genetics.produceSheep) {
				return;
			}
			double factor = AnimalGenetics.produceWoolScale(AnimalDataStorage.get(sheep).producePhenotype())
				* oldProduceFactor(sheep, b);
			if (factor <= 1.001) {
				return;
			}
			int extra = Math.max(1, (int) Math.round((factor - 1.0) * 2.0));
			ItemStack wool = new ItemStack(woolForColor(sheep.getColor()));
			wool.setCount(extra);
			level.addFreshEntity(new ItemEntity(level, sheep.getX(), sheep.getY() + 0.5, sheep.getZ(), wool));
		}

		/** DyeColor → 对应羊毛 Item（26.2 用 ColorCollection，无 WHITE_WOOL 常量）。 */
		private static Item woolForColor(DyeColor color) {
			return Items.WOOL.pick(color);
		}
	}

	/** 鸡：produce 加速下蛋（蛋计时缩短）。 */
	@Mixin(Chicken.class)
	public abstract static class ChickenMixin {
		/**
		 * 只拦截 aiStep 里第二处 eggTime 写入（产蛋后的重置，ordinal=1）。
		 * 第一处是每 tick 的 --eggTime 倒计时——若拦截它并写入 Math.max(1200, …)，
		 * 会让字段卡在 1200 永不归零，蛋永远下不出来。
		 */
		@Redirect(method = "aiStep",
			at = @At(value = "FIELD",
				target = "Lnet/minecraft/world/entity/animal/chicken/Chicken;eggTime:I",
				opcode = org.objectweb.asm.Opcodes.PUTFIELD,
				ordinal = 1),
			require = 0)
		private void weathering$scaleEggTimer(Chicken chicken, int value) {
			EcoSpec.BehaviorSpec b = BehaviorContext.get(chicken.level().getServer());
			double factor = 1.0;
			if (b != null && b.enabled && b.genetics.enabled && b.genetics.produceChicken) {
				factor = AnimalGenetics.produceEggSpeed(AnimalDataStorage.get(chicken).producePhenotype())
					* oldProduceFactor(chicken, b);
			}
			chicken.eggTime = Math.max(1200, (int) (value / factor));
		}
	}

	/** 牛：produce 满时额外给一桶奶。 */
	@Mixin(AbstractCow.class)
	public abstract static class CowMixin {
		@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true, require = 0)
		private void weathering$bonusMilk(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
			AbstractCow cow = (AbstractCow) (Object) this;
			if (cow.isBaby() || !player.getItemInHand(hand).is(Items.BUCKET)) {
				return;
			}
			EcoSpec.BehaviorSpec b = BehaviorContext.get(cow.level().getServer());
			if (b == null || !b.enabled || !b.genetics.enabled || !b.genetics.produceCow) {
				return;
			}
			int bonus = AnimalGenetics.produceMilkBonus(AnimalDataStorage.get(cow).producePhenotype());
			if (oldProduceFactor(cow, b) < 1.0) {
				bonus = 0; // 老年不加奶
			}
			if (bonus <= 0) {
				return;
			}
			ItemStack milk = new ItemStack(Items.MILK_BUCKET);
			if (!player.getInventory().add(milk)) {
				cow.level().addFreshEntity(new ItemEntity(cow.level(), player.getX(), player.getY(), player.getZ(), milk));
			}
		}
	}
}
