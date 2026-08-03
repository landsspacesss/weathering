package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.animal.goal.AutoBreedGoal;
import dev.servercontent.weathering.animal.goal.EatMeatGoal;
import dev.servercontent.weathering.animal.goal.FleePredatorGoal;
import dev.servercontent.weathering.animal.goal.FlockFollowGoal;
import dev.servercontent.weathering.animal.goal.ForageGoal;
import dev.servercontent.weathering.animal.goal.HuntGoal;
import dev.servercontent.weathering.animal.goal.NightRestGoal;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.rabbit.Rabbit;

import java.util.List;

/** 按当前 behavior 配置给一只动物注册行为 Goal（由 mixin 在首 tick 调用一次）。 */
public final class BehaviorGoals {
	private BehaviorGoals() {
	}

	public static void add(GoalSelector goals, GoalSelector targets, Animal animal) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		// 不死生物（僵尸马/骷髅马）不参与被动行为层，避免夜息被日光烧死
		if (animal.isInvertedHealAndHarm()) {
			return;
		}
		// 移除原版随机乱跑 PanicGoal，被打时改由 FleePredatorGoal 定向逃离伤害源
		goals.removeAllGoals(g -> g instanceof PanicGoal);
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString();
		boolean pet = BehaviorExempt.isVanillaPet(animal);
		// 杀手兔（EVIL 变体）：不逃，反击捕食者（原版已会攻击玩家/狼）
		boolean killerRabbit = animal instanceof Rabbit rabbit && rabbit.getVariant() == Rabbit.Variant.EVIL;
		List<String> predators = b.predatorsOf(id);
		if (!pet) {
			if (!predators.isEmpty() && !killerRabbit) {
				goals.addGoal(1, new FleePredatorGoal(animal, predators));
			}
			if (b.canAutoBreed(id)) {
				goals.addGoal(2, new AutoBreedGoal(animal));
			}
			if (b.restAtNight) {
				goals.addGoal(3, new NightRestGoal(animal));
			}
			if (b.isForager(id)) {
				goals.addGoal(4, new ForageGoal(animal));
			}
			if (b.isHerder(id)) {
				goals.addGoal(5, new FlockFollowGoal(animal));
			}
		}
		List<String> preyList = b.predation.get(id);
		if (preyList != null && !preyList.isEmpty()) {
			if (!pet) {
				targets.addGoal(3, new HuntGoal(animal, preyList));
			}
			if (b.predatorMeat != null && b.predatorMeat.enabled) {
				goals.addGoal(1, new EatMeatGoal(animal, b.predatorMeat.items)); // 宠物（狗）也能吃地上肉
			}
		}
		// 杀手兔：补狐狸为反击目标（食物链里狐狸也捕兔）
		if (killerRabbit) {
			targets.addGoal(2, new NearestAttackableTargetGoal<>(animal, Fox.class, true));
		}
	}
}
