package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.ForgedPapers;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;

/**
 * Getting into the walled city of the {@link Spared}: papers at the gate (real ones are the Roll itself; forged ones, the kind sold at home, hold a
 * day unless the guard's sharp), the machines outside the wall, and after dark the old seer, who looks into your head and has trouble
 * staying in their own.
 */
public final class SparedGate {
	// ---- tuning ----
	/** Forged papers that held are good this long (ticks). */
	private static final long PAPERS_LAST = 24000L;
	/** How near the road a stranger's let walk up to the gate, and how high over it (blocks). */
	private static final double ROAD = 10.0, HIGH = 7.0;
	/** Another machine's put in a broken one's place after so long (ticks). */
	private static final long MENDED = 48000L;
	/** The seer: how near you must be (blocks), how long the look takes and how long before they'd look again (ticks). */
	private static final double LOOKS = 8.0;
	private static final int LOOKING = 70, AGAIN = 2400;
	/** How many things the seer comes out with that weren't in your head. */
	static final int WANDERS = 5;

	private static final String PAPERS = "papers", MACHINE = "machine_";
	public static EntityType<SparedMachine> MACHINE_TYPE;
	private static final Map<Integer, SparedMachine> OUT = new HashMap<>();
	private static final Map<UUID, Integer> LOOKED = new HashMap<>();
	private static final Map<UUID, Long> SEEN = new HashMap<>();

