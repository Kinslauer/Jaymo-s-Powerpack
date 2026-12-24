package com.jaymospowers.stamina;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Armed;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.ArmourEase;
import com.jaymospowers.core.ArmourKind;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.tinkering.smithing.LightArmour;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

/**
 * The dodge, from the ground up (Andy, 2026-11-30, with a clip of the way he wants it): one system for every way and every
 * mode, in place of our dash and rolls and of the fight's dashes on the ground (see {@code docs/dodge.md}).
 * <ul>
 * <li><b>A tap is a dash</b> ({@link #DASH}): a low skid the way you hold, any way, as many as you have stamina for, one every
 * {@link #COOLDOWN} ticks.</li>
 * <li><b>Held {@link #ROLL_HOLD_TICKS}, it goes on into a roll</b> ({@link #ROLL}): over the hands and shoulders and up onto
 * the feet. Once: no roll comes out of a roll, nor out of a dash chained on one, till you're back upright.</li>
 * <li>Still held as the roll comes onto its feet, it goes on down into prone ({@code DodgeClient}).</li>
 * <li>A backward dash and then Jump is the backflip ({@link #chainOnBackDash}).</li>
 * </ul>
 * For {@link #EVADE_TICKS} of a dash and {@link #EVADE_ROLL_TICKS} of a roll a melee blow or a projectile misses you. A dash ends
 * a swing under way, the string keeping its place ({@code Fighting#dodged}).
 * <p>Movement is the client's: it goes at once and tells the server ({@link Start}, {@link Extend}); the server checks the
 * rules, spends, opens the evasion, and tells the powers ({@link #onDodge}). {@link #ROLLING} is synced, so everyone sees it
 * ({@code EvadePose}). While it rolls the body is a block high at most ({@link #rollingLow}), so a roll goes under a low gap.
 */
public final class Dodge {
	// ===== the knobs ================================================================================================
	/** A dodge's kinds: the dash, the roll, and the flip in the air. */
	public static final int DASH = 0, ROLL = 1, FLIP = 2;
	/**
	 * Feathers' units ({@code Feathers.SCALE} a feather): a dash, and a roll in all (a dash held into one pays the difference).
	 * Andy's KingdomCome: Combat - Continue pick d6 (2026-12-18): Left Alt stays, at that mod's cost (18% of the bar, about
	 * 3.5 feathers); the roll still pays its two units more.
	 */
	public static final int DASH_COST = 11, COST = 13;
	/**
	 * (Andy's pick d6) Locked on in combat mode, Alt with only forward held is their short forward step: {@link #STEP_COST}
	 * (7% of the bar), {@link #STEP_SHARE} of a dash's way, and nothing misses you for it ({@link #forwardStep}).
	 */
	public static final int STEP_COST = 4;
	/** What a power's own dash or counter roll costs, "a dodge's worth" as the Alt dodge cost before Andy's pick d6 (feathers' units). */
	public static final int POWER_COST = 6;
	public static final double STEP_SHARE = 0.5, STEP_COS = 0.7;
	/** A dash's and a roll's speed along the ground, tick by tick (blocks/tick): about 2.6 and 4.1 blocks. */
	public static final double[] DASH_SPEED = {0.62, 0.58, 0.50, 0.40, 0.28, 0.16},
		ROLL_SPEED = {0.50, 0.54, 0.52, 0.48, 0.44, 0.40, 0.36, 0.30, 0.22, 0.15, 0.10, 0.06};
	/** How long a dash is drawn; a roll till it's on its feet, and then till it's upright (ticks). */
	public static final int DASH_TICKS = 14, ROLL_TICKS = 12, RISE_TICKS = 7;
	/** A dash's key held this long goes on into the roll (ticks). */
	public static final int ROLL_HOLD_TICKS = 5;
	/** Ticks between dodges. */
	public static final int COOLDOWN = 12;
	/** Ticks from the start of a dash, and of a roll, in which a blow or projectile misses. */
	public static final int EVADE_TICKS = 5, EVADE_ROLL_TICKS = 8;
	/** A hop is backward when it points more than 120 degrees from where the dodger faces (cosine of that angle). */
	public static final double BACKWARD_COS = -0.5;
	/** A full mailed-leather set's backward evade knocks an arrow aside at this share of its speed, then rests this long (ticks), less each Projectile Protection level worn by this much, and never less than the minimum. */
	static final double KNOCK_SPEED = 0.4;
	static final int KNOCK_REST = 20 * 15, KNOCK_PROTECTION = 10, KNOCK_REST_MIN = 20 * 5;
	/** Hunger (exhaustion; 4 is a hunger point) per dodge. */
	public static final float EXHAUSTION = 0.4F;
	/** The server lets a dodge through this many ticks early (client and server clocks differ a little). */
	static final int COOLDOWN_SLACK = 3;
	/**
	 * (Andy, 2026-11-28, MGSV's prone) A roll held all the way through goes straight on into prone as it comes onto its feet:
	 * the push along the roll's way it slides onto the belly with (blocks/tick), left to the ground's friction.
	 */
	public static final double PRONE_SLIDE_SPEED = 0.2;
	/** The flip: feathers it costs, the push along the way you hold and up (blocks/tick), how much of your own speed is kept, and how long the turn takes (ticks). */
	public static final int FLIP_COST = 4;
	public static final double FLIP_SPEED = 0.42, FLIP_UP = 0.3, FLIP_KEEP = 0.6;
	public static final int FLIP_TICKS = 10;
	/** The powers whose holders get the flip's lift ({@link #flipLift}): they fly, or are stronger, or bend their own weight. */
	public static final java.util.Set<String> LIFT_POWERS = java.util.Set.of("web", "gravity", "darktide", "wind", "zfighter", "smoke");
	/**
	 * (stylish combat, the Arsenal's Footwork) Quick feet: up to {@link #QUICK_RUN} dashes or flips back to back, only
	 * {@link #QUICK_GAP} ticks apart, before the usual {@link #COOLDOWN}; the run starts afresh once its first is
	 * {@link #QUICK_SPAN} ticks old. A flinch or a miss's recovery doesn't hold them back either.
	 */
	public static final int QUICK_RUN = 3, QUICK_GAP = 2, QUICK_SPAN = 30;
	/** Quick feet's share of a dodge's feathers (a dash 4 to 1, a roll's 2 to 1, a flip 4 to 1; never under one). */
	public static final float QUICK_SHARE = 0.25F;
	// ================================================================================================================

