package com.jaymoskitchen.pw.mortal;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import com.jaymoskitchen.pw.power.web.KitchenCompat;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Powers' air combo, carried into Kitchen for Vanilla+ (Andy's picks, 2026-12-11), on Kitchen's own launcher
 * (Shift + attack in combat mode, {@code CombatMode}): once the foe is up,
 * <ul>
 * <li><b>Juggle:</b> each further blow on it before it lands bumps it back up ({@link #BUMP}), up to {@link #JUGGLES}
 * times, and holds you up with it ({@link #HOVER}).</li>
 * <li><b>Slam:</b> a sneaking blow on it in the air drives it down (Shift and the blow within {@link #SLAM_WINDOW} ticks of
 * each other, either order, as the launcher's buffer); where it lands it takes {@link #SLAM_DAMAGE} and
 * {@link #SLAM_PER_JUGGLE} more for each juggle, and whatever else stands within {@link #SLAM_WIDE} takes
 * {@link #SLAM_SPLASH}, except your friends and the villagers ({@link #spared}).</li>
 * <li><b>Ragdoll:</b> a mob launched, juggled, slammed or stepped off goes limp in Kitchen's ragdoll and is thrown as the
 * body it is ({@link KitchenCompat#throwLimp}); one that can't go limp is stunned for {@link #STUN_TICKS} instead.</li>
 * </ul>
 * Vanilla+ has no second jump in the air, which Reason's enemy step and follow-up need, so here they are anyone's, but only
 * in their own combo (Andy's pick a1):
 * <ul>
 * <li><b>Enemy step:</b> Jump pressed in mid-air within {@link #STEP_REACH} of a foe up in your own combo kicks you off it
 * (the client's hop, {@code EnemyStepClient}); that combo's juggles and time start again and the foe is kicked down
 * {@link #STEP_DIP}. Once per blow: it can't be stepped off again until it's been hit again.</li>
 * <li><b>Follow-up:</b> Jump pressed on the ground within {@link #FOLLOW_WINDOW} of your own launch, the foe still up and
 * within {@link #FOLLOW_REACH}, springs you up to it ({@link Follow}).</li>
 * <li><b>The step off a head:</b> anyone in mid-air over a foe standing on the ground can press Jump to step off its
 * head ({@link #groundStep}), as in Reason; someone {@link #heavy} hurts it doing so.</li>
 * <li><b>The heavy step</b> (pick a2: Strength II or more, or drawn big): someone heavy stepping off a foe in their combo
 * rides it down pinned underfoot as long as Jump is held, and at the letting go the two are thrown apart, the foe down
 * into a slam ({@link #part}).</li>
 * <li><b>Air dash</b> (pick a3): the Dodge key (Left Alt) in mid-air during your own air combo is a short dash
 * ({@link AirDash}) that gives the combo its time again and lets its foe be stepped off again ({@link #airDash}). There is
 * no air dash otherwise.</li>
 * </ul>
 * Left out, as they need powers: Wind's long juggle, the flyers, and Web's and the symbiotes' pull-ups.
 * As in Reason (Andy's picks, 2026-12-19): the foe hangs near the top of each throw for {@link #HANG_TICKS} ticks with you
 * held up beside it ({@link #HANG_BY}), the follow-up aims at the top of the throw ({@link Launched}), and a juggle blow
 * tugs you toward the foe to within {@link #TUG_GAP} ({@link #tug}).
 */
public final class AirCombo {
	static final double LAUNCH = 0.95, BUMP = 0.5, HOVER = 0.35, DRIVE = -1.8, BIGGEST = 3.5;
	/** The hang at the top of each throw: how long (ticks, about half a second), and how slow its rise must be (blocks a tick). */
	public static final int HANG_TICKS = 10;
	static final double HANG_FROM = 0.05;
	/** You, held up with a foe hanging near you: how far from it (blocks, box to box) and how fast you may sink (blocks a tick). */
	public static final double HOLD_REACH = 3.0, HOLD_FALL = 0.02;
	/** A juggle blow's tug: to this far from the foe (blocks, middle to middle) over this many ticks, at most this fast. */
	static final double TUG_GAP = 1.5, TUG_MOST = 1.2;
	static final int TUG_TICKS = 4;

	/** On a foe hanging at the top of a throw in someone's combo: that player's entity id (synced; their client holds them up). */
	public static final AttachmentType<Integer> HANG_BY = AttachmentRegistry.create(JaymosPowers.id("air_combo_hang_by"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** A hang under way: when it ends (game time), and whether its gravity was ours to switch off (and so to put back). */
	private record Hang(long until, boolean gravityOff) {
	}

	private static final Map<LivingEntity, Hang> HANGS = new HashMap<>();
	/** Those that have hung at the top of their current throw already (a fresh throw lets them hang again). */
	private static final Set<LivingEntity> HUNG = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	static final int LAUNCH_WAIT = 120, AIRBORNE = 60, JUGGLES = 5, SLAM_TICKS = 60;
	static final float SLAM_DAMAGE = 6.0F, SLAM_PER_JUGGLE = 1.0F, SLAM_SPLASH = 3.0F;
	static final double SLAM_WIDE = 2.5;
	/** Ticks on the ground after it went up before a combo counts it landed (it's still leaving the ground). */
	static final int GROUND_GRACE = 5;
	/** A mob that can't go limp: stunned this long by each blow of the combo (ticks). */
	static final int STUN_TICKS = 20;
	/**
	 * The enemy step: how near the foe must be (blocks, box to box), and the slack the server allows past that (the two
	 * see positions a tick apart). The hop's lift and its push the way you steer are the client's ({@code EnemyStepClient}).
	 */
	public static final double STEP_REACH = 1.5, STEP_SLACK = 1.0;
	public static final double STEP_LIFT = 0.6, STEP_PUSH = 0.15;
	/** The kick the foe takes from the step: down this fast (blocks a tick). */
	static final double STEP_DIP = -0.25;
	/**
	 * The step off a head ({@link #groundStep}): where the feet must be against the top of the foe's head (blocks under it,
	 * blocks over it), how soon the same player may do it again (ticks), and what a heavy one does to it (the base, and
	 * one more a point of brawn, up to {@link #GROUND_STEP_MOST}).
	 */
	public static final double HEAD_UNDER = 0.4, HEAD_OVER = 1.2;
	static final int GROUND_STEP_GAP = 10;
	static final float GROUND_STEP_DAMAGE = 3.0F, GROUND_STEP_PER_BRAWN = 1.0F, GROUND_STEP_MOST = 8.0F;
	/** Heavy: this much brawn ({@link KitchenCompat#brawn}: Strength II and up) or drawn this big. */
	static final int HEAVY_BRAWN = 2;
	static final float HEAVY_SCALE = 1.3F;
	/**
	 * The heavy step's ride down: held this long at most (ticks), falling this fast (blocks a tick); then the parting: them
	 * up {@link #PART_UP} and {@link #PART_UP_PER_TICK} a tick held (up to {@link #PART_UP_MOST}), the foe down
	 * {@link #PART_DOWN} and {@link #PART_DOWN_PER_TICK} a tick (up to {@link #PART_DOWN_MOST}), landing in a slam that
	 * hurts {@link #SLAM_DAMAGE} and {@link #SLAM_PER_HELD} a tick held.
	 */
	static final int GRAB_MAX = 40;
	static final double GRAB_FALL = -0.5;
	static final double PART_UP = 0.5, PART_UP_PER_TICK = 0.02, PART_UP_MOST = 1.3;
	static final double PART_DOWN = 0.8, PART_DOWN_PER_TICK = 0.04, PART_DOWN_MOST = 2.4;
	static final float SLAM_PER_HELD = 0.1F;
	/** A body's fall and its drag along the ground and up, each tick in the air (vanilla's, for living things). */
	public static final double GRAVITY = 0.08, AIR_DRAG = 0.91;
	/**
	 * The follow-up to the launcher: how long after it (ticks) a press of Jump springs you up after the foe, how far off it
	 * may be (blocks, across), the slack the server allows past that, the spring's least and most speed up and most across
	 * (blocks a tick), and how far above the foe's feet it aims (blocks).
	 */
	public static final int FOLLOW_WINDOW = AIRBORNE;
	public static final double FOLLOW_REACH = 8.0, FOLLOW_SLACK = 2.0, FOLLOW_UP_MIN = 0.6, FOLLOW_UP_MAX = 1.3, FOLLOW_ACROSS = 0.7,
		FOLLOW_ABOVE = 0.5;
	/**
	 * The air dash (the client's, {@code EnemyStepClient}): its speed across, the way the movement keys point (blocks a
	 * tick), and the lift that holds you up through it; one a spell in the air, given back by an enemy step.
	 */
	public static final double DASH_SPEED = 0.7, DASH_LIFT = 0.15;

	/** {@code since}: the game time it went up. */
	private record Up(UUID by, long since, long until, int juggles) {
	}

	private record Down(UUID by, long until, float damage) {
	}

	private static final Map<LivingEntity, Up> UP = new HashMap<>();
	private static final Map<LivingEntity, Down> DOWN = new HashMap<>();
	private static final Map<UUID, Long> READY = new HashMap<>();
	/**
	 * The slam's buffer (the launcher picks, 2026-12-13: "the air slam stays on Shift + attack in the air, with the same
	 * buffer"): Shift and the blow within this many ticks (0.3 s), in either order.
	 */
	public static final int SLAM_WINDOW = 6;
	/** When each player was last seen with Shift down (game time), and whether it was down last tick. */
	private static final Map<UUID, Long> SHIFTED = new HashMap<>();
	private static final Set<UUID> SHIFT_DOWN = new HashSet<>();
	/** Each player's last juggle blow, for a Shift just after it to turn into the slam. */
	private record Juggled(LivingEntity foe, long at) {
	}

	private static final Map<UUID, Juggled> JUGGLED = new HashMap<>();

	/** The heavy steps under way, by rider: the foe pinned underfoot and when it began. */
	private record Grab(LivingEntity foe, long since) {
	}

	private static final Map<UUID, Grab> GRABS = new HashMap<>();
	/** When each player last stepped off a head ({@link #groundStep}). */
	private static final Map<UUID, Long> HEAD_STEPS = new HashMap<>();
	/** The players told they have a combo going ({@link #COMBO}). */
	private static final Set<UUID> TOLD = new HashSet<>();

	/** When a body was last stepped on (game time; synced, so every client draws it squeezed: {@code StepSquash}). */
	public static final AttachmentType<Long> STOMPED = AttachmentRegistry.create(JaymosPowers.id("air_combo_stomped"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/**
	 * On a foe up in someone's combo that can be stepped off now: the entity id of whose combo it is (synced to everyone;
	 * a client only steps off the ones in its own player's combo).
	 */
	public static final AttachmentType<Integer> STEPPABLE = AttachmentRegistry.create(JaymosPowers.id("air_combo_steppable"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** On a player with a foe up in their combo within reach (synced to them alone: their Dodge key is the air dash). */
	public static final AttachmentType<Boolean> COMBO = AttachmentRegistry.create(JaymosPowers.id("air_combo_on"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: "I kicked off this foe" (entity id). */
	public record Step(int entityId) implements CustomPacketPayload {
		public static final Type<Step> TYPE = new Type<>(JaymosPowers.id("air_combo_step"));
		public static final StreamCodec<ByteBuf, Step> CODEC = ByteBufCodecs.VAR_INT.map(Step::new, Step::entityId);

		@Override
		public Type<Step> type() {
			return TYPE;
		}
	}

	/**
	 * Server to the launcher: "you launched this foe" (entity id), for the follow-up's press of Jump, with the height its
	 * feet are thrown to ({@code topY}) and the game time they get there ({@code topAt}), for the spring to aim at.
	 */
	public record Launched(int entityId, double topY, long topAt) implements CustomPacketPayload {
		public static final Type<Launched> TYPE = new Type<>(JaymosPowers.id("air_combo_launched"));
		public static final StreamCodec<ByteBuf, Launched> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Launched::entityId,
			ByteBufCodecs.DOUBLE, Launched::topY, ByteBufCodecs.VAR_LONG, Launched::topAt, Launched::new);

		@Override
		public Type<Launched> type() {
			return TYPE;
		}
	}

	/** Client to server: "I sprang up after the foe I launched" (entity id). */
	public record Follow(int entityId) implements CustomPacketPayload {
		public static final Type<Follow> TYPE = new Type<>(JaymosPowers.id("air_combo_follow"));
		public static final StreamCodec<ByteBuf, Follow> CODEC = ByteBufCodecs.VAR_INT.map(Follow::new, Follow::entityId);

		@Override
		public Type<Follow> type() {
			return TYPE;
		}
	}

	/** Client to server: "I dashed in the air in my combo". */
	public record AirDash() implements CustomPacketPayload {
		public static final Type<AirDash> TYPE = new Type<>(JaymosPowers.id("air_combo_dash"));
		public static final StreamCodec<ByteBuf, AirDash> CODEC = StreamCodec.unit(new AirDash());

		@Override
		public Type<AirDash> type() {
			return TYPE;
		}
	}

	private AirCombo() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Step.TYPE, Step.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, context) -> step(context.player(), payload.entityId()));
		PayloadTypeRegistry.clientboundPlay().register(Launched.TYPE, Launched.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Follow.TYPE, Follow.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Follow.TYPE, (payload, context) -> follow(context.player(), payload.entityId()));
		PayloadTypeRegistry.serverboundPlay().register(AirDash.TYPE, AirDash.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(AirDash.TYPE, (payload, context) -> dashed(context.player()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!FallingAttacks.landing && taken > 0.0F && source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer player
				&& entity != player && entity.isAlive() && entity.level() instanceof ServerLevel level) {
				blow(level, player, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(AirCombo::tick);
		// (a hang's gravity put back before the world is saved, so nothing is left floating)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (LivingEntity hanging : new ArrayList<>(HANGS.keySet())) {
				endHang(hanging);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HANGS.clear();
			HUNG.clear();
			UP.clear();
			DOWN.clear();
			READY.clear();
			SHIFTED.clear();
			SHIFT_DOWN.clear();
			JUGGLED.clear();
			GRABS.clear();
			HEAD_STEPS.clear();
			TOLD.clear();
		});
	}

	/** Whether {@code target} is something the combo can throw about at all. */
	private static boolean takes(LivingEntity target) {
		return target.isAlive() && !target.isSpectator() && target.getBbHeight() <= BIGGEST
			&& target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1.0;
	}

	/**
	 * Whether {@code target}'s flight is the air combo's just now (up in a combo, or slammed and not yet down): a blow's own
	 * knock ({@code CombatMode}) leaves it alone.
	 */
	public static boolean owns(LivingEntity target) {
		return UP.containsKey(target) || DOWN.containsKey(target);
	}

	/** The slam: {@code target}, up in {@code player}'s combo, is driven down; where it lands it takes the slam's harm. */
	private static void slam(ServerLevel level, ServerPlayer player, LivingEntity target, Up up, long now) {
		UP.remove(target);
		JUGGLED.remove(player.getUUID());
		target.removeAttached(STEPPABLE);
		Vec3 look = player.getLookAngle();
		throwBody(target, look.x * 0.4, DRIVE, look.z * 0.4);
		DOWN.put(target, new Down(player.getUUID(), now + SLAM_TICKS, SLAM_DAMAGE + SLAM_PER_JUGGLE * up.juggles()));
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.3F, 0.5F);
	}

	/**
	 * Every tick: who has Shift down, for the slam's buffer ({@link #SLAM_WINDOW}). Shift going down just after a juggle blow
	 * turns that blow into the slam, if the foe is still up in the air in your combo.
	 */
	private static void shifts(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!player.isShiftKeyDown()) {
				SHIFT_DOWN.remove(id);
				continue;
			}
			long now = player.level().getGameTime();
			SHIFTED.put(id, now);
			if (!SHIFT_DOWN.add(id)) {
				continue;
			}
			Juggled last = JUGGLED.remove(id);
			if (last == null || now - last.at() > SLAM_WINDOW || player.onGround() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}
			LivingEntity foe = last.foe();
			Up up = UP.get(foe);
			if (up != null && up.by().equals(id) && foe.isAlive() && !foe.onGround() && foe.level() == level) {
				slam(level, player, foe, up, now);
			}
		}
	}

	private static void blow(ServerLevel level, ServerPlayer player, LivingEntity target) {
		long now = level.getGameTime();
		Up up = UP.get(target);
		if (up == null || !up.by().equals(player.getUUID()) || target.onGround()) {
			return;
		}
		if (player.isShiftKeyDown() || now - SHIFTED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) <= SLAM_WINDOW) {
			slam(level, player, target, up, now);
		} else if (up.juggles() < JUGGLES) {
			JUGGLED.put(player.getUUID(), new Juggled(target, now));
			UP.put(target, new Up(up.by(), up.since(), now + AIRBORNE, up.juggles() + 1));
			target.setAttached(STEPPABLE, player.getId());
			throwBody(target, 0.0, BUMP, 0.0);
			fling(player, tug(player, target, HOVER));
			player.resetFallDistance();
		}
	}

	/** Whether {@code player}'s launcher has waited out {@link #LAUNCH_WAIT} since their last launch (server). */
	public static boolean launcherReady(ServerPlayer player) {
		return player.level().getGameTime() >= READY.getOrDefault(player.getUUID(), 0L);
	}

	/**
	 * The launcher (Shift + attack in combat mode, {@code CombatMode}) has landed on {@code target}: off the
	 * ground, with {@link #LAUNCH_WAIT} ticks between launches, it's thrown up and the juggle, slam and enemy step follow;
	 * {@code player} stays down, and is told so a press of Jump can spring them after it ({@link Launched}). The throw it's
	 * given, or null when it isn't launched (too big, already up, too soon): the blow then throws it up as before.
	 */
	public static @Nullable Vec3 launcher(ServerPlayer player, LivingEntity target) {
		if (target == player || !(player.level() instanceof ServerLevel level) || !takes(target) || UP.containsKey(target)) {
			return null;
		}
		long now = level.getGameTime();
		if (now < READY.getOrDefault(player.getUUID(), 0L)) {
			return null;
		}
		READY.put(player.getUUID(), now + LAUNCH_WAIT);
		UP.put(target, new Up(player.getUUID(), now, now + AIRBORNE, 0));
		DOWN.remove(target);
		target.setAttached(STEPPABLE, player.getId());
		Vec3 up = new Vec3(0.0, LAUNCH, 0.0);
		throwBody(target, up.x, up.y, up.z);
		level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 10, 0.3, 0.05, 0.3, 0.05);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 1.2F);
		if (ServerPlayNetworking.canSend(player, Launched.TYPE)) {
			int[] ticks = new int[1];
			double top = target.getY() + rise(LAUNCH, ticks);
			ServerPlayNetworking.send(player, new Launched(target.getId(), top, now + ticks[0]));
		}
		return up;
	}

	/** The follow-up, as the client made it: checked, then the foe's combo is given its time again. */
	private static void follow(ServerPlayer player, int id) {
		if (player.isSpectator() || player.isPassenger() || !(player.level() instanceof ServerLevel level)
			|| !(level.getEntity(id) instanceof LivingEntity foe)) {
			return;
		}
		Up up = UP.get(foe);
		if (up == null || !up.by().equals(player.getUUID()) || foe.onGround()) {
			return;
		}
		double dx = foe.getX() - player.getX(), dz = foe.getZ() - player.getZ();
		if (dx * dx + dz * dz > (FOLLOW_REACH + FOLLOW_SLACK) * (FOLLOW_REACH + FOLLOW_SLACK)) {
			return;
		}
		long now = level.getGameTime();
		UP.put(foe, new Up(up.by(), up.since(), now + AIRBORNE, up.juggles()));
		player.resetFallDistance();
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 8, 0.3, 0.05, 0.3, 0.04);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.7F, 1.2F);
	}

	/** Whether {@code player} has a foe up in their air combo within reach of them just now (server). */
	public static boolean inCombo(ServerPlayer player) {
		for (Map.Entry<LivingEntity, Up> e : UP.entrySet()) {
			LivingEntity foe = e.getKey();
			if (e.getValue().by().equals(player.getUUID()) && foe.isAlive() && foe.level() == player.level()
				&& foe.distanceToSqr(player) <= FOLLOW_REACH * FOLLOW_REACH) {
				return true;
			}
		}
		return false;
	}

	/** The air dash, as the client made it (Andy's pick a3): checked, then the combo goes on from there ({@link #airDash}). */
	private static void dashed(ServerPlayer player) {
		if (player.onGround() || player.isInWater() || player.isSpectator() || player.isPassenger() || !inCombo(player)) {
			return;
		}
		airDash(player);
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.6, player.getZ(), 6, 0.25, 0.2, 0.25, 0.03);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	/**
	 * A dash made in the air by {@code player}: each foe up in their combo within reach is given its time again and can be
	 * stepped off again: they go on comboing from there.
	 */
	public static void airDash(ServerPlayer player) {
		long now = player.level().getGameTime();
		boolean any = false;
		for (Map.Entry<LivingEntity, Up> e : UP.entrySet()) {
			LivingEntity foe = e.getKey();
			Up up = e.getValue();
			if (up.by().equals(player.getUUID()) && foe.isAlive() && foe.level() == player.level()
				&& foe.distanceToSqr(player) <= FOLLOW_REACH * FOLLOW_REACH) {
				e.setValue(new Up(up.by(), up.since(), now + AIRBORNE, up.juggles()));
				foe.setAttached(STEPPABLE, player.getId());
				any = true;
			}
		}
		if (any) {
			player.resetFallDistance();
		}
	}

	/**
	 * The enemy step, as the client made it: checked (a foe up in the stepper's own combo), then the combo starts again
	 * and the foe is kicked down (a heavy stepper rides it down instead, {@link #grab}). A foe not up in a combo is a step
	 * off its head ({@link #groundStep}).
	 */
	private static void step(ServerPlayer player, int id) {
		if (player.onGround() || player.isInWater() || player.isSpectator() || player.isPassenger()
			|| !(player.level() instanceof ServerLevel level) || !(level.getEntity(id) instanceof LivingEntity foe) || foe == player) {
			return;
		}
		Up up = UP.get(foe);
		if (foe.getAttached(STEPPABLE) == null || up == null) {
			groundStep(level, player, foe);
			return;
		}
		if (!up.by().equals(player.getUUID()) || !player.getBoundingBox().inflate(STEP_REACH + STEP_SLACK).intersects(foe.getBoundingBox())) {
			return;
		}
		long now = level.getGameTime();
		player.resetFallDistance();
		if (heavy(player) && foe instanceof Mob && !GRABS.containsKey(player.getUUID())) {
			grab(level, player, foe);
			return;
		}
		UP.put(foe, new Up(up.by(), up.since(), now + AIRBORNE, 0));
		foe.removeAttached(STEPPABLE);
		Vec3 v = foe.getDeltaMovement();
		throwBody(foe, v.x, STEP_DIP, v.z);
		stomped(level, player, foe, true);
		Vec3 top = new Vec3(foe.getX(), foe.getBoundingBox().maxY, foe.getZ());
		level.sendParticles(ParticleTypes.CLOUD, top.x, top.y, top.z, 6, 0.25, 0.05, 0.25, 0.03);
		level.sendParticles(ParticleTypes.CRIT, top.x, top.y, top.z, 5, 0.25, 0.05, 0.25, 0.1);
		level.playSound(null, top.x, top.y, top.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 1.0F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.6F, 1.5F);
	}

	/** Whether {@code player} is heavy: brawny ({@link #HEAVY_BRAWN}) or drawn big ({@link #HEAVY_SCALE}). Server side. */
	public static boolean heavy(Player player) {
		return KitchenCompat.brawn(player) >= HEAVY_BRAWN || player.getScale() >= HEAVY_SCALE;
	}

	/**
	 * {@code foe} was stepped on by {@code by}: it's drawn squeezed ({@link #STOMPED}), it flinches as from a hit, and in the
	 * air ({@code air}) it reels ({@code combat.Stagger}; one lying limp is thrown about by the step itself).
	 */
	private static void stomped(ServerLevel level, ServerPlayer by, LivingEntity foe, boolean air) {
		foe.setAttached(STOMPED, level.getGameTime());
		level.getChunkSource().sendToTrackingPlayersAndSelf(foe, new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(foe));
		if (air && !KitchenCompat.limpMob(foe)) {
			com.jaymoskitchen.pw.combat.Stagger.stagger(level, foe, by, by.position(), 1.0F, 0);
		}
	}

	/**
	 * The step off a head: {@code player} in mid-air over {@code foe} standing on the ground (the feet between
	 * {@link #HEAD_UNDER} under the top of its head and {@link #HEAD_OVER} over it), the hop already the client's. It's
	 * squeezed underfoot, and someone {@link #heavy} hurts it (not a friend or a villager, {@link #spared}).
	 */
	private static void groundStep(ServerLevel level, ServerPlayer player, LivingEntity foe) {
		if (!foe.isAlive() || foe.isSpectator() || foe instanceof net.minecraft.world.entity.decoration.ArmorStand || player.isPassengerOfSameVehicle(foe)) {
			return;
		}
		double top = foe.getBoundingBox().maxY;
		if (player.getY() < top - HEAD_UNDER || player.getY() > top + HEAD_OVER + STEP_SLACK) {
			return;
		}
		net.minecraft.world.phys.AABB under = player.getBoundingBox().inflate(STEP_SLACK, 0.0, STEP_SLACK);
		net.minecraft.world.phys.AABB head = foe.getBoundingBox();
		if (under.maxX < head.minX || under.minX > head.maxX || under.maxZ < head.minZ || under.minZ > head.maxZ) {
			return;
		}
		long now = level.getGameTime();
		Long last = HEAD_STEPS.get(player.getUUID());
		if (last != null && now - last < GROUND_STEP_GAP) {
			return;
		}
		HEAD_STEPS.put(player.getUUID(), now);
		player.resetFallDistance();
		stomped(level, player, foe, !foe.onGround());
		Vec3 at = new Vec3(foe.getX(), top, foe.getZ());
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 4, 0.2, 0.02, 0.2, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 1.2F);
		if (heavy(player) && !spared(player, foe)) {
			float damage = Math.min(GROUND_STEP_MOST, GROUND_STEP_DAMAGE + GROUND_STEP_PER_BRAWN * KitchenCompat.brawn(player));
			foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
		}
	}

	/** The heavy step begins: {@code foe} is out of the juggle and pinned under {@code player}, who drops with it. */
	private static void grab(ServerLevel level, ServerPlayer player, LivingEntity foe) {
		UP.remove(foe);
		foe.removeAttached(STEPPABLE);
		GRABS.put(player.getUUID(), new Grab(foe, level.getGameTime()));
		Vec3 v = player.getDeltaMovement();
		fling(player, new Vec3(v.x * 0.5, GRAB_FALL, v.z * 0.5));
		stomped(level, player, foe, true);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** Each tick of the heavy steps: the foe kept underfoot while Jump is held; let go, timed out, or landed, they part. */
	private static void tickGrabs(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Grab>> it = GRABS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Grab> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			LivingEntity foe = e.getValue().foe();
			if (player == null || !player.isAlive() || !foe.isAlive() || foe.isRemoved() || foe.level() != player.level()
				|| !(player.level() instanceof ServerLevel level)) {
				if (foe instanceof Mob mob) {
					KitchenCompat.letGoLimp(mob);
				}
				it.remove();
				continue;
			}
			long held = level.getGameTime() - e.getValue().since();
			if (!player.getLastClientInput().jump() || held >= GRAB_MAX || player.onGround() || foe.onGround() || player.isInWater()) {
				it.remove();
				part(level, player, foe, held);
				continue;
			}
			// pinned underfoot: a limp one hangs from the feet as from hands (the grapple's hold), any other is set there
			Vec3 feet = player.position();
			Vec3 side = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F).scale(0.25);
			if (!(foe instanceof Mob mob && KitchenCompat.gripLimp(mob, true, feet.add(side), feet.subtract(side)))) {
				foe.setPos(feet.x, feet.y - foe.getBbHeight() - 0.05, feet.z);
				fling(foe, player.getDeltaMovement());
				if (foe instanceof Mob) {
					DarktideStatus.stun(foe, 5);
				}
			}
			player.resetFallDistance();
			if (held % 5 == 0) {
				Vec3 v = player.getDeltaMovement();
				fling(player, new Vec3(v.x, Math.min(v.y, GRAB_FALL), v.z));
			}
		}
	}

	/** The heavy step's end: the two thrown apart, harder for {@code held} ticks held; the foe lands in a slam. */
	private static void part(ServerLevel level, ServerPlayer player, LivingEntity foe, long held) {
		if (foe instanceof Mob mob) {
			KitchenCompat.letGoLimp(mob);
		}
		Vec3 look = player.getLookAngle();
		double up = Math.min(PART_UP_MOST, PART_UP + PART_UP_PER_TICK * held);
		double down = Math.min(PART_DOWN_MOST, PART_DOWN + PART_DOWN_PER_TICK * held);
		fling(player, new Vec3(-look.x * 0.2, up, -look.z * 0.2));
		player.resetFallDistance();
		throwBody(foe, look.x * 0.3, -down, look.z * 0.3);
		DOWN.put(foe, new Down(player.getUUID(), level.getGameTime() + SLAM_TICKS, SLAM_DAMAGE + SLAM_PER_HELD * held));
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(), player.getZ(), 10, 0.4, 0.1, 0.4, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.9F, 0.8F);
	}

	/**
	 * Throws {@code target} at this speed: a mob limp, as its ragdoll ({@link KitchenCompat#throwLimp}); one that can't go
	 * limp is flung and stunned for {@link #STUN_TICKS}; a player is flung.
	 */
	private static void throwBody(LivingEntity target, double vx, double vy, double vz) {
		rethrown(target);
		if (target instanceof Mob mob && KitchenCompat.throwLimp(mob, vx, vy, vz)) {
			return;
		}
		fling(target, new Vec3(vx, vy, vz));
		if (target instanceof Mob) {
			DarktideStatus.stun(target, STUN_TICKS);
		}
	}

	private static void fling(Entity entity, Vec3 velocity) {
		entity.setDeltaMovement(velocity);
		entity.needsSync = true;
		entity.syncVelocity = true;
	}

	/**
	 * How high a body thrown up at {@code vy} (blocks a tick) rises before it starts to fall (blocks), with its fall and
	 * the air's drag (0.98 a tick, the game's and the ragdoll's near enough); {@code ticks[0]} is set to how long it takes.
	 */
	static double rise(double vy, int[] ticks) {
		double height = 0.0;
		int n = 0;
		while (vy > 0.0 && n < 200) {
			height += vy;
			vy = (vy - GRAVITY) * 0.98;
			n++;
		}
		ticks[0] = n;
		return height;
	}

	/**
	 * A juggle blow's tug: {@code player}'s new speed, pulled toward {@code foe} so that over {@link #TUG_TICKS} ticks
	 * they come to {@link #TUG_GAP} from it, and never less up than {@code lift}. Already that close, only the lift.
	 */
	static Vec3 tug(ServerPlayer player, LivingEntity foe, double lift) {
		Vec3 v = player.getDeltaMovement();
		Vec3 gap = foe.getBoundingBox().getCenter().subtract(player.getBoundingBox().getCenter());
		double far = gap.length();
		if (far <= TUG_GAP) {
			return new Vec3(v.x, lift, v.z);
		}
		Vec3 go = gap.scale((far - TUG_GAP) / far);
		double carry = (1.0 - Math.pow(AIR_DRAG, TUG_TICKS)) / (1.0 - AIR_DRAG);
		Vec3 pull = new Vec3(go.x / carry, Math.max(lift, go.y / TUG_TICKS + GRAVITY * TUG_TICKS * 0.5), go.z / carry);
		return pull.length() > TUG_MOST ? pull.normalize().scale(TUG_MOST) : pull;
	}

	/** {@code target} has been thrown again: it may hang at the top of this throw too, and any hang it was in ends. */
	private static void rethrown(LivingEntity target) {
		HUNG.remove(target);
		if (HANGS.containsKey(target)) {
			endHang(target);
		}
	}

	/** Its hang is over: its gravity back (if it was ours to switch off) and no one held up with it any more. */
	private static void endHang(LivingEntity target) {
		Hang hang = HANGS.remove(target);
		if (hang != null && hang.gravityOff()) {
			target.setNoGravity(false);
		}
		target.removeAttached(HANG_BY);
	}

	/**
	 * Each tick, the hangs: a foe up in a combo that has slowed to the top of its throw ({@link #HANG_FROM}) stops there
	 * for {@link #HANG_TICKS} ticks, its gravity off (a limp body's too: the ragdoll steps with none while the mob has
	 * none), once a throw. It ends early if it's thrown again, lands, or leaves the combo.
	 */
	private static void tickHangs(MinecraftServer server) {
		if (!HANGS.isEmpty()) {
			for (Map.Entry<LivingEntity, Hang> e : new ArrayList<>(HANGS.entrySet())) {
				LivingEntity target = e.getKey();
				if (!target.isAlive() || target.isRemoved() || target.onGround() || !UP.containsKey(target)
					|| target.level().getGameTime() >= e.getValue().until()) {
					endHang(target);
				}
			}
		}
		for (Map.Entry<LivingEntity, Up> e : UP.entrySet()) {
			LivingEntity target = e.getKey();
			Up up = e.getValue();
			long now = target.level().getGameTime();
			if (HANGS.containsKey(target) || HUNG.contains(target) || now < up.since() || !target.isAlive() || target.onGround()
				|| target.isInWater() || target.getDeltaMovement().y > HANG_FROM) {
				continue;
			}
			ServerPlayer by = server.getPlayerList().getPlayer(up.by());
			if (by == null) {
				continue;
			}
			HUNG.add(target);
			boolean gravityOff = !target.isNoGravity();
			if (gravityOff) {
				target.setNoGravity(true);
			}
			HANGS.put(target, new Hang(now + HANG_TICKS, gravityOff));
			if (!KitchenCompat.limpMob(target)) {
				Vec3 v = target.getDeltaMovement();
				fling(target, new Vec3(v.x * 0.3, 0.0, v.z * 0.3));
			}
			target.setAttached(HANG_BY, by.getId());
		}
	}

	/**
	 * Left out of the slam's splash: {@code by}'s own pets, anyone on their side (a team), and villagers, unless it's set on
	 * {@code by} right now (a guard, a dog or a villager turned on you is a foe).
	 */
	static boolean spared(@Nullable ServerPlayer by, LivingEntity near) {
		if (by != null && near instanceof Mob mob && mob.getTarget() == by) {
			return false;
		}
		if (near instanceof AbstractVillager) {
			return true;
		}
		if (by == null) {
			return false;
		}
		return near instanceof OwnableEntity pet && pet.getOwner() == by || by.isAlliedTo(near);
	}

	private static void tick(MinecraftServer server) {
		shifts(server);
		if (!GRABS.isEmpty()) {
			tickGrabs(server);
		}
		tickHangs(server);
		tell(server);
		if (UP.isEmpty() && DOWN.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Up>> it = UP.entrySet().iterator(); it.hasNext();) {
			Map.Entry<LivingEntity, Up> e = it.next();
			LivingEntity target = e.getKey();
			Up up = e.getValue();
			long now = target.level().getGameTime();
			if (!target.isAlive() || target.isRemoved() || now > up.until() || target.onGround() && now > up.since() + GROUND_GRACE) {
				target.removeAttached(STEPPABLE);
				it.remove();
			}
		}
		// a copy: the slam's hurts reach blow() through AFTER_DAMAGE, which can slam another juggled foe into DOWN mid-walk
		for (Map.Entry<LivingEntity, Down> e : new ArrayList<>(DOWN.entrySet())) {
			LivingEntity target = e.getKey();
			Down down = e.getValue();
			if (DOWN.get(target) != down) {
				continue; // removed or replaced earlier in this walk; a new slam waits for the next tick
			}
			if (!target.isAlive() || !(target.level() instanceof ServerLevel level) || level.getGameTime() > down.until()) {
				DOWN.remove(target, down);
				continue;
			}
			if (!target.onGround() && !target.isInWater()) {
				continue;
			}
			DOWN.remove(target, down);
			ServerPlayer by = server.getPlayerList().getPlayer(down.by());
			var source = by != null ? by.damageSources().playerAttack(by) : level.damageSources().generic();
			target.damageCooldownTime = 0;
			target.hurtServer(level, source, down.damage());
			com.jaymoskitchen.pw.combat.Vulnerable.down(target, 20);
			com.jaymoskitchen.pw.combat.FieryCombat.feedback(target, "slam", down.damage());
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(SLAM_WIDE, 1.0, SLAM_WIDE),
				n -> n != target && n != by && n.isAlive() && !n.isSpectator() && !spared(by, n))) {
				near.hurtServer(level, source, SLAM_SPLASH);
			}
			level.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 0.2, target.getZ(), 2, 0.4, 0.0, 0.4, 0.0);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
		}
	}

	/** Keeps each player's {@link #COMBO} mark (their client's air dash) in step with whether they have a combo going. */
	private static void tell(MinecraftServer server) {
		if (UP.isEmpty() && TOLD.isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean on = !UP.isEmpty() && inCombo(player);
			if (on == TOLD.contains(player.getUUID())) {
				continue;
			}
			if (on) {
				TOLD.add(player.getUUID());
				player.setAttached(COMBO, true);
			} else {
				TOLD.remove(player.getUUID());
				player.removeAttached(COMBO);
			}
		}
		TOLD.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}
}