	private SparedGate() {
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("spared_machine"));
		MACHINE_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SparedMachine>of(SparedMachine::new, MobCategory.MISC)
			.noLootTable().noSave().sized(0.9F, 1.7F).eyeHeight(1.35F).clientTrackingRange(10).updateInterval(2).build(key));
		FabricDefaultAttributeRegistry.register(MACHINE_TYPE, SparedMachine.createAttributes());
	}

	static void clear() {
		OUT.clear();
		LOOKED.clear();
		SEEN.clear();
	}

	// ---------------------------------------------------------------- papers

	/** Whether {@code player} is in order there: no gift that shows, on the Roll, or forged papers that held. */
	static boolean papers(ServerPlayer player, Standing now) {
		return now.signed || now.rest().getLongOr(PAPERS, 0L) > player.level().getGameTime() || !SparedLaw.gifted(player) || SparedEnd.open(player.level());
	}

	/** {@code player} hands {@code guard} a forged pass. True if it held. */
	static boolean show(ServerLevel level, ServerPlayer player, LivingEntity guard) {
		boolean held = ForgedPapers.abroad(level, player, guard);
		Standing now = SparedBook.of(player);
		if (held) {
			now.rest().putLong(PAPERS, level.getGameTime() + PAPERS_LAST);
			SparedLaw.forgive(now);
		} else {
			now.wanted = true;
		}
		now.save(player);
		return held;
	}

	/** Forged papers are no more use to them. */
	static void tear(Standing now) {
		now.rest().remove(PAPERS);
	}

	// ---------------------------------------------------------------- the machines

	/** Whether {@code machine} shoots {@code player}: whoever the east goes for, and whoever's gifted, not in order, and off the road to the gate. Never inside the wall. */
	static boolean shoots(ServerLevel level, LivingEntity machine, ServerPlayer player) {
		Country land = SparedPlan.now();
		if (land == null || player.isCreative() || player.isSpectator() || !player.isAlive() || inside(land, player.getX(), player.getZ())) {
			return false;
		}
		if (SparedFolk.hates(level, Side.EAST, player, level.getGameTime())) {
			return true;
		}
		return !papers(player, SparedBook.of(player)) && (player.getY() > machine.getY() + HIGH || !land.road(player.getX(), player.getZ(), ROAD));
	}

	/** Inside the city's wall. */
	static boolean inside(Country land, double x, double z) {
		BlockPos city = land.at(Place.CITY);
		double dx = x - city.getX(), dz = z - city.getZ();
		return Math.abs(dx) < SparedDraw.WALL_X && dz > SparedDraw.WALL_N && dz < SparedDraw.WALL_S;
	}

	static void broken(ServerLevel level, SparedMachine machine) {
		OUT.forEach((i, m) -> {
			if (m == machine) {
				SparedBook.write(level, book -> book.putLong(MACHINE + i, level.getGameTime() + MENDED));
			}
		});
	}

	private static void machines(ServerLevel level, Country land, long time) {
		BlockPos city = land.at(Place.CITY);
		boolean near = level.players().stream().anyMatch(p -> !p.isSpectator() && Math.hypot(p.getX() - city.getX(), p.getZ() - city.getZ()) < SparedDraw.WALL_X + 80.0);
		int[][] spots = SparedDraw.machines();
		for (int i = 0; i < spots.length; i++) {
			SparedMachine out = OUT.get(i);
			if (out != null && (out.isRemoved() || !near)) {
				out.discard();
				OUT.remove(i);
				out = null;
			}
			BlockPos at = city.offset(spots[i][0], SparedFolk.ground(level, land, Place.CITY) + 2, spots[i][1]);
			if (out == null && near && level.isLoaded(at) && SparedBook.read(level).getLongOr(MACHINE + i, 0L) <= time) {
				SparedMachine machine = new SparedMachine(MACHINE_TYPE, level);
				machine.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 90.0F, 0.0F);
				machine.setYHeadRot(90.0F);
				machine.setPersistenceRequired();
				if (level.addFreshEntity(machine)) {
					OUT.put(i, machine);
				}
			}
		}
	}

	// ---------------------------------------------------------------- the seer

	/** Whether the seer's about: they only work after dark. */
	static boolean seerUp(ServerLevel level) {
		return level.isDarkOutside();
	}

	private static void seer(ServerLevel level, long time) {
		PathfinderMob seer = SparedFolk.about("seer");
		if (seer == null) {
			LOOKED.clear();
			return;
		}
		for (ServerPlayer player : level.players()) {
			UUID id = player.getUUID();
			boolean near = !player.isCreative() && !player.isSpectator() && player.distanceToSqr(seer) < LOOKS * LOOKS && seer.hasLineOfSight(player) && SEEN.getOrDefault(id, 0L) <= time;
			if (!near) {
				LOOKED.remove(id);
				continue;
			}
			int looked = LOOKED.merge(id, 5, Integer::sum);
			seer.getNavigation().stop();
			seer.getLookControl().setLookAt(player, 40.0F, 40.0F);
			level.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getEyeY() + 0.4, player.getZ(), 3, 0.3, 0.2, 0.3, 0.2);
			if (looked == 5) {
				SparedLaw.say(player, "looked_into", ChatFormatting.LIGHT_PURPLE);
			}
			if (looked >= LOOKING) {
				LOOKED.remove(id);
				SEEN.put(id, time + AGAIN);
				look(level, player, seer);
			}
		}
	}

	/** The seer has had their look. */
	static void look(ServerLevel level, ServerPlayer player, LivingEntity seer) {
		if (PowersCompat.mindClosed(player)) {
			PowersCompat.mindRefused(level, player);
			SparedTalk.tell(level, player, seer, "seer.shut");
			return;
		}
		Standing now = SparedBook.of(player);
		if (now.wanted || now.side == Side.WEST || !now.signed && SparedLaw.gifted(player)) {
			// (forged papers don't help: it isn't the papers they read)
			tear(now);
			now.wanted = true;
			now.save(player);
			SparedTalk.tell(level, player, seer, now.side == Side.WEST ? "seer.west" : "seer.gift");
			return;
		}
		// nothing in yours: something out of somebody else's comes out instead
		int n = now.rest().getIntOr("wanders", 0);
		now.rest().putInt("wanders", n + 1);
		now.save(player);
		SparedTalk.tell(level, player, seer, "seer.wanders." + n % WANDERS);
	}

	static void tick(ServerLevel level, Country land) {
		long time = level.getGameTime();
		if (time % 20L == 3L) {
			machines(level, land, time);
		}
		if (time % 5L == 1L) {
			seer(level, time);
		}
	}

	static void home() {
		OUT.values().forEach(SparedMachine::discard);
		OUT.clear();
		LOOKED.clear();
	}
}
