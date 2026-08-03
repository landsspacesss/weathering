package dev.servercontent.weathering.eco;

import net.minecraft.nbt.CompoundTag;

public final class EcoCell {
	public String state = "grassland";
	public double transitionProgress = 1.0;
	public double moistureStress = 0.0;
	public double grazingStress = 0.0;
	public double pollination = 0.0;
	public double cowPressure = 0.0;
	public double predatorPressure = 0.0;
	public double herdDensity = 0.0;
	public double trampling = 0.0;
	public double rooting = 0.0;
	public double pastureHealth = 1.0;
	public double sunEnergy = 0.0;
	public double humidityEnergy = 0.0;
	public double mossCoverage = 0.0;
	public double aquaticCoverage = 0.0;
	public double protectionHeat = 0.0;
	public double settlementHeat = 0.0;
	public double fertility = 0.0;
	public long since;
	public long lastPassTick;

	public CompoundTag toNbt() {
		CompoundTag tag = new CompoundTag();
		tag.putString("state", state);
		tag.putDouble("transitionProgress", transitionProgress);
		tag.putDouble("moistureStress", moistureStress);
		tag.putDouble("grazingStress", grazingStress);
		tag.putDouble("pollination", pollination);
		tag.putDouble("cowPressure", cowPressure);
		tag.putDouble("predatorPressure", predatorPressure);
		tag.putDouble("herdDensity", herdDensity);
		tag.putDouble("trampling", trampling);
		tag.putDouble("rooting", rooting);
		tag.putDouble("pastureHealth", pastureHealth);
		tag.putDouble("sunEnergy", sunEnergy);
		tag.putDouble("humidityEnergy", humidityEnergy);
		tag.putDouble("mossCoverage", mossCoverage);
		tag.putDouble("aquaticCoverage", aquaticCoverage);
		tag.putDouble("protectionHeat", protectionHeat);
		tag.putDouble("settlementHeat", settlementHeat);
		tag.putDouble("fertility", fertility);
		tag.putLong("since", since);
		tag.putLong("lastPassTick", lastPassTick);
		return tag;
	}

	public static EcoCell fromNbt(CompoundTag tag) {
		EcoCell cell = new EcoCell();
		cell.state = tag.getStringOr("state", cell.state);
		cell.transitionProgress = tag.getDoubleOr("transitionProgress", cell.transitionProgress);
		cell.moistureStress = tag.getDoubleOr("moistureStress", 0.0);
		cell.grazingStress = tag.getDoubleOr("grazingStress", 0.0);
		cell.pollination = tag.getDoubleOr("pollination", 0.0);
		cell.cowPressure = tag.getDoubleOr("cowPressure", 0.0);
		cell.predatorPressure = tag.getDoubleOr("predatorPressure", 0.0);
		cell.herdDensity = tag.getDoubleOr("herdDensity", 0.0);
		cell.trampling = tag.getDoubleOr("trampling", 0.0);
		cell.rooting = tag.getDoubleOr("rooting", 0.0);
		cell.pastureHealth = tag.getDoubleOr("pastureHealth", 1.0);
		cell.sunEnergy = tag.getDoubleOr("sunEnergy", 0.0);
		cell.humidityEnergy = tag.getDoubleOr("humidityEnergy", 0.0);
		cell.mossCoverage = tag.getDoubleOr("mossCoverage", 0.0);
		cell.aquaticCoverage = tag.getDoubleOr("aquaticCoverage", 0.0);
		cell.protectionHeat = tag.getDoubleOr("protectionHeat", 0.0);
		cell.settlementHeat = tag.getDoubleOr("settlementHeat", 0.0);
		cell.fertility = tag.getDoubleOr("fertility", 0.0);
		cell.since = tag.getLongOr("since", 0L);
		cell.lastPassTick = tag.getLongOr("lastPassTick", 0L);
		return cell;
	}
}