	/**
	 * Client → server: a dodge started along {@code (x, z)} (a unit vector on the ground): a dash, or a landing roll.
	 * {@code clash}: combat mode is on for them ({@link #look}).
	 */
	public record Start(float x, float z, boolean dash, boolean clash) implements CustomPacketPayload {
		public static final Type<Start> TYPE = new Type<>(JaymosPowers.id("dodge"));
		public static final StreamCodec<ByteBuf, Start> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Start::x, ByteBufCodecs.FLOAT, Start::z,
			ByteBufCodecs.BOOL, Start::dash, ByteBufCodecs.BOOL, Start::clash, Start::new);

		@Override
		public Type<Start> type() {
			return TYPE;
		}
	}

	/** Client → server: a flip started in the air along {@code (x, z)} (a unit vector on the ground). */
	public record Flip(float x, float z) implements CustomPacketPayload {
		public static final Type<Flip> TYPE = new Type<>(JaymosPowers.id("dodge_flip"));
		public static final StreamCodec<ByteBuf, Flip> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Flip::x, ByteBufCodecs.FLOAT, Flip::z, Flip::new);

		@Override
		public Type<Flip> type() {
			return TYPE;
		}
	}

	/** Client → server: the Dodge key is still held {@link #ROLL_HOLD_TICKS} into a dash: it goes on into the roll. */
	public record Extend() implements CustomPacketPayload {
		public static final Type<Extend> TYPE = new Type<>(JaymosPowers.id("dodge_extend"));
		public static final StreamCodec<ByteBuf, Extend> CODEC = StreamCodec.unit(new Extend());

		@Override
		public Type<Extend> type() {
			return TYPE;
		}
	}

	/**
	 * Kingdoms' spirit-stands b9 (Andy, 2026-12-08): with a mana spirit out, the roll is a dash the spirit pulls you through
	 * (upright, as far as the roll), and a jump while sprinting is a leap it throws you into ({@link #LEAP_SPEED} along your
	 * facing, {@link #LEAP_UP} more lift), for the roll's feathers ({@link #COST}).
	 */
	public static final double[] PULL_SPEED = {0.55, 0.60, 0.58, 0.52, 0.45, 0.38, 0.30, 0.22, 0.14, 0.08};
	public static final double LEAP_SPEED = 0.85, LEAP_UP = 0.15;

	/** Client → server: a sprinting jump the spirit threw into a leap along {@code (x, z)}. */
	public record Leap(float x, float z) implements CustomPacketPayload {
		public static final Type<Leap> TYPE = new Type<>(JaymosPowers.id("dodge_leap"));
		public static final StreamCodec<ByteBuf, Leap> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Leap::x, ByteBufCodecs.FLOAT, Leap::z, Leap::new);

		@Override
		public Type<Leap> type() {
			return TYPE;
		}
	}

	/**
	 * Whether {@code player}'s dashes are the acrobatic ones (both sides; the Agility points are only on their own client):
	 * Web and Wind holders, and anyone with the Agility that gives the backflip.
	 */
	public static boolean acrobatic(Player player) {
		net.minecraft.resources.Identifier power = player.getAttached(com.jaymospowers.core.Powers.POWER);
		return power != null && ACROBATIC_POWERS.contains(power.getPath())
			|| com.jaymospowers.core.Agility.points(player) >= com.jaymospowers.freerun.moves.Acrobatics.BACKFLIP_AGILITY;
	}

	/**
	 * How a dodge {@code player} starts is drawn ({@link #LOOK_OURS} and the rest; both sides): {@code dash}, a dash and not a
	 * landing; {@code clash}, combat mode on; {@code along}, the cosine of its way off where they face.
	 */
	public static int look(Player player, boolean dash, boolean clash, double along) {
		if (!dash || spiritCarries(player) || Boolean.TRUE.equals(player.getAttached(STRETCHY))) {
			return LOOK_OURS;
		}
		// (Andy's Spirit of Fight pick a8) a hammer or a war axe in hand in combat mode: every dash is their heavy dodge, shown
		// as the fight's dashes are (combat.Fighting#clashDash), our distance and frames kept
		if (clash && com.jaymospowers.combat.HammerSet.heavyDodge(player)) {
			return LOOK_CLASH;
		}
		if (acrobatic(player)) {
			return LOOK_LEGENDS;
		}
		return clash && along >= CLASH_COS ? LOOK_CLASH : LOOK_OURS;
	}

	/** Whether {@code player}'s mana spirit carries their dodges now (Kingdoms; both sides). */
	public static boolean spiritCarries(Player player) {
		return KingdomsCompat.spiritOut(player);
	}

	/**
	 * A dodge: when it started, which way it goes (a unit vector on the ground), its kind ({@link #DASH}, {@link #ROLL},
	 * {@link #FLIP}) and how it's drawn ({@link #look}).
	 */
	public record Rolling(long start, float x, float z, int kind, int look) {
		public static final StreamCodec<ByteBuf, Rolling> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Rolling::start,
			ByteBufCodecs.FLOAT, Rolling::x,
			ByteBufCodecs.FLOAT, Rolling::z,
			ByteBufCodecs.VAR_INT, Rolling::kind,
			ByteBufCodecs.VAR_INT, Rolling::look,
			Rolling::new);

		/** Drawn as our own ({@link #LOOK_OURS}). */
		public Rolling(long start, float x, float z, int kind) {
			this(start, x, z, kind, LOOK_OURS);
		}
	}

	/**
	 * How a dash is drawn (Andy, 2026-12-13, picking from every version we'd had: Combo Clash's own dash, and "web, wind and
	 * high agility should get the legends dodges that are more acrobatic"): our own ({@code EvadePose}), Combo Clash's own
	 * forward dash in its combat mode, or the Legends Mod Core's evades ({@code CoreMotionPal}). A roll and a flip are always our own.
	 */
	public static final int LOOK_OURS = 0, LOOK_CLASH = 1, LOOK_LEGENDS = 2;
	/** the fight's dash is its forward one: a dash this near straight ahead (cosine off where they face). */
	public static final double CLASH_COS = 0.5;
	/** The powers whose holders' dashes are the Legends evades. */
	public static final java.util.Set<String> ACROBATIC_POWERS = java.util.Set.of("web", "wind");

	/** How long a dodge of this kind is drawn, till the body is back as it was (ticks). */
	public static int drawn(int kind) {
		return kind == DASH ? DASH_TICKS : kind == FLIP ? FLIP_TICKS : ROLL_TICKS + RISE_TICKS;
	}

	/** (0.15.74) On a player who's dodging (or last did): synced to everyone, who draw the roll. */
	public static final AttachmentType<Rolling> ROLLING = AttachmentRegistry.create(JaymosPowers.id("dodge_roll"),
		builder -> builder.syncWith(Rolling.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/**
	 * Rubber-folk and Verdants (Kingdoms' heritage tags) do not tumble: their dodge is a long lean away, the body drawn
	 * out thin ({@code EvadePose}). Seen by all, set by the server every {@link #STRETCHY_EVERY} ticks; not saved.
	 */
	public static final AttachmentType<Boolean> STRETCHY = AttachmentRegistry.create(JaymosPowers.id("dodge_stretchy"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	static final int STRETCHY_EVERY = 40;
	private static final List<String> STRETCHY_TAGS = List.of("jaymoskingdoms_heritage_rubberfolk", "jaymoskingdoms_heritage_verdant");

	/**
	 * Client only: the local player's entity id and the game time their own roll began, so the low body shows the moment
	 * they hop (before the server's copy comes back).
	 */
	public static volatile int localRollId = -1;
	public static volatile long localRollStart = Long.MIN_VALUE / 2;

	/**
	 * Whether {@code player} is in a dodge's roll on the ground (not the flip in the air), rolled up small: for those
	 * {@link #ROLL_TICKS} ticks the body is the crawl's low one ({@code CrawlPlayerMixin}), so a roll goes under a gap a block
	 * and a half high. Standing up afterwards is vanilla's: a crouch or crawl is kept until there's room. Either side.
	 */
	public static boolean rollingLow(Player player) {
		long now = player.level().getGameTime();
		if (player.level().isClientSide() && player.getId() == localRollId && now - localRollStart < ROLL_TICKS) {
			return true;
		}
		Rolling rolling = player.getAttached(ROLLING);
		return rolling != null && rolling.kind() == ROLL && now - rolling.start() < ROLL_TICKS;
	}

	/** Told of every dodge the server lets through. */
	@FunctionalInterface
	public interface Listener {
		void dodged(ServerPlayer player, Vec3 direction);
	}

	/** Server: whether each player's last dodge hopped backward (from the Start payload's direction against where they faced). */
	private static final Map<UUID, Boolean> BACKWARD = new HashMap<>();
	/** Server: game time each player's mailed backstep may knock an arrow aside again. */
	private static final Map<UUID, Long> KNOCK_READY = new HashMap<>();
	private static final List<Listener> LISTENERS = new ArrayList<>();
	/** Server: game time of each player's last dodge. */
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** Start tick of the dodge that already earned an opening, even if several attacks arrive together. */
	private static final Map<UUID, Long> PERFECT = new HashMap<>();
	private static final int PERFECT_TICKS = 2;
	/**
	 * (2026-12-24, the INFERNO devlogs Andy shared: "dodge right as the hit lands to avoid damage and regain stamina") What
	 * each player's dodge under way really took from the bar; a perfect one gives it back, once.
	 */
	private static final Map<UUID, Integer> PAID = new HashMap<>();

	/** Server → the dodger: a perfect dodge gave {@code regained} stamina back (the bar shows it in gold). */
	public record Perfect(int regained) implements CustomPacketPayload {
		public static final Type<Perfect> TYPE = new Type<>(JaymosPowers.id("dodge_perfect"));
		public static final StreamCodec<ByteBuf, Perfect> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Perfect::regained, Perfect::new);

		@Override
		public Type<Perfect> type() {
			return TYPE;
		}
	}

	/** Spends {@code cost} for a dodge and notes what it took ({@link #PAID}), on top of {@code before} already paid for it. */
	private static boolean pay(ServerPlayer player, int cost, int before) {
		int had = Feathers.view(player).spendable();
		if (!Feathers.spend(player, cost)) {
			return false;
		}
		PAID.put(player.getUUID(), before + Math.max(0, had - Feathers.view(player).spendable()));
		return true;
	}

	/** A perfect dodge: what it cost comes back. */
	private static void payBack(ServerPlayer player) {
		Integer paid = PAID.remove(player.getUUID());
		if (paid == null || paid <= 0) {
			return;
		}
		Feathers.refund(player, paid);
		if (ServerPlayNetworking.canSend(player, Perfect.TYPE)) {
			ServerPlayNetworking.send(player, new Perfect(paid));
		}
	}
	/** The wait owed after each player's last dodge (the usual {@link #COOLDOWN}, or quick feet's gap), and their quick run. */
	private static final Map<UUID, Integer> GAP = new HashMap<>();
	private static final Map<UUID, java.util.ArrayDeque<Long>> RUNS = new HashMap<>();
	/** Who has quick feet now (both sides; the Arsenal's Footwork stance sets it). */
	public static java.util.function.Predicate<Player> quickFeet = player -> false;
	/** Server: until when (game time) blows miss each player. */
	private static final Map<UUID, Long> EVADES_UNTIL = new HashMap<>();
	/** Server: who has rolled since they were last upright. */
	private static final java.util.Set<UUID> ROLLED = new java.util.HashSet<>();

	private Dodge() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Perfect.TYPE, Perfect.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Start.TYPE, Start.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Start.TYPE, (payload, ctx) -> start(ctx.player(), payload));
		PayloadTypeRegistry.serverboundPlay().register(Flip.TYPE, Flip.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Flip.TYPE, (payload, ctx) -> flip(ctx.player(), payload));
		PayloadTypeRegistry.serverboundPlay().register(Extend.TYPE, Extend.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Extend.TYPE, (payload, ctx) -> extend(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(Leap.TYPE, Leap.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Leap.TYPE, (payload, ctx) -> leap(ctx.player(), payload));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && evades(player, source)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LAST.remove(handler.player.getUUID());
			PERFECT.remove(handler.player.getUUID());
			PAID.remove(handler.player.getUUID());
			GAP.remove(handler.player.getUUID());
			RUNS.remove(handler.player.getUUID());
			EVADES_UNTIL.remove(handler.player.getUUID());
			ROLLED.remove(handler.player.getUUID());
			BACKWARD.remove(handler.player.getUUID());
			KNOCK_READY.remove(handler.player.getUUID());
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % STRETCHY_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				boolean stretchy = false;
				for (String tag : STRETCHY_TAGS) {
					stretchy |= player.entityTags().contains(tag);
				}
				if (stretchy != Boolean.TRUE.equals(player.getAttached(STRETCHY))) {
					if (stretchy) {
						player.setAttached(STRETCHY, true);
					} else {
						player.removeAttached(STRETCHY);
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LAST.clear();
			PERFECT.clear();
			PAID.clear();
			GAP.clear();
			RUNS.clear();
			EVADES_UNTIL.clear();
			ROLLED.clear();
			BACKWARD.clear();
			KNOCK_READY.clear();
		});
	}

	/** Tells {@code listener} of every dodge from now on. */
	public static void onDodge(Listener listener) {
		LISTENERS.add(listener);
	}

	/** Told of every blow a dodge made miss. */
	@FunctionalInterface
	public interface EvadeListener {
		void evaded(ServerPlayer player, DamageSource source);
	}

	private static final List<EvadeListener> EVADE_LISTENERS = new ArrayList<>();

	/** Tells {@code listener} of every blow a dodge makes miss from now on (Web's danger sense, {@code WebSenseCue}). */
	public static void onEvade(EvadeListener listener) {
		EVADE_LISTENERS.add(listener);
	}

	/**
	 * Whether {@code player} may dodge now (both sides): on their own feet on the ground, in none of the powers' own
	 * moves, and not on a broken leg out of a splint (Wounds' {@link Breaks#legsUsable}, synced). Never lying prone
	 * ({@link Crawl#crawling}; Andy, 2026-11-28: "you shouldnt be able to dash while prone").
	 */
	public static boolean canDodge(Player player) {
		// (no dodging on a leg with a blade stuck in it: Lodged)
		return player.onGround() && Ledge.canHang(player) && !Ledge.onLedge(player) && !player.isUsingItem() && Breaks.legsUsable(player)
			&& !Crawl.crawling(player) && !com.jaymospowers.armory.Lodged.inLeg(player);
	}

	/**
	 * Andy: "its tied to weapon forms but activated by dodging in midair, after a jump". Whether {@code player} may turn
	 * the flip now (both sides): in the air on their own legs, a weapon in hand ({@link Armed#kind}), and Weapon Forms
	 * learnt ({@link KingdomsCompat#knowsForms}). That it follows a jump is the client's to know ({@code DodgeClient}).
	 */
	public static boolean canFlip(Player player) {
		return !player.onGround() && !player.isInWater() && !player.isFallFlying() && !player.getAbilities().flying && !player.isPassenger()
			&& !player.isUsingItem() && Ledge.canHang(player) && !Ledge.onLedge(player) && Breaks.legsUsable(player)
			&& Armed.kind(player.getMainHandItem()) != null && KingdomsCompat.knowsForms(player);
	}

	/**
	 * Andy: the flip "gives a lift if you have a flight ability. or increased strength / weight manipulation (web gravity,
	 * darktide, wind, zfighter, smoke, etc)". The lift {@code player}'s flip gets (both sides): {@link #FLIP_UP} for a
	 * {@link #LIFT_POWERS} holder, anyone who may fly, anyone under Strength and anyone with brawn (Might, size); none
	 * for the rest, whose flip only carries the jump they made.
	 */
	public static double flipLift(Player player) {
		net.minecraft.resources.Identifier power = player.getAttached(com.jaymospowers.core.Powers.POWER);
		boolean lifted = power != null && LIFT_POWERS.contains(power.getPath()) || player.getAbilities().mayfly
			|| player.hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH) || com.jaymospowers.power.web.KitchenCompat.brawn(player) > 0;
		return lifted ? FLIP_UP : 0.0;
	}

	private static void flip(ServerPlayer player, Flip flip) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		// (the client checked it was in the air as it turned; by now the server may already have it landed)
		if (last != null && now - last < gap(player) - COOLDOWN_SLACK || !(player.onGround() || canFlip(player))
			|| Armed.kind(player.getMainHandItem()) == null || !KingdomsCompat.knowsForms(player)) {
			return;
		}
		if (!pay(player, cost(player, FLIP_COST), 0)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		GAP.put(player.getUUID(), nextGap(player, RUNS.computeIfAbsent(player.getUUID(), id -> new java.util.ArrayDeque<>()), now));
		EVADES_UNTIL.put(player.getUUID(), now + EVADE_TICKS);
		BACKWARD.put(player.getUUID(), false);
		player.causeFoodExhaustion(EXHAUSTION);
		Vec3 dir = new Vec3(flip.x(), 0.0, flip.z());
		dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : dir.normalize();
		player.setAttached(ROLLING, new Rolling(now, (float)dir.x, (float)dir.z, FLIP));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.5F, 1.1F);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, dir);
		}
	}

	/** The wait owed after {@code player}'s last dodge (server). */
	private static int gap(Player player) {
		Integer gap = GAP.get(player.getUUID());
		return gap == null ? COOLDOWN : gap;
	}

	/**
	 * A dash or a flip went at {@code now}: the wait before the next (both sides keep their own {@code run}). Quick feet
	 * ({@link #quickFeet}) wait {@link #QUICK_GAP} till their run holds {@link #QUICK_RUN}; everyone else, {@link #COOLDOWN}.
	 */
	public static int nextGap(Player player, java.util.ArrayDeque<Long> run, long now) {
		if (!quickFeet.test(player)) {
			run.clear();
			return COOLDOWN;
		}
		while (!run.isEmpty() && now - run.peekFirst() > QUICK_SPAN) {
			run.pollFirst();
		}
		run.addLast(now);
		return run.size() < QUICK_RUN ? QUICK_GAP : COOLDOWN;
	}

	/** Whether {@code player} is in a dodge on the ground, not yet back upright. */
	private static boolean low(Player player, long now) {
		Rolling rolling = player.getAttached(ROLLING);
		return rolling != null && rolling.kind() != FLIP && now - rolling.start() < drawn(rolling.kind());
	}

	private static void start(ServerPlayer player, Start start) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		// the client checked the ground as it went; by now the server may already have it in the air
		if (last != null && now - last < gap(player) - COOLDOWN_SLACK || !(Ledge.canHang(player) && !Ledge.onLedge(player) && Breaks.legsUsable(player))
			|| Crawl.crawling(player) || com.jaymospowers.combat.Fighting.clashStunned(player)
			|| com.jaymospowers.combat.Tempo.dodgeLocked(player) && !quickFeet.test(player)) {
			// (never from prone, nor out of a stun: that's the evasive's; nor out of a flinch or a miss's recovery, Tempo)
			return;
		}
		if (!low(player, now)) {
			ROLLED.remove(player.getUUID());
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 dir = new Vec3(start.x(), 0.0, start.z());
		dir = dir.lengthSqr() < 1.0E-4 ? facing.reverse() : dir.normalize();
		// (Andy's KingdomCome pick d6) locked on, straight ahead: the short forward step, cheaper and with nothing missing you
		boolean step = forwardStep(player, start.dash(), start.clash(), dir.dot(facing));
		// (a landing roll is the landing's: it goes whatever came before it)
		if (!pay(player, cost(player, step ? STEP_COST : start.dash() ? DASH_COST : COST), 0)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		GAP.put(player.getUUID(), start.dash() ? nextGap(player, RUNS.computeIfAbsent(player.getUUID(), id -> new java.util.ArrayDeque<>()), now) : COOLDOWN);
		if (!step) {
			EVADES_UNTIL.put(player.getUUID(), now + (start.dash() ? EVADE_TICKS : EVADE_ROLL_TICKS));
		}
		if (!start.dash()) {
			ROLLED.add(player.getUUID());
		}
		player.causeFoodExhaustion(EXHAUSTION);
		BACKWARD.put(player.getUUID(), dir.dot(facing) < BACKWARD_COS);
		// (a landing roll with a spirit out is its pulled dash: upright)
		int kind = start.dash() || spiritCarries(player) ? DASH : ROLL;
		int look = look(player, start.dash(), start.clash(), dir.dot(facing));
		player.setAttached(ROLLING, new Rolling(now, (float)dir.x, (float)dir.z, kind, look));
		com.jaymospowers.combat.Fighting.dodged(player, dir.dot(facing) > -BACKWARD_COS);
		if (look == LOOK_CLASH && !com.jaymospowers.combat.Fighting.clashDash(player, dir)) {
			// (its motion couldn't be played: drawn as our own)
			player.setAttached(ROLLING, new Rolling(now, (float)dir.x, (float)dir.z, kind, LOOK_OURS));
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.7F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.6F, 0.8F);
		skid(level, player, dir);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, dir);
		}
	}

	/** The ground kicked up as the feet skid: bits of whatever they're on. */
	private static void skid(ServerLevel level, ServerPlayer player, Vec3 dir) {
		net.minecraft.world.level.block.state.BlockState floor = level.getBlockState(net.minecraft.core.BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ()));
		level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.1, player.getZ(), 3, 0.2, 0.02, 0.2, 0.02);
		if (!floor.isAir()) {
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, floor), player.getX() - dir.x * 0.3, player.getY() + 0.05,
				player.getZ() - dir.z * 0.3, 8, 0.2, 0.02, 0.2, 0.1);
		}
	}

	/** What a dodge of {@code base} stamina costs {@code player} now: half under Kingdoms' Tactical Maneuver (a Ranger's tree upgrade), and {@link #quick} with quick feet. */
	private static int cost(ServerPlayer player, int base) {
		return quick(player, com.jaymospowers.compat.KingdomsCompat.hasEffect(player, "tactical_maneuver") ? Math.max(1, (base + 1) / 2) : base);
	}

	/**
	 * (Andy's KingdomCome pick d6) Whether a dash ({@code dash}, in combat mode: {@code clash}) going {@code ahead} (the cosine
	 * off where {@code player} faces) is the short forward step: locked on to someone, and near straight ahead. Both sides.
	 */
	public static boolean forwardStep(Player player, boolean dash, boolean clash, double ahead) {
		return dash && clash && ahead >= STEP_COS && com.jaymospowers.core.LockOn.target(player) != null;
	}

	/**
	 * A dash, roll or flip of {@code base} feathers with quick feet ({@link #quickFeet}, the Arsenal's Footwork stance;
	 * Andy, 2026-12-03: "they should take far less stamina"): a {@link #QUICK_SHARE} of it, at least one (both sides).
	 */
	public static int quick(Player player, int base) {
		return quickFeet.test(player) ? Math.max(1, Math.round(base * QUICK_SHARE)) : base;
	}

	/** The key held into a dash: it goes on into the roll from now, the way the dash went. Once, till they're upright again. */
	private static void extend(ServerPlayer player) {
		Rolling rolling = player.getAttached(ROLLING);
		long now = player.level().getGameTime();
		if (rolling == null || rolling.kind() != DASH || now - rolling.start() >= DASH_TICKS || ROLLED.contains(player.getUUID())
			|| !pay(player, cost(player, COST - DASH_COST), PAID.getOrDefault(player.getUUID(), 0))) {
			return;
		}
		ROLLED.add(player.getUUID());
		LAST.put(player.getUUID(), now);
		GAP.put(player.getUUID(), COOLDOWN);
		EVADES_UNTIL.put(player.getUUID(), now + EVADE_ROLL_TICKS);
		if (spiritCarries(player)) {
			// (Kingdoms' spirit-stands b9) no roll: the spirit pulls you on through, upright
			player.setAttached(ROLLING, new Rolling(now, rolling.x(), rolling.z(), DASH));
			KingdomsCompat.call("spirits.SpiritStance", "carried", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, false);
			return;
		}
		player.setAttached(ROLLING, new Rolling(now, rolling.x(), rolling.z(), ROLL));
		// (Andy, 2026-12-02: "vamp dodge roll, should be a bat cloud once unlocked, the dash remains") a vampire with a bat
		// gift goes as a cloud of bats instead (Kingdoms' BatCloud): nothing lands on bats, so no blow lands all the way
		if (KingdomsCompat.startBatCloud(player, drawn(ROLL))) {
			EVADES_UNTIL.put(player.getUUID(), now + drawn(ROLL));
			return;
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.7F, 0.7F);
	}

	/** A sprinting jump the spirit threw into a leap (spirit-stands b9): the roll's feathers, the dodge's wait. */
	private static void leap(ServerPlayer player, Leap leap) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < gap(player) - COOLDOWN_SLACK || !spiritCarries(player) || player.onGround() && !player.isSprinting()
			|| !Breaks.legsUsable(player) || !Feathers.spend(player, cost(player, COST))) {
			return;
		}
		LAST.put(player.getUUID(), now);
		GAP.put(player.getUUID(), COOLDOWN);
		player.causeFoodExhaustion(EXHAUSTION);
		player.resetFallDistance();
		KingdomsCompat.call("spirits.SpiritStance", "carried", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, true);
	}

	/**
	 * A move that is a dodge by another body (Acrobatics' standing backflip): off cooldown, it starts the dodge's evasion
	 * window and cooldown and tells the listeners, as {@link #start} does, but leaves the roll's pose and costs to the caller.
	 * False (and nothing done) while a dodge is cooling down.
	 */
	public static boolean dodgeBy(ServerPlayer player, Vec3 direction) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < gap(player) - COOLDOWN_SLACK) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		// (its cost is the caller's own: nothing of an earlier dodge's to give back)
		PAID.remove(player.getUUID());
		GAP.put(player.getUUID(), COOLDOWN);
		EVADES_UNTIL.put(player.getUUID(), now + EVADE_TICKS);
		player.causeFoodExhaustion(EXHAUSTION);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, direction);
		}
		return true;
	}

	/**
	 * A move chained onto a backward dash (the backflip: Jump pressed this soon after it): no later than {@code window}
	 * ticks (plus the clocks' slack) after a dash that went backward, it opens the evasion window and the cooldown afresh
	 * from now and tells the listeners, as {@link #dodgeBy} does, though the dash is still cooling down. False (and nothing
	 * done) otherwise.
	 */
	public static boolean chainOnBackDash(ServerPlayer player, Vec3 direction, int window) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		Rolling rolling = player.getAttached(ROLLING);
		if (last == null || now - last > window + COOLDOWN_SLACK || !Boolean.TRUE.equals(BACKWARD.get(player.getUUID()))
			|| rolling == null || rolling.kind() != DASH) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		GAP.put(player.getUUID(), COOLDOWN);
		EVADES_UNTIL.put(player.getUUID(), now + EVADE_TICKS);
		// (the dash is over: the backflip draws now)
		player.removeAttached(ROLLING);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, direction);
		}
		return true;
	}

	/** Whether {@code player} is in a dodge's first ticks. */
	public static boolean evading(ServerPlayer player) {
		Long until = EVADES_UNTIL.get(player.getUUID());
		return until != null && player.level().getGameTime() <= until;
	}

	/** A melee blow from something living, or a projectile, landing in the evasion window misses. */
	private static boolean evades(ServerPlayer player, DamageSource source) {
		if (!evading(player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		if (!(source.getDirectEntity() instanceof Projectile) && !(source.getDirectEntity() instanceof LivingEntity)) {
			return false;
		}
		boolean backward = Boolean.TRUE.equals(BACKWARD.get(player.getUUID()));
		if (backward && !ArmourEase.light(player)) {
			// a backward slip needs light feet: any plate and the blow lands
			return false;
		}
		ServerLevel level = player.level();
		if (backward && source.is(DamageTypes.ARROW) && source.getDirectEntity() instanceof AbstractArrow arrow && ready(player) && ArmourEase.fullSet(player, LightArmour.MAILED, ArmourKind.MAIL)) {
			arrow.setDeltaMovement(arrow.getDeltaMovement().scale(-KNOCK_SPEED));
			KNOCK_READY.put(player.getUUID(), level.getGameTime() + rest(player));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		long now = level.getGameTime();
		Long start = LAST.get(player.getUUID());
		if (start != null && now >= start && now - start < PERFECT_TICKS && !start.equals(PERFECT.get(player.getUUID()))
			&& source.getEntity() instanceof LivingEntity foe && foe != player && foe.isAlive()) {
			PERFECT.put(player.getUUID(), start);
			com.jaymospowers.combat.Guard.dodgeCounter(player, foe);
			payBack(player);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.65F, 1.65F);
			// (Andy's Spirit of Fight pick m5) the near miss: a grey afterimage and a chime, for the agile (combat.NearMiss)
			com.jaymospowers.combat.NearMiss.slipped(player, now - start);
		} else {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F, 1.6F);
		}
		for (EvadeListener listener : EVADE_LISTENERS) {
			listener.evaded(player, source);
		}
		return true;
	}

	private static boolean ready(ServerPlayer player) {
		Long at = KNOCK_READY.get(player.getUUID());
		return at == null || player.level().getGameTime() >= at;
	}

	/** Ticks a mailed backstep's knock-aside rests: {@link #KNOCK_REST}, less {@link #KNOCK_PROTECTION} per Projectile Protection level on the four worn pieces, at least {@link #KNOCK_REST_MIN}. */
	private static int rest(ServerPlayer player) {
		int levels = 0;
		var enchantments = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.PROJECTILE_PROTECTION);
		if (enchantments.isPresent()) {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				levels += player.getItemBySlot(slot).getEnchantments().getLevel(enchantments.get());
			}
		}
		return Math.max(KNOCK_REST_MIN, KNOCK_REST - KNOCK_PROTECTION * levels);
	}
}
