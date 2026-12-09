package com.jaymospowers.client.rig;

import com.jaymospowers.rig.RigNet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/**
 * (0.11.87) A scan's finds, on the wearer's screen only: the creatures glow through walls in their kind's colour (the
 * mixins in {@code client.rig.mixin}), the chests and ores are marked on the HUD ({@link RigHud}), for
 * {@link #SHOW_TICKS}. The locked target glows too, for as long as the lock holds. A sonar ping's ores replace the last
 * ores and leave the creatures lit; the scan's heaviest threat is named on the HUD ({@link #threat}). With the Helm's blood
 * sense on, whatever bleeds near pulses in blood red ({@link #BLOOD_COLOR}), on and off every {@link #PULSE_TICKS}.
 */
public final class RigScanClient {
	/** How long a scan's finds stay lit (ticks). */
	static final int SHOW_TICKS = 200;
	/** Colours: hostile, player, chest, ore; and the lock. */
	static final int[] COLORS = {0xFF5040, 0xFFD040, 0xE0A040, 0x5FE6FF};
	static final int LOCK_COLOR = 0xFF3070;
	/** The blood sense's pulse: its colour, and how long it's lit and dark (ticks). */
	static final int BLOOD_COLOR = 0xB01010, PULSE_TICKS = 8;

	record Marker(BlockPos pos, int kind) {
	}

	private static final Map<Integer, Integer> ENTITIES = new HashMap<>();
	private static final List<Marker> BLOCKS = new ArrayList<>();
	private static int left;
	/** The scan's heaviest threat (an entity id, -1 for none) and its rating. */
	private static int threat = -1, rating;
	/** Who bleeds near, by the blood sense. */
	private static final java.util.Set<Integer> BLEEDERS = new java.util.HashSet<>();

	private RigScanClient() {
	}

	static void accept(RigNet.Scan scan) {
		if (!scan.sonar()) {
			ENTITIES.clear();
			threat = scan.threat();
			rating = scan.rating();
		}
		BLOCKS.clear();
		int k = 0;
		for (int id : scan.entities()) {
			ENTITIES.put(id, k < scan.kinds().size() ? scan.kinds().get(k) : RigNet.FOUND_HOSTILE);
			k++;
		}
		for (long packed : scan.blocks()) {
			BLOCKS.add(new Marker(BlockPos.of(packed), k < scan.kinds().size() ? scan.kinds().get(k) : RigNet.FOUND_ORE));
			k++;
		}
		left = SHOW_TICKS;
		ring(scan.sonar());
	}

	/**
	 * The scan goes out as the nanite scan's racing ring, in the suit's own light color: the Mind's scan as both rings, from
	 * the chest and along the ground; the Helm's sonar as the ground ring alone, pinging through the stone, as far as it reaches.
	 */
	private static void ring(boolean sonar) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		int packed = com.jaymospowers.power.nanite.form.SuitColors.of(player);
		int light = 0xFF000000 | com.jaymospowers.power.nanite.form.SuitColors.lightColor(com.jaymospowers.power.nanite.form.SuitColors.lights(packed));
		int trail = net.minecraft.util.ARGB.scaleRGB(light, 0.8F);
		int spark = net.minecraft.util.ARGB.srgbLerp(0.6F, light, 0xFFFFFFFF);
		com.jaymospowers.client.power.nanite.look.ScanPulse.ring(player, player.position().add(0.0, 1.0, 0.0), light, trail, spark, light, !sonar, 1.0F);
	}

	static void clear() {
		ENTITIES.clear();
		BLOCKS.clear();
		BLEEDERS.clear();
		threat = -1;
		left = 0;
	}

	static void bleeders(RigNet.Bleeders bleeders) {
		BLEEDERS.clear();
		BLEEDERS.addAll(bleeders.entities());
	}

	/** The scan's heaviest threat while its show lasts, or null. */
	static net.minecraft.world.entity.@org.jspecify.annotations.Nullable LivingEntity threat(Minecraft minecraft) {
		if (threat < 0 || left <= 0 || minecraft.level == null) {
			return null;
		}
		return minecraft.level.getEntity(threat) instanceof net.minecraft.world.entity.LivingEntity living && living.isAlive() ? living : null;
	}

	/** The heaviest threat's rating, 1 to {@link com.jaymospowers.rig.RigScan#THREAT_MAX}. */
	static int rating() {
		return rating;
	}

	static void tick(Minecraft minecraft, LocalPlayer player) {
		if (left > 0 && --left == 0) {
			ENTITIES.clear();
			BLOCKS.clear();
			threat = -1;
		}
	}

	/** How much of the scan's show is left (0..1). */
	static float fade() {
		return left / (float)SHOW_TICKS;
	}

	static List<Marker> blocks() {
		return BLOCKS;
	}

	/** The glow colour (RGB) for {@code entity} on the local wearer's screen, 0 for none. */
	public static int color(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return 0;
		}
		// (0.17.118) entities drawn outside the world (another mod's screen figures) have no id yet: never glow
		int id;
		try {
			id = entity.getId();
		} catch (IllegalStateException e) {
			return 0;
		}
		if (RigClient.status.lock() >= 0 && id == RigClient.status.lock()) {
			return LOCK_COLOR;
		}
		Integer kind = ENTITIES.get(id);
		if (kind != null && kind >= 0 && kind < COLORS.length) {
			return COLORS[kind];
		}
		if (BLEEDERS.contains(id) && (minecraft.player.tickCount / PULSE_TICKS) % 2 == 0) {
			return BLOOD_COLOR;
		}
		return 0;
	}
}
