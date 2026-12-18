package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.core.InWorld;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.TakenCare;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigFrame;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The future's wakeups (Andy, 2026-12-18: "new wakeups, at least three, found by the Omen, rebels, or captured and
 * experimented on by the frostborn, (frostborn heritage players are recruited and given gear)"; then "not new life stories,
 * roll wakeups", "add all 5"). Left for dead or knocked out cold in the future with no other player within
 * {@link #HELP_RANGE} to carry you, you don't come round where you fell: someone pulls you off the street
 * ({@link Mortality#WAKEUPS}, asked before captors, cells and villages).
 * <p>
 * Which one: whoever downed you decides when it fits (a trooper takes you to its outpost's lab, a raider digs you out and
 * says you owe them). Otherwise it's a roll of the five, each only where there's a camp of its people loaded near, leaning
 * {@link #NEAREST_LEAN} toward the crew camped nearest:
 * <ul>
 * <li><b>Found by an Omen</b> ({@code future_omen}): you come round in the Omen's spare seat as it fights its way through the
 * dead toward the nearest holdout camp, 30 to 60 s awake ({@link #RIDE_MIN}, {@link #RIDE_MAX}); you can look round and
 * shoot from the seat. It sets you down on the camp's roof; its pilot stays at the camp with the Omen (a named pilot,
 * {@link FutureOmenPilots}), and the holdouts start at half the trust it takes to join ({@link #HALF_JOIN}).</li>
 * <li><b>Taken in by the rebels</b> ({@code future_militia}): you wake in a militia camp as a recruit with a rifle the militia
 * carry and a few magazines, militia trust at half the join mark; the raiders mark you a little ({@link #RAIDER_MARK}).</li>
 * <li><b>The Frostborn lab</b> ({@code future_lab}): you wake strapped down on a trooper outpost's roof, your gear in two
 * barrels beside you, with a lasting change rolled from their tests ({@link #LAB}: a Rig piece grafted on, cold-proof skin,
 * or a scar and a weakness). Struggle free ({@link #HEAVES} heaves, the struggle keys); the alarm goes up and the troopers
 * hunt you till you're {@link #HUNT_CLEAR} blocks clear. Frostborn-blooded players roll half and half between this and
 * the recruit's wake ({@code future_recruit}): a cadet in a Hail Rig, troopers don't shoot them on sight, they can take
 * trooper work, and the other crews start below zero ({@link #RECRUIT_DISTRUST}).</li>
 * <li><b>Dug out by raiders</b> ({@code future_raiders}): you wake in their camp short about a quarter of your things
 * ({@link #CUT}, put in their stores) and owing them: batteries, iron or food in {@link #DEBT_DAYS} days. Paid, they're
 * friendly; not, and they mark you and send a party after you ({@link #COLLECT}).</li>
 * <li><b>A sweeper truck</b> ({@code future_truck}): you wake alone in the bay of a stalled white truck on the street, breaks
 * set and wounds dressed, and a Worky asks if you're okay, follows you a little way and pings toward the nearest camp
 * ({@link FutureWorky#guide}). The trucks are in the lore but had no model in the game, so this one is built of blocks.</li>
 * </ul>
 * You keep your things in all but the lab and the raiders'. No new powers come with any of them (Andy's x-chrono pick).
 * Cost: the wakeup is asked once per black; the ticking below runs every tick only while someone rides, is strapped, hunted
 * or guided (all small maps), and once every {@link #MARKS_EVERY} ticks over the players for the lab's marks.
 */
public final class FutureWakeups {
	// ---- tuning ----
	/** Another player this near (blocks) to carry them: no wakeup (they lie as before). */
	static final double HELP_RANGE = 64.0;
	/** A camp this far (blocks) from where they fell is near enough to be taken to. */
	static final double CAMP_RANGE = 260.0;
	/** Each wakeup's weight in the roll, and what the kind of the crew camped nearest gains. */
	static final int BASE_WEIGHT = 2, NEAREST_LEAN = 3;
	/** The Omen's ride: at least this long awake in the seat, at most this long, and never longer than this in all (ticks). */
	static final int RIDE_MIN = 20 * 30, RIDE_MAX = 20 * 60, RIDE_MOST = 20 * 150;
	/** The ride ends at the camp within this of its street spot (blocks); a foe farther than this from the mech is let go. */
	static final double RIDE_THERE = 12.0, RIDE_LEASH = 20.0;
	/** Resistance on the way: this many of the dead, this far ahead. */
	static final int RESIST_MIN = 3, RESIST_MAX = 5, RESIST_AHEAD_MIN = 14, RESIST_AHEAD_MAX = 22;
	/** Half the trust a crew wants before it takes you in. */
	static final int HALF_JOIN = FutureCrews.JOIN / 2;
	/** What taking the militia's rifle costs with the raiders. */
	static final int RAIDER_MARK = -4;
	/** A Frostborn recruit's start with every other crew: below zero. */
	static final int RECRUIT_DISTRUST = -6;
	/** Spare magazines the militia hand a recruit. */
	static final int MAGS = 3;
	/** Heaves to get out of the lab's straps; at most one counts each this many ticks. */
	static final int HEAVES = 12, HEAVE_GAP = 4;
	/** The troopers hunt one who broke out till they're this far (blocks) from the outpost; troopers this near them join in. */
	static final double HUNT_CLEAR = 100.0, HUNT_NEAR = 48.0;
	static final int HUNT_EVERY = 40;
	/** The scar: max health lost (points), and the limp (a share off walking speed). */
	static final double SCAR_HEALTH = -2.0, LIMP = -0.1;
	static final int MARKS_EVERY = 100;
	/** The raiders' cut of your things. */
	static final float CUT = 0.25F;
	/** The debt: due in this many days; what they want (item id, count). */
	static final int DEBT_DAYS = 2;
	static final String[][] DEBTS = {{"vectorbots:jacket_cell", "2"}, {"minecraft:iron_ingot", "8"}, {"minecraft:bread", "8"}};
	/** Unpaid: their trust drops to this, and a party of this many comes for it, this far out. */
	static final int LAPSED_TRUST = -12, COLLECT_MIN = 3, COLLECT_MAX = 5, COLLECT_FROM = 28, COLLECT_TO = 40;
	/** The Worky stays with you this long (ticks). */
	static final int GUIDE_TICKS = 20 * 60;
	/** The truck stands this far (blocks) from where you fell, at most. */
	static final int TRUCK_NEAR = 6, TRUCK_FAR = 24;
	/** Line counts (lang {@code talk.jaymospowers.wakeup.<key>.<n>}). */
	static final int LINES = 3;
	// ================================================================================================================

	/** Kinds of wakeup. */
	enum Kind {
		OMEN, MILITIA, LAB, RECRUIT, RAIDERS, TRUCK;

		String line() {
			return "future_" + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** A lab change you carry for good ({@code graft:<slot>}, {@code cold}, {@code scar}). Kept through death. */
	public static final AttachmentType<List<String>> LAB = AttachmentRegistry.create(JaymosPowers.id("future_lab_marks"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
	/** Strapped down in the lab: where (packed), for the client to send heaves. */
	public static final AttachmentType<Long> STRAPPED = AttachmentRegistry.create(JaymosPowers.id("future_strapped"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** Owed the raiders and didn't pay: a party comes the next time they're in the future. Kept through death. */
	public static final AttachmentType<Boolean> COLLECT = AttachmentRegistry.create(JaymosPowers.id("future_debt_collect"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** A grafted Rig piece (custom data flag). */
	static final String GRAFT = "jaymospowers_graft";
	/** A pilot who stays at a camp, and an Omen that stays below it (not swept away with the roaming ones). */
	public static final String CAMP_PILOT = "jaymospowers_camp_pilot", CAMP_OMEN = "jaymospowers_camp_omen";
	static final Identifier SCAR_ID = JaymosPowers.id("future_lab_scar"), LIMP_ID = JaymosPowers.id("future_lab_limp");

	/** The client's heave against the straps (the struggle keys). */
	public record Heave() implements CustomPacketPayload {
		public static final Type<Heave> TYPE = new Type<>(JaymosPowers.id("future_strap_heave"));
		public static final StreamCodec<ByteBuf, Heave> CODEC = StreamCodec.unit(new Heave());

		@Override
		public Type<Heave> type() {
			return TYPE;
		}
	}

	/** An Omen carrying one to a camp. */
	private static final class Ride {
		final UUID omen;
		final BlockPos fire, street;
		final long since;
		long awake = -1L;
		boolean resisted;

		Ride(UUID omen, BlockPos fire, BlockPos street, long since) {
			this.omen = omen;
			this.fire = fire;
			this.street = street;
			this.since = since;
		}
	}

	private static final Map<UUID, Ride> RIDES = new HashMap<>();
	/** Heaves so far against the straps, and when the last counted. */
	private static final Map<UUID, long[]> HEAVED = new HashMap<>();
	/** Broke out of the lab: the outpost's fire they're hunted from. */
	private static final Map<UUID, BlockPos> HUNTS = new HashMap<>();
	/** Said once they come round (a welcome, a debt, the Worky's question). */
	private static final Map<UUID, Consumer<ServerPlayer>> ON_WAKE = new HashMap<>();

	private FutureWakeups() {
	}

	static void init() {
		Mortality.WAKEUPS.add(FutureWakeups::wake);
		PayloadTypeRegistry.serverboundPlay().register(Heave.TYPE, Heave.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Heave.TYPE, (payload, context) -> heave(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(FutureWakeups::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RIDES.clear();
			HEAVED.clear();
			HUNTS.clear();
			ON_WAKE.clear();
		});
	}

	private static void forget(UUID id) {
		RIDES.remove(id);
		HEAVED.remove(id);
		HUNTS.remove(id);
		ON_WAKE.remove(id);
	}

	// ---------------------------------------------------------------- who has them

	/** {@link Mortality#WAKEUPS}: who in the future pulls {@code player} off the street, or null (anywhere else, a friend near, nobody). */
	static Mortality.@Nullable Taken wake(ServerPlayer player, @Nullable Entity by) {
		if (!(player.level() instanceof ServerLevel level) || level.dimension() != Future.FUTURE || MawHoldouts.in(level)
			|| player.isCreative() || player.isSpectator()) {
			return null;
		}
		for (Player other : level.players()) {
			if (other != player && other.isAlive() && !other.isSpectator() && other.distanceTo(player) <= HELP_RANGE) {
				return null;
			}
		}
		if (by == null) {
			by = player.getLastHurtByMob();
		}
		RandomSource random = level.getRandom();
		BlockPos at = player.blockPosition();
		Map<FutureCrews.Crew, FutureRoofs.Roof> near = new HashMap<>();
		FutureRoofs.Roof nearest = null;
		for (Map.Entry<Long, FutureRoofs.Roof> e : FutureRoofs.loaded()) {
			FutureRoofs.Roof roof = e.getValue();
			double d = horizontal(roof.fire(), at);
			if (roof.state() != FutureRoofs.HELD || d > CAMP_RANGE) {
				continue;
			}
			FutureRoofs.Roof had = near.get(roof.crewOf());
			if (had == null || horizontal(had.fire(), at) > d) {
				near.put(roof.crewOf(), roof);
			}
			if (nearest == null || horizontal(nearest.fire(), at) > d) {
				nearest = roof;
			}
		}
		Kind kind = null;
		if (FutureTroopers.is(by) && near.containsKey(FutureCrews.Crew.TROOPERS)) {
			kind = Kind.LAB;
		} else if (by != null && FutureCrews.of(by) == FutureCrews.Crew.RAIDERS && near.containsKey(FutureCrews.Crew.RAIDERS)) {
			kind = Kind.RAIDERS;
		}
		BlockPos truck = null;
		if (kind == null) {
			Map<Kind, Integer> weights = new HashMap<>();
			if (near.containsKey(FutureCrews.Crew.HOLDOUT)) {
				weights.put(Kind.OMEN, BASE_WEIGHT);
			}
			if (near.containsKey(FutureCrews.Crew.MILITIA)) {
				weights.put(Kind.MILITIA, BASE_WEIGHT);
			}
			if (near.containsKey(FutureCrews.Crew.TROOPERS)) {
				weights.put(Kind.LAB, BASE_WEIGHT);
			}
			if (near.containsKey(FutureCrews.Crew.RAIDERS)) {
				weights.put(Kind.RAIDERS, BASE_WEIGHT);
			}
			truck = truckSpot(level, at, random);
			if (truck != null) {
				weights.put(Kind.TRUCK, BASE_WEIGHT);
			}
			if (nearest != null) {
				Kind lean = switch (nearest.crewOf()) {
					case HOLDOUT -> Kind.OMEN;
					case MILITIA -> Kind.MILITIA;
					case RAIDERS -> Kind.RAIDERS;
					case TROOPERS -> Kind.LAB;
				};
				weights.computeIfPresent(lean, (k, w) -> w + NEAREST_LEAN);
			}
			int total = weights.values().stream().mapToInt(Integer::intValue).sum();
			if (total <= 0) {
				return null;
			}
			int roll = random.nextInt(total);
			for (Map.Entry<Kind, Integer> e : weights.entrySet()) {
				roll -= e.getValue();
				if (roll < 0) {
					kind = e.getKey();
					break;
				}
			}
		}
		if (kind == Kind.LAB && ZFighterLineage.of(player) == ZFighterLineage.FROST && random.nextBoolean()) {
			kind = Kind.RECRUIT;
		}
		if (kind == null) {
			return null;
		}
		return switch (kind) {
			case OMEN -> omen(level, player, at, near.get(FutureCrews.Crew.HOLDOUT));
			case MILITIA -> militia(level, near.get(FutureCrews.Crew.MILITIA), random);
			case LAB -> lab(level, near.get(FutureCrews.Crew.TROOPERS), random);
			case RECRUIT -> recruit(level, near.get(FutureCrews.Crew.TROOPERS), random);
			case RAIDERS -> raiders(level, near.get(FutureCrews.Crew.RAIDERS), random);
			case TRUCK -> truck == null ? null : truck(level, truck, near.values(), at);
		};
	}

	private static double horizontal(BlockPos a, BlockPos b) {
		return Math.sqrt(Mth.square(a.getX() - b.getX()) + Mth.square(a.getZ() - b.getZ()));
	}

	private static Mortality.Taken taken(BlockPos at, Kind kind, Consumer<ServerPlayer> then) {
		return new Mortality.Taken(GlobalPos.of(Future.FUTURE, at.immutable()), kind.line(), then);
	}

	// ---------------------------------------------------------------- an Omen

	private static Mortality.Taken omen(ServerLevel level, ServerPlayer player, BlockPos at, FutureRoofs.Roof camp) {
		BlockPos fire = camp.fire();
		BlockPos street = streetSpot(level, camp);
		return taken(at, Kind.OMEN, p -> {
			tend(p, TakenCare.VILLAGE, "sheltered");
			RandomSource random = level.getRandom();
			FutureOmen omen = (random.nextBoolean() ? FutureOmens.OMEN_RED : FutureOmens.OMEN_BLUE).create(level, EntitySpawnReason.EVENT);
			if (omen == null) {
				return;
			}
			Vec3 from = p.position();
			omen.snapTo(from.x, from.y, from.z, (float)Math.toDegrees(Math.atan2(-(fire.getX() - from.x), fire.getZ() - from.z)), 0.0F);
			omen.setPersistenceRequired();
			level.addFreshEntity(omen);
			FutureWorky worky = FutureOmens.WORKY.create(level, EntitySpawnReason.EVENT);
			if (worky != null) {
				worky.snapTo(from.x + 1.0, from.y + 5.0, from.z, 0.0F, 0.0F);
				worky.follow(omen);
				level.addFreshEntity(worky);
			}
			p.startRiding(omen, true, true);
			RIDES.put(p.getUUID(), new Ride(omen.getUUID(), fire, street, level.getGameTime()));
		});
	}

	/** A spot on the street beside {@code camp}'s building, for its Omen to stand guard (else under its fire). */
	private static BlockPos streetSpot(ServerLevel level, FutureRoofs.Roof camp) {
		int y = camp.street();
		int midX = camp.fire().getX(), midZ = camp.fire().getZ();
		int[][] sides = {{camp.min().getX() - 3, midZ}, {camp.max().getX() + 3, midZ}, {midX, camp.min().getZ() - 3}, {midX, camp.max().getZ() + 3}};
		for (int[] s : sides) {
			for (int dy = -1; dy <= 2; dy++) {
				if (level.getChunkSource().getChunkNow(s[0] >> 4, s[1] >> 4) != null && FutureRoofs.stand(level, s[0], y + dy, s[1])) {
					return new BlockPos(s[0], y + dy, s[1]);
				}
			}
		}
		return new BlockPos(midX, y, midZ);
	}

	/** Every tick: the mech heads for the camp, fights what's in the way, and sets them down there. */
	private static void ride(MinecraftServer server) {
		ServerLevel level = server.getLevel(Future.FUTURE);
		for (Iterator<Map.Entry<UUID, Ride>> it = RIDES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Ride> e = it.next();
			Ride r = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (level == null || player == null || !player.isAlive() || !(level.getEntity(r.omen) instanceof FutureOmen omen) || !omen.isAlive()) {
				// the mech went down (or they did): out of the seat, theirs to make the camp
				if (player != null && player.getVehicle() instanceof FutureOmen) {
					player.stopRiding();
				}
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			boolean awake = !Downed.isDowned(player) || Downed.awake(player);
			boolean riding = player.getVehicle() == omen;
			if (!riding && player.level() == level && (r.awake < 0L || now - r.awake < 10L) && player.distanceTo(omen) < 8.0) {
				// out cold, or just come round (the knock-out's end takes them off what they rode): back in the seat
				player.startRiding(omen, true, true);
				riding = player.getVehicle() == omen;
			}
			if (awake && r.awake < 0L) {
				r.awake = now;
				InWorld.say(omen, line(level, "omen_seat"), 0xFFFFFF, 12.0, line(level, "omen_seat"));
			}
			if (r.awake >= 0L && !r.resisted && now - r.awake > 60L) {
				r.resisted = true;
				resist(level, omen, r.street);
			}
			if (now % 10 == 0) {
				LivingEntity foe = omen.getTarget();
				if (foe != null && foe.distanceTo(omen) > RIDE_LEASH) {
					omen.setTarget(null);
					foe = null;
				}
				if (foe == null) {
					omen.getNavigation().moveTo(r.street.getX() + 0.5, r.street.getY(), r.street.getZ() + 0.5, 1.1);
				}
			}
			long awakeFor = r.awake < 0L ? 0L : now - r.awake;
			boolean there = omen.position().distanceTo(Vec3.atBottomCenterOf(r.street)) <= RIDE_THERE;
			if (awakeFor >= RIDE_MIN && there || awakeFor >= RIDE_MAX || now - r.since >= RIDE_MOST) {
				it.remove();
				arrive(level, player, omen, r, riding);
			}
		}
	}

	/** On the way: a pack of the dead between the mech and the camp. */
	private static void resist(ServerLevel level, FutureOmen omen, BlockPos toward) {
		RandomSource random = level.getRandom();
		Vec3 dir = Vec3.atBottomCenterOf(toward).subtract(omen.position()).multiply(1.0, 0.0, 1.0);
		if (dir.lengthSqr() < 1.0) {
			return;
		}
		dir = dir.normalize();
		double ahead = RESIST_AHEAD_MIN + random.nextInt(RESIST_AHEAD_MAX - RESIST_AHEAD_MIN + 1);
		Vec3 mid = omen.position().add(dir.scale(ahead));
		int count = RESIST_MIN + random.nextInt(RESIST_MAX - RESIST_MIN + 1);
		for (int i = 0; i < count; i++) {
			int x = Mth.floor(mid.x) + random.nextInt(7) - 3, z = Mth.floor(mid.z) + random.nextInt(7) - 3;
			if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
				continue;
			}
			net.minecraft.world.entity.monster.zombie.Zombie dead = FutureFerals.spawn(level, x, FutureStreets.street(level, x, z), z, random);
			if (dead != null) {
				dead.setTarget(omen);
			}
		}
	}

	/** At the camp (or out of time): the mech below, the pilot up on the roof with them, and the holdouts warming to them. */
	private static void arrive(ServerLevel level, ServerPlayer player, FutureOmen omen, Ride r, boolean riding) {
		RandomSource random = level.getRandom();
		BlockPos street = r.street;
		omen.getNavigation().stop();
		omen.teleportTo(street.getX() + 0.5, street.getY(), street.getZ() + 0.5);
		omen.setHomeTo(street, 10);
		omen.addTag(CAMP_OMEN);
		FutureRoofs.Roof camp = FutureRoofs.at(r.fire);
		BlockPos roofSpot = camp == null ? r.fire.above() : campSpot(level, camp, random, 2, 5);
		if (riding) {
			player.stopRiding();
			player.teleportTo(level, roofSpot.getX() + 0.5, roofSpot.getY(), roofSpot.getZ() + 0.5, Set.of(), player.getYRot(), 0.0F, true);
			player.resetFallDistance();
		}
		BlockPos pilotAt = camp == null ? roofSpot : campSpot(level, camp, random, 2, 5);
		LivingEntity pilot = FutureOmenPilots.spawn(level, Vec3.atBottomCenterOf(pilotAt), random.nextFloat() * 360.0F);
		if (pilot != null) {
			pilot.addTag(CAMP_PILOT);
			if (pilot instanceof Mob mob) {
				mob.setPersistenceRequired();
				mob.setHomeTo(r.fire, 6);
			}
			InWorld.say(pilot, line(level, "omen_down"), 0xFFFFFF, 12.0, line(level, "omen_down"));
		}
		int have = FutureCrews.trust(player, FutureCrews.Crew.HOLDOUT);
		if (have < HALF_JOIN) {
			FutureCrews.earn(level, player, FutureCrews.Crew.HOLDOUT, HALF_JOIN - have, null);
		}
		JaymosPowers.LOGGER.info("{} was set down at a holdout camp by an Omen", player.getScoreboardName());
	}

	// ---------------------------------------------------------------- the militia

	private static Mortality.Taken militia(ServerLevel level, FutureRoofs.Roof camp, RandomSource random) {
		BlockPos at = campSpot(level, camp, random, 2, 5);
		return taken(at, Kind.MILITIA, p -> {
			tend(p, TakenCare.VILLAGE, "sheltered");
			give(p, rifle(random));
			int have = FutureCrews.trust(p, FutureCrews.Crew.MILITIA);
			if (have < HALF_JOIN) {
				FutureCrews.earn(level, p, FutureCrews.Crew.MILITIA, HALF_JOIN - have, null);
			}
			FutureCrews.earn(level, p, FutureCrews.Crew.RAIDERS, RAIDER_MARK, null);
			whenAwake(p, q -> {
				Mob man = FutureRoofs.nearestPerson(level, camp, q.position());
				if (man != null) {
					InWorld.say(man, line(level, "militia"), 0xFFFFFF, 12.0, line(level, "militia"));
				}
			});
		});
	}

	/** A rifle the militia carry, loaded, and a few magazines' rounds. */
	private static List<ItemStack> rifle(RandomSource random) {
		FutureGuns.Gun[] rifles = java.util.Arrays.stream(FutureGuns.MODERN).filter(g -> g.kind() == FutureGuns.RIFLE).toArray(FutureGuns.Gun[]::new);
		FutureGuns.Gun pick = rifles[random.nextInt(rifles.length)];
		List<ItemStack> kit = new ArrayList<>();
		ItemStack gun = TaczGuns.modernGun(pick.id().substring("tacz:".length()), pick.magazine());
		if (!gun.isEmpty()) {
			kit.add(gun);
			int rounds = pick.magazine() * MAGS;
			while (rounds > 0) {
				ItemStack ammo = TaczGuns.modernAmmo(pick.ammo(), 1);
				if (ammo.isEmpty()) {
					break;
				}
				int n = Math.min(rounds, ammo.getMaxStackSize());
				ammo.setCount(n);
				kit.add(ammo);
				rounds -= n;
			}
		}
		return kit;
	}

	// ---------------------------------------------------------------- the Frostborn

	private static Mortality.Taken lab(ServerLevel level, FutureRoofs.Roof camp, RandomSource random) {
		BlockPos[] spot = labSpot(level, camp, random);
		BlockPos at = spot[0];
		return taken(at, Kind.LAB, p -> {
			tend(p, TakenCare.REALM_POOR, "jailed");
			// their things into the lockers beside the table
			List<BlockPos> lockers = new ArrayList<>();
			for (int i = 1; i < spot.length; i++) {
				if (spot[i] != null) {
					level.setBlock(spot[i], Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), 3);
					lockers.add(spot[i]);
				}
			}
			stow(level, p, lockers);
			String mark = roll(p, random);
			if (mark != null) {
				List<String> marks = new ArrayList<>(p.getAttachedOrElse(LAB, List.of()));
				marks.add(mark);
				p.setAttached(LAB, marks);
				keepMarks(p);
			}
			p.setAttached(STRAPPED, at.asLong());
			HEAVED.remove(p.getUUID());
			whenAwake(p, q -> q.sendOverlayMessage(Component.translatable("hud.jaymospowers.future.strapped")));
			JaymosPowers.LOGGER.info("{} woke in a trooper outpost's lab ({})", p.getScoreboardName(), mark);
		});
	}

	/** Where the table goes on the outpost's roof, and two lockers beside it (either may be null). */
	private static BlockPos[] labSpot(ServerLevel level, FutureRoofs.Roof camp, RandomSource random) {
		int y = camp.top();
		for (int t = 0; t < 40; t++) {
			int r = 3 + random.nextInt(5);
			double a = random.nextDouble() * Math.PI * 2.0;
			int x = camp.fire().getX() + Mth.floor(Math.cos(a) * r), z = camp.fire().getZ() + Mth.floor(Math.sin(a) * r);
			if (!camp.over(x, z) || !FutureRoofs.stand(level, x, y, z)) {
				continue;
			}
			List<BlockPos> beside = new ArrayList<>();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = new BlockPos(x, y, z).relative(d);
				if (camp.over(b.getX(), b.getZ()) && FutureRoofs.stand(level, b.getX(), y, b.getZ()) && beside.size() < 2) {
					beside.add(b);
				}
			}
			if (beside.size() == 2) {
				return new BlockPos[] {new BlockPos(x, y, z), beside.get(0), beside.get(1)};
			}
		}
		return new BlockPos[] {campSpot(level, camp, random, 3, 6), null, null};
	}

	/** Everything they carry, worn and held, into {@code lockers} (what won't fit falls by them). */
	private static void stow(ServerLevel level, ServerPlayer player, List<BlockPos> lockers) {
		Inventory inv = player.getInventory();
		List<Container> boxes = new ArrayList<>();
		for (BlockPos p : lockers) {
			if (level.getBlockEntity(p) instanceof Container box) {
				boxes.add(box);
			}
		}
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.removeItemNoUpdate(i);
			if (stack.isEmpty()) {
				continue;
			}
			for (Container box : boxes) {
				stack = into(box, stack);
				if (stack.isEmpty()) {
					break;
				}
			}
			if (!stack.isEmpty()) {
				player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		for (Container box : boxes) {
			box.setChanged();
		}
	}

	/** Puts {@code stack} in the first empty slot of {@code box}; what's left (nothing, or all of it). */
	private static ItemStack into(Container box, ItemStack stack) {
		for (int s = 0; s < box.getContainerSize(); s++) {
			if (box.getItem(s).isEmpty()) {
				box.setItem(s, stack);
				return ItemStack.EMPTY;
			}
		}
		return stack;
	}

	/** The lab's test: one of the three it hasn't already left on them (null if all three are on them already). */
	private static @Nullable String roll(ServerPlayer player, RandomSource random) {
		List<String> had = player.getAttachedOrElse(LAB, List.of());
		List<String> can = new ArrayList<>();
		if (had.stream().noneMatch(m -> m.startsWith("graft:"))) {
			Rig.Piece piece = Rig.Piece.values()[random.nextInt(Rig.Piece.values().length)];
			can.add("graft:" + piece.name().toLowerCase(java.util.Locale.ROOT));
		}
		if (!had.contains("cold")) {
			can.add("cold");
		}
		if (!had.contains("scar")) {
			can.add("scar");
		}
		return can.isEmpty() ? null : can.get(random.nextInt(can.size()));
	}

	/** {@code player} carries the lab's cold-proofing: no freezing, and the cold doesn't hold back their breath. */
	public static boolean coldProof(Entity entity) {
		return entity instanceof Player player && player.getAttachedOrElse(LAB, List.of()).contains("cold");
	}

	/** Strapped down in the lab (the troopers leave them be till they're out). */
	public static boolean strapped(Entity entity) {
		return entity instanceof Player player && player.hasAttached(STRAPPED);
	}

	/** A heave against the straps: enough, and they're out, and the alarm goes up. */
	private static void heave(ServerPlayer player) {
		Long at = player.getAttached(STRAPPED);
		if (at == null || !(player.level() instanceof ServerLevel level) || Downed.isDowned(player) && !Downed.awake(player)) {
			return;
		}
		long now = level.getGameTime();
		long[] h = HEAVED.computeIfAbsent(player.getUUID(), k -> new long[] {0L, 0L});
		if (now - h[1] < HEAVE_GAP) {
			return;
		}
		h[1] = now;
		h[0]++;
		level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 0.7F + level.getRandom().nextFloat() * 0.3F);
		player.sendOverlayMessage(Component.translatable("hud.jaymospowers.future.straps", (int)h[0], HEAVES));
		if (h[0] < HEAVES) {
			return;
		}
		player.removeAttached(STRAPPED);
		HEAVED.remove(player.getUUID());
		FutureRoofs.Roof outpost = FutureRoofs.at(BlockPos.of(at));
		BlockPos fire = outpost == null ? BlockPos.of(at) : outpost.fire();
		HUNTS.put(player.getUUID(), fire);
		level.playSound(null, fire, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 2.0F, 1.2F);
		level.playSound(null, fire, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.5F, 1.0F);
		for (Mob man : level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(HUNT_NEAR), FutureTroopers::is)) {
			man.setTarget(player);
		}
		Mob shout = null;
		for (Mob man : level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(HUNT_NEAR), FutureTroopers::is)) {
			if (shout == null || man.distanceToSqr(player) < shout.distanceToSqr(player)) {
				shout = man;
			}
		}
		if (shout != null) {
			InWorld.say(shout, line(level, "alarm"), 0xFFFFFF, 24.0, line(level, "alarm"));
		}
		JaymosPowers.LOGGER.info("{} broke out of a trooper outpost's lab", player.getScoreboardName());
	}

	/** Strapped: kept on the table. Hunted: the outpost's troopers after them till they're clear. */
	private static void hold(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long at = player.getAttached(STRAPPED);
			if (at == null) {
				continue;
			}
			Vec3 spot = Vec3.atBottomCenterOf(BlockPos.of(at));
			if (player.level().dimension() != Future.FUTURE || !player.isAlive()) {
				// (left the future some other way, or died there: the straps don't follow)
				player.removeAttached(STRAPPED);
				continue;
			}
			if (player.position().distanceToSqr(spot) > 0.25) {
				player.teleportTo(spot.x, spot.y, spot.z);
			}
			player.setDeltaMovement(Vec3.ZERO);
		}
		if (HUNTS.isEmpty() || server.getTickCount() % HUNT_EVERY != 0) {
			return;
		}
		ServerLevel level = server.getLevel(Future.FUTURE);
		for (Iterator<Map.Entry<UUID, BlockPos>> it = HUNTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, BlockPos> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (level == null || player == null || !player.isAlive() || player.level() != level
				|| horizontal(player.blockPosition(), e.getValue()) > HUNT_CLEAR) {
				it.remove();
				continue;
			}
			AABB round = player.getBoundingBox().inflate(HUNT_NEAR).minmax(new AABB(e.getValue()).inflate(HUNT_NEAR));
			for (Mob man : level.getEntitiesOfClass(Mob.class, round, FutureTroopers::is)) {
				if (man.getTarget() != player) {
					man.setTarget(player);
				}
				if (!man.hasLineOfSight(player)) {
					man.getNavigation().moveTo(player, 1.2);
				}
			}
		}
	}

	// ---------------------------------------------------------------- the lab's marks

	/** Every few seconds, for everyone the lab left a mark on: the graft in its place, the scar's weakness on them. */
	private static void marks(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.hasAttached(LAB)) {
				keepMarks(player);
			}
		}
	}

	private static void keepMarks(ServerPlayer player) {
		List<String> marks = player.getAttachedOrElse(LAB, List.of());
		boolean scar = marks.contains("scar");
		modifier(player.getAttribute(Attributes.MAX_HEALTH), SCAR_ID, scar ? SCAR_HEALTH : 0.0, AttributeModifier.Operation.ADD_VALUE);
		modifier(player.getAttribute(Attributes.MOVEMENT_SPEED), LIMP_ID, scar ? LIMP : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		if (scar && player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
		for (String m : marks) {
			if (m.startsWith("graft:")) {
				graft(player, m.substring("graft:".length()));
			}
		}
	}

	private static void modifier(@Nullable AttributeInstance attribute, Identifier id, double amount, AttributeModifier.Operation op) {
		if (attribute == null) {
			return;
		}
		if (amount == 0.0) {
			if (attribute.hasModifier(id)) {
				attribute.removeModifier(id);
			}
			return;
		}
		AttributeModifier now = attribute.getModifier(id);
		if (now == null || now.amount() != amount) {
			attribute.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}

	/** The grafted piece in its slot (fused: Binding and Vanishing, so death doesn't leave it lying about); no other copy anywhere. */
	private static void graft(ServerPlayer player, String pieceName) {
		Rig.Piece piece;
		try {
			piece = Rig.Piece.valueOf(pieceName.toUpperCase(java.util.Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return;
		}
		EquipmentSlot slot = piece.slot;
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (grafted(s) && s != player.getItemBySlot(slot)) {
				inv.setItem(i, ItemStack.EMPTY);
			}
		}
		ItemStack worn = player.getItemBySlot(slot);
		if (grafted(worn)) {
			return;
		}
		if (!worn.isEmpty()) {
			// (whatever was put on over the graft comes off it)
			player.setItemSlot(slot, ItemStack.EMPTY);
			give(player, List.of(worn));
		}
		player.setItemSlot(slot, graftPiece(player, piece));
	}

	private static boolean grafted(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(GRAFT, false);
	}

	private static ItemStack graftPiece(ServerPlayer player, Rig.Piece piece) {
		ItemStack stack = new ItemStack(switch (piece) {
			case HELM -> Rig.HELM;
			case CORE -> Rig.CORE;
			case ARMS -> Rig.ARMS;
			case THRUSTERS -> Rig.THRUSTERS;
		});
		Rig.stamp(stack, RigFrame.HAIL);
		if (piece == Rig.Piece.CORE) {
			stack.set(Rig.CHARGE, Rig.MAX_CHARGE / 2);
		}
		net.minecraft.core.Registry<Enchantment> enchants = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> binding = enchants.getOrThrow(Enchantments.BINDING_CURSE);
		Holder<Enchantment> vanishing = enchants.getOrThrow(Enchantments.VANISHING_CURSE);
		stack.enchant(binding, 1);
		stack.enchant(vanishing, 1);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(GRAFT, true));
		stack.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.grafted_rig." + piece.name().toLowerCase(java.util.Locale.ROOT)));
		return stack;
	}

	// ---------------------------------------------------------------- a Frostborn recruit

	private static Mortality.Taken recruit(ServerLevel level, FutureRoofs.Roof camp, RandomSource random) {
		BlockPos at = campSpot(level, camp, random, 2, 5);
		return taken(at, Kind.RECRUIT, p -> {
			tend(p, TakenCare.REALM_RICH, "sheltered");
			// a cadet's whole Hail Rig, what they had on put by
			for (Rig.Piece piece : Rig.Piece.values()) {
				ItemStack worn = p.getItemBySlot(piece.slot);
				if (grafted(worn)) {
					continue;
				}
				ItemStack suit = new ItemStack(switch (piece) {
					case HELM -> Rig.HELM;
					case CORE -> Rig.CORE;
					case ARMS -> Rig.ARMS;
					case THRUSTERS -> Rig.THRUSTERS;
				});
				Rig.stamp(suit, RigFrame.HAIL);
				if (piece == Rig.Piece.CORE) {
					suit.set(Rig.CHARGE, Rig.MAX_CHARGE / 2);
				}
				p.setItemSlot(piece.slot, suit);
				if (!worn.isEmpty()) {
					give(p, List.of(worn));
				}
			}
			p.setAttached(FutureCrews.JOINED, FutureCrews.Crew.TROOPERS.id);
			for (FutureCrews.Crew crew : FutureCrews.Crew.values()) {
				int have = FutureCrews.trust(p, crew);
				if (crew.people() && have > RECRUIT_DISTRUST) {
					FutureCrews.earn(level, p, crew, RECRUIT_DISTRUST - have, null);
				}
			}
			whenAwake(p, q -> {
				Mob man = FutureRoofs.nearestPerson(level, camp, q.position());
				if (man != null) {
					InWorld.say(man, line(level, "recruit"), 0xFFFFFF, 12.0, line(level, "recruit"));
				}
			});
		});
	}

	/** {@code player} wears the troopers' colours: they don't shoot on sight, and they'll give them work. */
	public static boolean recruit(Player player) {
		return FutureCrews.joined(player) == FutureCrews.Crew.TROOPERS;
	}

	/** A trooper's word to a recruit: work, as a crew's leader gives it. */
	static boolean recruitTalk(ServerPlayer player, LivingEntity trooper) {
		if (!recruit(player) || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		FutureCampLife.options(level, player, trooper, options);
		ZFighterNpcs.ask(player, trooper, line(level, "recruit_greet"), options);
		return true;
	}

	// ---------------------------------------------------------------- the raiders

	private static Mortality.Taken raiders(ServerLevel level, FutureRoofs.Roof camp, RandomSource random) {
		BlockPos at = campSpot(level, camp, random, 2, 5);
		Long key = FutureRoofs.keyOf(camp.fire());
		return taken(at, Kind.RAIDERS, p -> {
			tend(p, TakenCare.OUTLAW, "captured");
			cut(level, p, camp, random);
			String[] debt = DEBTS[random.nextInt(DEBTS.length)];
			if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(Identifier.parse(debt[0])).isEmpty()) {
				debt = DEBTS[1];
			}
			long until = level.getGameTime() + DEBT_DAYS * 24000L;
			FutureCampLife.Job job = new FutureCampLife.Job("debt", key == null ? 0L : key, camp.fire(), debt[0], Integer.parseInt(debt[1]), false, until, "");
			p.setAttached(FutureCampLife.JOB, job);
			Component words = Component.translatable("talk.jaymospowers.wakeup.debt." + (1 + random.nextInt(LINES)), job.need(), FutureCampLife.itemName(job.item()));
			whenAwake(p, q -> {
				Mob man = FutureRoofs.nearestPerson(level, camp, q.position());
				if (man != null) {
					InWorld.say(man, words, 0xFFFFFF, 12.0, words);
				}
			});
		});
	}

	/** The raiders' cut: about a quarter of what they carry, into the camp's stores (or gone, with none). */
	private static void cut(ServerLevel level, ServerPlayer player, FutureRoofs.Roof camp, RandomSource random) {
		Inventory inv = player.getInventory();
		List<Integer> full = new ArrayList<>();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (!inv.getItem(i).isEmpty()) {
				full.add(i);
			}
		}
		int take = Math.round(full.size() * CUT);
		Container stores = null;
		for (BlockPos p : BlockPos.betweenClosed(camp.min().atY(camp.top() - 1), camp.max().atY(camp.top() + 2))) {
			if (level.getBlockEntity(p) instanceof Container box && box.getContainerSize() >= 9) {
				stores = box;
				break;
			}
		}
		java.util.Collections.shuffle(full, new java.util.Random(random.nextLong()));
		for (int n = 0; n < take; n++) {
			ItemStack s = inv.removeItemNoUpdate(full.get(n));
			if (stores != null) {
				into(stores, s);
			}
		}
		if (stores != null) {
			stores.setChanged();
		}
	}

	/** The debt's gone past due (from the camp's talk or the check): marked, and a party will come for it. */
	static void lapse(ServerLevel level, ServerPlayer player, FutureCampLife.Job job) {
		player.removeAttached(FutureCampLife.JOB);
		int have = FutureCrews.trust(player, FutureCrews.Crew.RAIDERS);
		if (have > LAPSED_TRUST) {
			FutureCrews.earn(level, player, FutureCrews.Crew.RAIDERS, LAPSED_TRUST - have, null);
		}
		player.setAttached(COLLECT, true);
	}

	/** The debt paid: they're friendly. */
	static void paid(ServerLevel level, ServerPlayer player, LivingEntity leader) {
		int have = FutureCrews.trust(player, FutureCrews.Crew.RAIDERS);
		if (have < FutureSurvivors.TRUSTED) {
			FutureCrews.earn(level, player, FutureCrews.Crew.RAIDERS, FutureSurvivors.TRUSTED - have, leader);
		}
		ZFighterNpcs.ask(player, leader, line(level, "debt_paid"), List.of());
	}

	/** Every few seconds: debts past due, and the party sent for one. */
	private static void debts(MinecraftServer server) {
		ServerLevel level = server.getLevel(Future.FUTURE);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			FutureCampLife.Job job = player.getAttached(FutureCampLife.JOB);
			if (job != null && "debt".equals(job.kind()) && level != null && level.getGameTime() > job.until()) {
				lapse(level, player, job);
			}
			if (player.hasAttached(COLLECT) && level != null && player.level() == level && player.isAlive() && !player.isSpectator()) {
				if (collect(level, player)) {
					player.removeAttached(COLLECT);
				}
			}
		}
	}

	/** A raider party out of sight round {@code player}, after them. False if there was nowhere to put one this time. */
	private static boolean collect(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		double a = random.nextDouble() * Math.PI * 2.0;
		double r = COLLECT_FROM + random.nextInt(COLLECT_TO - COLLECT_FROM + 1);
		int x = Mth.floor(player.getX() + Math.cos(a) * r), z = Mth.floor(player.getZ() + Math.sin(a) * r);
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return false;
		}
		int y = FutureStreets.street(level, x, z);
		if (!FutureRoofs.stand(level, x, y, z)) {
			return false;
		}
		int count = COLLECT_MIN + random.nextInt(COLLECT_MAX - COLLECT_MIN + 1);
		BlockPos home = player.blockPosition();
		for (int i = 0; i < count; i++) {
			Mob man = FutureSurvivors.make(level, new Vec3(x + 0.5 + random.nextInt(3) - 1, y, z + 0.5 + random.nextInt(3) - 1), random.nextFloat() * 360.0F,
				home, FutureCrews.Crew.RAIDERS);
			if (man != null) {
				man.setTarget(player);
			}
		}
		JaymosPowers.LOGGER.info("A raider party came to collect {}'s debt", player.getScoreboardName());
		return true;
	}

	// ---------------------------------------------------------------- a sweeper truck

	/** Where a stalled truck could stand on the street near {@code at} (its floor's back corner), or null. */
	private static @Nullable BlockPos truckSpot(ServerLevel level, BlockPos at, RandomSource random) {
		for (int t = 0; t < 24; t++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			int r = TRUCK_NEAR + random.nextInt(TRUCK_FAR - TRUCK_NEAR + 1);
			int x = at.getX() + Mth.floor(Math.cos(a) * r), z = at.getZ() + Mth.floor(Math.sin(a) * r);
			if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || level.getChunkSource().getChunkNow((x + 8) >> 4, (z + 3) >> 4) == null) {
				continue;
			}
			int y = FutureStreets.street(level, x, z);
			if (truckFits(level, x, y, z)) {
				return new BlockPos(x, y, z);
			}
		}
		return null;
	}

	/** The truck's box (8 long on x, 3 wide, 4 high) is open air over solid street. */
	private static boolean truckFits(ServerLevel level, int x, int y, int z) {
		for (int dx = 0; dx < 8; dx++) {
			for (int dz = 0; dz < 3; dz++) {
				BlockPos floor = new BlockPos(x + dx, y - 1, z + dz);
				if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) {
					return false;
				}
				for (int dy = 0; dy < 4; dy++) {
					if (!FutureHoldouts.clear(level, new BlockPos(x + dx, y + dy, z + dz))) {
						return false;
					}
				}
			}
		}
		// room to walk off the ramp
		return FutureHoldouts.clear(level, new BlockPos(x - 1, y, z + 1)) && FutureHoldouts.clear(level, new BlockPos(x - 1, y + 1, z + 1));
	}

	private static Mortality.Taken truck(ServerLevel level, BlockPos corner, java.util.Collection<FutureRoofs.Roof> camps, BlockPos fell) {
		BlockPos inside = build(level, corner);
		// the nearest camp that takes people in (the holdouts or the militia), else the raiders'
		FutureRoofs.Roof toward = null;
		for (FutureRoofs.Roof c : camps) {
			if (!c.crewOf().people()) {
				continue;
			}
			boolean kinder = c.crewOf() != FutureCrews.Crew.RAIDERS;
			boolean hadKinder = toward != null && toward.crewOf() != FutureCrews.Crew.RAIDERS;
			if (toward == null || kinder && !hadKinder || kinder == hadKinder && horizontal(c.fire(), fell) < horizontal(toward.fire(), fell)) {
				toward = c;
			}
		}
		BlockPos camp = toward == null ? null : toward.fire();
		return taken(inside, Kind.TRUCK, p -> {
			tend(p, TakenCare.VILLAGE, "sheltered");
			FutureWorky worky = FutureOmens.WORKY.create(level, EntitySpawnReason.EVENT);
			if (worky != null) {
				worky.snapTo(inside.getX() + 0.5, inside.getY() + 1.0, inside.getZ() + 0.5, 0.0F, 0.0F);
				level.addFreshEntity(worky);
				worky.guide(p, camp, GUIDE_TICKS);
				whenAwake(p, q -> {
					if (worky.isAlive()) {
						InWorld.say(worky, line(level, "worky_okay"), 0xFFFFFF, 10.0, line(level, "worky_okay"));
					}
				});
			}
		});
	}

	/**
	 * The truck, of blocks (its model never came into the game): a long white body on the street, an open back with its ramp
	 * down, cradles down both sides of the bay (iron bars hung on chains), a dark cab with glass at the front and its beacon
	 * cold on the roof. Returns where one lies in the bay.
	 */
	private static BlockPos build(ServerLevel level, BlockPos c) {
		BlockState white = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState();
		BlockState grey = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState();
		BlockState dark = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.GRAY).defaultBlockState();
		int x = c.getX(), y = c.getY(), z = c.getZ();
		for (int dx = 0; dx < 8; dx++) {
			for (int dz = 0; dz < 3; dz++) {
				boolean cab = dx >= 6;
				boolean side = dz != 1;
				// the floor, the roof, the sides; the back open
				level.setBlock(new BlockPos(x + dx, y, z + dz), dx == 0 && !side ? Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM) : grey, 3);
				level.setBlock(new BlockPos(x + dx, y + 3, z + dz), white, 3);
				if (cab) {
					level.setBlock(new BlockPos(x + dx, y + 1, z + dz), dark, 3);
					level.setBlock(new BlockPos(x + dx, y + 2, z + dz), dx == 7 || side ? Blocks.GLASS_PANE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
				} else if (side && dx > 0) {
					level.setBlock(new BlockPos(x + dx, y + 1, z + dz), white, 3);
					level.setBlock(new BlockPos(x + dx, y + 2, z + dz), white, 3);
				}
			}
		}
		// the ramp down off the back
		level.setBlock(new BlockPos(x - 1, y, z + 1), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), 3);
		// the cradles, empty, and the bulkhead to the cab
		for (int dx = 2; dx <= 5; dx += 3) {
			for (int dz : new int[] {0, 2}) {
				level.setBlock(new BlockPos(x + dx, y + 1, z + dz), Blocks.IRON_BARS.defaultBlockState(), 3);
				level.setBlock(new BlockPos(x + dx, y + 2, z + dz), Blocks.IRON_CHAIN.defaultBlockState(), 3);
			}
		}
		level.setBlock(new BlockPos(x + 6, y + 1, z + 1), Blocks.IRON_BARS.defaultBlockState(), 3);
		// the beacon, cold
		level.setBlock(new BlockPos(x + 6, y + 4, z + 1), Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE).defaultBlockState(), 3);
		// moss has had years at it
		RandomSource random = level.getRandom();
		for (int i = 0; i < 4; i++) {
			BlockPos m = new BlockPos(x + random.nextInt(8), y + 4, z + random.nextInt(3));
			if (level.getBlockState(m).isAir()) {
				level.setBlock(m, Blocks.MOSS_CARPET.defaultBlockState(), 3);
			}
		}
		return new BlockPos(x + 3, y + 1, z + 1);
	}

	// ---------------------------------------------------------------- shared

	/** Their wounds seen to by whoever has them (TakenCare's standards, by who and where). */
	private static void tend(ServerPlayer player, String keeper, String line) {
		TakenCare.keptBy(player, keeper);
		TakenCare.tendTaken(player, line);
	}

	/** {@code kit} into their pack, or at their feet. */
	private static void give(ServerPlayer player, List<ItemStack> kit) {
		for (ItemStack s : kit) {
			if (!player.getInventory().add(s)) {
				player.drop(s, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
	}

	/** A spot to stand on {@code camp}'s roof, {@code min} to {@code max} blocks from its fire. */
	static BlockPos campSpot(ServerLevel level, FutureRoofs.Roof camp, RandomSource random, int min, int max) {
		int y = camp.top();
		for (int t = 0; t < 40; t++) {
			int r = min + random.nextInt(max - min + 1);
			double a = random.nextDouble() * Math.PI * 2.0;
			int x = camp.fire().getX() + Mth.floor(Math.cos(a) * r), z = camp.fire().getZ() + Mth.floor(Math.sin(a) * r);
			for (int dy = 0; dy <= 1; dy++) {
				if (camp.over(x, z) && FutureRoofs.stand(level, x, y + dy, z)) {
					return new BlockPos(x, y + dy, z);
				}
			}
		}
		return camp.fire().offset(1, 0, 0);
	}

	private static Component line(ServerLevel level, String key) {
		return Component.translatable("talk.jaymospowers.wakeup." + key + "." + (1 + level.getRandom().nextInt(LINES)));
	}

	/** Once {@code player} comes round. */
	private static void whenAwake(ServerPlayer player, Consumer<ServerPlayer> then) {
		ON_WAKE.put(player.getUUID(), then);
	}

	private static void tick(MinecraftServer server) {
		if (!RIDES.isEmpty()) {
			ride(server);
		}
		hold(server);
		if (server.getTickCount() % 10 == 0 && !ON_WAKE.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Consumer<ServerPlayer>>> it = ON_WAKE.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Consumer<ServerPlayer>> e = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null || !player.isAlive()) {
					it.remove();
				} else if (!Downed.isDowned(player) || Downed.awake(player)) {
					it.remove();
					e.getValue().accept(player);
				}
			}
		}
		if (server.getTickCount() % MARKS_EVERY == 0) {
			marks(server);
			debts(server);
		}
	}
}
