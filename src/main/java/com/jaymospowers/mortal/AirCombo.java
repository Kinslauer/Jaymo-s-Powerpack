package com.jaymospowers.mortal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.armory.Lash;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.jump.PowerJump;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.smoke.SmokePower;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteBond;
import com.jaymospowers.power.web.WebTendrils;
import com.jaymospowers.power.web.WebUptilt;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.zfighter.ZFighterPower;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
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
import net.minecraft.util.Mth;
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
 * Launcher, juggle and slam. All three ride on a melee blow:
 * <ul>
 * <li><b>Launcher:</b> everyone's, Shift + attack in combat mode ({@link #launcher}): it throws the foe {@link #LAUNCH} up
 * ({@link #LAUNCH_WAIT} ticks between launches). Nothing too big ({@link #BIGGEST} blocks tall) or that cannot be
 * shoved. (Andy, 2026-11-29: "make the flyers use the same launcher logic": the powers that fly, Web, Darktide, Gravity
 * and anyone a symbiote rides ({@link #can}) used to launch with a sneaking blow and be flung up after it; they launch
 * as everyone does now, rising on contact.) The juggle and slam only follow a launch (or a pull-up, below).</li>
 * <li><b>Juggle:</b> each further blow on it before it lands bumps it back up, up to {@link #JUGGLES} times, and holds
 * you up with it.</li>
 * <li><b>Slam:</b> a sneaking blow on it in the air drives it down (Shift and the blow within {@link #SLAM_WINDOW} ticks of
 * each other, either order, as the launcher's buffer); where it lands it takes {@link #SLAM_DAMAGE} and
 * {@link #SLAM_PER_JUGGLE} more for each juggle, and whatever else stands within {@link #RADIUS} takes
 * {@link #SLAM_SPLASH}, except your friends and the villagers ({@link #spared}).</li>
 * </ul>
 * Andy (2026-11-27): "make them ragdoll, react, and anyone with a double jump can reset the combo in midair by jumping
 * near the enemy, like a DMC enemy step, allowing for higher skilled, flashy combos. web and the symbiotes should be able
 * to pull enemies up from the ground while he is midair to start combos or extend in that way."
 * <ul>
 * <li><b>Ragdoll:</b> a mob launched, juggled, slammed or stepped off goes limp in Jaymo's Kitchen's ragdoll and is thrown
 * as the body it is ({@link KitchenCompat#throwLimp}): no mind while it flies, it turns over in the air, it lands where it
 * falls and gets up when it lies still. One that can't go limp (a boss, just up again, no Kitchen) is stunned for
 * {@link #STUN_TICKS} instead, so it doesn't fight on in the air. Players are thrown as before.</li>
 * <li><b>Enemy step:</b> anyone with a second jump in the air ({@link #hasAirJump}: a power's, the Draught of Mettle's,
 * the gravitite set's, a cloud in a bottle's, a Sorcerer's) presses Jump in mid-air within {@link #STEP_REACH} of a foe
 * in a combo: they kick off it (the client's hop, {@code EnemyStepClient}) and that combo's juggles and time start again;
 * the foe is kicked down {@link #STEP_DIP}. The second jump itself is left as it was. Once per blow: a foe can't be
 * stepped off again until it's been hit (or pulled up) again.</li>
 * <li><b>Pull-up:</b> Web's Yank, or a symbiote's tendril grab, made in mid-air on a foe the combo could take
 * ({@link #pullUp}): it's hauled up to just in front of you and is in your combo (a fresh one, or the one it was in, its
 * time started again), ready to be hit.</li>
 * </ul>
 * Andy (2026-12-02, stylish combat patch 1, docs/StylishCombat-Plan.md): "Enemies stepped on during an enemy step should
 * show it, taking a hit stagger in mid air or squeezing down a bit when on the ground, heavy characters can do damage
 * with an enemy step on the ground, and they turn into a slam in mid air, grabbing the enemy underfoot for as long as
 * spacebar is held, and pushing both characters in opposite directions with increasing force based on the hold length."
 * <ul>
 * <li><b>Stepped on, it shows:</b> a foe stepped off in the air takes a hit's flinch and reels ({@code combat.Stagger});
 * any foe stepped on is marked {@link #STOMPED} and drawn squeezed down a moment ({@code client.jump.StepSquash}).</li>
 * <li><b>The step off a head:</b> anyone in mid-air over a foe standing on the ground can press Jump to step off its
 * head ({@link #groundStep}), no second jump needed; someone {@link #heavy} hurts it doing so
 * ({@link #GROUND_STEP_DAMAGE} and {@link #GROUND_STEP_PER_BRAWN} a point of brawn).</li>
 * <li><b>The heavy step:</b> someone heavy stepping off a foe up in a combo doesn't kick off it; they ride it down,
 * pinned underfoot, as long as Jump is held (up to {@link #GRAB_MAX} ticks), and at the letting go (or the ground) the
 * two are thrown apart, the foe down into a slam and them up, harder the longer it was held ({@link #part}).</li>
 * </ul>
 * Andy (2026-11-29): "now everyone should get access to the launcher, by holding jump and the click hold, on connection
 * the enemy is launched and double jump characters can follow them up with a single press of spacebar, they can enemy
 * step or air dash cancel and continue comboing from there."
 * <ul>
 * <li><b>The held launcher</b> ({@link #launcher}, from {@code Fighting}): a held blow of the string
 * with Jump held, for anyone. It throws the foe up and leaves you where you stand.</li>
 * <li><b>Follow-up:</b> the launcher is told the foe it threw ({@link Launched}); anyone with a second jump who presses
 * Jump on the ground within {@link #FOLLOW_WINDOW} ticks, the foe still up and within {@link #FOLLOW_REACH}, springs up
 * to it (the client's leap, {@code EnemyStepClient}; the server is told, {@link Follow}).</li>
 * <li><b>Air dash:</b> the fight's dash in the air during your air combo ({@link #airDash}) gives the combo its time
 * again and the foe can be stepped off again: you go on comboing from there.</li>
 * </ul>
 * Andy's picks (2026-12-19, after a clip where the juggle died after the launch):
 * <ul>
 * <li><b>The hang:</b> a foe up in your combo hangs near the top of each throw for {@link #HANG_TICKS} ticks (its fall
 * stopped: {@link #tickHangs}), and while it hangs you are held up with it if you're near ({@link #HANG_BY}; the
 * client's {@code EnemyStepClient}).</li>
 * <li><b>The follow-up aims at the top:</b> {@link Launched} carries the height the launch throws the foe to and when
 * it gets there, and the spring aims there.</li>
 * <li><b>The tug:</b> a juggle blow in the air pulls you toward the foe, to within {@link #TUG_GAP} of it ({@link #tug}).</li>
 * </ul>
 */
public final class AirCombo {
	static final double LAUNCH = 0.95, BUMP = 0.5, HOVER = 0.35, DRIVE = -1.8, BIGGEST = 3.5;
	static final int LAUNCH_WAIT = 120, AIRBORNE = 60, JUGGLES = 5, SLAM_TICKS = 60;
	/**
	 * Power parity 6 (Andy's picks, 2026-12-09), Wind's updraft: a Wind user's blow on any foe in the air, launched or
	 * not, starts their combo on it, and their juggle runs this many blows instead of {@link #JUGGLES}. Tempest Kick ends
	 * it ({@link #spike}).
	 */
	static final int WIND_JUGGLES = 10;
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
	/** Heavy: this much brawn ({@link KitchenCompat#brawn}) or drawn this big. */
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
	/**
	 * A pull-up: where it's hauled to (this far ahead of you, this high against your feet), how fast it comes (blocks a
	 * tick), and the fewest and most ticks the haul takes.
	 */
	static final double HAUL_AHEAD = 1.6, HAUL_RISE = 0.2, HAUL_SPEED = 1.3;
	static final int HAUL_MIN_TICKS = 5, HAUL_MAX_TICKS = 14;
	/** A body's fall and its drag along the ground and up, each tick in the air (vanilla's, for living things). */
	public static final double GRAVITY = 0.08, AIR_DRAG = 0.91;
	/**
	 * The follow-up to the held launcher: how long after it (ticks) a press of Jump springs you up after the foe, how far
	 * off it may be (blocks, across), the slack the server allows past that, the spring's least and most speed up and most
	 * across (blocks a tick), and how far above the foe's feet it aims (blocks).
	 */
	public static final int FOLLOW_WINDOW = AIRBORNE;
	public static final double FOLLOW_REACH = 8.0, FOLLOW_SLACK = 2.0, FOLLOW_UP_MIN = 0.6, FOLLOW_UP_MAX = 1.3, FOLLOW_ACROSS = 0.7,
		FOLLOW_ABOVE = 0.5;

	/**
	 * The hang at the top of each throw: how long it lasts (ticks, about half a second), and how slow its rise has to be
	 * (blocks a tick) for it to count as at the top.
	 */
	public static final int HANG_TICKS = 10;
	static final double HANG_FROM = 0.05;
	/** You, held up with a foe hanging near you: how far from it (blocks, box to box) and how fast you may sink (blocks a tick). */
	public static final double HOLD_REACH = 3.0, HOLD_FALL = 0.02;
	/** The tug of a juggle blow: you're pulled to this far from the foe (blocks, middle to middle) over this many ticks, at most this fast. */
	static final double TUG_GAP = 1.5, TUG_MOST = 1.2;
	static final int TUG_TICKS = 4;

	/**
	 * On a foe hanging at the top of a throw in someone's combo: the entity id of the player whose combo it is (synced to
	 * everyone; that player's client holds them up with it).
	 */
	public static final AttachmentType<Integer> HANG_BY = AttachmentRegistry.create(JaymosPowers.id("air_combo_hang_by"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** A hang under way: when it ends (game time), and whether its gravity was ours to switch off (and so to put back). */
	private record Hang(long until, boolean gravityOff) {
	}

	private static final Map<LivingEntity, Hang> HANGS = new HashMap<>();
	/** Those that have hung at the top of their current throw already (a fresh throw lets them hang again). */
	private static final java.util.Set<LivingEntity> HUNG = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

	/** {@code since}: the game time it went up (a launch or a pull-up). */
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
	private static final java.util.Set<UUID> SHIFT_DOWN = new java.util.HashSet<>();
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

	/** When a body was last stepped on (game time; synced, so every client draws it squeezed: {@code StepSquash}). */
	public static final AttachmentType<Long> STOMPED = AttachmentRegistry.create(JaymosPowers.id("air_combo_stomped"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** On a foe in someone's combo that can be stepped off now (synced to everyone, whose clients look for it). */
	public static final AttachmentType<Boolean> STEPPABLE = AttachmentRegistry.create(JaymosPowers.id("air_combo_steppable"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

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

	private AirCombo() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Step.TYPE, Step.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, context) -> step(context.player(), payload.entityId()));
		PayloadTypeRegistry.clientboundPlay().register(Launched.TYPE, Launched.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Follow.TYPE, Follow.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Follow.TYPE, (payload, context) -> follow(context.player(), payload.entityId()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!FallingAttacks.landing && !impactDamage && !Lash.noAirCombo && taken > 0.0F && source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer player && entity != player
				&& entity.isAlive() && !DIVES.containsKey(player) && entity.level() instanceof ServerLevel level) {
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
			DIVES.clear();
			UP.clear();
			DOWN.clear();
			READY.clear();
			SHIFTED.clear();
			SHIFT_DOWN.clear();
			JUGGLED.clear();
			GRABS.clear();
			HEAD_STEPS.clear();
		});
	}

	/** Whether {@code target} is in the air after a launch by {@code by} that is still going (a web slinger can zip onto it, {@code WebSurf}). */
	public static boolean launchedBy(LivingEntity target, Player by) {
		Up up = UP.get(target);
		return up != null && up.by().equals(by.getUUID()) && !target.onGround() && target.isAlive();
	}

	/** Whether {@code player}'s power lets them fight in the air (or a symbiote, awake in them, does). */
	public static boolean can(Player player) {
		Power power = Powers.of(player);
		return power == WindPower.INSTANCE || power == ZFighterPower.INSTANCE || power == SmokePower.INSTANCE || power == XenoformPower.INSTANCE
			|| power == WebPower.INSTANCE || power == DarktidePower.INSTANCE || power == GravityPower.INSTANCE
			|| WebSymbiote.isBonded(player) && !WebSymbioteBond.dormant(player);
	}

	/**
	 * Whether {@code player} has a second jump in the air of any kind (either side): a power's or the Draught of Mettle's
	 * ({@link PowerJump}), the gravitite set's, a cloud in a bottle's, a Kingdoms Sorcerer's.
	 */
	public static boolean hasAirJump(Player player) {
		return PowerJump.kindOf(player) != PowerJump.NONE || com.jaymospowers.alchemy.picks.MettleDraught.active(player)
			|| com.jaymospowers.aether.gear.ArmorAbilities.gravitite(player)
			|| com.jaymospowers.baubles.artifacts.ArtifactBaubles.CLOUD_IN_A_BOTTLE != null
				&& com.jaymospowers.baubles.artifacts.ArtifactEffects.wears(player, com.jaymospowers.baubles.artifacts.ArtifactBaubles.CLOUD_IN_A_BOTTLE)
			|| Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("SorcererJump", "has", new Class<?>[] {Player.class}, false, player));
	}

	/**
	 * Whether {@code player} can spring up after the foe their launcher threw (either side): anyone with a second jump, and
	 * the flyers and the rest who fight in the air ({@link #can}; Andy, 2026-11-29: "make the flyers use the same launcher logic").
	 */
	public static boolean canFollow(Player player) {
		return hasAirJump(player) || can(player);
	}

	/** Whether {@code target} is something the combo can throw about at all. */
	private static boolean takes(LivingEntity target) {
		return target.isAlive() && !target.isSpectator() && target.getBbHeight() <= BIGGEST
			&& target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1.0;
	}

	// Cleave's aerial swing stays light through contact and eases back to normal gravity.
	public static final AttachmentType<Long> AIR_SLASH = AttachmentRegistry.create(JaymosPowers.id("air_slash"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> RISING = AttachmentRegistry.create(JaymosPowers.id("cleave_rising"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> IMPACT = AttachmentRegistry.create(JaymosPowers.id("cleave_impact"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> PLUNGE = AttachmentRegistry.create(JaymosPowers.id("plunge"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	public static double slashWeight(Player player) {
		Long until = player.getAttached(AIR_SLASH);
		return until == null || player.onGround() || player.isInWater() || player.isPassenger() ? 0.0
			: Math.clamp((until - player.level().getGameTime()) / 6.0, 0.0, 1.0);
	}

	private record Dive(ServerLevel level, long start, double height, Map<LivingEntity, Integer> foes) {}
	private static boolean impactDamage;
	private static final Map<ServerPlayer, Dive> DIVES = new HashMap<>();
	public static final int WINDUP = 11, RECOVERY = 32;

	// Short arcs follow the plane of the blow. One stroke per hit, regardless of the number of frames.
	private static void trail(ServerPlayer player, LivingEntity foe, boolean vertical) {
		Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
		Vec3 across = vertical ? new Vec3(0, 1, 0) : new Vec3(forward.z, 0.25, -forward.x);
		Vec3 contact = foe.getBoundingBox().getCenter();
		com.jaymospowers.core.fx.MagicFx.stroke(player.level(), contact.subtract(across), contact.add(across),
			forward.scale(0.55), 0.055F, 0xFFE3B0, 4);
	}
	private static final double RADIUS = 5.5;

	private static void slam(ServerLevel level, ServerPlayer player, LivingEntity target, Up up, long now) {
		if (player.onGround() || player.isPassenger() || DIVES.containsKey(player) || GRABS.containsKey(player.getUUID())
			|| spared(player, target) || com.jaymospowers.core.finisher.Finishers.targeted(target)) {
			return;
		}
		Map<LivingEntity, Integer> foes = new HashMap<>();
		foes.put(target, up.juggles());
		for (var entry : UP.entrySet()) {
			LivingEntity foe = entry.getKey();
			if (entry.getValue().by().equals(player.getUUID()) && foe.level() == level && foe.distanceToSqr(player) <= 36
				&& player.hasLineOfSight(foe) && !WebTendrils.holds(player, foe)) {
				foes.put(foe, entry.getValue().juggles());
			}
		}
		capture(player, foes);
		for (LivingEntity foe : foes.keySet()) {
			UP.remove(foe);
			rethrown(foe);
			foe.removeAttached(STEPPABLE);
		}
		JUGGLED.remove(player.getUUID());
		player.removeAttached(AIR_SLASH);
		player.setAttached(PLUNGE, now);
		com.jaymospowers.combat.Fighting.readyAt(player, Math.max(com.jaymospowers.combat.Fighting.blowReady(player), now + WINDUP));
		DIVES.put(player, new Dive(level, now, player.getY(), foes));
		fling(player, Vec3.ZERO);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.3F, 0.5F);
	}

	private static void capture(ServerPlayer player, Map<LivingEntity, Integer> foes) {
		for (LivingEntity foe : com.jaymospowers.combat.Bash.inFront(player, 4, 45)) {
			if (takes(foe) && !spared(player, foe) && !UP.containsKey(foe) && !DOWN.containsKey(foe)
				&& !com.jaymospowers.core.finisher.Finishers.targeted(foe)
				&& !foe.isPassenger() && Math.abs(foe.getY() - player.getY()) <= 1.25) {
				foes.putIfAbsent(foe, 0);
			}
		}
	}

	private static void dives() {
		if (DIVES.isEmpty()) {
			return;
		}
		for (ServerPlayer player : new ArrayList<>(DIVES.keySet())) {
			Dive dive = DIVES.get(player);
			long age = player.level().getGameTime() - dive.start();
			if (!player.isAlive() || player.isRemoved() || player.isPassenger() || player.isSpectator()
				|| player.level() != dive.level() || player.isInWater() || age > SLAM_TICKS) {
				DIVES.remove(player);
				player.removeAttached(PLUNGE);
				continue;
			}
			if (player.onGround()) {
				land(player);
				continue;
			}
			boolean falling = age >= WINDUP;
			fling(player, new Vec3(0, falling ? -0.9 : 0, 0));
			if (age == WINDUP) {
				com.jaymospowers.core.Shakes.send(player, 0.65F);
			}
			if (falling) {
				com.jaymospowers.combat.Fighting.readyAt(player, Math.max(com.jaymospowers.combat.Fighting.blowReady(player), player.level().getGameTime() + 2));
				capture(player, dive.foes());
			}
			dive.foes().keySet().removeIf(foe -> !foe.isAlive() || foe.isRemoved() || foe.level() != dive.level()
				|| foe.distanceToSqr(player) > 49 || spared(player, foe) || com.jaymospowers.core.finisher.Finishers.targeted(foe));
			for (LivingEntity foe : dive.foes().keySet()) {
				if (foe.onGround() && (falling || dive.foes().get(foe) == 0)) {
					continue;
				}
				Vec3 v = foe.getDeltaMovement();
				double y = falling ? -1.2 : Math.clamp((player.getY() - foe.getY()) * 0.25, -0.25, 0.35);
				if (foe instanceof Mob mob && KitchenCompat.limpMob(mob)) {
					if (age == WINDUP || !falling && age % 4 == 0) {
						throwBody(foe, 0, falling ? y : y + 0.12, 0);
					}
				} else {
					fling(foe, new Vec3(v.x * 0.3, y, v.z * 0.3));
				}
			}
		}
	}

	/** Called before vanilla fall damage and from the tick for short drops. Consume the dive exactly once. */
	public static boolean land(ServerPlayer player) {
		Dive dive = DIVES.remove(player);
		if (dive == null) {
			return false;
		}
		player.removeAttached(PLUNGE);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (level != dive.level() || now - dive.start() < WINDUP || !player.isAlive() || player.isInWater() || player.isPassenger() || player.isSpectator()) {
			return false;
		}
		com.jaymospowers.combat.Fighting.readyAt(player, Math.max(com.jaymospowers.combat.Fighting.blowReady(player), now + RECOVERY));
		player.setAttached(IMPACT, now);
		float bonus = (float)Math.clamp((dive.height() - player.getY()) * 0.2, 0, 1);
		boolean hit = false;
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS, 2, RADIUS),
			e -> e != player && e.isAlive() && !e.isSpectator() && !spared(player, e) && player.hasLineOfSight(e)
				&& e.position().subtract(player.position()).horizontalDistanceSqr() <= RADIUS * RADIUS)) {
			Integer count = dive.foes().get(foe);
			float damage = (count == null ? SLAM_SPLASH : SLAM_DAMAGE + SLAM_PER_JUGGLE * count) * (1 + bonus);
			if (count != null) {
				foe.setInvulnerableTime(0);
			}
			boolean hurt;
			impactDamage = true;
			try {
				hurt = foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
			} finally {
				impactDamage = false;
			}
			if (hurt) {
				hit = true;
				Vec3 away = foe.position().subtract(player.position()).multiply(1, 0, 1).normalize().scale(1 + bonus);
				if (takes(foe)) {
					throwBody(foe, away.x, 0.25, away.z);
				}
				if (count != null) {
					com.jaymospowers.combat.Vulnerable.down(foe, 20);
				}
			}
		}
		com.jaymospowers.combat.FieryCombat.feedback(player, "slam", SLAM_DAMAGE * (1 + bonus));
		com.jaymospowers.core.Shakes.heavy(player, player.position(), 10, 1.2F + bonus, 8);
		com.jaymospowers.core.fx.MagicFx.ring(level, player.position().add(0, 0.1, 0), (float)RADIUS, 0xD9D2C0);
		level.sendParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY() + 0.2, player.getZ(), 2, 0.4, 0.0, 0.4, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
		return hit;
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
		boolean wind = Powers.of(player) == WindPower.INSTANCE;
		if (up == null && wind && !target.onGround() && !target.isInWater() && !target.isPassenger() && takes(target)) {
			// (power parity 6) the updraft: any foe a Wind user strikes in the air is in their combo
			up = new Up(player.getUUID(), now, now + AIRBORNE, 0);
			UP.put(target, up);
		}
		if (up != null && up.by().equals(player.getUUID()) && !target.onGround()) {
			// hit out of a tendril's grip: it's let go into the blow
			WebTendrils.letGoOf(player, target);
			if (!player.onGround() && (player.isShiftKeyDown() || now - SHIFTED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) <= SLAM_WINDOW)) {
				slam(level, player, target, up, now);
			} else if (up.juggles() < (wind ? WIND_JUGGLES : JUGGLES)) {
				JUGGLED.put(player.getUUID(), new Juggled(target, now));
				UP.put(target, new Up(up.by(), up.since(), now + AIRBORNE, up.juggles() + 1));
				target.setAttached(STEPPABLE, true);
				// a web slinger's blow uses the webs where there is something to stick to, and throws it higher
				if (WebUptilt.juggle(level, player, target, up.juggles() + 1)) {
					// its throws go through throwLimp; one that can't go limp doesn't fight on in the air
					if (target instanceof Mob && !KitchenCompat.limpMob(target)) {
						DarktideStatus.stun(target, STUN_TICKS);
					}
				} else {
					throwBody(target, 0.0, BUMP, 0.0);
					Vec3 pull = tug(player, target, HOVER);
					fling(player, new Vec3(pull.x, pull.y * 0.35, pull.z));
					player.setAttached(AIR_SLASH, now + 25);
					trail(player, target, false);
					com.jaymospowers.core.Shakes.send(player, 0.45F);
				}
				player.resetFallDistance();
			}
			return;
		}
		// (Andy, 2026-11-29: "make the flyers use the same launcher logic": a sneaking blow in the air no longer launches;
		// everyone's launcher is the one on the ground, #launcher)
	}

	/** Whether {@code player}'s launcher has waited out {@link #LAUNCH_WAIT} since their last launch (server). */
	public static boolean launcherReady(ServerPlayer player) {
		return player.level().getGameTime() >= READY.getOrDefault(player.getUUID(), 0L);
	}

	/**
	 * The launcher (Andy, 2026-11-29: "everyone should get access to the launcher"; since 2026-12-12 on Shift + attack, "like
	 * deepwoken does it"), from {@code Fighting} as the launcher's blow lands on {@code target}: for anyone, off the
	 * ground, with {@link #LAUNCH_WAIT} ticks between launches. {@code target} is thrown up and the juggle, slam and enemy
	 * step follow. An ordinary combat launcher carries the player up too. Other launch sources retain the Jump follow.
	 * The throw it's given (for the hit-stop's held knock to match), or null when it isn't launched (too big, already up,
	 * too soon).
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
		target.setAttached(STEPPABLE, true);
		Vec3 up = new Vec3(0.0, LAUNCH, 0.0);
		boolean rising = com.jaymospowers.combat.Fighting.launching(player);
		if (rising) {
			// Give ragdolls the same spacing on release. Kitchen owns their velocity after the throw.
			Vec3 gap = target.position().subtract(player.position()).multiply(1, 0, 1);
			double distance = gap.length();
			double speed = Math.clamp((Math.clamp(distance, 2.4, 3.0) - distance) * 0.16, -0.25, 0.35);
			up = up.add(gap.normalize().scale(speed));
		}
		throwBody(target, up.x, up.y, up.z);
		level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 10, 0.3, 0.05, 0.3, 0.05);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 1.2F);
		if (!rising && ServerPlayNetworking.canSend(player, Launched.TYPE)) {
			int[] ticks = new int[1];
			double top = target.getY() + rise(LAUNCH, ticks);
			ServerPlayNetworking.send(player, new Launched(target.getId(), top, now + ticks[0]));
		}
		if (rising) {
			player.setAttached(RISING, now);
			trail(player, target, true);
			fling(player, new Vec3(0, LAUNCH, 0));
			player.resetFallDistance();
			com.jaymospowers.core.Shakes.send(player, 0.8F);
		}
		onLaunch.accept(player, target);
		return up;
	}

	/** The follow-up, as the client made it: checked, then the foe's combo is given its time again. */
	private static void follow(ServerPlayer player, int id) {
		if (player.isSpectator() || player.isPassenger() || !canFollow(player) || !(player.level() instanceof ServerLevel level)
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

	/**
	 * (stylish combat, the Arsenal's guns in the air, {@code ArsenalAirGuns}) A shot of {@code player}'s struck
	 * {@code target}: if it's up in their combo, it's juggled as a blow would, given its time again (up to {@link #JUGGLES}).
	 * Whether it was.
	 */
	public static boolean shotJuggle(ServerPlayer player, LivingEntity target) {
		Up up = UP.get(target);
		if (up == null || !up.by().equals(player.getUUID()) || target.onGround() || !target.isAlive() || up.juggles() >= JUGGLES) {
			return false;
		}
		long now = player.level().getGameTime();
		UP.put(target, new Up(up.by(), up.since(), now + AIRBORNE, up.juggles() + 1));
		target.setAttached(STEPPABLE, true);
		throwBody(target, 0.0, BUMP, 0.0);
		return true;
	}

	/** Holds {@code player} up a moment in the air, as a juggling blow does ({@code lift}: blocks per tick upward). */
	public static void hover(ServerPlayer player, double lift) {
		fling(player, new Vec3(player.getDeltaMovement().x, lift, player.getDeltaMovement().z));
		player.resetFallDistance();
	}

	/**
	 * the fight's dash, made in the air by {@code player} (Andy, 2026-11-29: "they can enemy step or air dash cancel and
	 * continue comboing from there"): each foe up in their combo within reach is given its time again and can be stepped
	 * off again.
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
				foe.setAttached(STEPPABLE, true);
				any = true;
			}
		}
		if (any) {
			player.resetFallDistance();
		}
	}

	/**
	 * Web's Yank or a symbiote's tendril, from the air, on {@code target}: if {@code player} is off the ground, can fight in
	 * the air and has learned the Air Combo, and the combo can take it, it's in their combo now (its juggles kept if it
	 * was already theirs, its time started again). {@code haul}: it's pulled up to just in front of them (a tendril
	 * hauls what it grabs itself). Whether it's in the combo.
	 */
	public static boolean pullUp(ServerPlayer player, LivingEntity target, boolean haul) {
		if (player.onGround() || player.isInWater() || player.isPassenger() || target == player || !takes(target) || target.isInWater()
			|| !can(player) || !WebUptilt.unlocked(player) && !com.jaymospowers.core.TreeLocks.has(player, com.jaymospowers.core.TreeLocks.AIR_COMBO)
			|| !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		int ticks = 0;
		rethrown(target);
		// a player's movement is their own client's: one yanked comes in on the web's own pull (WebPower's nudge)
		if (haul && !(target instanceof Player)) {
			Vec3 look = player.getLookAngle();
			Vec3 flat = new Vec3(look.x, 0.0, look.z);
			flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
			Vec3 to = player.position().add(flat.scale(HAUL_AHEAD)).add(0.0, HAUL_RISE, 0.0);
			Vec3 d = to.subtract(target.position());
			ticks = Mth.clamp(Mth.ceil(d.length() / HAUL_SPEED), HAUL_MIN_TICKS, HAUL_MAX_TICKS);
			// across: what the air's drag leaves of a speed over that many ticks; up: what the fall takes back on the way
			double carry = (1.0 - Math.pow(AIR_DRAG, ticks)) / (1.0 - AIR_DRAG);
			double vy = d.y / ticks + GRAVITY * ticks * 0.5;
			if (target instanceof Mob mob && KitchenCompat.limpMob(mob) && KitchenCompat.throwLimp(mob, d.x / ticks, vy, d.z / ticks)) {
				// a body already limp is thrown as the body (no drag along the ground in the air)
			} else {
				fling(target, new Vec3(d.x / carry, vy, d.z / carry));
				if (target instanceof Mob) {
					DarktideStatus.stun(target, ticks + STUN_TICKS);
				}
			}
			level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 6, 0.3, 0.05, 0.3, 0.03);
		}
		com.jaymospowers.combat.Fighting.giveWay(player);
		Up up = UP.get(target);
		int juggles = up != null && up.by().equals(player.getUUID()) ? up.juggles() : 0;
		UP.put(target, new Up(player.getUUID(), now + ticks, now + ticks + AIRBORNE, juggles));
		DOWN.remove(target);
		target.setAttached(STEPPABLE, true);
		return true;
	}

	/** (stylish combat, the twin strike: {@code combat.TwinStrike}) Told of every launch: who threw what up. */
	public static java.util.function.BiConsumer<ServerPlayer, LivingEntity> onLaunch = (player, target) -> {
	};

	/**
	 * The enemy step, as the client made it: checked, then the combo starts again and the foe is kicked down (a heavy
	 * stepper rides it down instead, {@link #grab}). A foe not up in a combo is a step off its head ({@link #groundStep}).
	 */
	/** Told of every foe a player steps on (the Arsenal's Footwork resets its teleport on it). */
	public static java.util.function.BiConsumer<ServerPlayer, LivingEntity> onStep = (player, foe) -> {
	};

	private static void step(ServerPlayer player, int id) {
		if (DIVES.containsKey(player) || player.onGround() || player.isInWater() || player.isSpectator() || player.isPassenger()
			|| !(player.level() instanceof ServerLevel level) || !(level.getEntity(id) instanceof LivingEntity foe) || foe == player) {
			return;
		}
		if (!Boolean.TRUE.equals(foe.getAttached(STEPPABLE))) {
			groundStep(level, player, foe);
			return;
		}
		if (!hasAirJump(player)) {
			return;
		}
		Up up = UP.get(foe);
		if (up == null || !player.getBoundingBox().inflate(STEP_REACH + STEP_SLACK).intersects(foe.getBoundingBox())) {
			return;
		}
		long now = level.getGameTime();
		com.jaymospowers.combat.Fighting.giveWay(player);
		player.removeAttached(AIR_SLASH);
		player.resetFallDistance();
		if (heavy(player) && foe instanceof Mob && !GRABS.containsKey(player.getUUID())) {
			grab(level, player, foe, up);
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
		onStep.accept(by, foe);
		level.getChunkSource().sendToTrackingPlayersAndSelf(foe, new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(foe));
		if (air && !KitchenCompat.limpMob(foe)) {
			com.jaymospowers.combat.Stagger.stagger(level, foe, by, by.position(), 1.0F, 0);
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
	private static void grab(ServerLevel level, ServerPlayer player, LivingEntity foe, Up up) {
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
	 * A combo's throw of a mob as its ragdoll (limp, or knocked limp now: {@link KitchenCompat#throwLimp}), for the web
	 * moves' juggle ({@code WebUptilt}) as well. False when it can't go limp (or isn't a mob): the caller throws it.
	 */
	public static boolean throwLimp(LivingEntity target, Vec3 v) {
		rethrown(target);
		return target instanceof Mob mob && KitchenCompat.throwLimp(mob, v.x, v.y, v.z);
	}

	/**
	 * Power parity 6: Tempest Kick's crescent has struck {@code target} in the air: it's driven down and lands as the air
	 * slam does ({@link #SLAM_DAMAGE}, {@link #SLAM_PER_JUGGLE} more for each juggle of {@code player}'s combo on it, and
	 * {@link #SLAM_SPLASH} around). False (nothing done) if it's on the ground or can't be thrown.
	 */
	public static boolean spike(ServerPlayer player, LivingEntity target) {
		if (target.onGround() || target.isInWater() || !takes(target) || !(target.level() instanceof ServerLevel level)) {
			return false;
		}
		Up up = UP.remove(target);
		int juggles = up != null && up.by().equals(player.getUUID()) ? up.juggles() : 0;
		target.removeAttached(STEPPABLE);
		Vec3 look = player.getLookAngle();
		throwBody(target, look.x * 0.4, DRIVE, look.z * 0.4);
		DOWN.put(target, new Down(player.getUUID(), level.getGameTime() + SLAM_TICKS, SLAM_DAMAGE + SLAM_PER_JUGGLE * juggles));
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.3F, 0.5F);
		return true;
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
	 * How high a body thrown up at {@code vy} (blocks a tick) rises before it starts to fall (blocks), its fall and the
	 * air's drag on the way ({@link #GRAVITY}, 0.98 a tick up and down as the game's own and the ragdoll's near enough);
	 * {@code ticks[0]} is set to how long it takes.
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
	 * A juggle blow's tug (Andy's pick, 2026-12-19): {@code player}'s new speed, pulled toward {@code foe} so that over
	 * {@link #TUG_TICKS} ticks they come to {@link #TUG_GAP} from it, and never less up than {@code lift}. Already that
	 * close, only the lift.
	 */
	static Vec3 tug(ServerPlayer player, LivingEntity foe, double lift) {
		Vec3 v = player.getDeltaMovement();
		Vec3 gap = foe.getBoundingBox().getCenter().subtract(player.getBoundingBox().getCenter());
		double far = gap.length();
		if (far <= TUG_GAP) {
			return new Vec3(v.x, lift, v.z);
		}
		Vec3 go = gap.scale((far - TUG_GAP) / far);
		// across: what the air's drag leaves of a speed over those ticks; up: the foe's bump and the fall on the way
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
	 * Each tick, the hangs (Andy's pick, 2026-12-19): a foe up in a combo that has slowed to the top of its throw
	 * ({@link #HANG_FROM}) stops there for {@link #HANG_TICKS} ticks, its gravity off (a limp body's too: the ragdoll
	 * steps with none while the mob has none), once a throw. It ends early if it's thrown again, lands, or leaves the combo.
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
			if (by == null || WebTendrils.holds(by, target)) {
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
	 * Left out of the slam's splash: {@code by}'s own pets, anyone on their side (a team, a Kingdoms party), and villagers,
	 * unless it's set on {@code by} right now (a guard, a dog or a villager turned on you is a foe).
	 */
	public static boolean spared(@Nullable ServerPlayer by, LivingEntity near) {
		if (by != null && near instanceof Mob mob && mob.getTarget() == by) {
			return false;
		}
		if (near instanceof AbstractVillager) {
			return true;
		}
		if (by == null) {
			return false;
		}
		return near instanceof OwnableEntity pet && pet.getOwner() == by || by.isAlliedTo(near)
			|| near instanceof ServerPlayer other && com.jaymospowers.core.TeamTime.allied(by, other);
	}

	private static void tick(MinecraftServer server) {
		dives();
		shifts(server);
		if (!GRABS.isEmpty()) {
			tickGrabs(server);
		}
		tickHangs(server);
		if (UP.isEmpty() && DOWN.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Up>> it = UP.entrySet().iterator(); it.hasNext();) {
			Map.Entry<LivingEntity, Up> e = it.next();
			LivingEntity target = e.getKey();
			Up up = e.getValue();
			long now = target.level().getGameTime();
			ServerPlayer by = server.getPlayerList().getPlayer(up.by());
			// held up by its owner's tendril: the combo waits for it
			boolean held = by != null && WebTendrils.holds(by, target);
			if (!held && by != null && target.level() == by.level() && up.juggles() == 0 && now - up.since() < 11
				&& Long.valueOf(up.since()).equals(by.getAttached(RISING))
				&& !by.onGround() && !target.onGround() && !HANGS.containsKey(target) && !KitchenCompat.limpMob(target)
				&& target.distanceToSqr(by) < 25 && by.hasLineOfSight(target)) {
				Vec3 gap = target.position().subtract(by.position()).multiply(1, 0, 1);
				double distance = gap.length();
				Vec3 radial = gap.normalize();
				Vec3 v = target.getDeltaMovement();
				double speed = Math.clamp((Math.clamp(distance, 2.4, 3.0) - distance) * 0.2, -0.25, 0.35);
				Vec3 corrected = v.add(radial.scale((speed - radial.dot(v)) * 0.35));
				double desired = by.getDeltaMovement().y + (by.getY() - target.getY()) * 0.25;
				fling(target, new Vec3(corrected.x, v.y + (desired - v.y) * 0.35, corrected.z));
			}
			if (!target.isAlive() || target.isRemoved() || !held && (now > up.until() || target.onGround() && now > up.since() + GROUND_GRACE)) {
				target.removeAttached(STEPPABLE);
				it.remove();
			}
		}
		// walk a copy: the slam hurts below fire this class's AFTER_DAMAGE hook, and a sneaking
		// attacker's blow() can slam another juggled foe straight into DOWN mid-walk
		for (Map.Entry<LivingEntity, Down> e : new ArrayList<>(DOWN.entrySet())) {
			LivingEntity target = e.getKey();
			Down down = e.getValue();
			if (DOWN.get(target) != down) {
				continue; // replaced or removed by a hurt earlier in this walk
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
			target.setInvulnerableTime(0);
			target.hurtServer(level, source, down.damage());
			com.jaymospowers.combat.Vulnerable.down(target, 20);
			com.jaymospowers.combat.FieryCombat.feedback(target, "slam", down.damage());
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(SLAM_WIDE, 1.0, SLAM_WIDE),
				n -> n != target && n != by && n.isAlive() && !n.isSpectator() && !spared(by, n))) {
				near.hurtServer(level, source, SLAM_SPLASH);
			}
			level.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 0.2, target.getZ(), 2, 0.4, 0.0, 0.4, 0.0);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
		}
	}
}
