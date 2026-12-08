package vn.taczdof.port;

/**
 * The clock TaCZ stamps its shooter timings with. TaCZ: Refabricated uses {@link System#currentTimeMillis()} for
 * {@code ShooterDataHolder}'s reload, shoot and draw timestamps, so comparisons against them use the same clock.
 */
public final class GunTime {
	private GunTime() {
	}

	public static long nowMillis() {
		return System.currentTimeMillis();
	}
}
