package dev.servercontent.weathering.animal;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;

import java.util.Locale;

/** 显示动物的基因/饱食/好感（命令与紫水晶片共用）。 */
public final class AnimalQuery {
	private AnimalQuery() {
	}

	public static void send(ServerPlayer player, Animal animal) {
		AnimalData data = AnimalDataStorage.get(animal);
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString();
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"%s 饱食 %.0f%% 好感 %.0f%% | 体型 %.2f 活力 %.2f 产仔 %.2f 产量 %.2f"
				+ " 速度 %.2f 跳跃 %.2f 生长 %.2f 颜色 %.2f 贪吃 %.2f 感知 %.2f 长寿 %.2f",
			id, data.satiety * 100.0, FavorModel.maxFavor(data.favor) * 100.0,
			data.sizePhenotype(), data.vitalityPhenotype(), data.fecundityPhenotype(), data.producePhenotype(),
			data.speedPhenotype(), data.jumpPhenotype(), data.growthPhenotype(), data.colorPhenotype(),
			data.appetitePhenotype(), data.sensesPhenotype(), data.longevityPhenotype())));
	}
}
