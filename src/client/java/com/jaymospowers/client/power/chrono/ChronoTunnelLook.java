package com.jaymospowers.client.power.chrono;

import com.jaymospowers.power.chrono.ChronoWormhole;

/**
 * The colours of a wormhole, so a runner knows where it goes before they get there. Each trip has its own: amber through
 * time, blue across this world, crimson to the Wroth, green for the way home from it, violet round the world with a foe.
 * {@code near} colours are the tunnel's mouth, {@code far} ones what it warms to on the way.
 *
 * @param wall the dark light of the wall
 * @param streak the ribbons running past
 * @param rim the lit edge of each fold, the hole's rim and the window's
 * @param shadow the dark side of a fold
 * @param heart the light at the end
 * @param glow the glow round it, and the hole's heart
 * @param bolt the lightning off the runner
 */
record ChronoTunnelLook(int wallNear, int wallFar, int streakNear, int streakFar, int rimNear, int rimFar, int shadow, int heart, int glow, int bolt) {
	private static final ChronoTunnelLook
		TIME = new ChronoTunnelLook(0x2A1008, 0x5A2A10, 0xF68637, 0xFFE7A1, 0xFF9A3C, 0xFFD27A, 0x210E0C, 0xFFF0BC, 0xFFAC52, 0xFFF04A),
		WORLD = new ChronoTunnelLook(0x10203E, 0x173A66, 0x63D1FF, 0xBFE8FF, 0x53BCDB, 0xA8E4FF, 0x030C19, 0xE4F5FF, 0x4FA8FF, 0xFFF04A),
		WROTH = new ChronoTunnelLook(0x1C0407, 0x4A090E, 0xB3121F, 0xFF4A3D, 0xE0242B, 0xFF6A55, 0x100102, 0xFFC4B4, 0xC41420, 0xFFE3DA),
		HOME = new ChronoTunnelLook(0x0A2A20, 0x1C5A3A, 0x4FCF8A, 0xE4FFC4, 0x62DA92, 0xC8FFB0, 0x03140D, 0xF4FFE2, 0x7BE59A, 0xFFF04A),
		DRAG = new ChronoTunnelLook(0x1A1038, 0x2E1A5C, 0x8E5CFF, 0xE3D6FF, 0xA77DFF, 0xD9C6FF, 0x0A0618, 0xECE4FF, 0x8E6BFF, 0xFFFFFF);

	/** The look of a trip of this {@code kind} ({@code ChronoWormhole.FATE_*}). */
	static ChronoTunnelLook of(int kind) {
		return switch (kind) {
			case ChronoWormhole.FATE_MARKED -> WORLD;
			case ChronoWormhole.FATE_WROTH -> WROTH;
			case ChronoWormhole.FATE_HOME -> HOME;
			case ChronoWormhole.FATE_DRAG -> DRAG;
			default -> TIME;
		};
	}
}
