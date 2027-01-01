package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.BlockBudget;
import com.jaymoskingdoms.disasters.Disasters;
import com.jaymoskingdoms.player.skills.Slept;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * How the Solmeri fly: a port of baranhan's Viltrumite Flight (All Rights Reserved; ported with the author's written leave,
 * 2026-12-24, credited in {@code licenses/viltrumite/PERMISSION.md}), on {@link Gravitas} flight ({@link GravitasPlayers}).
 * <ul>
 * <li><b>Throttle.</b> In the air, Sprint pushes a throttle from 0 to 1 ({@link #THROTTLE_UP} a tick) and letting go eases it
 * back twice as fast. At 0 you hover (WASD, Jump rises, Sneak sinks); above it you cruise where you look, at the throttle's share
 * of the top speed ({@link #TOP}, by how far the plates reach); from {@link #SONIC_AT} on you are at sonic speed.</li>
 * <li><b>Speed lock.</b> Sneak while cruising (not in a fast dive) holds the throttle where it is, Sneak again lets it go.</li>
 * <li><b>The boom.</b> Crossing {@link #BOOM_AT} cracks the air.</li>
 * <li><b>Take-off.</b> One launch does both the super jump and the take-off (their pick, 2026-12-29): stand still, hold Sneak, hold
 * Jump, and let go whenever you like. Powers' {@code SuperJump} shoots you where you look, farther the longer it was held; the ground
 * round you breaks up and flies ({@link #tear}). Jump tapped once on the way and you fly; without it you come down.</li>
 * <li><b>Landing</b> (Andy, 2026-12-29: "take off and landing should be easier", all three ways he was shown). Sprint let go near the
 * ground on the way down flares: they slow by themselves and end on their feet ({@link #flare}). Sneak in a hover sinks fast, and
 * gently for the last of it ({@link #sink}). Sneak pressed in a fast dive ({@link #diving}) is a hard landing: they stop at the
 * ground instead of drilling in, in a crouch, it cracks, and whoever is near is thrown ({@link #slam}).</li>
 * <li><b>Through walls.</b> From {@link #DRILL_AT} on, what's ahead of you is smashed out of the way ({@link #drill}), and you
 * fly on through it; anything too hard to break stops you, as the ground does at any speed (you drop to a hover).</li>
 * </ul>
 * Motion is the client's (it is for every player): {@code GravitasClient} flies, and tells the server the throttle
 * ({@link Throttle}); the server breaks the blocks, hits whoever is in the way and sounds the boom for everyone else.
 */
public final class SolmeriFlight {
	// ---- tuning: Viltrumite Flight's own numbers where it has them --------------------------------------------------------
	/** The throttle a tick, up while Sprint is held and down (twice as fast) when it isn't. */
	public static final float THROTTLE_UP = 0.017F, THROTTLE_DOWN = 0.034F;
	/** Sonic speed from this throttle on; the boom as it passes this; blocks break ahead from this. */
	public static final float SONIC_AT = 0.8F, BOOM_AT = 0.6F, DRILL_AT = 0.6F;
	/**
	 * (Andy, 2026-12-25: "Solmeri should also start with a weak version of the flight", "Keep short flights, slower", then "They should
	 * get stronger flight as they use it, independent of gravitas") one born to the blood learns to fly by flying ({@link #WINGS}): the
	 * gold doesn't touch it. Their top speed climbs the same steps the gold climbs for the others, from the slowest to the fastest, over
	 * {@link #WINGS_FULL} ticks in the air ({@link #top}); the throttle stops at {@link #WEAK_MOST}, short of the boom, sonic speed and
	 * smashing through walls, till {@link #BOOM_WINGS} of that ({@link #most}); their flights are short, 8 seconds growing to 12, till
	 * {@link #FREE_WINGS} of it and free after ({@link #limit}). The early weakness of their level still cuts the speed, to 60% at level
	 * 1 and whole by level 20. Anyone else who has Gravitas flies by their gold, as before.
	 */
	public static final float WEAK_MOST = 0.55F, WEAK_SLOW = 0.4F, BOOM_WINGS = 0.25F, FREE_WINGS = 0.5F;
	public static final int WINGS_FULL = 72000;
	/** Ticks one of the blood has flown, kept across deaths and lost with a new life (their child learns again). Synced to them. */
	public static final AttachmentType<Integer> WINGS = AttachmentRegistry.create(JaymosKingdoms.id("solmeri_wings"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** Sneak locks the throttle only above this (below it, Sneak sinks). */
	public static final float LOCK_FROM = 0.2F;
	/** Top speed, blocks a tick, by how far the plates reach (hands to shoulder). Viltrumite Flight's 9 is the shoulder's. */
	public static final float[] TOP = {1.5F, 2.5F, 4.0F, 6.0F, 9.0F};
	/** A launch breaks the ground up this far round, held to the full. */
	static final int TAKEOFF_RADIUS = 3;
	/** What's ahead is smashed out of the way in a tube this wide (radius), this far ahead at full throttle, from this far behind. */
	static final double DRILL_RADIUS = 3.0, DRILL_LENGTH = 15.0, DRILL_BEHIND = 4.0;
	/** Nothing is broken this near (blocks) land that isn't made yet. */
	static final int DRILL_EDGE = 2;
	/** The most blocks one flyer breaks in a tick (Viltrumite Flight's 500 is far too many for our server); also out of the
	 * shared {@link BlockBudget}. */
	static final int DRILL_MOST = 160;
	/** Blocks this hard or harder (and the unbreakable, and {@link Disasters#STORM_PROOF}) stop you. */
	static final float HARD = 50.0F;
	/** Whoever is in the way takes this, and this much more at full throttle per block a tick of top speed. */
	static final float HIT = 5.0F;

	/** On a player flying by Gravitas: the throttle in 0..255, and {@link #LOCKED} (synced to all; not saved). */
	public static final AttachmentType<Integer> STATE = AttachmentRegistry.create(JaymosKingdoms.id("solmeri_flight"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int LOCKED = 1 << 8, HERO = 1 << 9;
	/** Heading down this steeply (the way's drop) with Sprint let go, they flare from this far off the ground (blocks): this much of what's left a tick, never faster or slower than these. */
	public static final double FLARE_DOWN = 0.2, FLARE_FROM = 8.0, FLARE_SHARE = 0.35, FLARE_MOST = 2.4, FLARE_LEAST = 0.12;
	/** Sinking out of a hover: three times the climb, easing off to this much of what's left a tick, and the least. */
	public static final double SINK = GravitasPlayers.CLIMB * 3.0, SINK_SHARE = 0.2, SINK_LEAST = 0.2;
	/** A dive fast and steep enough for a hard landing (throttle; the look's drop), and with the ground this near along it (blocks). */
	public static final float DIVE_FROM = 0.4F;
	public static final double DIVE_DOWN = 0.5, DIVE_SEES = 96.0;
	/** The hard landing at its least and its most: how far round it reaches, its harm by the feet, and how hard it throws, out and up. */
	static final double SLAM_NEAR = 3.5, SLAM_FAR = 7.0, SLAM_OUT = 1.3, SLAM_UP = 0.7;
	static final float SLAM_LIGHT = 5.0F, SLAM_HEAVY = 18.0F;
	/** As fast as this (blocks a tick) it is the hardest it gets. */
	static final double SLAM_FULL = 6.0;

	public static SoundEvent BOOM, WIND, TAKEOFF;
	/** On the client: the throttle its own player flies by right now (set by {@code GravitasClient}), ahead of what the server has. */
	public static volatile float localThrottle;
	/** On the client: its own player is coming down for a hard landing. */
	public static volatile boolean localHero;

	/** Client to server: the throttle (0..255) and the lock, packed as in {@link #STATE}. */
	public record Throttle(int packed) implements CustomPacketPayload {
		public static final Type<Throttle> TYPE = new Type<>(JaymosKingdoms.id("solmeri_throttle"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Throttle> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.packed), buf -> new Throttle(buf.readVarInt()));

		@Override
		public Type<Throttle> type() {
			return TYPE;
		}
	}

	/** Client to server: down from a hard landing, at {@code speed} (blocks a tick). */
	public record Hero(float speed) implements CustomPacketPayload {
		public static final Type<Hero> TYPE = new Type<>(JaymosKingdoms.id("solmeri_hero_landing"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hero> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeFloat(p.speed), buf -> new Hero(buf.readFloat()));

		@Override
		public Type<Hero> type() {
			return TYPE;
		}
	}

	/** Client to server: a launch, held {@code share} (0 to 1) of the way. */
	public record Takeoff(float share) implements CustomPacketPayload {
		public static final Type<Takeoff> TYPE = new Type<>(JaymosKingdoms.id("solmeri_takeoff"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Takeoff> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeFloat(p.share), buf -> new Takeoff(buf.readFloat()));

		@Override
		public Type<Takeoff> type() {
			return TYPE;
		}
	}

	/** The throttle each flyer had last tick, for the boom. */
	private static final Map<UUID, Float> WAS = new HashMap<>();

	private SolmeriFlight() {
	}

	/** Flight practised waits for the night's sleep ({@link Slept}): this many ticks in the air a day at the most. */
	private static final String WAITS = "wings";
	static final float WINGS_A_DAY = 12000.0F;

	static void register() {
		Slept.kind(WAITS, WINGS_A_DAY, true, (player, due) -> grown(player, Math.round(due.getValue())));
		BOOM = sound("solmeri_flight.boom");
		WIND = sound("solmeri_flight.wind");
		TAKEOFF = sound("solmeri_flight.takeoff");
		PayloadTypeRegistry.serverboundPlay().register(Throttle.TYPE, Throttle.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Takeoff.TYPE, Takeoff.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Hero.TYPE, Hero.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hero.TYPE, (payload, context) -> slam(context.player(), payload.speed()));
		ServerPlayNetworking.registerGlobalReceiver(Throttle.TYPE, (payload, context) -> set(context.player(), payload.packed()));
		ServerPlayNetworking.registerGlobalReceiver(Takeoff.TYPE, (payload, context) -> launch(context.player(), payload.share()));
		ServerTickEvents.END_SERVER_TICK.register(SolmeriFlight::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WAS.remove(handler.player.getUUID()));
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	// ---- both sides ------------------------------------------------------------------------------------------------------

	/** {@code e}'s throttle, 0..1, as the server last said (0 unless flying by Gravitas). */
	public static float throttle(Entity e) {
		return (e.getAttachedOrElse(STATE, 0) & 0xFF) / 255.0F;
	}

	public static boolean locked(Entity e) {
		return (e.getAttachedOrElse(STATE, 0) & LOCKED) != 0;
	}

	/** Whether {@code player} is coming down for a hard landing (either side). */
	public static boolean hero(Player player) {
		return player.level().isClientSide() && player.isLocalPlayer() ? localHero : (player.getAttachedOrElse(STATE, 0) & HERO) != 0;
	}

	/** How far under {@code player}'s feet the ground is (blocks), or {@code most} if it's farther. */
	public static double ground(Player player, double most) {
		return along(player, new Vec3(0.0, -1.0, 0.0), most);
	}

	/** How far {@code player}'s feet are from the first thing in the way along {@code way} (blocks), or {@code most} if it's farther. */
	public static double along(Player player, Vec3 way, double most) {
		Vec3 from = player.position().add(0.0, 0.05, 0.0);
		BlockHitResult hit = player.level().clip(new ClipContext(from, from.add(way.scale(most)), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
		return hit.getType() == HitResult.Type.MISS ? most : Math.max(0.0, hit.getLocation().distanceTo(from) - 0.05);
	}

	/** How fast one flaring comes down (blocks a tick) with {@code left} blocks to go: slower and slower, onto their feet. */
	public static double flare(double left) {
		return Mth.clamp(left * FLARE_SHARE, FLARE_LEAST, FLARE_MOST);
	}

	/** How fast one hovering sinks (blocks a tick) with {@code left} blocks to go: fast, then gently. */
	public static double sink(double left) {
		return Mth.clamp(left * SINK_SHARE, SINK_LEAST, SINK);
	}

	/** Whether a flyer at {@code throttle} looking along {@code look} is in a fast dive, so Sneak is a hard landing and not the speed lock. */
	public static boolean diving(float throttle, Vec3 look) {
		return throttle >= DIVE_FROM && look.y <= -DIVE_DOWN;
	}

	/** Where {@code throttle} puts a flyer: hovering, cruising or at sonic speed (never NONE: that's not flying). */
	public static int state(float throttle) {
		return throttle >= SONIC_AT ? 3 : throttle > 0.0F ? 2 : 1;
	}

	/**
	 * A hovering flyer's upward speed {@code y} with the last tick's {@code gravity} taken back out of it, so with no key held they
	 * stay where they are. Never turned from falling to rising: something else (slow falling) may have lightened the pull.
	 */
	public static double unweighed(double y, double gravity) {
		return y > 0.0 ? y + gravity : Math.min(0.0, y + gravity);
	}

	/** Whether {@code e} is one born to the blood, who flies by {@link #WINGS} and not by the gold. */
	public static boolean learns(Player e) {
		return Heritage.goldenBlood(e);
	}

	/** How far {@code e} has learned to fly, 0 to 1 ({@link #WINGS}). */
	public static float wings(Player e) {
		return Mth.clamp(e.getAttachedOrElse(WINGS, 0) / (float)WINGS_FULL, 0.0F, 1.0F);
	}

	/** The top speed (blocks a tick) for {@code e}: by their plates, or for one of the blood by how much they've flown and their level. */
	public static float top(Player e) {
		if (!learns(e)) {
			return TOP[Mth.clamp(Gravitas.steady(e), 0, TOP.length - 1)] * HeritagePaths.sails(e);
		}
		float at = wings(e) * (TOP.length - 1);
		int low = Mth.clamp((int)at, 0, TOP.length - 2);
		float top = Mth.lerp(at - low, TOP[low], TOP[low + 1]) * HeritagePaths.sails(e);
		return top * (1.0F - WEAK_SLOW * (float)Heritage.greenLeft(e));
	}

	/** The most {@code e}'s throttle opens: short of the boom for one of the blood still learning ({@link #BOOM_WINGS}). */
	public static float most(Player e) {
		return learns(e) && wings(e) < BOOM_WINGS ? WEAK_MOST : 1.0F;
	}

	/**
	 * How many ticks a flight of {@code e}'s lasts ({@code step} their gold), stretched by the sails path; 0 for free flight. One of
	 * the blood: 8 seconds growing to 12 as they learn, free from {@link #FREE_WINGS}.
	 */
	static float limit(Player e, int step) {
		if (learns(e)) {
			float w = wings(e);
			return w >= FREE_WINGS ? 0.0F : Mth.lerp(w / FREE_WINGS, GravitasPlayers.FLIGHT[0], GravitasPlayers.FLIGHT[1]) * sailLonger(e);
		}
		return step >= GravitasPlayers.FREE ? 0.0F : GravitasPlayers.FLIGHT[Mth.clamp(step, 0, GravitasPlayers.FLIGHT.length - 1)] * sailLonger(e);
	}

	private static float sailLonger(Player e) {
		return 1.0F + HeritagePaths.SAIL_LONGER * HeritagePaths.step(e, HeritagePaths.Path.SM_SAIL);
	}

	/** (From {@link GravitasPlayers#unlockAll}) {@code player}, if one of the blood, has learned all there is to flying. */
	static void unlockAll(ServerPlayer player) {
		if (learns(player)) {
			player.setAttached(WINGS, WINGS_FULL);
		}
	}

	/** A second of {@code player}'s flight, for one of the blood: learned with the next night's sleep. */
	static void learn(ServerPlayer player) {
		if (learns(player) && wings(player) < 1.0F) {
			Slept.bank(player, WAITS, "air", 20.0F);
		}
	}

	/** Slept on: {@code ticks} more in the air count for {@code player}, told when it opens the boom and free flight. */
	private static void grown(ServerPlayer player, int ticks) {
		if (!learns(player)) {
			return;
		}
		float was = wings(player);
		player.setAttached(WINGS, Math.min(WINGS_FULL, player.getAttachedOrElse(WINGS, 0) + ticks));
		float now = wings(player);
		String grown = was < BOOM_WINGS && now >= BOOM_WINGS ? "boom" : was < FREE_WINGS && now >= FREE_WINGS ? "free" : was < 1.0F && now >= 1.0F ? "full" : null;
		if (grown != null) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.solmeri_flight." + grown), true);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
	}

	/**
	 * Whether {@code player}, flying at {@code throttle}, goes through what's ahead this tick instead of hitting it (both sides;
	 * {@code PlayerFlightGhostMixin} asks it as the player moves): fast enough to break things, and nothing in the way
	 * this tick too hard to break. The server breaks what's there ({@link #drill}). A ship under way isn't blocks in the world, so
	 * nothing of her would break: her deck and sides stop a flyer.
	 */
	public static boolean ghosts(Player player, float throttle) {
		if (throttle < DRILL_AT || player.isSpectator() || !GravitasPlayers.flying(player) || hero(player)) {
			return false;
		}
		Level level = player.level();
		Vec3 move = player.getDeltaMovement();
		if (player.getY() + move.y < level.getMinY() || player.getY() + move.y > level.getMaxY() + 32) {
			return false;
		}
		AABB next = player.getBoundingBox().expandTowards(move).inflate(0.1);
		if (!com.jaymoskingdoms.sailing.Ships.collisions(player, next, java.util.List.of()).isEmpty()) {
			return false;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = Mth.floor(next.minX); x <= Mth.floor(next.maxX); x++) {
			for (int y = Mth.floor(next.minY); y <= Mth.floor(next.maxY); y++) {
				for (int z = Mth.floor(next.minZ); z <= Mth.floor(next.maxZ); z++) {
					at.set(x, y, z);
					if (!Loaded.made(level, x, z)) {
						// (land not made yet: reading it would hold the whole server up till it is)
						continue;
					}
					BlockState state = level.getBlockState(at);
					if (!state.isAir() && tooHard(level, at, state)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	static boolean tooHard(Level level, BlockPos pos, BlockState state) {
		float hardness = state.getDestroySpeed(level, pos);
		return hardness < 0.0F || hardness >= HARD || state.is(Disasters.STORM_PROOF);
	}

	// ---- the server ------------------------------------------------------------------------------------------------------

	private static void set(ServerPlayer player, int packed) {
		if (!GravitasPlayers.flying(player)) {
			packed = 0;
		}
		int clean = Mth.clamp(packed & 0xFF, 0, Math.round(255 * most(player))) | packed & (LOCKED | HERO);
		if (player.getAttachedOrElse(STATE, 0) != clean) {
			player.setAttached(STATE, clean);
		}
	}

	/** {@code player} launches off the ground, held {@code share} (0 to 1) of the way: heard, and the ground round them torn up. False if they couldn't. */
	static boolean launch(ServerPlayer player, float share) {
		if (!GravitasPlayers.mayTakeOff(player) || GravitasPlayers.flying(player) || Float.isNaN(share)) {
			return false;
		}
		share = Mth.clamp(share, 0.0F, 1.0F);
		ServerLevel level = player.level();
		double x = player.getX(), y = player.getY(), z = player.getZ();
		level.sendParticles(ParticleTypes.CLOUD, x, y, z, Math.round(10 + 30 * share), 0.5, 0.2, 0.5, 0.15);
		level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, Math.round(2 + 18 * share), 0.4, 0.1, 0.4, 0.1);
		level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F + share, 1.2F);
		level.playSound(null, x, y, z, TAKEOFF, SoundSource.PLAYERS, 0.8F + share, 1.2F);
		tear(level, player.blockPosition(), Math.round(TAKEOFF_RADIUS * share));
		return true;
	}

	/** {@code player} comes down hard at {@code speed} (blocks a tick; no faster than they fly): on their feet in a crouch, the ground cracks and whoever is near is thrown. */
	static boolean slam(ServerPlayer player, float speed) {
		if (!GravitasPlayers.flying(player) || !hero(player) || Float.isNaN(speed) || !player.onGround() && ground(player, 4.0) > 2.0) {
			return false;
		}
		float hard = (float)Mth.clamp(Math.min(speed, top(player)) / SLAM_FULL, 0.0, 1.0);
		player.setAttached(STATE, 0);
		GravitasPlayers.down(player);
		ServerLevel level = player.level();
		Vec3 at = player.position();
		double reach = Mth.lerp(hard, SLAM_NEAR, SLAM_FAR);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach), e -> e != player && e.isAlive() && !e.isSpectator()
			&& !player.isAlliedTo(e) && !(e instanceof OwnableEntity pet && pet.getOwner() == player))) {
			Vec3 to = near.position().subtract(at);
			double off = to.length();
			if (off > reach) {
				continue;
			}
			float share = (float)(1.0 - 0.6 * off / reach);
			near.hurtServer(level, level.damageSources().playerAttack(player), Mth.lerp(hard, SLAM_LIGHT, SLAM_HEAVY) * share);
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			double firm = 1.0 - Mth.clamp(near.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
			Vec3 out = (flat.lengthSqr() < 0.01 ? player.getLookAngle().multiply(1.0, 0.0, 1.0) : flat.normalize()).scale(SLAM_OUT * share).add(0.0, SLAM_UP * share, 0.0);
			near.setDeltaMovement(out.scale(firm * (0.5 + 0.5 * hard)));
			near.syncVelocity = true;
			near.needsSync = true;
		}
		PowersCompat.slammed(player, 0.35F + 0.65F * hard);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.2F, 0.9F);
		return true;
	}

	/** The ground within {@code radius} of {@code feet} breaks up and flies (nothing for a radius of 0; nothing that holds items). */
	static void tear(ServerLevel level, BlockPos feet, int radius) {
		if (radius <= 0) {
			return;
		}
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (dx * dx + dz * dz > radius * radius) {
					continue;
				}
				// the top solid block of each column near the feet flies up and out
				for (int dy = 2; dy >= -4; dy--) {
					BlockPos at = feet.offset(dx, dy, dz);
					BlockState state = level.getBlockState(at);
					if (state.isAir() || !state.getFluidState().isEmpty()) {
						continue;
					}
					float hardness = state.getDestroySpeed(level, at);
					if (hardness == 0.0F) {
						// grass, flowers: just gone
						level.removeBlock(at, false);
						continue;
					}
					if (hardness > 0.0F && hardness < HARD && !state.hasBlockEntity() && !state.is(Disasters.STORM_PROOF) && BlockBudget.spend(BlockBudget.Of.FLIGHT)) {
						FallingBlockEntity debris = FallingBlockEntity.fall(level, at, state);
						debris.dropItem = false;
						double dist = Math.sqrt(dx * dx + dz * dz), ox = dist > 0.0 ? dx / dist : 0.0, oz = dist > 0.0 ? dz / dist : 0.0;
						double up = 0.4 + level.getRandom().nextDouble() * 0.6, out = 0.1 + level.getRandom().nextDouble() * 0.15;
						debris.setDeltaMovement(ox * out, up, oz * out);
						debris.needsSync = true;
					}
					break;
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!GravitasPlayers.flying(player)) {
				if (player.getAttachedOrElse(STATE, 0) != 0) {
					player.setAttached(STATE, 0);
				}
				WAS.remove(id);
				continue;
			}
			float throttle = throttle(player), was = WAS.getOrDefault(id, 0.0F);
			WAS.put(id, throttle);
			if (was < BOOM_AT && throttle >= BOOM_AT) {
				// (the flyer hears their own on their client, at once)
				player.level().playSound(player, player.getX(), player.getY(), player.getZ(), BOOM, SoundSource.PLAYERS, 2.0F, 1.0F);
			}
			if (throttle >= DRILL_AT && !hero(player)) {
				drill(player, throttle);
			}
		}
	}

	/** Smashes what's in the flyer's way, and throws aside whoever is (Viltrumite's drill, within our budget). */
	static void drill(ServerPlayer player, float throttle) {
		ServerLevel level = player.level();
		Vec3 look = player.getLookAngle();
		Vec3 middle = player.position().add(0.0, player.getBbHeight() / 2.0, 0.0);
		Vec3 from = middle.subtract(look.scale(DRILL_BEHIND)), to = middle.add(look.scale(DRILL_LENGTH * throttle));
		Vec3 line = to.subtract(from);
		double lineSq = line.lengthSqr(), radiusSq = DRILL_RADIUS * DRILL_RADIUS;
		AABB scan = new AABB(from, to).inflate(DRILL_RADIUS);
		int low = Math.max(Mth.floor(scan.minY), level.getMinY()), high = Math.min(Mth.floor(scan.maxY), level.getMaxY());
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int broken = 0;
		for (int x = Mth.floor(scan.minX); x <= Mth.floor(scan.maxX) && broken < DRILL_MOST; x++) {
			for (int z = Mth.floor(scan.minZ); z <= Mth.floor(scan.maxZ) && broken < DRILL_MOST; z++) {
				if (!Loaded.made(level, x - DRILL_EDGE, z - DRILL_EDGE, x + DRILL_EDGE, z + DRILL_EDGE)) {
					// (isLoaded is true of land still being made, and reading that holds the whole server up till it is; a block
					// broken at the edge of it reads over the border too, as its neighbours take their new shapes)
					continue;
				}
				for (int y = low; y <= high && broken < DRILL_MOST; y++) {
					Vec3 c = new Vec3(x + 0.5, y + 0.5, z + 0.5);
					double t = lineSq > 0.0 ? Mth.clamp(c.subtract(from).dot(line) / lineSq, 0.0, 1.0) : 0.0;
					if (c.distanceToSqr(from.add(line.scale(t))) > radiusSq) {
						continue;
					}
					at.set(x, y, z);
					BlockState state = level.getBlockState(at);
					if (state.isAir() || !state.getFluidState().isEmpty() || tooHard(level, at, state)) {
						continue;
					}
					if (!BlockBudget.spend(BlockBudget.Of.FLIGHT)) {
						return;
					}
					level.destroyBlock(at, false, player);
					broken++;
				}
			}
		}
		if (broken == 0) {
			return;
		}
		float harm = HIT + throttle * top(player);
		List<Entity> hit = level.getEntities(player, scan.inflate(1.0), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator());
		for (Entity e : hit) {
			LivingEntity living = (LivingEntity)e;
			living.hurtServer(level, level.damageSources().playerAttack(player), harm);
			Vec3 push = living.position().subtract(player.position()).normalize();
			living.push(push.x * 2.0, 0.5, push.z * 2.0);
			living.needsSync = true;
		}
	}
}
