package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Hull;
import com.jaymoskingdoms.sailing.Ship;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A ship going down (Andy's pick, 2026-12-30): one night under the Reef King's sky, off a coast near whoever his drakes are after, a
 * merchantman lies with her lamps lit and her hold filling, his drakes at her masts and her people shut in below. Jaymo's Powers begins and
 * ends it ({@code ShellThings}, by reflection) and sends the drakes; this is the ship and the people. Take somebody by the hand below and
 * they come with you: into your boat if there's room in it, or swimming after you. On dry land they're safe. She goes under after
 * {@link #SINKS} ticks; whoever's still in her then is in the water, and at dawn the sea puts anybody left ashore: nobody drowns.
 */
public final class ShellWreck {
	// ---- tuning ----
	/** How far off she lies (blocks), how long till she goes under (ticks), and how many are aboard. */
	private static final int OFF = 110, LEAST = 3, MOST = 6;
	static final int SINKS = 5400;
	/** How often her hold takes more water, and her lamps flare for the shore to see (ticks). */
	private static final int FILLS = 60, FLARES = 140;
	/** How near they keep, how far behind they give up following, and how fast they swim (blocks, blocks a tick). */
	private static final double KEEPS = 2.4, LOSES = 40.0, SWIM = 0.16;
	private static final String TAG = "jaymoskingdoms_shell_wreck";
	private static final int LAMP = 0xFFB45A;

	private static @Nullable Ship ship;
	private static @Nullable ServerLevel sea;
	private static long since;
	private static int more;
	/** Everybody who was aboard and isn't ashore yet, and whom they're following. */
	private static final Map<UUID, UUID> FOLLOWS = new HashMap<>();
	private static final List<Villager> PEOPLE = new ArrayList<>();

	private ShellWreck() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.entityTags().contains(TAG) && !PEOPLE.contains(v)) {
				// (left from before the server stopped: they're anybody now)
				v.removeTag(TAG);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forget());
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer by && !player.isSpectator() && entity instanceof Villager v && PEOPLE.contains(v)) {
				takes(by, v);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	private static void forget() {
		ship = null;
		sea = null;
		FOLLOWS.clear();
		PEOPLE.clear();
	}

	/** Called by Powers (reflection): she's off the coast near {@code at}. False if there's no open sea there. */
	public static boolean begins(ServerLevel level, Vec3 at, int night) {
		if (ship != null && !ship.isRemoved() && !PEOPLE.isEmpty()) {
			return false;
		}
		forget();
		BlockPos water = Fleet.openSea(level, BlockPos.containing(at), OFF, 80, level.getRandom());
		return water != null && launch(level, water, Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()), Math.min(MOST, LEAST + night / 2));
	}

	static boolean launch(ServerLevel level, BlockPos water, Direction bow, int many) {
		Fleet.Look look = new Fleet.Look(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_LOG, Blocks.WOOL.pick(DyeColor.WHITE), Blocks.WOOL.pick(DyeColor.BLUE));
		BlockPos helm = Fleet.lay(level, Fleet.Rig.COG, look, water, bow, new ArrayList<>());
		Ship laid = helm == null ? null : Fleet.castOff(level, helm);
		if (laid == null) {
			return false;
		}
		ship = laid;
		sea = level;
		since = level.getGameTime();
		more = 0;
		laid.rideAtAnchor(24_000);
		List<Vec3> below = below(laid);
		for (int i = 0; i < many && !below.isEmpty(); i++) {
			Vec3 in = laid.position();
			// (MCA's people, with MCA: it never swaps a plain villager made here for one of its own)
			Villager v = McaCompat.newVillager(level, in);
			if (v == null) {
				continue;
			}
			v.snapTo(in.x, in.y + 1.0, in.z, 0.0F, 0.0F);
			v.finalizeSpawn(level, level.getCurrentDifficultyAt(water), EntitySpawnReason.EVENT, null);
			v.addTag(TAG);
			v.setPersistenceRequired();
			if (level.addFreshEntity(v)) {
				PEOPLE.add(v);
				laid.takeAboard(v, below.get(i % below.size()));
				v.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 24_000, 0, false, false));
			}
		}
		return !PEOPLE.isEmpty();
	}

	/** Places to stand in her under her deck, in no order (her deck, if she has no below). */
	private static List<Vec3> below(Ship laid) {
		Fleet.Stations stations = Fleet.stations(laid);
		double deck = stations.deck().stream().mapToDouble(at -> at.y).min().orElse(Double.MAX_VALUE);
		List<Vec3> out = new ArrayList<>(stations.ways().stream().filter(at -> at.y < deck - 0.5 && !stations.climbs().contains(com.jaymoskingdoms.sailing.Deck.cell(at))).toList());
		if (out.isEmpty()) {
			out.addAll(stations.deck());
		}
		Collections.shuffle(out, new Random(laid.getId()));
		return out;
	}

	/** Called by Powers (reflection): the top of her tallest mast, for his drakes, or null. */
	public static @Nullable Vec3 mast() {
		Hull h = ship == null || ship.isRemoved() ? null : ship.hull();
		return h == null ? null : ship.position().add(0.0, h.maxY - h.minY, 0.0);
	}

	/** Called by Powers (reflection), every tick of it: false once nobody's left to get ashore. */
	public static boolean tick(ServerLevel level) {
		PEOPLE.removeIf(v -> v.isRemoved() || !v.isAlive());
		if (PEOPLE.isEmpty() || sea != level) {
			return false;
		}
		long t = level.getGameTime() - since;
		if (ship != null && !ship.isRemoved() && !ship.foundering()) {
			sinks(level, ship, t);
		}
		if (t % 5 == 0) {
			for (Villager v : new ArrayList<>(PEOPLE)) {
				follows(level, v);
			}
		}
		return !PEOPLE.isEmpty();
	}

	private static void sinks(ServerLevel level, Ship ship, long t) {
		Hull h = ship.hull();
		if (h == null) {
			return;
		}
		if (t % FILLS == 0) {
			// (it's all in by the time she goes)
			int want = (int) (h.holdSize() * Math.min(1.0, t / (double) SINKS) * 0.9);
			if (want > more) {
				ship.shipWater(want - more);
				more = want;
			}
			level.playSound(null, ship.getX(), ship.getY(), ship.getZ(), t < SINKS / 2 ? SoundEvents.AMBIENT_UNDERWATER_ENTER : SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
		}
		if (t % FLARES == 0) {
			Vec3 mast = mast();
			if (mast != null) {
				Fx.orb(level, mast, 1.6F, LAMP, 60);
				Fx.beam(level, mast, mast.add(0.0, 30.0, 0.0), 0.35F, LAMP, 50);
				level.playSound(null, mast.x, mast.y, mast.z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 5.0F, 0.7F);
			}
		}
		if (t >= SINKS) {
			ship.founder();
		}
	}

	private static void takes(ServerPlayer by, Villager v) {
		ServerLevel level = by.level();
		if (by.getUUID().equals(FOLLOWS.put(v.getUUID(), by.getUUID()))) {
			// (asked again: they let go of the boat, or get into it)
			if (v.getVehicle() instanceof AbstractBoat) {
				v.stopRiding();
				return;
			}
		} else {
			Speech.sayTo(level, v, by, Component.translatable("talk.jaymoskingdoms.shell_wreck.taken." + level.getRandom().nextInt(4)), 0xE8E0D0);
		}
		if (v.getVehicle() instanceof Ship) {
			v.stopRiding();
			v.teleportTo(by.getX(), by.getY(), by.getZ());
		}
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.1F);
	}

	private static void follows(ServerLevel level, Villager v) {
		if (ashore(level, v)) {
			safe(level, v);
			return;
		}
		if (v.getVehicle() instanceof Ship) {
			return;
		}
		v.setAirSupply(v.getMaxAirSupply());
		UUID id = FOLLOWS.get(v.getUUID());
		ServerPlayer lead = id == null ? null : level.getServer().getPlayerList().getPlayer(id);
		if (lead == null || lead.level() != level || !lead.isAlive() || lead.distanceTo(v) > LOSES) {
			floats(v);
			return;
		}
		if (lead.getVehicle() instanceof AbstractBoat boat) {
			if (v.getVehicle() == null && boat.getPassengers().size() < 2 && v.distanceTo(boat) < 4.0F) {
				v.startRiding(boat, true, false);
			}
		} else if (v.getVehicle() instanceof AbstractBoat) {
			// (whoever rowed them has got out: so do they)
			v.stopRiding();
		}
		if (v.getVehicle() != null) {
			return;
		}
		Vec3 way = lead.position().subtract(v.position());
		if (v.isInWater()) {
			Vec3 flat = way.multiply(1.0, 0.0, 1.0);
			Vec3 go = flat.length() < KEEPS ? Vec3.ZERO : flat.normalize().scale(SWIM);
			v.setDeltaMovement(go.x, Math.clamp(way.y * 0.1 + 0.04, -0.1, 0.12), go.z);
			v.syncVelocity = true;
			v.getLookControl().setLookAt(lead);
		} else if (way.length() > KEEPS) {
			v.getNavigation().moveTo(lead, 0.9);
		}
	}

	private static void floats(Villager v) {
		if (v.isInWater()) {
			v.setDeltaMovement(v.getDeltaMovement().multiply(0.6, 0.0, 0.6).add(0.0, v.isUnderWater() ? 0.12 : 0.02, 0.0));
			v.syncVelocity = true;
		}
	}

	/** On dry ground, and not a deck. */
	private static boolean ashore(ServerLevel level, Villager v) {
		return v.getVehicle() == null && !v.isInWater() && v.onGround() && com.jaymoskingdoms.sailing.Ships.aboard(v) == null
			&& level.getFluidState(v.blockPosition().below()).isEmpty() && level.getFluidState(v.blockPosition().below(2)).isEmpty();
	}

	private static void safe(ServerLevel level, Villager v) {
		PEOPLE.remove(v);
		UUID id = FOLLOWS.remove(v.getUUID());
		v.removeTag(TAG);
		v.removeEffect(MobEffects.WATER_BREATHING);
		if (id != null && level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer by && by.level() == level && by.distanceTo(v) < LOSES) {
			Speech.sayTo(level, v, by, Component.translatable("talk.jaymoskingdoms.shell_wreck.safe." + level.getRandom().nextInt(4)), 0xE8E0D0);
			for (ItemStack fare : Money.stacks(level, v.blockPosition(), Money.worth(2 + level.getRandom().nextInt(4)))) {
				v.spawnAtLocation(level, fare);
			}
			Powers.saved(v, by);
		}
	}

	/** Called by Powers (reflection): dawn, or the sky has broken. Whoever isn't ashore is put there; a ship still up is anybody's. */
	public static void ends(ServerLevel level) {
		for (Villager v : new ArrayList<>(PEOPLE)) {
			if (v.isRemoved()) {
				continue;
			}
			v.stopRiding();
			v.removeTag(TAG);
			v.removeEffect(MobEffects.WATER_BREATHING);
			BlockPos land = land(level, v.blockPosition());
			if (land == null && level.getNearestPlayer(v, -1.0) instanceof Player near) {
				// (too far out for any ground to be loaded: wherever somebody is)
				land = land(level, near.blockPosition());
			}
			if (land == null) {
				v.discard();
			} else {
				v.teleportTo(land.getX() + 0.5, land.getY(), land.getZ() + 0.5);
				level.sendParticles(ParticleTypes.SPLASH, v.getX(), v.getY() + 0.3, v.getZ(), 12, 0.3, 0.1, 0.3, 0.05);
			}
		}
		forget();
	}

	/** The nearest dry ground to {@code from} that's loaded, or null. */
	private static @Nullable BlockPos land(ServerLevel level, BlockPos from) {
		for (int r = 6; r <= OFF + 40; r += 6) {
			for (int i = 0; i < 24; i++) {
				double turn = Math.PI * 2.0 * i / 24.0;
				BlockPos at = from.offset((int) Math.round(Math.cos(turn) * r), 0, (int) Math.round(Math.sin(turn) * r));
				if (level.isPositionEntityTicking(at)) {
					BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
					if (level.getFluidState(top.below()).isEmpty() && level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP)) {
						return top;
					}
				}
			}
		}
		return null;
	}

	/** Jaymo's Powers' thanks for it ({@code HollowSapling}), looked up once. */
	private static final class Powers {
		private static final java.lang.invoke.@Nullable MethodHandle SAVED = find();

		private static java.lang.invoke.@Nullable MethodHandle find() {
			try {
				return java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.web.HollowSapling"), "saved",
					java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.Mob.class, ServerPlayer.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				return null;
			}
		}

		static void saved(Entity who, ServerPlayer by) {
			if (SAVED != null) {
				try {
					SAVED.invokeExact((net.minecraft.world.entity.Mob) who, by);
				} catch (Throwable e) {
					JaymosKingdoms.LOGGER.warn("Couldn't thank them for {}", who, e);
				}
			}
		}
	}

	/** (For the tests.) Who's still aboard or in the water. */
	static List<Villager> people() {
		return List.copyOf(PEOPLE);
	}

	static @Nullable Ship ship() {
		return ship;
	}
}
