package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.eco.BeehiveEvictable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

/** 分蜂驱赶：从巢里选择性放出蜜蜂并指向新巢（原版只能全放或不放，且被 BEES_STAY_IN_HIVE 门控）。 */
@Mixin(BeehiveBlockEntity.class)
public abstract class BeehiveReleaseMixin implements BeehiveEvictable {
	@Shadow
	private List<BeehiveBlockEntity.Occupant> getBees() {
		throw new AssertionError();
	}

	/** 运行时 occupant 列表（List<BeeData>，可变；getBees() 返回的是不可变视图）。 */
	@Shadow
	private List stored;

	@Override
	@Unique
	public int weathering$evictBees(ServerLevel level, BlockPos newHivePos, int count) {
		BeehiveBlockEntity hive = (BeehiveBlockEntity) (Object) this;
		List<BeehiveBlockEntity.Occupant> occupants = this.getBees();
		if (stored == null || stored.isEmpty()) {
			return 0;
		}
		BlockPos pos = hive.getBlockPos();
		int evicted = 0;
		// 从尾部往前移除，保持 occupants 快照与 stored 下标对齐
		for (int i = stored.size() - 1; i >= 0 && evicted < count; i--) {
			if (i >= occupants.size()) {
				continue;
			}
			BeehiveBlockEntity.Occupant occupant = occupants.get(i);
			Entity entity = occupant.createEntity(level, pos);
			if (!(entity instanceof Bee bee)) {
				continue;
			}
			bee.setHivePos(newHivePos); // 指向新巢：蜜蜂自己飞过去进巢
			if (!level.addFreshEntity(bee)) {
				continue;
			}
			stored.remove(i);
			evicted++;
		}
		if (evicted > 0) {
			hive.setChanged();
		}
		return evicted;
	}
}
