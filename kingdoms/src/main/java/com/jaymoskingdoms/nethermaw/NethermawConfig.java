// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

/** The Nethermaw's timings and limits (the original mod's defaults; the 8 s warning is Andy's pick). */
public final class NethermawConfig {
	private static final NethermawConfig CURRENT = new NethermawConfig();
	public double mountGraceSeconds = 30.0;
	public double warningSeconds = 8.0;
	public double diveMinSeconds = 210.0;
	public double diveMaxSeconds = 330.0;
	public double diveCooldownSeconds = 120.0;
	public double submergedMinSeconds = 15.0;
	public double submergedMaxSeconds = 30.0;
	public double dockDwellMinSeconds = 8.0;
	public double dockDwellMaxSeconds = 15.0;
	public double turnRateDegreesPerTick = 1.4;
	public int routeHalfWidth = 10;
	public int destinationRadius = 18;
	public int minLavaDepth = 2;
	public double ceilingBuffer = 2.0;
	public int obstacleMaxColumns = 60;
	public int recentTargetMemory = 6;
	public double recentTargetRadius = 24.0;
	public double noProgressSeconds = 5.0;
	public double stuckTimeoutSeconds = 20.0;
	public double stuckDistance = 4.0;
	public double stuckDespawnPlayerRadius = 48.0;
	public int spawnOpenRadius = 32;
	public int spawnMinDepth = 2;
	public double spawnExclusionRadius = 160.0;
	public double spawnMinDistance = 32.0;
	public double spawnMaxDistance = 96.0;
	public double spawnCooldownSeconds = 20.0;
	public int maxPerWorld = 12;

	public static NethermawConfig get() {
		return CURRENT;
	}

	public static int ticks(double seconds) {
		return Math.max(1, (int) Math.round(seconds * 20.0));
	}
}
