package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** BeehiveBlockEntity 的分蜂驱赶能力（由 BeehiveReleaseMixin 实现）。 */
public interface BeehiveEvictable {
	/**
	 * 从巢里驱赶最多 count 只蜜蜂到世界，并把它们的巢指向 newHivePos。
	 * 蜜蜂会自己飞向新巢并进入（看得见的自然分蜂），不产生虚空入巢。
	 * @return 实际驱赶的蜜蜂数
	 */
	int weathering$evictBees(ServerLevel level, BlockPos newHivePos, int count);
}
