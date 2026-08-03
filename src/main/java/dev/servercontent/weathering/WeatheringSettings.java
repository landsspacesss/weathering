package dev.servercontent.weathering;

public final class WeatheringSettings {
	public double globalRate = 1.0;
	public boolean schedulerEnabled = true;

	public void normalize() {
		globalRate = clampRate(globalRate);
	}

	private static double clampRate(double value) {
		if (!Double.isFinite(value)) {
			return 1.0;
		}
		return Math.clamp(value, 0.0, 10.0);
	}
}
