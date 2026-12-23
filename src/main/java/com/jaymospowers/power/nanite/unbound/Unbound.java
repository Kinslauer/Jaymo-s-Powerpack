package com.jaymospowers.power.nanite.unbound;

import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.combat.ColdHits;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoDamage;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.nest.Lurker;
import com.jaymospowers.power.nanite.server.NanoNpcs;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.server.SuitSkin;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Unbound: the scout swarm's ultimate (Andy's nanite mob picks u1 to u10, 2026-12-22). In Nanotech Body it's the boss of
 * the Hive; here it's only ever a player's power, and there's no boss and no Hive.
 * <ul>
 * <li><b>Getting it</b> (u1): every nanite power open ({@link NanoOpening#opened}). <b>Setting it off</b> (u2): flying as the
 * scout swarm, Back + C; or the last slot on the nanite wheel. A short film plays.</li>
 * <li><b>What you are</b> (u3): a huge cloud of cubes round a glowing core, flying where you look. Hits wear the core down
 * ({@link #CORE}), never your health. Left click streams cubes ({@link UnboundCube}); a tap of right click dives through
 * whoever's in front.</li>
 * <li><b>The spear</b> (u4): hold right click. The cloud pulls in, a line of light follows whoever you look at
 * ({@link #AIM} ticks), locks ({@link #LOCK}), and it strikes through armour and shields.</li>
 * <li><b>Three of you</b> (u5): C again. You steer one; the other two ({@link UnboundPiece}) dart in and bite, and join back
 * up after {@link #SPLIT} ticks, or at C.</li>
 * <li><b>Unbinding</b> (u6): anyone else's nanites within {@link #UNBINDS} blocks are shaken loose ({@link #shaken}).</li>
 * <li><b>Through walls</b> (u7): keep pushing at one and you seep through ({@link #seeps}), picking apart what's in the way
 * where mobs may break blocks. Never through what nothing can break.</li>
 * <li><b>Help</b> (u8): nanite mobs within {@link #CALLS} blocks fight on your side.</li>
 * <li><b>Its price</b> (u9): {@link #LASTS} ticks. It takes all your energy to start, and that's what the core is: at the end
 * there's none left. Then {@link #RESTS} ticks of rest. Fire, water and cold hurt it as they do any swarm; frozen, it ends.</li>
 * </ul>
 */
public final class Unbound {
	// ---- tuning ----
	/** How long it lasts, and the rest after (ticks). */
	public static final int LASTS = 600, RESTS = 12000;
	/** The least energy that will start it (it takes all you have), and what the core holds (a point of damage each). */
	public static final float LEAST_ENERGY = 50.0F, CORE = 100.0F;
	/** The film, and how long the cloud takes to gather (it can't be hurt, and does nothing, meanwhile). */
	static final int FILM = 50;
	public static final int RISE = 30;
	/** Its body: whole, and as one of three. */
	private static final EntityDimensions WHOLE = EntityDimensions.fixed(1.8F, 1.8F).withEyeHeight(0.9F);
	private static final EntityDimensions THIRD = EntityDimensions.fixed(1.2F, 1.2F).withEyeHeight(0.6F);
	/** Flying (blocks a tick), and with sprint; how much slower it goes while it aims; and through blocks. */
	public static final double SPEED = 0.5, FAST = 0.75, CLIMB = 0.4, AIMING_SLOWS = 0.35, SEEP = 0.3;
	/** How long you push at a wall before you start through it (ticks). */
	public static final int PRESS = 6;
	/** A stream: a cube this often while left click is held (ticks), this fast, this hard. */
	static final int STREAM_EVERY = 3;
	static final float CUBE_SPEED = 1.6F, CUBE_HIT = 5.0F;
	/** Right click let go within this long (ticks) is a dive: how long, how fast, how hard, and how soon again. */
	static final int TAP = 5, DIVE = 14, DIVE_AGAIN = 50;
	public static final double DIVE_SPEED = 1.1;
	static final float DIVE_HIT = 20.0F;
	/** The spear: how long it follows, then holds (ticks); its reach, how near its line it hits (blocks), how hard, how soon again. */
	public static final int AIM = 20, LOCK = 10, STRUCK = 8;
	public static final double SPEAR_REACH = 24.0;
	static final double SPEAR_WIDTH = 0.8;
	public static final float SPEAR_HIT = 12.0F;
	static final int SPEAR_AGAIN = 100;
	/** How near your crosshair someone has to be for the line to take to them (the cosine of the angle: about 10 degrees). */
	static final double SPEAR_HELP = 0.985;
	/** Split in three: for how long, and how soon again (ticks). */
	static final int SPLIT = 200, SPLIT_AGAIN = 100;
	/** How far it shakes others' nanites loose, and calls nanite mobs from (blocks). */
	public static final double UNBINDS = 24.0, CALLS = 32.0;
	/** How long nanites stay loose after the last shake (ticks). */
	static final int LOOSE = 30;
	/** What hurts it more or less: fire, arrows and the like, a splash of water, water it's in (each half second), and between hits (ticks). */
	static final float FIRE_HURTS = 2.0F, SHOTS_HURT = 0.5F, SPLASH_WATER = 12.0F, WATER_HURTS = 1.0F;
	static final int HIT_AGAIN = 10;
	/** How often it hums (ticks). */
	static final long HUMS = 70L;
	/** Seeping: it picks blocks apart this often (ticks), this many, none harder than this. */
	static final int PICK_EVERY = 4, PICK_MOST = 2;
	static final float PICK_HARDEST = 50.0F;

	/** What it's doing: flying, diving, drawing its spear, holding it, and just struck. */
	public static final int FLYING = 0, DIVING = 1, AIMING = 2, LOCKED = 3, STRIKING = 4;

	/**
	 * The Unbound as everyone sees it: when it began and ends, what it's doing since when and which way, whether it's split
	 * in three, and when it was last hurt (game time).
	 */
	public record Live(long start, long end, int mode, long since, Vec3 way, boolean split, long hurt) {
		static final StreamCodec<ByteBuf, Live> STREAM = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Live::start, ByteBufCodecs.VAR_LONG, Live::end, ByteBufCodecs.VAR_INT, Live::mode, ByteBufCodecs.VAR_LONG, Live::since,
			Vec3.STREAM_CODEC, Live::way, ByteBufCodecs.BOOL, Live::split, ByteBufCodecs.VAR_LONG, Live::hurt, Live::new);

		Live doing(final int mode, final long now, final Vec3 way) {
			return new Live(this.start, this.end, mode, now, way, this.split, this.hurt);
		}

		Live toward(final Vec3 way) {
			return new Live(this.start, this.end, this.mode, this.since, way, this.split, this.hurt);
		}

		Live split(final boolean split) {
			return new Live(this.start, this.end, this.mode, this.since, this.way, split, this.hurt);
		}

		Live hurt(final long now) {
			return new Live(this.start, this.end, this.mode, this.since, this.way, this.split, now);
		}
	}

	/** On a player while they're The Unbound; everyone's game knows. Not saved: it ends if you leave. */
	public static final AttachmentType<Live> LIVE = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "unbound"),
		builder -> builder.syncWith(Live.STREAM, AttachmentSyncPredicate.all()));
	/** When (game time) a player may be The Unbound again. */
	public static final AttachmentType<Long> RESTED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "unbound_rested"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath().syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** Until when (game time) a player's (or nanite folk's) nanites are shaken loose. */
	public static final AttachmentType<Long> SHAKEN = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "unbound_shaken"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** The world's side of one. */
	private static final class Body {
		float core = CORE;
		boolean firing;
		/** When right click went down (server ticks of the player), or -1. */
		int pressed = -1;
		int nextDive;
		int nextSpear;
		int nextSplit;
		int splitUntil;
		int lastHurt = -HIT_AGAIN;
		/** The last place there was room for your own body, and the world it's in. */
		Vec3 open;
		ServerLevel level;
		final Set<Integer> dived = new HashSet<>();
		final List<UnboundPiece> pieces = new ArrayList<>();
		final Set<Mob> helpers = new HashSet<>();

		Body(final ServerPlayer player) {
			this.open = player.position();
			this.level = player.level();
		}
	}

	private static final Map<UUID, Body> BODIES = new HashMap<>();

	private Unbound() {
	}

	public static void init() {
		UnboundKinds.init();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (BODIES.isEmpty()) {
				return;
			}
			for (UUID id : new ArrayList<>(BODIES.keySet())) {
				final ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null) {
					forget(BODIES.remove(id));
				} else {
					tick(player);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> end(handler.player));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BODIES.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && on(player)) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !hurt(player, source, amount));
	}

	// ---------------------------------------------------------------- both sides

	/** Is this player The Unbound right now? */
	public static boolean on(final Player player) {
		return player.hasAttached(LIVE) && NanoAttachments.get(player).form() == NanoForm.SWARM;
	}

	public static @Nullable Live live(final Player player) {
		return on(player) ? player.getAttached(LIVE) : null;
	}

	/** Its body's size (the scout swarm's, if it isn't one). */
	public static EntityDimensions dimensions(final Player player, final EntityDimensions swarm) {
		final Live live = live(player);
		return live == null ? swarm : live.split() ? THIRD : WHOLE;
	}

	/** Are this one's nanites shaken loose by someone else's Unbound? */
	public static boolean shaken(final Entity entity) {
		final Long until = entity.getAttached(SHAKEN);
		return until != null && entity.level().getGameTime() < until;
	}

	/** Is every nanite power open to this player? */
	public static boolean opened(final Player player) {
		return (NanoOpening.opened(player) & NanoFeatures.ALL) == NanoFeatures.ALL;
	}

	/** How long until it may be used again (ticks; 0 now). */
	public static long rest(final Player player) {
		return player.isCreative() ? 0L : Math.max(0L, player.getAttachedOrElse(RESTED, 0L) - player.level().getGameTime());
	}

	/** One tick of its flight, eased toward from the speed it has ({@code now}); a dive goes its own way. */
	public static Vec3 motion(final Player player, final Live live, final Input input, final Vec3 now) {
		if (live.mode() == DIVING) {
			return live.way().scale(DIVE_SPEED);
		}
		if (player.level().getGameTime() - live.start() < RISE) {
			return now.scale(0.7).add(0.0, 0.02, 0.0); // (gathering: it only lifts a little)
		}
		final Vec3 look = player.getLookAngle();
		final Vec3 left = Vec3.directionFromRotation(0.0F, player.getYRot() - 90.0F);
		Vec3 wish = look.scale((input.forward() ? 1.0 : 0.0) - (input.backward() ? 1.0 : 0.0)).add(left.scale((input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0)));
		if (wish.lengthSqr() > 1.0) {
			wish = wish.normalize();
		}
		final double slow = live.mode() == AIMING || live.mode() == LOCKED ? AIMING_SLOWS : 1.0;
		final Vec3 to = wish.scale((input.sprint() ? FAST : SPEED) * slow).add(0.0, ((input.jump() ? 1.0 : 0.0) - (input.shift() ? 1.0 : 0.0)) * CLIMB * slow, 0.0);
		return now.add(to.subtract(now).scale(0.14));
	}

	/** Is it in a block, or would it be, moving this far? */
	public static boolean blocked(final Player player, final Vec3 motion) {
		return !player.level().noCollision(player, player.getBoundingBox().expandTowards(motion).deflate(1.0E-3));
	}

	/** May it seep that way: is there nothing in the way that nothing can break (bedrock, a barrier)? */
	public static boolean seeps(final Player player, final Vec3 motion) {
		final AABB box = player.getBoundingBox().expandTowards(motion).deflate(1.0E-3);
		for (BlockPos pos : BlockPos.betweenClosed(box)) {
			final BlockState state = player.level().getBlockState(pos);
			if (state.getDestroySpeed(player.level(), pos) < 0.0F && !state.getCollisionShape(player.level(), pos).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- starting and ending

	/** Back + C as the scout swarm, or the wheel: into The Unbound, if it's yours and rested. False (and you're told why) if not. */
	public static boolean begin(final ServerPlayer player) {
		if (on(player) || player.isSpectator() || !player.isAlive() || player.isPassenger() || !NanoAttachments.get(player).absorbed() || shaken(player)) {
			return false;
		}
		if (!opened(player)) {
			tell(player, Txt.t("unbound.locked", "The Unbound opens once every nanite power has"));
			return false;
		}
		final long rest = rest(player);
		if (rest > 0L) {
			tell(player, Txt.t("unbound.resting", "The Unbound is resting: %s", clock(rest)));
			return false;
		}
		if (!EnergyRules.affords(player, LEAST_ENERGY)) {
			tell(player, Txt.t("unbound.energy", "The Unbound needs at least half your energy, and takes it all"));
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		if (state.form() != NanoForm.SWARM) {
			if (state.form() != NanoForm.HUMAN || !state.feature(NanoFeatures.SWARM) || player.isFallFlying()) {
				return false;
			}
			if (player.isInWater()) {
				tell(player, Txt.t("wheel.busy.water", "Not in water")); // (nor does the scout swarm come apart in it)
				return false;
			}
			NanoServer.setForm(player, state.withForm(NanoForm.SWARM));
			if (NanoAttachments.get(player).form() != NanoForm.SWARM) {
				return false; // (held, or no room)
			}
		}
		final ServerLevel level = player.level();
		final long now = level.getGameTime();
		BODIES.put(player.getUUID(), new Body(player));
		player.setAttached(LIVE, new Live(now, now + LASTS, FLYING, now, Vec3.ZERO, false, 0L));
		player.refreshDimensions();
		energy(player, CORE);
		sound(player, NanoSounds.UNBOUND_RISE, 3.0F, 1.0F);
		if (player.connection != null) {
			UltimateFilm.play(player, UltimateFilm.CRANE, FILM, 32.0);
		}
		com.jaymospowers.power.nanite.server.NaniteDeeds.challenge(player, "unbound");
		NaniteBody.event("{} went Unbound", player.getName().getString());
		return true;
	}

	/** It ends: the cubes draw back into the scout swarm (out of energy, that ends too, the way it does). */
	public static void end(final ServerPlayer player) {
		final Body body = BODIES.remove(player.getUUID());
		if (!player.hasAttached(LIVE)) {
			forget(body);
			return;
		}
		player.removeAttached(LIVE);
		player.setAttached(RESTED, player.level().getGameTime() + RESTS);
		energy(player, 0.0F);
		player.noPhysics = player.isSpectator();
		player.refreshDimensions();
		if (body != null) {
			// (let go of inside a wall: back to the last place there was room)
			if (player.isAlive() && player.connection != null && !FormRules.roomToStandUp(player)) {
				toOpen(player, body);
			}
			forget(body);
		}
		sound(player, NanoSounds.UNBOUND_DEATH, 2.0F, 1.1F);
	}

	private static void toOpen(final ServerPlayer player, final Body body) {
		player.connection.teleport(new PositionMoveRotation(body.open, Vec3.ZERO, 0.0F, 0.0F), Relative.union(Relative.DELTA, Relative.ROTATION));
	}

	private static void forget(final @Nullable Body body) {
		if (body == null) {
			return;
		}
		body.pieces.forEach(Entity::discard);
		for (Mob helper : body.helpers) {
			if (helper.isAlive()) {
				helper.setTarget(null);
			}
		}
	}

	/** The core's what's left of your energy (nothing's kept where powers are free). */
	private static void energy(final ServerPlayer player, final float core) {
		if (EnergyRules.fair(player)) {
			NanoAttachments.setEnergy(player, core / CORE * EnergyRules.max(player));
		}
	}

	/** Ticks as minutes and seconds. */
	public static String clock(final long ticks) {
		final long seconds = (ticks + 19L) / 20L;
		return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60L, seconds % 60L);
	}

	private static void tell(final ServerPlayer player, final Component text) {
		if (player.connection != null) {
			player.sendOverlayMessage(text);
		}
	}

	private static void sound(final Entity at, final SoundEvent sound, final float volume, final float pitch) {
		at.level().playSound(null, at.getX(), at.getY() + at.getBbHeight() * 0.5, at.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	// ---------------------------------------------------------------- what you ask of it

	/** Left click went down or came up. */
	public static void fire(final ServerPlayer player, final boolean down) {
		final Body body = BODIES.get(player.getUUID());
		if (body != null) {
			body.firing = down;
			if (down && risen(player)) {
				sound(player, NanoSounds.UNBOUND_STREAM, 1.5F, 1.0F);
			}
		}
	}

	/** Right click went down (a tap dives, a hold draws the spear) or came up. */
	public static void aim(final ServerPlayer player, final boolean down) {
		final Body body = BODIES.get(player.getUUID());
		final Live live = live(player);
		if (body == null || live == null) {
			return;
		}
		if (down) {
			body.pressed = player.tickCount;
			return;
		}
		final boolean tap = body.pressed >= 0 && player.tickCount - body.pressed <= TAP;
		body.pressed = -1;
		if (live.mode() == AIMING) {
			player.setAttached(LIVE, live.doing(FLYING, player.level().getGameTime(), Vec3.ZERO)); // (let go before it locked)
		} else if (tap && live.mode() == FLYING && risen(player) && player.tickCount >= body.nextDive) {
			body.nextDive = player.tickCount + DIVE_AGAIN;
			body.dived.clear();
			player.setAttached(LIVE, live.doing(DIVING, player.level().getGameTime(), player.getLookAngle()));
			sound(player, NanoSounds.UNBOUND_DIVE, 2.0F, 1.0F);
		}
	}

	/** C: into three, or back into one. */
	public static void split(final ServerPlayer player) {
		final Body body = BODIES.get(player.getUUID());
		final Live live = live(player);
		if (body == null || live == null || !risen(player)) {
			return;
		}
		if (live.split()) {
			join(player, body, live);
			return;
		}
		if (player.tickCount < body.nextSplit || live.mode() != FLYING) {
			return;
		}
		final ServerLevel level = player.level();
		for (int i = 0; i < 2; i++) {
			final UnboundPiece piece = UnboundKinds.PIECE.create(level, EntitySpawnReason.EVENT);
			if (piece == null) {
				return;
			}
			piece.of(player, i);
			final Vec3 side = Vec3.directionFromRotation(0.0F, player.getYRot() + (i == 0 ? -90.0F : 90.0F));
			piece.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
			piece.setDeltaMovement(side.scale(0.7).add(0.0, 0.25, 0.0));
			level.addFreshEntity(piece);
			body.pieces.add(piece);
		}
		body.splitUntil = player.tickCount + SPLIT;
		player.setAttached(LIVE, live.split(true));
		player.refreshDimensions();
		sound(player, NanoSounds.UNBOUND_SPLIT, 2.0F, 1.0F);
	}

	private static void join(final ServerPlayer player, final Body body, final Live live) {
		for (UnboundPiece piece : body.pieces) {
			player.level().sendParticles(ParticleTypes.GLOW, piece.getX(), piece.getY() + 0.6, piece.getZ(), 12, 0.4, 0.4, 0.4, 0.05);
			piece.discard();
		}
		body.pieces.clear();
		body.nextSplit = player.tickCount + SPLIT_AGAIN;
		player.setAttached(LIVE, live.split(false));
		player.refreshDimensions();
		sound(player, NanoSounds.UNBOUND_JOIN, 1.5F, 1.0F);
	}

	private static boolean risen(final ServerPlayer player) {
		final Live live = live(player);
		return live != null && player.level().getGameTime() - live.start() >= RISE;
	}

	// ---------------------------------------------------------------- every tick

	/** Every tick of someone who's The Unbound. */
	public static void tick(final ServerPlayer player) {
		final Body body = BODIES.get(player.getUUID());
		Live live = live(player);
		final ServerLevel level = player.level();
		final long now = level.getGameTime();
		if (body == null || live == null || !player.isAlive() || player.isSpectator() || now >= live.end()) {
			end(player);
			return;
		}
		if (player.isFullyFrozen() || player.isInPowderSnow) {
			freeze(player);
			return;
		}
		player.resetFallDistance();
		if (body.level != level) {
			// through a portal: the other two and the helpers stay behind
			body.level = level;
			body.open = player.position();
			forget(body);
			body.helpers.clear();
			if (live.split()) {
				join(player, body, live);
				live = live(player);
			}
		}
		if (player.isInWaterOrRain() && now % 10L == 0L && risen(player) && !wear(player, body, WATER_HURTS)) {
			return;
		}
		if (FormRules.roomToStandUp(player)) {
			body.open = player.position();
		} else if (!seeps(player, Vec3.ZERO) && player.connection != null) {
			toOpen(player, body); // (in something nothing can break: their own game never goes there)
		}
		if (!risen(player)) {
			return;
		}
		if (now == live.start() + RISE) {
			sound(player, NanoSounds.UNBOUND_ROAR, 3.0F, 1.0F);
		}
		if ((now - live.start()) % HUMS == 0L) {
			sound(player, NanoSounds.UNBOUND_AMBIENT, 1.0F, 1.0F);
		}
		live = move(player, body, live, level, now);
		if (body.firing && live.mode() == FLYING && player.tickCount % STREAM_EVERY == 0) {
			stream(level, player);
		}
		if (live.split() && player.tickCount >= body.splitUntil) {
			join(player, body, live);
		}
		if (player.tickCount % PICK_EVERY == 0) {
			pickApart(level, player);
		}
		if (player.tickCount % 10 == 0) {
			unbind(level, player);
			callHelp(level, player, body);
		}
	}

	/** The dive or the spear, a tick further on. */
	private static Live move(final ServerPlayer player, final Body body, final Live live, final ServerLevel level, final long now) {
		final long age = now - live.since();
		Live next = live;
		switch (live.mode()) {
			case FLYING -> {
				if (body.pressed >= 0 && player.tickCount - body.pressed > TAP && player.tickCount >= body.nextSpear) {
					body.pressed = -1;
					next = live.doing(AIMING, now, aimed(level, player));
					sound(player, NanoSounds.UNBOUND_LANCE_CHARGE, 2.0F, 1.0F);
				}
			}
			case DIVING -> {
				dive(level, player, body, live.way());
				if (age >= DIVE) {
					next = live.doing(FLYING, now, Vec3.ZERO);
				}
			}
			case AIMING -> {
				if (age >= AIM) {
					next = live.doing(LOCKED, now, live.way());
				} else if (age % 2L == 0L) {
					next = live.toward(aimed(level, player));
				}
			}
			case LOCKED -> {
				if (age >= LOCK) {
					body.nextSpear = player.tickCount + SPEAR_AGAIN;
					strike(level, player, live.way());
					next = live.doing(STRIKING, now, live.way());
				}
			}
			default -> {
				if (age >= STRUCK) {
					next = live.doing(FLYING, now, Vec3.ZERO);
				}
			}
		}
		if (next != live) {
			player.setAttached(LIVE, next);
		}
		return next;
	}

	private static Vec3 middle(final Entity entity) {
		return entity.getBoundingBox().getCenter();
	}

	private static void stream(final ServerLevel level, final ServerPlayer player) {
		final UnboundCube cube = UnboundKinds.CUBE.create(level, EntitySpawnReason.TRIGGERED);
		if (cube == null) {
			return;
		}
		final Vec3 way = player.getLookAngle(), from = middle(player).add(way.scale(0.9));
		cube.setPos(from.x, from.y, from.z);
		cube.setOwner(player);
		cube.shoot(way.x, way.y, way.z, CUBE_SPEED, 1.5F);
		level.addFreshEntity(cube);
	}

	private static void dive(final ServerLevel level, final ServerPlayer player, final Body body, final Vec3 way) {
		for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(0.4), e -> hits(player, e))) {
			if (body.dived.add(hit.getId()) && hit.hurtServer(level, NanoDamage.of(level, NanoDamage.NANITE_SWARM, player, player), DIVE_HIT)) {
				hit.push(way.x * 1.2, 0.35, way.z * 1.2);
				player.setLastHurtMob(hit);
			}
		}
	}

	/** Where the spear points: at whoever's nearest your crosshair in reach, else where you look. */
	static Vec3 aimed(final ServerLevel level, final ServerPlayer player) {
		final Vec3 from = middle(player), look = player.getLookAngle();
		Vec3 best = look;
		double nearest = SPEAR_HELP;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, from.add(look.scale(SPEAR_REACH))).inflate(4.0), e -> hits(player, e))) {
			final Vec3 to = middle(e).subtract(from);
			if (to.length() > SPEAR_REACH || to.lengthSqr() < 1.0E-4) {
				continue;
			}
			final double along = to.normalize().dot(look);
			if (along > nearest) {
				nearest = along;
				best = to.normalize();
			}
		}
		return best;
	}

	/** Where a spear from here that way ends: the first block in its way, or as far as it reaches. */
	public static Vec3 spearEnd(final Player player, final Vec3 from, final Vec3 way) {
		final Vec3 far = from.add(way.scale(SPEAR_REACH));
		final HitResult hit = player.level().clip(new ClipContext(from, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? far : hit.getLocation();
	}

	/** The spear: everyone along its line, through armour and shields. */
	static void strike(final ServerLevel level, final ServerPlayer player, final Vec3 way) {
		final Vec3 from = middle(player), end = spearEnd(player, from, way);
		sound(player, NanoSounds.UNBOUND_LANCE, 3.0F, 1.0F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 14, 0.25, 0.25, 0.25, 0.25);
		for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(SPEAR_WIDTH + 1.0), e -> hits(player, e))) {
			final AABB box = hit.getBoundingBox().inflate(SPEAR_WIDTH);
			if ((box.contains(from) || box.clip(from, end).isPresent())
				&& hit.hurtServer(level, NanoDamage.of(level, NanoDamage.UNBINDING, player, player), SPEAR_HIT)) {
				player.setLastHurtMob(hit);
			}
		}
	}

	/** Seeping: the blocks round it in its way come apart, where mobs may break blocks (never one that holds something). */
	private static void pickApart(final ServerLevel level, final ServerPlayer player) {
		final AABB box = player.getBoundingBox().deflate(0.15);
		if (!player.mayBuild() || !level.getGameRules().get(GameRules.MOB_GRIEFING) || level.noCollision(player, box)) {
			return;
		}
		int picked = 0;
		for (BlockPos pos : BlockPos.betweenClosed(box)) {
			final BlockState state = level.getBlockState(pos);
			final float hard = state.getDestroySpeed(level, pos);
			if (state.isAir() || state.hasBlockEntity() || state.is(BlockTags.WITHER_IMMUNE) || hard < 0.0F || hard >= PICK_HARDEST
				|| state.getCollisionShape(level, pos).isEmpty()) {
				continue;
			}
			level.destroyBlock(pos.immutable(), true, player);
			if (++picked >= PICK_MOST) {
				return;
			}
		}
	}

	/** Everyone else's nanites near it come loose: out of their form, their suit's plates scattered, no powers till it's past. */
	private static void unbind(final ServerLevel level, final ServerPlayer player) {
		for (ServerPlayer other : level.players()) {
			if (other != player && other.distanceToSqr(player) <= UNBINDS * UNBINDS) {
				shake(other);
			}
		}
		// the nanite folk too (the Mad Tinkerer, the Swarm's people): no long arms, no legs up walls, none of his works
		for (Mob folk : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(UNBINDS), NanoNpcs::nanite)) {
			if (!shaken(folk)) {
				sound(folk, NanoSounds.UNBOUND_SHAKEN, 1.0F, 1.0F);
			}
			folk.setAttached(SHAKEN, level.getGameTime() + LOOSE);
		}
	}

	/** Shakes {@code player}'s nanites loose for a moment. */
	public static void shake(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (on(player) || !player.isAlive() || player.isCreative() || player.isSpectator() || !state.absorbed() && !state.suited()) {
			return;
		}
		if (!shaken(player)) {
			sound(player, NanoSounds.UNBOUND_SHAKEN, 1.0F, 1.0F);
			tell(player, Txt.t("unbound.shaken", "Your nanites are shaken loose"));
		}
		player.setAttached(SHAKEN, player.level().getGameTime() + LOOSE);
		SuitSkin.scatter(player);
	}

	/** Nanite mobs near it take its side: they leave it alone, and go for whoever it's fighting. */
	private static void callHelp(final ServerLevel level, final ServerPlayer player, final Body body) {
		body.helpers.removeIf(mob -> !mob.isAlive() || mob.distanceToSqr(player) > CALLS * CALLS * 2.0);
		LivingEntity foe = null;
		boolean looked = false;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(CALLS), NaniteCold::nanites)) {
			body.helpers.add(mob);
			if (mob.getTarget() != null && mob.getTarget() != player && fights(player, mob.getTarget())) {
				continue;
			}
			if (!looked) {
				looked = true;
				foe = foe(level, player);
			}
			if (foe != null && mob instanceof Lurker lurker && Lurker.disguised(lurker)) {
				lurker.wakeUp(foe);
			} else if (foe != null || mob.getTarget() == player) {
				mob.setTarget(foe);
			}
		}
	}

	/** Is this one of {@code player}'s helpers now? */
	private static boolean helps(final ServerPlayer player, final @Nullable Entity entity) {
		final Body body = BODIES.get(player.getUUID());
		return body != null && entity instanceof Mob mob && (body.helpers.contains(mob) || mob instanceof UnboundPiece);
	}

	/** Could its blows land on this one (not its pieces, its helpers, its pets, or whoever's on its team)? */
	static boolean hits(final ServerPlayer player, final LivingEntity e) {
		return e != player && e.isAlive() && !helps(player, e) && !player.isAlliedTo(e) && !(e instanceof OwnableEntity pet && pet.getOwner() == player)
			&& !(e instanceof Player other && (other.isCreative() || other.isSpectator()));
	}

	/** Is this someone it's fighting: a monster, or whoever it struck, or who's after it? (Its pieces and helpers go for no one else.) */
	static boolean fights(final ServerPlayer player, final LivingEntity e) {
		return hits(player, e) && (e instanceof Enemy || e == player.getLastHurtMob() || e == player.getLastHurtByMob() || e instanceof Mob mob && mob.getTarget() == player);
	}

	/** The nearest one it's fighting: whoever it last struck, first. */
	static @Nullable LivingEntity foe(final ServerLevel level, final ServerPlayer player) {
		final LivingEntity last = player.getLastHurtMob();
		if (last != null && last.level() == level && last.distanceToSqr(player) < CALLS * CALLS && fights(player, last)) {
			return last;
		}
		return level.getNearestEntity(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(UNBINDS), e -> fights(player, e)),
			net.minecraft.world.entity.ai.targeting.TargetingConditions.forCombat().ignoreInvisibilityTesting().ignoreLineOfSight(), player, player.getX(), player.getY(), player.getZ());
	}

	// ---------------------------------------------------------------- hurt

	/** A hit on it, or on a piece of it: it wears the core down instead of hurting you. True: it's dealt with. */
	static boolean hurt(final ServerPlayer player, final DamageSource source, final float amount) {
		final Body body = BODIES.get(player.getUUID());
		if (body == null) {
			return false;
		}
		if (!risen(player) || source.is(DamageTypes.IN_WALL) || source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING)
			|| helps(player, source.getEntity()) || source.getEntity() == player) {
			return true;
		}
		if (ColdHits.cold(player, source)) {
			freeze(player);
			return true;
		}
		if (player.tickCount - body.lastHurt < HIT_AGAIN) {
			return true;
		}
		body.lastHurt = player.tickCount;
		float hurt = amount;
		if (source.is(DamageTypeTags.IS_FIRE)) {
			hurt *= FIRE_HURTS;
		} else if (splashed(source)) {
			hurt = SPLASH_WATER;
		} else if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			hurt *= SHOTS_HURT;
		}
		if (source.getEntity() instanceof LivingEntity attacker) {
			player.setLastHurtByMob(attacker);
		}
		player.setAttached(LIVE, player.getAttached(LIVE).hurt(player.level().getGameTime()));
		sound(player, NanoSounds.UNBOUND_HURT, 1.5F, 1.0F);
		wear(player, body, hurt);
		return true;
	}

	/** Is this a splash water bottle landing on it? */
	private static boolean splashed(final DamageSource source) {
		if (!(source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion potion)) {
			return false;
		}
		final net.minecraft.world.item.alchemy.PotionContents contents = potion.getItem().get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
		return contents != null && contents.is(net.minecraft.world.item.alchemy.Potions.WATER);
	}

	/** Its core worn down by this much; false if that was the last of it. */
	private static boolean wear(final ServerPlayer player, final Body body, final float hurt) {
		body.core -= hurt;
		if (body.core <= 0.0F) {
			end(player);
			return false;
		}
		energy(player, body.core);
		return true;
	}

	/** What's left of its core (0 to {@link #CORE}; 0 if it isn't one). */
	public static float core(final ServerPlayer player) {
		final Body body = BODIES.get(player.getUUID());
		return body == null ? 0.0F : Math.max(0.0F, body.core);
	}

	/** The cold freezes it stiff: it ends there and then. */
	private static void freeze(final ServerPlayer player) {
		player.level().sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 0.9, player.getZ(), 60, 1.2, 1.0, 1.2, 0.08);
		tell(player, Txt.t("unbound.frozen", "The cold stops The Unbound"));
		end(player);
	}

	/** How many of it there are besides you (split in three: 2). */
	public static int pieces(final ServerPlayer player) {
		final Body body = BODIES.get(player.getUUID());
		return body == null ? 0 : (int) body.pieces.stream().filter(Entity::isAlive).count();
	}
}
