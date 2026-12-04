package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Loaded;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.phys.AABB;

/**
 * The town storm horn (Andy's Disasterpiece picks, w-horn; our own twist). A settlement with a bell at its seat (its
 * keep's or its square's) sounds a long, rising horn when a funnel (not a dust devil) comes within {@link #RANGE} of it,
 * gathering or down, and again every so often while it's near. It carries for hundreds of blocks. The horn is what sends
 * the town running: every villager round the seat takes cover ({@link Tornadoes#shelter}) and the guards shout everyone
 * to safety ({@link com.jaymoskingdoms.GuardCries#disaster}). No word in chat.
 */
public final class StormHorns {
	/** A funnel this near a settlement's seat (blocks) sets its horn going, looked for this often (ticks); it sounds again
	 * this often while the funnel stays near. */
	static final double RANGE = 300.0;
	static final int EVERY = 40, AGAIN = 600;
	/** Its bell must be this near the seat (blocks). Whether it has one is looked at again this often (ticks). */
	static final int BELL_NEAR = 32, BELL_LOOK = 6000;
	/** The horn: its blasts (ticks apart), their pitches (rising), and how loud (sixteen blocks of hearing each). */
	static final int BLAST_GAP = 28;
	static final float[] PITCH = {0.5F, 0.6F, 0.72F};
	static final float LOUD = 20.0F;
	/** Everyone this near the seat (blocks) takes cover when it sounds. */
	static final double TOWN = 96.0;
	/** Which goat horn call it sounds. */
	static final int CALL = 5;

	/** When each settlement (by id) last sounded its horn; whether it has a bell, and when that was looked at. */
	private static final Map<Integer, Long> SOUNDED = new HashMap<>();
	private static final Map<Integer, Long> BELL_LOOKED = new HashMap<>();
	private static final Map<Integer, Boolean> HAS_BELL = new HashMap<>();

	/** A horn call under way: where, when it began. */
	private record Call(BlockPos at, long start) {
	}

	private static final List<Call> CALLS = new ArrayList<>();

	private StormHorns() {
	}

	static void clear() {
		SOUNDED.clear();
		BELL_LOOKED.clear();
		HAS_BELL.clear();
		CALLS.clear();
	}

	static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (!CALLS.isEmpty()) {
			CALLS.removeIf(c -> !blast(level, c, now));
		}
		if (now % EVERY != 0 || Tornadoes.SERVER.isEmpty()) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.type() == FactionType.BARBARIAN || f.fallen()) {
				continue;
			}
			BlockPos seat = f.seat();
			Tornado near = null;
			for (Tornado t : Tornadoes.SERVER) {
				double dx = t.x - seat.getX(), dz = t.z - seat.getZ();
				if (t.size > Tornado.DUST_DEVIL && dx * dx + dz * dz < RANGE * RANGE) {
					near = t;
					break;
				}
			}
			if (near == null) {
				continue;
			}
			Long last = SOUNDED.get(f.id());
			if (last != null && now - last < AGAIN || !Loaded.made(level, seat) || !bell(level, f, now)) {
				continue;
			}
			SOUNDED.put(f.id(), now);
			CALLS.add(new Call(seat.above(4), now));
			Tornadoes.shelter(level, near, new AABB(seat).inflate(TOWN, 32.0, TOWN), now);
			com.jaymoskingdoms.GuardCries.disaster(level, seat.getX(), seat.getZ(), TOWN, "tornado");
		}
	}

	/** One tick of a horn call: its blasts, each a little higher. False once it's done. */
	private static boolean blast(ServerLevel level, Call c, long now) {
		long since = now - c.start();
		if (since % BLAST_GAP == 0) {
			int i = (int)(since / BLAST_GAP);
			if (i >= PITCH.length) {
				return false;
			}
			level.playSound(null, c.at(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(CALL).value(), SoundSource.BLOCKS, LOUD, PITCH[i]);
		}
		return true;
	}

	/** Whether settlement {@code f} has a bell by its seat (looked at now and then). */
	private static boolean bell(ServerLevel level, Faction f, long now) {
		Long looked = BELL_LOOKED.get(f.id());
		// Only look while all the land round the seat is loaded: a search over an unloaded chunk reads its POI from disk on
		// the server thread. Until then keep the last answer and look again next pass.
		if ((looked == null || now - looked > BELL_LOOK) && Loaded.poiReady(level, f.seat(), BELL_NEAR)) {
			BELL_LOOKED.put(f.id(), now);
			HAS_BELL.put(f.id(), level.getPoiManager().findClosest(type -> type.is(PoiTypes.MEETING), f.seat(), BELL_NEAR, PoiManager.Occupancy.ANY)
				.isPresent());
		}
		return HAS_BELL.getOrDefault(f.id(), false);
	}
}
