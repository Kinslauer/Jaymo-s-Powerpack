package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Lodged;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Agility;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.freerun.moves.Acrobatics;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.stamina.Feathers;
import io.netty.buffer.ByteBuf;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The dodge and the dash on the new core. Nothing here makes a blow miss: the body moves, and a blade misses because the
 * body isn't there ({@link BladeSweep} strikes what its edge meets). One caught late is still hit.
 * <ul>
 * <li><b>The dodge</b> ({@code dodge} module): the Dodge key on the ground is a quick step the way you're moving, back with
 * no movement key held. Held {@link #ROLL_HOLD_TICKS} it goes on into a roll the same way, once till you're upright again.
 * Pressed as you land from a fall it's the landing roll.</li>
 * <li>With a boxing style and bare hands the step is the style's own evade ({@link Evade}), and what it slips opens a counter.</li>
 * <li><b>The dash</b> ({@code dash} module): the same key in the air in combat mode, once a jump: {@link #AIR_TICKS} ticks
 * straight along the way held, ahead with none.</li>
 * <li><b>The perfect dodge</b> ({@code perfect_dodge} module): a blade that would have struck you where you stood when you
 * moved, at most {@link #PERFECT_TICKS} ticks ago, and struck you nowhere else, gives back the stamina the dodge took and
 * makes your next stroke land harder, as a parry does ({@link #wouldHave}, {@link #settle}).</li>
 * </ul>
 * All of them ask {@link Swing#yields} first: a stroke's wind-up and the end of its recovery give way, a live blade and its
 * follow-through don't. All of them drop the guard, which stays down till the body has stopped ({@link #moving}).
 *
 * <p>A player's movement is their client's ({@code DodgeClient}): it goes at once and tells the server, which checks the
 * rules, pays, and tells whoever listens ({@link #onDodge}); a move it doesn't allow is called off ({@link Refused}).
 * {@link #ROLLING} is synced, so everyone sees it.
 */
public final class Dodge {
	/** The kinds: the step, the roll, and the dash in the air; a boxer's evades come after ({@link Evade#kind}). */
	public static final int STEP = 0, ROLL = 1, AIR = 2;
	/** {@link Feathers}' units: a step, a roll in all (a step held into one pays the difference), and the short step ahead while locked on. */
	public static final int STEP_COST = 11, ROLL_COST = 13, SHORT_COST = 4;
	/** What a power's own dash or counter roll costs, "a dodge's worth". */
	public static final int POWER_COST = 6;
	/** The short step (locked on in combat mode, straight ahead): its share of a step's way, and how near ahead (cosine). */
	public static final double SHORT_SHARE = 0.5, SHORT_COS = 0.7;
	/** Speed along the ground, tick by tick (blocks a tick): a step goes about 2.6 blocks, a roll about 4.1. */
	public static final double[] STEP_SPEED = {0.62, 0.58, 0.50, 0.40, 0.28, 0.16},
		ROLL_SPEED = {0.50, 0.54, 0.52, 0.48, 0.44, 0.40, 0.36, 0.30, 0.22, 0.15, 0.10, 0.06};
	/** The dash in the air: how long, how fast (about 2.3 blocks), the most it rises, and the wait after it, shorter out of a string of blows. */
	public static final int AIR_TICKS = 3, AIR_COOLDOWN = 30, AIR_STRING_COOLDOWN = 12;
	public static final double AIR_SPEED = 0.76, AIR_RISE = 0.05;
	/** The share of its speed the dash in the air ends with, so it carries about as far as it says. */
	public static final double AIR_KEEP = 0.35;
	/** How long each is drawn (ticks): a step, a roll till it's on its feet and then till it's upright, the dash in the air. */
	public static final int STEP_TICKS = 14, ROLL_TICKS = 12, RISE_TICKS = 7, AIR_DRAWN = 8;
	/** The key held this long into a step goes on into the roll (ticks). */
	public static final int ROLL_HOLD_TICKS = 5;
	/** Ticks between dodges, and how early the server lets one through (the two clocks differ a little). */
	public static final int COOLDOWN = 12;
	static final int COOLDOWN_SLACK = 3;
	/** Backward is more than 120 degrees from where the dodger faces (cosine). */
	public static final double BACKWARD_COS = -0.5;
	/** Hunger (exhaustion; 4 is a hunger point) a dodge. */
	public static final float EXHAUSTION = 0.4F;
	/** A roll held all the way through goes on into prone with this push (blocks a tick). */
	public static final double PRONE_SLIDE_SPEED = 0.2;
	/** Quick feet (the Arsenal's Footwork): this many steps back to back this far apart, in this span, for this share of the stamina. */
	public static final int QUICK_RUN = 3, QUICK_GAP = 2, QUICK_SPAN = 30;
	public static final float QUICK_SHARE = 0.25F;
	/** How long after the body began to move a blade through where it stood is a perfect dodge, and how long the next stroke is the harder for it (ticks). */
	static final int PERFECT_TICKS = 5, OPENING_TICKS = 30;
	/** With a Kingdoms mana spirit out, the roll is a dash it pulls you through, and a sprinting jump a leap it throws you into. */
	public static final double[] PULL_SPEED = {0.55, 0.60, 0.58, 0.52, 0.45, 0.38, 0.30, 0.22, 0.14, 0.08};
	public static final double LEAP_SPEED = 0.85, LEAP_UP = 0.15;
	/** The powers whose holders step with the acrobatic evades. */
	private static final Set<String> ACROBATIC_POWERS = Set.of("web", "wind");
	private static final int STRETCHY_EVERY = 40;
	private static final List<String> STRETCHY_TAGS = List.of("jaymoskingdoms_heritage_rubberfolk", "jaymoskingdoms_heritage_verdant");

	/** The modules, as {@code fight.properties} has them (the game tests turn them off and on). */
	static boolean dodges = FightModules.DODGE, dashes = FightModules.DASH, perfects = FightModules.PERFECT_DODGE;

	/** A dodge as everyone sees it: when it began, its way (a unit vector on the ground), its kind, and whether it's an acrobat's. */
	public record Rolling(long start, float x, float z, int kind, boolean acrobatic) {
		public static final StreamCodec<ByteBuf, Rolling> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Rolling::start, ByteBufCodecs.FLOAT, Rolling::x,
			ByteBufCodecs.FLOAT, Rolling::z, ByteBufCodecs.VAR_INT, Rolling::kind, ByteBufCodecs.BOOL, Rolling::acrobatic, Rolling::new);
	}

	/** On a player who's dodging, or last did. */
	public static final AttachmentType<Rolling> ROLLING = AttachmentRegistry.create(JaymosPowers.id("dodge_roll"),
		builder -> builder.syncWith(Rolling.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Rubber-folk and Verdants (Kingdoms' heritage tags) don't tumble: they lean away, drawn out long and thin. */
	public static final AttachmentType<Boolean> STRETCHY = AttachmentRegistry.create(JaymosPowers.id("dodge_stretchy"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client only: our own roll, low from its first tick rather than from when the server's word of it is back. */
	public static volatile int localRollId = -1;
	public static volatile long localRollStart = Long.MIN_VALUE / 2;

	/** Who has quick feet now (both sides; the Arsenal's Footwork stance sets it). */
	public static Predicate<Player> quickFeet = player -> false;

	/** Told of every dodge on the ground the server lets through. */
	@FunctionalInterface
	public interface Listener {
		void dodged(ServerPlayer player, Vec3 direction);
	}

	/** Told of every blow a perfect dodge left cutting the air. */
	@FunctionalInterface
	public interface PerfectListener {
		void slipped(ServerPlayer player, DamageSource source);
	}

	private static final List<Listener> LISTENERS = new ArrayList<>();
	private static final List<PerfectListener> PERFECT_LISTENERS = new ArrayList<>();
	private static final Map<LivingEntity, Dodge> LIVE = new IdentityHashMap<>();

	private final LivingEntity owner;
	/** The last dodge: when it began (the owner's ticks), its kind, which way, the wait it leaves, and what it took from the bar. */
	private int began = -1000, kind, gap, paid;
	private boolean backward;
	/** When the dodge that a stroke was last thrown out of began. */
	private int struckOut = -2000;
	/** A step was held on into a roll, or a landing rolled, since the owner was last upright. */
	private boolean rolled;
	/** The dash in the air: uses since last touching ground, and when the next may go. */
	private int airUsed;
	private int airReady = -1000;
	private final ArrayDeque<Long> run = new ArrayDeque<>();
	/** The body as it stood when it began to move ({@link #left}; a step held into a roll began with the step), for the blades that come through there. */
	private List<LimbBoxes.Box> stood = List.of();
	private @Nullable AABB stoodIn;
	private Vec3 stoodAt = Vec3.ZERO;
	private int left = -1000;
	/** Strokes that went through there, by when they began; settled once each blade is spent. */
	private final Map<Swing, Integer> through = new IdentityHashMap<>();
	private boolean rewarded;
	private int openingUntil = -1000;
	/** The evade that slipped the blow, whose counter comes next; null out of a plain dodge. */
	private @Nullable Evade counter;

	private Dodge(LivingEntity owner) {
		this.owner = owner;
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Start.TYPE, Start.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Extend.TYPE, Extend.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Leap.TYPE, Leap.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(AirDash.TYPE, AirDash.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Refused.TYPE, Refused.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Perfect.TYPE, Perfect.CODEC);
		// (a client only moves if the server listens, so either side's switch turns a module off)
		if (FightModules.DODGE) {
			ServerPlayNetworking.registerGlobalReceiver(Start.TYPE, (payload, context) -> {
				if (!start(context.player(), payload.x(), payload.z(), payload.landing())) {
					refuse(context.player());
				}
			});
			ServerPlayNetworking.registerGlobalReceiver(Extend.TYPE, (payload, context) -> {
				if (!extend(context.player())) {
					refuse(context.player());
				}
			});
			ServerPlayNetworking.registerGlobalReceiver(Leap.TYPE, (payload, context) -> leap(context.player()));
			ServerTickEvents.END_SERVER_TICK.register(Dodge::stretchy);
		}
		if (FightModules.DASH) {
			ServerPlayNetworking.registerGlobalReceiver(AirDash.TYPE, (payload, context) -> {
				if (!airDash(context.player(), payload.x(), payload.z())) {
					refuse(context.player());
				}
			});
		}
		if (FightModules.DODGE || FightModules.DASH) {
			ServerTickEvents.END_SERVER_TICK.register(Dodge::tickAll);
			ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
		}
	}

	public static void onDodge(Listener listener) {
		LISTENERS.add(listener);
	}

	public static void onPerfect(PerfectListener listener) {
		PERFECT_LISTENERS.add(listener);
	}

	// ---------------------------------------------------------------- what both sides ask

	/**
	 * Whether {@code player} may dodge now: on their own feet on the ground, in none of the powers' own moves, not on a
	 * broken leg or one with a blade stuck in it, nor just struck in the knee ({@link Hampered}), and never lying prone.
	 */
	public static boolean canDodge(Player player) {
		return player.onGround() && fit(player) && !player.isUsingItem();
	}

	/** Whether {@code player} was struck so that no dodge goes, nor a step on into the roll, nor the spirit's leap ({@link Hampered}; both sides). */
	public static boolean locked(Player player) {
		return Hampered.rooted(player);
	}

	public static void predictParry(Player player) {
		Ripostes.predict(player);
	}

	private static boolean fit(Player player) {
		return !com.jaymospowers.power.darktide.DarktideUnder.away(player) && !Ripostes.locked(player) && !Stagger.reeling(player) && !Hampered.rooted(player) && player.isAlive() && !player.isSpectator() && Ledge.canHang(player) && !Ledge.onLedge(player) && Breaks.legsUsable(player) && !Crawl.crawling(player)
			&& !Lodged.inLeg(player);
	}

	/** Whether {@code player} may dash in the air now, but for the wait and the one a jump. */
	public static boolean canAirDash(Player player) {
		return !player.onGround() && !player.isInWater() && !player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying() && FightMode.on(player)
			&& fit(player) && !player.isUsingItem();
	}

	/** Whether a step going {@code ahead} (the cosine off where {@code player} faces) is the short one: locked on in combat mode, near straight ahead. */
	public static boolean shortStep(Player player, double ahead) {
		return ahead >= SHORT_COS && FightMode.on(player) && LockOn.target(player) != null;
	}

	/** Whether {@code player} steps with the acrobatic evades: Web and Wind holders, and the Agility that gives the backflip. */
	public static boolean acrobatic(Player player) {
		Identifier power = Powers.activeId(player);
		return power != null && ACROBATIC_POWERS.contains(power.getPath()) || Agility.points(player) >= Acrobatics.BACKFLIP_AGILITY;
	}

	/** Whether {@code player}'s mana spirit (Kingdoms) carries their dodges now. */
	public static boolean spiritCarries(Player player) {
		return KingdomsCompat.spiritOut(player);
	}

	/** How long a dodge of this kind is drawn, till the body is back as it was (ticks). */
	public static int drawn(int kind) {
		Evade evade = Evade.of(kind);
		if (evade != null) {
			return evade.ticks;
		}
		return kind == STEP ? STEP_TICKS : kind == AIR ? AIR_DRAWN : ROLL_TICKS + RISE_TICKS;
	}

	/** Whether {@code player} is rolling and so a block high at most ({@code CrawlPlayerMixin}): a roll goes under a low gap, and under a high cut. */
	public static boolean rollingLow(Player player) {
		long now = player.level().getGameTime();
		if (player.level().isClientSide() && player.getId() == localRollId && now - localRollStart < ROLL_TICKS) {
			return true;
		}
		Rolling rolling = player.getAttached(ROLLING);
		return rolling != null && rolling.kind() == ROLL && now - rolling.start() < ROLL_TICKS;
	}

	/** What a dodge of {@code base} costs {@code player} with quick feet: a share of it, at least one. */
	public static int quick(Player player, int base) {
		return quickFeet.test(player) ? Math.max(1, Math.round(base * QUICK_SHARE)) : base;
	}

	/** A step went at {@code now}: the wait before the next. Quick feet wait less till their {@code run} is full (both sides keep their own). */
	public static int nextGap(Player player, ArrayDeque<Long> run, long now) {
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

	// ---------------------------------------------------------------- the dodge (server)

	/** Half under Kingdoms' Tactical Maneuver, and less again with quick feet. */
	private static int cost(ServerPlayer player, int base) {
		return quick(player, KingdomsCompat.hasEffect(player, "tactical_maneuver") ? Math.max(1, (base + 1) / 2) : base);
	}

	private static Dodge of(LivingEntity entity) {
		return LIVE.computeIfAbsent(entity, Dodge::new);
	}

	private int since() {
		return this.owner.tickCount - this.began;
	}

	private boolean cooling() {
		return since() < this.gap - COOLDOWN_SLACK;
	}

	/** Spends {@code cost}, noting what it really took on top of {@code before}. */
	private boolean pay(ServerPlayer player, int cost, int before) {
		int had = Feathers.view(player).spendable();
		if (!Feathers.spend(player, cost)) {
			return false;
		}
		this.paid = before + Math.max(0, had - Feathers.view(player).spendable());
		return true;
	}

	/** A dodge {@code player}'s client began along {@code (x, z)}: a step, or the roll out of a landing. False if it can't be. */
	static boolean start(ServerPlayer player, float x, float z, boolean landing) {
		if (!dodges || !fit(player) || player.isPassenger() || ChronoFlow.stunned(player) || !Swing.yields(player)) {
			return false;
		}
		Dodge dodge = of(player);
		if (dodge.cooling()) {
			return false;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 way = way(x, z, facing.reverse());
		Evade evade = landing ? null : Evade.thrown(player, way);
		if (evade != null) {
			way = evade.way(player.getYRot());
		}
		double ahead = way.dot(facing);
		if (!dodge.pay(player, cost(player, landing ? ROLL_COST : evade != null ? Evade.cost(player) : shortStep(player, ahead) ? SHORT_COST : STEP_COST), 0)) {
			return false;
		}
		if (dodge.since() >= drawn(dodge.kind)) {
			dodge.rolled = false;
		}
		dodge.rolled |= landing;
		// (a landing roll with a spirit out is its pulled dash, upright)
		int kind = evade != null ? evade.kind() : landing && !spiritCarries(player) ? ROLL : STEP;
		dodge.go(kind);
		dodge.backward = evade == null && ahead < BACKWARD_COS;
		dodge.gap = evade != null ? Evade.COOLDOWN : landing ? COOLDOWN : nextGap(player, dodge.run, player.tickCount);
		player.causeFoodExhaustion(EXHAUSTION);
		dodge.show(player, way, kind);
		dodge.sound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.7F, 1.4F);
		dodge.sound(SoundEvents.WOOL_STEP, 0.6F, 0.8F);
		if (evade == null) {
			skid(player, way);
		}
		tell(player, way);
		return true;
	}

	private static Vec3 way(float x, float z, Vec3 otherwise) {
		Vec3 way = new Vec3(x, 0.0, z);
		return Float.isFinite(x) && Float.isFinite(z) && way.lengthSqr() > 1.0E-4 ? way.normalize() : otherwise;
	}

	/** {@code entity} is thrown into a dodge of {@code kind} from where it stands: its stroke and guard give way. False if its blade won't let it. */
	static boolean begin(LivingEntity entity, int kind) {
		if (!Swing.yields(entity)) {
			return false;
		}
		of(entity).go(kind);
		return true;
	}

	/** The body begins to move now: the stroke is cut, the guard down, and where it stood is kept. */
	private void go(int kind) {
		this.began = this.left = this.owner.tickCount;
		this.kind = kind;
		this.rewarded = false;
		this.through.clear();
		this.stoodAt = this.owner.position();
		this.stood = perfects ? LimbBoxes.of(this.owner) : List.of();
		this.stoodIn = perfects ? this.owner.getBoundingBox() : null;
		Swing.cut(this.owner);
		Guard.drop(this.owner);
	}

	private void show(ServerPlayer player, Vec3 way, int kind) {
		player.setAttached(ROLLING, new Rolling(player.level().getGameTime(), (float) way.x, (float) way.z, kind, kind == STEP && !spiritCarries(player) && acrobatic(player)));
	}

	private static void tell(ServerPlayer player, Vec3 way) {
		for (Listener listener : LISTENERS) {
			listener.dodged(player, way);
		}
	}

	/** The ground kicked up as the feet skid. */
	private static void skid(ServerPlayer player, Vec3 way) {
		ServerLevel level = player.level();
		BlockState floor = level.getBlockState(BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ()));
		level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.1, player.getZ(), 3, 0.2, 0.02, 0.2, 0.02);
		if (!floor.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), player.getX() - way.x * 0.3, player.getY() + 0.05, player.getZ() - way.z * 0.3, 8, 0.2,
				0.02, 0.2, 0.1);
		}
	}

	/** The key held into a step: it goes on into the roll from now, the same way. Once, till they're upright again. */
	static boolean extend(ServerPlayer player) {
		Dodge dodge = LIVE.get(player);
		Rolling rolling = player.getAttached(ROLLING);
		if (!dodges || dodge == null || rolling == null || Hampered.rooted(player) || dodge.kind != STEP && Evade.of(dodge.kind) == null || dodge.since() >= drawn(dodge.kind) || dodge.rolled
			|| !Swing.yields(player) || !dodge.pay(player, cost(player, ROLL_COST - (dodge.kind == STEP ? STEP_COST : Evade.cost(player))), dodge.paid)) {
			return false;
		}
		Vec3 way = new Vec3(rolling.x(), 0.0, rolling.z());
		dodge.rolled = true;
		dodge.gap = COOLDOWN;
		// (it's the same dodge going on: where the body stood as the step began, and what it's owed for that, are the step's)
		dodge.began = player.tickCount;
		Swing.cut(player);
		if (spiritCarries(player)) {
			dodge.show(player, way, STEP);
			KingdomsCompat.call("spirits.SpiritStance", "carried", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, false);
			return true;
		}
		dodge.kind = ROLL;
		dodge.show(player, way, ROLL);
		// (a vampire with a bat gift goes as a cloud of bats: Kingdoms' BatCloud)
		if (!KingdomsCompat.startBatCloud(player, drawn(ROLL))) {
			dodge.sound(SoundEvents.WOOL_STEP, 0.7F, 0.7F);
		}
		return true;
	}

	/** A sprinting jump the mana spirit threw into a leap: the roll's stamina and the dodge's wait. */
	private static void leap(ServerPlayer player) {
		Dodge dodge = of(player);
		if (!dodges || dodge.cooling() || !spiritCarries(player) || Hampered.rooted(player) || player.onGround() && !player.isSprinting() || !Breaks.legsUsable(player)
			|| !Feathers.spend(player, cost(player, ROLL_COST))) {
			return;
		}
		dodge.began = player.tickCount;
		dodge.kind = STEP;
		dodge.gap = COOLDOWN;
		dodge.stoodIn = null;
		player.causeFoodExhaustion(EXHAUSTION);
		player.resetFallDistance();
		KingdomsCompat.call("spirits.SpiritStance", "carried", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, true);
	}

	/**
	 * A move that is a dodge by another body, thrown by the server (the roll that ends a leap off a mount): off cooldown, it
	 * takes the dodge's wait, is drawn as a dodge of {@code kind} and tells the listeners; its cost is the caller's. False
	 * (and nothing done) while a dodge is cooling down or the module is off.
	 */
	public static boolean dodgeBy(ServerPlayer player, Vec3 way, int kind) {
		if (!dodges || of(player).cooling() || !begin(player, kind)) {
			return false;
		}
		Dodge dodge = of(player);
		dodge.paid = 0;
		dodge.gap = COOLDOWN;
		dodge.backward = false;
		player.causeFoodExhaustion(EXHAUSTION);
		dodge.show(player, way, kind);
		tell(player, way);
		return true;
	}

	/**
	 * A move chained onto a backward step (the backflip: Jump pressed within {@code window} ticks of it): the wait starts
	 * afresh and the listeners are told, though the step is still cooling down. False (and nothing done) out of anything else.
	 */
	public static boolean chainOnBackStep(ServerPlayer player, Vec3 way, int window) {
		Dodge dodge = LIVE.get(player);
		if (!dodges || dodge == null || dodge.kind != STEP || !dodge.backward || dodge.since() > window + COOLDOWN_SLACK) {
			return false;
		}
		dodge.backward = false;
		dodge.gap = COOLDOWN + dodge.since();
		// (the step is over: the backflip draws now)
		player.removeAttached(ROLLING);
		tell(player, way);
		return true;
	}

	/** Whether {@code entity} is being carried along by a dodge or a dash just now. It can still be hit. */
	public static boolean moving(LivingEntity entity) {
		Dodge dodge = LIVE.get(entity);
		return dodge != null && dodge.since() < (dodge.kind == ROLL ? ROLL_SPEED.length : dodge.kind == AIR ? AIR_TICKS : dodge.kind == STEP ? STEP_SPEED.length
			: drawn(dodge.kind) - 3);
	}

	/** Whether {@code player} is just out of a step, a roll or a dash straight ahead, or still in it, and hasn't struck out of it yet. */
	public static boolean ahead(ServerPlayer player) {
		Dodge dodge = LIVE.get(player);
		Rolling rolling = player.getAttached(ROLLING);
		if (dodge == null || rolling == null || dodge.struckOut == dodge.began || dodge.since() > DashBlow.WINDOW && !moving(player) || Evade.of(dodge.kind) != null) {
			return false;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		return rolling.x() * facing.x + rolling.z() * facing.z >= DashBlow.AHEAD;
	}

	/** {@code player}'s stroke out of the dash is thrown: the next isn't. */
	static void spent(ServerPlayer player) {
		Dodge dodge = LIVE.get(player);
		if (dodge != null) {
			dodge.struckOut = dodge.began;
		}
	}

	/** Whether {@code body} is in one of a boxer's evades. */
	public static boolean evading(LivingEntity body) {
		return evade(body) != null;
	}

	/**
	 * The boxer's evade {@code body} is in and how far, or null. Over once a punch is thrown out of it: that takes the body
	 * back. (Asked of every body a blow comes near, on both sides.)
	 */
	static Evade.@Nullable Now evade(LivingEntity body) {
		Evade evade;
		int t;
		if (body.level().isClientSide()) {
			Rolling rolling = body instanceof Player ? body.getAttached(ROLLING) : null;
			evade = rolling == null ? null : Evade.of(rolling.kind());
			t = evade == null ? 0 : (int) (body.level().getGameTime() - rolling.start());
		} else {
			Dodge dodge = LIVE.isEmpty() ? null : LIVE.get(body);
			evade = dodge == null ? null : Evade.of(dodge.kind);
			t = evade == null ? 0 : dodge.since();
			if (evade != null && Swing.busy(body)) {
				return null;
			}
		}
		return evade == null || t < 0 || t >= evade.ticks ? null : new Evade.Now(evade, t);
	}

	/** Whether {@code body} moved so lately that a blow landing now was thrown at where it stood. */
	static boolean fresh(LivingEntity body) {
		Dodge dodge = LIVE.get(body);
		return dodge != null && dodge.owner.tickCount - dodge.left <= PERFECT_TICKS;
	}

	/** Where {@code body} stood as it began to move. */
	static Vec3 stoodAt(LivingEntity body) {
		Dodge dodge = LIVE.get(body);
		return dodge == null ? body.position() : dodge.stoodAt;
	}

	// ---------------------------------------------------------------- the dash in the air (server)

	/** A dash {@code player}'s client began in the air along {@code (x, z)}. False if it can't be. */
	static boolean airDash(ServerPlayer player, float x, float z) {
		// (the client saw it was in the air; by now the server may have it on the ground)
		if (!dashes || !FightMode.on(player) || !fit(player) || player.isInWater() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
			|| ChronoFlow.stunned(player) || !Swing.yields(player)) {
			return false;
		}
		Dodge dodge = of(player);
		int maxAir = quickFeet.test(player) ? 2 : 1;
		if (dodge.airUsed >= maxAir || !quickFeet.test(player) && player.tickCount < dodge.airReady - COOLDOWN_SLACK) {
			return false;
		}
		boolean string = Swing.busy(player);
		Vec3 way = way(x, z, Vec3.directionFromRotation(0.0F, player.getYRot()));
		dodge.go(AIR);
		dodge.paid = 0;
		dodge.backward = false;
		dodge.airUsed++;
		dodge.airReady = player.tickCount + (quickFeet.test(player) ? QUICK_GAP : string ? AIR_STRING_COOLDOWN : AIR_COOLDOWN);
		dodge.show(player, way, AIR);
		tell(player, way);
		dodge.sound(SoundEvents.PHANTOM_FLAP, 0.7F, 1.6F);
		player.level().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.3, player.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
		return true;
	}

	// ---------------------------------------------------------------- the perfect dodge

	/**
	 * {@code swing}'s blade has gone from {@code from} to {@code to}: whoever began to move at most {@link #PERFECT_TICKS}
	 * ago, and would have been struck by it had they stayed, may have slipped it. Whether they did is known once the blade is
	 * spent ({@link #settle}): it may yet catch them where they went.
	 */
	static void wouldHave(Swing swing, Vec3[] from, Vec3[] to) {
		wouldHave(swing, dodge -> BladeSweep.struckPart(dodge.stood, dodge.stoodIn, from, to) != null);
	}

	/** The same for a blow that lands in a box (blade hits off). */
	static void wouldHave(Swing swing, Vec3 center, Vec3[] axes, double[] half) {
		wouldHave(swing, dodge -> dodge.stood.isEmpty() ? BladeSweep.boxOverlaps(dodge.stoodIn, center, axes, half)
			: dodge.stood.stream().anyMatch(box -> box.overlaps(center, axes, half)));
	}

	private static void wouldHave(Swing swing, Predicate<Dodge> struck) {
		if (!perfects || LIVE.isEmpty()) {
			return;
		}
		for (Dodge dodge : LIVE.values()) {
			if (dodge.stoodIn != null && !dodge.rewarded && dodge.owner.tickCount - dodge.left <= PERFECT_TICKS && dodge.owner.level() == swing.owner.level()
				&& !dodge.through.containsKey(swing) && BladeSweep.mayStrike(swing.owner, dodge.owner) && struck.test(dodge)) {
				dodge.through.put(swing, swing.start);
			}
		}
	}

	/** How near (blocks) a monster's box must come to where the body stood for its blow to have been meant for there. */
	private static final double SLIPPED = 0.9;

	/** {@code by}'s wound-up blow or leap came to where {@code body} stood and found it gone: slipped, if it moved just now. */
	static void slipped(LivingEntity by, LivingEntity body) {
		Dodge dodge = perfects ? LIVE.get(body) : null;
		if (dodge != null && dodge.stoodIn != null && !dodge.rewarded && body.tickCount - dodge.left <= PERFECT_TICKS
			&& by.getBoundingBox().inflate(SLIPPED).intersects(dodge.stoodIn)) {
			dodge.rewarded = true;
			dodge.reward(by);
		}
	}

	/** {@code by}'s blow was just now slipped, or turned off a shoulder, by {@code body}'s evade. */
	static void slip(LivingEntity body, LivingEntity by) {
		Dodge dodge = perfects ? LIVE.get(body) : null;
		if (dodge != null && !dodge.rewarded && fresh(body)) {
			dodge.rewarded = true;
			dodge.reward(by);
		}
	}

	/** The strokes that went through where the body stood: one whose blade is spent without having struck it was slipped. */
	private void settle() {
		this.through.entrySet().removeIf(entry -> {
			Swing swing = entry.getKey();
			if (swing.start == entry.getValue() && swing.struck.contains(this.owner)) {
				return true;
			}
			if (swing.start == entry.getValue() && swing.state == Swing.State.ATTACK && swing.move != null && swing.elapsed() < swing.move.liveTo()) {
				return false;
			}
			if (!this.rewarded) {
				this.rewarded = true;
				reward(swing.owner);
			}
			return true;
		});
	}

	private void reward(LivingEntity by) {
		if (!this.owner.isAlive()) {
			return;
		}
		this.openingUntil = this.owner.tickCount + OPENING_TICKS;
		this.counter = Evade.of(this.kind);
		sound(SoundEvents.BREEZE_SHOOT, 0.65F, 1.65F);
		if (!(this.owner instanceof ServerPlayer player)) {
			return;
		}
		if (this.paid > 0) {
			Feathers.refund(player, this.paid);
		}
		if (ServerPlayNetworking.canSend(player, Perfect.TYPE)) {
			ServerPlayNetworking.send(player, new Perfect(this.paid));
		}
		this.paid = 0;
		DamageSource source = by instanceof Player foe ? by.damageSources().playerAttack(foe) : by.damageSources().mobAttack(by);
		for (PerfectListener listener : PERFECT_LISTENERS) {
			listener.slipped(player, source);
		}
	}

	/** The evade {@code owner}'s next punch may answer out of, or null. */
	static @Nullable Evade counter(LivingEntity owner) {
		Dodge dodge = LIVE.get(owner);
		return dodge == null || owner.tickCount > dodge.openingUntil ? null : dodge.counter;
	}

	/** How much harder {@code owner}'s next stroke lands for a perfect dodge just made (and uses it up). */
	static float opening(LivingEntity owner) {
		Dodge dodge = LIVE.get(owner);
		if (dodge == null || owner.tickCount > dodge.openingUntil) {
			return 1.0F;
		}
		dodge.openingUntil = -1000;
		dodge.counter = null;
		return BladeSweep.WIN_BONUS;
	}

	// ---------------------------------------------------------------- each tick

	/** Ticks since {@code body} last began to dodge. */
	static int since(LivingEntity body) {
		Dodge dodge = LIVE.get(body);
		return dodge == null ? Integer.MAX_VALUE / 2 : body.tickCount - dodge.left;
	}

	static void tickAll(MinecraftServer server) {
		if (LIVE.isEmpty()) {
			return;
		}
		LIVE.values().removeIf(dodge -> {
			LivingEntity owner = dodge.owner;
			if (owner.isRemoved() || !owner.isAlive()) {
				return true;
			}
			if (!dodge.through.isEmpty()) {
				dodge.settle();
			}
			if (owner.onGround() || owner.isInWater() || owner.isPassenger()) {
				if (!(dodge.kind == AIR && dodge.since() < AIR_TICKS)) {
					dodge.airUsed = 0;
				}
			}
			return dodge.since() > QUICK_SPAN + COOLDOWN && dodge.airUsed == 0 && owner.tickCount > dodge.airReady && owner.tickCount > dodge.openingUntil;
		});
	}

	private static void stretchy(MinecraftServer server) {
		if (server.getTickCount() % STRETCHY_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean stretchy = STRETCHY_TAGS.stream().anyMatch(player.entityTags()::contains);
			if (stretchy != Boolean.TRUE.equals(player.getAttached(STRETCHY))) {
				if (stretchy) {
					player.setAttached(STRETCHY, true);
				} else {
					player.removeAttached(STRETCHY);
				}
			}
		}
	}

	private void sound(SoundEvent sound, float volume, float pitch) {
		this.owner.level().playSound(null, this.owner.getX(), this.owner.getY(), this.owner.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static void refuse(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Refused.TYPE)) {
			ServerPlayNetworking.send(player, new Refused());
		}
	}

	// ---------------------------------------------------------------- what the two sides tell each other

	/** Client to server: a dodge began along {@code (x, z)}, a step or ({@code landing}) the roll out of a fall. */
	public record Start(float x, float z, boolean landing) implements CustomPacketPayload {
		public static final Type<Start> TYPE = new Type<>(JaymosPowers.id("dodge"));
		public static final StreamCodec<ByteBuf, Start> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Start::x, ByteBufCodecs.FLOAT, Start::z, ByteBufCodecs.BOOL,
			Start::landing, Start::new);

		@Override
		public Type<Start> type() {
			return TYPE;
		}
	}

	/** Client to server: the key is still held {@link #ROLL_HOLD_TICKS} into a step, which goes on into the roll. */
	public record Extend() implements CustomPacketPayload {
		public static final Type<Extend> TYPE = new Type<>(JaymosPowers.id("dodge_extend"));
		public static final StreamCodec<ByteBuf, Extend> CODEC = StreamCodec.unit(new Extend());

		@Override
		public Type<Extend> type() {
			return TYPE;
		}
	}

	/** Client to server: the mana spirit threw a sprinting jump into a leap. */
	public record Leap() implements CustomPacketPayload {
		public static final Type<Leap> TYPE = new Type<>(JaymosPowers.id("dodge_leap"));
		public static final StreamCodec<ByteBuf, Leap> CODEC = StreamCodec.unit(new Leap());

		@Override
		public Type<Leap> type() {
			return TYPE;
		}
	}

	/** Client to server: a dash began in the air along {@code (x, z)}. */
	public record AirDash(float x, float z) implements CustomPacketPayload {
		public static final Type<AirDash> TYPE = new Type<>(JaymosPowers.id("air_dash"));
		public static final StreamCodec<ByteBuf, AirDash> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, AirDash::x, ByteBufCodecs.FLOAT, AirDash::z, AirDash::new);

		@Override
		public Type<AirDash> type() {
			return TYPE;
		}
	}

	/** Server to the dodger: that dodge or dash can't be; it ends where it is. */
	public record Refused() implements CustomPacketPayload {
		public static final Type<Refused> TYPE = new Type<>(JaymosPowers.id("dodge_refused"));
		public static final StreamCodec<ByteBuf, Refused> CODEC = StreamCodec.unit(new Refused());

		@Override
		public Type<Refused> type() {
			return TYPE;
		}
	}

	/** Server to the dodger: a perfect dodge gave {@code regained} stamina back (the bar shows it in gold). */
	public record Perfect(int regained) implements CustomPacketPayload {
		public static final Type<Perfect> TYPE = new Type<>(JaymosPowers.id("dodge_perfect"));
		public static final StreamCodec<ByteBuf, Perfect> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Perfect::regained, Perfect::new);

		@Override
		public Type<Perfect> type() {
			return TYPE;
		}
	}
}
