package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BlastGore;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Wrestle;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import io.netty.buffer.ByteBuf;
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
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The grapple (Andy, 2026-12-08), brought back for F + left click after the old fight went ({@link GrabPick}; 2026-12-27: "everyone
 * else has the old grab to start"). A tap grabs at once ({@link #seize}, {@link #QUICK_CHARGE_TICKS}); held past
 * {@link #HOLD_TO_GRAB} ticks (0.5 s) your hands draw back out to the sides ({@link #READY}), as long as you like, and letting go is
 * the grab. Both hands sweep forward and in at the nearest grabbable foe in front ({@link #CHARGE_TICKS}, 0.6 s), with a
 * small step into it; from the let-go you're committed: you're turned onto the foe and nothing you do cancels it. Both
 * hands for anything a person's size or bigger (a hand on each of its shoulders; a beast by the scruff and the back),
 * one round the middle of anything smaller. If the foe has got more than {@link #RANGE} blocks away, or out from in
 * front of you, by the time it lands, or there was nothing to grab, the hands close on air ({@link #MISS}) and you
 * stumble for {@link #STUMBLE_TICKS}, longer after a tap. A bare-handed tap at a live fish or a small wild animal takes it by the
 * tail instead.
 * <p>
 * Caught, it goes limp in Kitchen's ragdoll and hangs from your hands (the old upright hold where it can't: a boss, in
 * water, without Kitchen), for {@link #HOLD_TICKS} at most, and it can't hurt anyone. While you hold it:
 * <ul>
 * <li>Tap attack: a jab ({@link #JAB_GAP} ticks apart).</li>
 * <li>Hold attack and let go: a charged punch that knocks it out of your hands, or, looking down past
 * {@link #SLAM_PITCH}, a slam: you heave it up and drive it into the ground, where it lies stunned (the old takedown's
 * {@link Wrestle#STUN_TICKS}). Harder the longer you held ({@link #WIND_TICKS} for full).</li>
 * <li>Sneak + use (right-click) held and let go: a throw along your look, harder the longer you held it
 * ({@link #WIND_TICKS}), and for brawn to spare over its bulk ({@link Wrestle#brawn}, {@link Wrestle#need}). The same
 * input throws whatever is in your hands elsewhere (Carry, Kitchen's corpses).</li>
 * </ul>
 * Anything bigger than a person wants brawn ({@link #strongEnough}). Any player you could hurt can be taken: they hang limp
 * with no control and mash sneak to break free ({@link #STRUGGLE_PRESSES}), and so can any grown villager (Andy,
 * 2026-12-16: MCA folk, guards, camp folk; a child is slung over the shoulder instead, {@link Carry#snatch}). Pets, bosses and anything you could lift
 * ({@link Carry#canBeCarriedBy}: sneak + hold use) are left to the other sneak + use moves; a beast that isn't
 * after you is grabbed bare-handed only, so feeding and the like still work. When it ends a {@link #LOCKED_TICKS} (3 s)
 * window follows in which you can't grab again ({@link #MISS_LOCK} after grabbing air).
 */
public final class Seize {
	// ---- tuning ----
	/** The grab's wind-up (ticks), how long a hold lasts at most, and the window after it before another grab (ticks). */
	public static final int CHARGE_TICKS = 12, RAGDOLL_CHARGE_TICKS = 6, HOLD_TICKS = 60, LOCKED_TICKS = 60, MISS_LOCK = 20;
	/** How long attack must be held with F (ticks) before letting go grabs instead of shoving; a miss's stumble (ticks). */
	public static final int HOLD_TO_GRAB = 10, STUMBLE_TICKS = 6;
	/**
	 * The tapped grab ({@link #seize}): its sweep (ticks, against the held grab's {@link #CHARGE_TICKS}), and the
	 * longer stumble a miss leaves you in (ticks).
	 */
	public static final int QUICK_CHARGE_TICKS = 6, QUICK_STUMBLE_TICKS = 12;
	/** The step into the sweep, and the stumble after a miss (blocks a tick). */
	static final double SWEEP_STEP = 0.35, STUMBLE_STEP = 0.2;
	/** How far the foe may be (blocks, from your eyes to the nearest of it) to start the grab, and when it lands. */
	public static final double RANGE = 2.0, RAGDOLL_RANGE = 3.2;
	/** How far round from straight ahead the foe may be when the grab lands (degrees). */
	public static final float FRONT_ANGLE = 75.0F;
	/** A person-sized thing: at least this tall or this wide (blocks) takes both hands. */
	public static final double BOTH_HANDS_HEIGHT = 1.4, BOTH_HANDS_WIDTH = 0.9;
	/** Where the hands hold (blocks): ahead of you, up from your feet (as a share of your height), apart, the one hand's side. */
	static final double HAND_AHEAD = 0.8, HAND_HEIGHT = 0.74, HAND_APART = 0.26, ONE_HAND_SIDE = 0.22;
	/** How far your look up or down raises or drops the hands (blocks at the most). */
	static final double HAND_PITCH = 0.45;
	/** The old upright hold (no ragdoll): how far in front of you it's held. */
	public static final double DISTANCE = 1.8;

	/** A tap is a press let go within this many ticks; a wind-up is full after this many. */
	public static final int TAP_TICKS = 5, WIND_TICKS = 20;
	/** Ticks between jabs. */
	static final int JAB_GAP = 6;
	/** Damage: a jab, a punch from least to full wind-up, a slam from least to full. */
	static final float JAB_DAMAGE = 2.0F, PUNCH_MIN = 3.0F, PUNCH_MAX = 8.0F, SLAM_MIN = 4.0F, SLAM_MAX = 10.0F;
	/** A weapon's finish from the hold: a run-through's times the edge (least to full wind-up), an axe's pull in, a pommel's daze (ticks). */
	static final float RUN_THROUGH_MIN = 1.2F, RUN_THROUGH_MAX = 2.0F;
	static final double HOOK_PULL = 0.25;
	static final int POMMEL_DAZE = 30;
	/** Your own blow's damage over a bare fist adds this share on. */
	static final float WEAPON_SHARE = 0.5F;
	/** A punch's knock (blocks a tick, least to full) and its lift. */
	static final double PUNCH_SPEED_MIN = 0.35, PUNCH_SPEED_MAX = 0.85, PUNCH_LIFT = 0.22;
	/** Looking down past this (degrees, positive is down) as a held attack is let go makes it a slam. */
	public static final float SLAM_PITCH = 30.0F;
	/** The slam: ticks it's heaved up for, how high over your head, and how hard it comes down (blocks a tick). */
	public static final int SLAM_LIFT_TICKS = 5;
	static final double SLAM_HIGH = 0.5, SLAM_DOWN = 1.2;
	/** A throw's speed along the look (blocks a tick, least to full wind-up), its lift, and the most any throw goes. */
	static final double THROW_MIN = 0.45, THROW_MAX = 1.2, THROW_LIFT = 0.2, THROW_CAP = 1.4;
	/** Each brawn to spare over its bulk throws it this much further (a share), from least to most. */
	static final double THROW_BRAWN = 0.15, THROW_BRAWN_MIN = 0.7, THROW_BRAWN_MAX = 1.3;
	/** How far the held foe may be dragged from your hands before it slips out (blocks). */
	static final double SLIP = 3.0;
	/**
	 * A held player (Andy: "remove control from the player until they hit a minigame to break out or are released"): their
	 * keys do nothing and the hold has no time limit; they break out by mashing Sneak ({@link Struggle}), {@code STRUGGLE_PRESSES}
	 * presses counted no closer than {@code STRUGGLE_GAP} ticks apart, one lost for every {@code STRUGGLE_FADE} ticks without one.
	 */
	public static final int STRUGGLE_PRESSES = 6, STRUGGLE_GAP = 3, STRUGGLE_FADE = 20;
	/** Breaking out shoves the held player this hard away from the holder (blocks a tick), and a little up. */
	static final double BREAK_SHOVE = 0.5, BREAK_LIFT = 0.25;
	/** A held player (whose motion is their own client's) is steered: this share of the gap a tick, at most this fast. */
	static final double PLAYER_STEER = 0.8, PLAYER_STEER_MAX = 1.6;

	/** Phases of a grab. */
	public static final int CHARGE = 0, HOLD = 1, SLAM = 2, READY = 3, MISS = 4;
	/** What's being wound up while holding: nothing, an attack (jab, punch or slam), a throw. */
	public static final int WIND_NONE = 0, WIND_ATTACK = 1, WIND_THROW = 2;

	/**
	 * On the grappler (synced to everyone, for the reaching arms): who ({@code target}, an entity id), the phase and since
	 * when (a charge's start is put back by a parry's skip), whether both hands, and what's being wound up since when.
	 */
	public record Grab(int target, int phase, long since, boolean both, int wind, long windSince) {
		public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Grab::target, ByteBufCodecs.VAR_INT,
			Grab::phase, ByteBufCodecs.VAR_LONG, Grab::since, ByteBufCodecs.BOOL, Grab::both, ByteBufCodecs.VAR_INT, Grab::wind, ByteBufCodecs.VAR_LONG,
			Grab::windSince, Grab::new);
	}

	public static final AttachmentType<Grab> GRAB = AttachmentRegistry.create(JaymosPowers.id("grapple"),
		builder -> builder.syncWith(Grab.CODEC, AttachmentSyncPredicate.all()));

	/**
	 * The blows thrown from a hold, for their animations (Andy, Vanilla+ 2026-12-11: "no animation for attacks while
	 * grabbed"; brought to Reason 2026-12-12).
	 */
	public static final int BLOW_JAB = 0, BLOW_PUNCH = 1, BLOW_SLAM = 2;
	/** How long each blow's motion plays (ticks): the jab's snap, the punch's drive and follow-through, the slam's drive down. */
	public static final int[] BLOW_TICKS = {6, 9, 9};

	/**
	 * On the grappler (synced to everyone): the last blow thrown from the hold ({@link #BLOW_JAB}, {@link #BLOW_PUNCH},
	 * {@link #BLOW_SLAM}) and when (game time). Kept after the hold ends, so a punch or slam that lets go still plays out;
	 * the client's GrapplePose and first-person hands (FirstPersonArms) play it for {@link #BLOW_TICKS}.
	 */
	public record Blow(int kind, long at) {
		public static final StreamCodec<ByteBuf, Blow> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Blow::kind, ByteBufCodecs.VAR_LONG, Blow::at,
			Blow::new);

		/** How far through its motion the blow is at {@code now} (0 to 1), or -1 once it's over. */
		public float progress(float now) {
			int ticks = BLOW_TICKS[Math.floorMod(this.kind, BLOW_TICKS.length)];
			float t = (now - this.at) / ticks;
			return t < 0.0F || t >= 1.0F ? -1.0F : t;
		}
	}

	public static final AttachmentType<Blow> BLOW = AttachmentRegistry.create(JaymosPowers.id("grapple_blow"),
		builder -> builder.syncWith(Blow.CODEC, AttachmentSyncPredicate.all()));

	/** The blow {@code holder} throws now, for its animation. */
	private static void blow(ServerPlayer holder, int kind) {
		holder.setAttached(BLOW, new Blow(kind, holder.level().getGameTime()));
	}

	/** Client to server, while holding: attack ({@code button} 0) or use (1) went down or came up. */
	public record Press(int button, boolean down) implements CustomPacketPayload {
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("grapple_press"));
		public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Press::button, ByteBufCodecs.BOOL,
			Press::down, Press::new);

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	/** Client to server: a held player pressed Sneak, a heave against the hold. */
	public record Struggle() implements CustomPacketPayload {
		public static final Type<Struggle> TYPE = new Type<>(JaymosPowers.id("grapple_struggle"));
		public static final StreamCodec<ByteBuf, Struggle> CODEC = StreamCodec.unit(new Struggle());

		@Override
		public Type<Struggle> type() {
			return TYPE;
		}
	}

	/** Its own sound for the grunt as the hands take hold (a stand-in in sounds.json till a recording replaces it). */
	static final SoundEvent GRUNT = SoundEvent.createVariableRangeEvent(JaymosPowers.id("grapple.grunt"));
	static final SoundEvent CLAP = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote.clap"));
	static final SoundEvent THUD = SoundEvent.createVariableRangeEvent(JaymosPowers.id("impact.low"));

	private static final class State {
		final UUID foe;
		int phase = CHARGE;
		long since;
		final boolean both;
		boolean limp;
		int wind = WIND_NONE;
		long windSince;
		long jabReady;
		/** A slam's strength, kept while it's heaved up. */
		float slamPower;
		/** A held player's struggle: presses counted, and when the last was. */
		int struggle;
		long lastStruggle;

		State(UUID foe, long since, boolean both) {
			this.foe = foe;
			this.since = since;
			this.both = both;
		}
	}

	private static final Map<UUID, State> HOLDS = new HashMap<>();
	private static final Set<UUID> HELD_FOES = new HashSet<>();
	private static final Map<UUID, Long> LOCKED = new HashMap<>();
	private static final Map<UUID, Long> NOTED = new HashMap<>();
	/** F + attack down and not yet held long enough to draw the hands back (since when), by player. */
	private static final Map<UUID, Long> PRESSED = new HashMap<>();
	/** Hands drawn back (since when), a sweep at nothing (since when), and a miss's stumble (until when), by player. */
	private static final Map<UUID, Long> READYING = new HashMap<>(), WHIFFS = new HashMap<>(), STUMBLES = new HashMap<>();
	/** A Seize under way (game time it lands by): its miss stumbles longer ({@link #QUICK_STUMBLE_TICKS}). */
	private static final Map<UUID, Long> QUICK = new HashMap<>();

	private Seize() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, ctx) -> pressed(ctx.player(), payload.button(), payload.down()));
		PayloadTypeRegistry.serverboundPlay().register(Struggle.TYPE, Struggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Struggle.TYPE, (payload, ctx) -> struggle(ctx.player()));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (grappling(player) || held(player)) {
				// the hands are the grapple's: use is its throw, sent on its own
				return InteractionResult.FAIL;
			}
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer holder) || !holder.isShiftKeyDown()
				|| !(entity instanceof LivingEntity foe)) {
				return InteractionResult.PASS;
			}
			// a Z Fighter and his foe both in the air: he catches it and drives it down (ZFighterAirSlam)
			if (com.jaymospowers.power.zfighter.ZFighterGrab.airCatch(holder, foe)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		// while grappling, use does nothing else (no guard, no eating): it's the throw
		// (and a held player's hands are pinned: nothing)
		UseItemCallback.EVENT.register((player, level, hand) -> grappling(player) || held(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> grappling(player) || held(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// what is held can't hurt anyone
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			var attacker = source.getEntity();
			var direct = source.getDirectEntity();
			return !(attacker != null && HELD_FOES.contains(attacker.getUUID()) || direct != null && HELD_FOES.contains(direct.getUUID()));
		});
		ServerTickEvents.END_SERVER_TICK.register(Seize::tick);
		FriendThrow.init();
		// one entry a player in each, else kept for everyone who ever grabbed until the server stops
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LOCKED.remove(handler.player.getUUID());
			NOTED.remove(handler.player.getUUID());
			QUICK.remove(handler.player.getUUID());
			PRESSED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HOLDS.clear();
			HELD_FOES.clear();
			LOCKED.clear();
			NOTED.clear();
			PRESSED.clear();
			READYING.clear();
			WHIFFS.clear();
			STUMBLES.clear();
			QUICK.clear();
		});
	}

	/** Whether {@code holder} is holding someone now (the grab landed). */
	public static boolean holding(Player holder) {
		Grab grab = holder.getAttached(GRAB);
		return grab != null && (grab.phase() == HOLD || grab.phase() == SLAM);
	}

	/** Either side: whether {@code player} is in a grapple at all, winding up the grab or holding. */
	public static boolean grappling(Player player) {
		return player.getAttached(GRAB) != null;
	}

	/** Whether {@code foe} is held by someone now. */
	public static boolean held(LivingEntity foe) {
		return HELD_FOES.contains(foe.getUUID());
	}

	static boolean canSeize(ServerPlayer holder, LivingEntity foe) {
		// any player you could hurt (not one in creative), held limp in their own ragdoll till they struggle free
		boolean player = foe instanceof Player other && other != holder && !other.isCreative() && !other.isSpectator() && holder.canHarmPlayer(other);
		// (or a friend crouching to be thrown: FriendThrow)
		player |= FriendThrow.willing(holder, foe);
		if (foe instanceof Player && !player || foe instanceof ArmorStand || !foe.isAlive() || foe.isSpectator() || foe.isPassenger() || foe.isVehicle()
			|| HELD_FOES.contains(foe.getUUID()) || HOLDS.containsKey(holder.getUUID()) || Carry.isVillager(foe) && foe.isBaby()
			|| foe instanceof TamableAnimal pet && pet.isTame() || foe instanceof Mob m && m.isNoAi()
			|| foe.getType().builtInRegistryHolder().is(com.jaymospowers.core.wounds.BodyPlan.BOSSES)) {
			return false;
		}
		// (Andy 2026-12-16) any grown villager (MCA folk, guards, camp folk), fighting you or not
		boolean after = foe instanceof Mob mob && mob.getTarget() == holder || Carry.isVillager(foe);
		boolean bare = holder.getMainHandItem().isEmpty();
		// a foe, or a beast taken bare-handed (food in hand still feeds it)
		if (!(player || foe instanceof Enemy || after || foe instanceof Animal && bare)) {
			return false;
		}
		if (holder.isSpectator() || Downed.isDowned(holder) || Downed.isDowned(foe) || Carry.isCarried(holder) || Carry.isCarrying(holder)
			|| Carry.canBeCarriedBy(holder, foe) || holder.getMainHandItem().is(Items.NAME_TAG) || holder.getMainHandItem().is(Items.LEAD)) {
			return false;
		}
		long now = holder.level().getGameTime();
		return now >= LOCKED.getOrDefault(holder.getUUID(), 0L) && inRange(holder, foe) && !com.jaymospowers.mortal.gravitas.NeckGrab.held(foe);
	}

	/** Anyone can grapple a person's bulk or less; each further man's bulk wants one more brawn. Grab and Carry asks it of those without the blood. */
	public static boolean strongEnough(ServerPlayer holder, LivingEntity foe) {
		return !(foe instanceof Mob mob) || Wrestle.need(mob) - Wrestle.BASE_BRAWN <= Wrestle.brawn(holder)
			|| com.jaymospowers.power.zfighter.ZFighterGrab.grappleStrong(holder, foe);
	}

	/** Whether {@code holder} may start a grab at all just now (nothing in the way of their hands). */
	private static boolean free(ServerPlayer holder) {
		return holder.isAlive() && !holder.isSpectator() && !Downed.isDowned(holder) && !Carry.isCarried(holder) && !Carry.isCarrying(holder)
			&& !HOLDS.containsKey(holder.getUUID()) && !held(holder) && !holder.isPassenger() && !holder.hasAttached(com.jaymospowers.mortal.gravitas.NeckGrab.HELD)
			&& !WHIFFS.containsKey(holder.getUUID()) && !STUMBLES.containsKey(holder.getUUID())
			&& holder.level().getGameTime() >= LOCKED.getOrDefault(holder.getUUID(), 0L);
	}

	/** F + attack went down ({@link GrabPick}): a tap if it's let go soon, else the hands draw back ({@link #tickHands}). */
	static void keyDown(ServerPlayer holder) {
		if (free(holder)) {
			PRESSED.put(holder.getUUID(), holder.level().getGameTime());
		}
	}

	/** F + attack came up: the quick grab for a tap, the drawn-back one let go; {@code grab} false: given up. */
	static void keyUp(ServerPlayer holder, boolean grab) {
		UUID id = holder.getUUID();
		if (PRESSED.remove(id) != null) {
			if (grab && free(holder) && com.jaymospowers.core.TailHold.hanging(holder) == null && !Carry.grabFish(holder) && !Carry.grabByTail(holder)) {
				seize(holder);
			}
			return;
		}
		if (READYING.remove(id) == null) {
			return;
		}
		holder.removeAttached(GRAB);
		if (grab && free(holder)) {
			QUICK.remove(id);
			release(holder, false);
		}
	}

	/**
	 * The tap's grab: it starts at once and its sweep lands in {@link #QUICK_CHARGE_TICKS}. A miss stumbles you
	 * {@link #QUICK_STUMBLE_TICKS}, longer than the held grab's. False if a grab can't start now.
	 */
	public static boolean seize(ServerPlayer holder) {
		UUID id = holder.getUUID();
		if (READYING.containsKey(id) || !free(holder)) {
			return false;
		}
		QUICK.put(id, holder.level().getGameTime() + QUICK_CHARGE_TICKS + 2);
		release(holder, true);
		return true;
	}

	/** The hands go: at the nearest grabbable foe in front (or a child, snatched), else through air. */
	private static void release(ServerPlayer holder, boolean quick) {
		UUID id = holder.getUUID();
		long now = holder.level().getGameTime();
		LivingEntity best = target(holder);
		LivingEntity child = child(holder);
		if (child != null && (best == null || holder.distanceToSqr(child) <= holder.distanceToSqr(best)) && Carry.snatch(holder, child)) {
			// (Andy 2026-12-16) a child is slung over the shoulder and carried off, as raiders do, never grappled
			QUICK.remove(id);
			sweep(holder);
			return;
		}
		if (best != null && !strongEnough(holder, best)) {
			Long noted = NOTED.get(id);
			if (noted == null || now < noted || now - noted >= 40) {
				NOTED.put(id, now);
				holder.sendOverlayMessage(Component.translatable("message.jaymospowers.takedown.too_strong", best.getDisplayName())
					.withStyle(ChatFormatting.GRAY));
			}
			best = null;
		}
		if (best != null) {
			charge(holder, best, quick);
		} else {
			// nothing to take: the hands sweep through all the same, and close on air (a Seize's sooner, its sweep started late)
			long since = quick ? now - (CHARGE_TICKS - QUICK_CHARGE_TICKS) : now;
			WHIFFS.put(id, since);
			holder.setAttached(GRAB, new Grab(-1, CHARGE, since, true, WIND_NONE, 0L));
			sweep(holder);
		}
	}

	/** The nearest grabbable foe in front of {@code holder}, or null. */
	private static @Nullable LivingEntity target(ServerPlayer holder) {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity foe : inFront(holder, RAGDOLL_RANGE * holder.getScale(), FRONT_ANGLE)) {
			if (!canSeize(holder, foe)) {
				continue;
			}
			double d = holder.distanceToSqr(foe);
			if (d < bestDist) {
				bestDist = d;
				best = foe;
			}
		}
		return best;
	}

	/** Whoever stands in front of {@code user} within {@code reach} and {@code angle} degrees each side, in sight; never an ally, a pet of theirs or what they ride. */
	private static java.util.List<LivingEntity> inFront(LivingEntity user, double reach, double angle) {
		Vec3 eye = user.getEyePosition(), waist = user.position().add(0.0, user.getBbHeight() * 0.5, 0.0);
		Vec3 look = Vec3.directionFromRotation(0.0F, user.getYRot());
		return user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(reach), e -> {
			if (e == user || !e.isAlive() || e.isSpectator() || user.isAlliedTo(e) || e.getRootVehicle() == user.getRootVehicle()
				|| e instanceof TamableAnimal pet && user instanceof Player player && pet.isOwnedBy(player)) {
				return false;
			}
			Vec3 to = e.getBoundingBox().getCenter().subtract(user.position()), flat = new Vec3(to.x, 0.0, to.z);
			return Math.sqrt(e.getBoundingBox().distanceToSqr(groundTarget(e) ? waist : eye)) <= reach && flat.lengthSqr() >= 1.0E-4
				&& flat.normalize().dot(look) >= Math.cos(Math.toRadians(angle)) && user.hasLineOfSight(e);
		});
	}

	/** The nearest child villager in reach in front of {@code holder}, for {@link Carry#snatch}; null if none. */
	private static @Nullable LivingEntity child(ServerPlayer holder) {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity foe : inFront(holder, RAGDOLL_RANGE * holder.getScale(), FRONT_ANGLE)) {
			if (!foe.isBaby() || !Carry.isVillager(foe) || !foe.isAlive() || Carry.isCarried(foe) || !inRange(holder, foe) || !holder.hasLineOfSight(foe)) {
				continue;
			}
			double d = holder.distanceToSqr(foe);
			if (d < bestDist) {
				bestDist = d;
				best = foe;
			}
		}
		return best;
	}

	/** The sweep starts: the cloth's rush and a small step into it. */
	private static void sweep(ServerPlayer holder) {
		ServerLevel level = holder.level();
		level.playSound(null, holder.getX(), holder.getEyeY(), holder.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		level.playSound(null, holder.getX(), holder.getEyeY(), holder.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.35F, 1.5F);
		step(holder, SWEEP_STEP);
	}

	private static void step(ServerPlayer holder, double speed) {
		if (!holder.onGround() || holder.isPassenger()) {
			return;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, holder.getYRot());
		holder.setDeltaMovement(look.x * speed, holder.getDeltaMovement().y, look.z * speed);
		holder.syncVelocity = true;
	}

	/** The hands close on air: an empty clap, a stumble forward, and no grab again for {@link #MISS_LOCK}. */
	private static void miss(ServerPlayer holder, boolean both) {
		long now = holder.level().getGameTime();
		UUID id = holder.getUUID();
		Long quick = QUICK.remove(id);
		LOCKED.put(id, now + MISS_LOCK);
		STUMBLES.put(id, now + (quick != null && now <= quick ? QUICK_STUMBLE_TICKS : STUMBLE_TICKS));
		holder.setAttached(GRAB, new Grab(-1, MISS, now, both, WIND_NONE, 0L));
		Vec3 at = hands(holder, both, 0.0F)[0];
		holder.level().playSound(null, at.x, at.y, at.z, CLAP, SoundSource.PLAYERS, 0.7F, 1.15F);
		step(holder, STUMBLE_STEP);
	}

	private static boolean groundTarget(LivingEntity foe) {
		return KitchenCompat.isLimp(foe) || KitchenCompat.isRising(foe) || Tripped.tripped(foe);
	}

	private static boolean inRange(ServerPlayer holder, LivingEntity foe) {
		if (groundTarget(foe)) {
			double r = RAGDOLL_RANGE * holder.getScale();
			Vec3 waist = holder.position().add(0.0, holder.getBbHeight() * 0.5, 0.0);
			return foe.getBoundingBox().distanceToSqr(waist) <= r * r;
		}
		return foe.getBoundingBox().distanceToSqr(holder.getEyePosition()) <= RANGE * RANGE * holder.getScale() * holder.getScale();
	}

	/** Both hands for a person's size or bigger, one for anything smaller. */
	static boolean bothHands(LivingEntity foe) {
		AABB box = foe.getBoundingBox();
		return box.getYsize() >= BOTH_HANDS_HEIGHT || Math.max(box.getXsize(), box.getZsize()) >= BOTH_HANDS_WIDTH;
	}

	/**
	 * The grab starts: committed from here, landing in {@link #CHARGE_TICKS} (much faster on a ragdolled or rising foe,
	 * or tapped: {@code quick}).
	 */
	private static void charge(ServerPlayer holder, LivingEntity foe, boolean quick) {
		ServerLevel level = holder.level();
		int skip = groundTarget(foe) ? CHARGE_TICKS - RAGDOLL_CHARGE_TICKS : 0;
		if (quick) {
			skip = Math.max(skip, CHARGE_TICKS - QUICK_CHARGE_TICKS);
		}
		long start = level.getGameTime() - skip;
		State state = new State(foe.getUUID(), start, bothHands(foe));
		HOLDS.put(holder.getUUID(), state);
		sync(holder, foe, state);
		sweep(holder);
	}

	private static void sync(ServerPlayer holder, LivingEntity foe, State state) {
		holder.setAttached(GRAB, new Grab(foe.getId(), state.phase, state.since, state.both, state.wind, state.windSince));
	}

	/** Whether the foe is where the grab lands: in range, in front, in sight. */
	private static boolean landing(ServerPlayer holder, LivingEntity foe) {
		if (!inRange(holder, foe) || !holder.hasLineOfSight(foe)) {
			return false;
		}
		Vec3 to = foe.position().subtract(holder.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		if (flat.lengthSqr() < 0.04) {
			return true;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, holder.getYRot());
		return look.dot(flat.normalize()) >= Math.cos(FRONT_ANGLE * Mth.DEG_TO_RAD);
	}

	private static void tick(MinecraftServer server) {
		tickHands(server);
		if (HOLDS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, State>> it = HOLDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, State> entry = it.next();
			ServerPlayer holder = server.getPlayerList().getPlayer(entry.getKey());
			State state = entry.getValue();
			LivingEntity foe = holder != null && holder.level().getEntity(state.foe) instanceof LivingEntity living ? living : null;
			long now = holder == null ? 0L : holder.level().getGameTime();
			boolean fine = holder != null && foe != null && holder.isAlive() && foe.isAlive() && foe.level() == holder.level() && !holder.isSpectator()
				&& !Downed.isDowned(holder) && !Downed.isDowned(foe) && !Carry.isCarried(holder) && !Carry.isCarrying(holder);
			if (!fine) {
				if (state.phase != CHARGE) {
					GrabLog.LOG.info("[grab] powers: hold ends, {}", notFine(holder, foe));
				}
				it.remove();
				if (foe == null && state.phase != CHARGE) {
					// the holder logged out or went to another dimension: find the body anyway, or a limp one stays pinned
					foe = heldAnywhere(server, state.foe);
				}
				end(entry.getKey(), state, holder, foe, LOCKED_TICKS);
				continue;
			}
			if (state.phase == CHARGE) {
				long held = now - state.since;
				if (held < CHARGE_TICKS) {
					// (Andy, 2026-12-08: "remove the progress bar for combat actions like grab": the reach shows it, no bar)
					continue;
				}
				// held(holder): grabbed themselves while their hands were drawn back, so the grab can't land (or both would hold each other)
				if (!landing(holder, foe) || HELD_FOES.contains(foe.getUUID()) || held(holder) || Carry.isCarried(foe) || foe.isPassenger()) {
					// it got away: the hands close on air
					GrabLog.LOG.info("[grab] powers: {} misses {} at {}: in reach {}, already held {}, carried {}, riding {}",
						holder.getName().getString(), GrabLog.who(foe), GrabLog.at(foe.position()), landing(holder, foe),
						HELD_FOES.contains(foe.getUUID()), Carry.isCarried(foe), foe.isPassenger());
					it.remove();
					end(entry.getKey(), state, holder, null, MISS_LOCK);
					miss(holder, state.both);
					continue;
				}
				if (com.jaymospowers.power.zfighter.ZFighterGrab.grappleFury(holder, foe)) {
					// a Z Fighter at full fury: the grapple is his pounding instead
					it.remove();
					end(entry.getKey(), state, holder, null, LOCKED_TICKS);
					continue;
				}
				take(holder, foe, state, now);
				continue;
			}
			if (foe instanceof ServerPlayer held && state.phase == HOLD) {
				// a held player: no time limit, only their struggle (fading while they don't heave)
				if (state.struggle > 0 && now - state.lastStruggle > STRUGGLE_FADE && (now - state.lastStruggle) % STRUGGLE_FADE == 0) {
					state.struggle--;
				}
				// (Andy, 2026-12-08: "no more progress bars": the struggle shows in the flailing body, no bar)
			} else if (state.phase == HOLD && now - state.since >= HOLD_TICKS) {
				// it wriggles free
				GrabLog.LOG.info("[grab] powers: {} wriggles free after {} ticks at {}", GrabLog.who(foe), now - state.since,
					GrabLog.at(foe.position()));
				it.remove();
				end(entry.getKey(), state, holder, foe, LOCKED_TICKS);
				continue;
			}
			if (state.phase == SLAM) {
				long up = now - state.since;
				hang(holder, foe, state, Mth.clamp(up / (float) SLAM_LIFT_TICKS, 0.0F, 1.0F));
				if (up >= SLAM_LIFT_TICKS) {
					it.remove();
					slamDown(holder, foe, state);
				}
				continue;
			}
			if (!hang(holder, foe, state, 0.0F)) {
				// dragged out of the hands
				GrabLog.LOG.info("[grab] powers: {} out of the hands at {}, {} blocks from the holder, held {}", GrabLog.who(foe),
					GrabLog.at(foe.position()), GrabLog.blocks(holder.distanceTo(foe)), state.limp ? "limp" : "upright");
				it.remove();
				end(entry.getKey(), state, holder, foe, LOCKED_TICKS);
				continue;
			}
			// (Andy, 2026-12-08: no bars for the hold's wind-ups or how long it has left: the bodies show it)
		}
	}

	/** Whoever holds {@code player} in a grapple (the grab landed), else null. Either side (the grab is synced to everyone). */
	public static @Nullable Player holderOf(Player player) {
		for (Player other : player.level().players()) {
			Grab grab = other.getAttached(GRAB);
			if (grab != null && (grab.phase() == HOLD || grab.phase() == SLAM) && grab.target() == player.getId()) {
				return other;
			}
		}
		return null;
	}

	/**
	 * On a held player's own client, for Kitchen's limp body (KitchenCompat.registerRagdollHolds): where the holder's hands
	 * are, {@code {right xyz, left xyz, both}}, so the body hangs from them; null when no one holds them.
	 */
	public static double @Nullable [] gripOn(Player player) {
		Player holder = holderOf(player);
		Grab grab = holder == null ? null : holder.getAttached(GRAB);
		if (grab == null) {
			return null;
		}
		float lift = grab.phase() == SLAM ? Mth.clamp((player.level().getGameTime() - grab.since()) / (float) SLAM_LIFT_TICKS, 0.0F, 1.0F) : 0.0F;
		Vec3[] hands = hands(holder, grab.both(), lift);
		return new double[] {hands[0].x, hands[0].y, hands[0].z, hands[1].x, hands[1].y, hands[1].z, grab.both() ? 1.0 : 0.0};
	}

	/** A held player heaved against the hold (Sneak): enough and they break out, shoved free. */
	private static void struggle(ServerPlayer held) {
		Player found = holderOf(held);
		if (!(found instanceof ServerPlayer holder)) {
			return;
		}
		State state = HOLDS.get(holder.getUUID());
		if (state == null || state.phase != HOLD || !state.foe.equals(held.getUUID())) {
			return;
		}
		ServerLevel level = held.level();
		long now = level.getGameTime();
		if (now - state.lastStruggle < STRUGGLE_GAP) {
			return;
		}
		state.lastStruggle = now;
		state.struggle++;
		level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F,
			0.8F + 0.4F * state.struggle / STRUGGLE_PRESSES);
		com.jaymospowers.core.Shakes.send(held, 0.15F);
		if (state.struggle < STRUGGLE_PRESSES) {
			return;
		}
		// broken out: shoved off the holder, both of you staggered apart
		HOLDS.remove(holder.getUUID());
		Vec3 away = held.position().subtract(holder.position()).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? holder.getLookAngle().horizontal() : away.normalize();
		// (not release: no fling into the ragdoll, they come up on their feet)
		HELD_FOES.remove(held.getUUID());
		held.setDeltaMovement(away.x * BREAK_SHOVE, BREAK_LIFT, away.z * BREAK_SHOVE);
		held.syncVelocity = true;
		held.needsSync = true;
		level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.1F);
		end(holder.getUUID(), state, holder, held, LOCKED_TICKS);
	}

	/** The hands drawn back, sweeping at nothing, or stumbling after a miss. */
	private static void tickHands(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Long>> it = PRESSED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> entry = it.next();
			ServerPlayer holder = server.getPlayerList().getPlayer(entry.getKey());
			if (holder == null || !free(holder)) {
				it.remove();
				continue;
			}
			long now = holder.level().getGameTime();
			if (now - entry.getValue() >= HOLD_TO_GRAB) {
				it.remove();
				READYING.put(entry.getKey(), now);
				holder.setAttached(GRAB, new Grab(-1, READY, now, true, WIND_NONE, 0L));
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = READYING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> entry = it.next();
			ServerPlayer holder = server.getPlayerList().getPlayer(entry.getKey());
			if (holder == null || !holder.isAlive() || holder.isSpectator() || Downed.isDowned(holder) || Carry.isCarried(holder)
				|| Carry.isCarrying(holder)) {
				it.remove();
				if (holder != null) {
					holder.removeAttached(GRAB);
				}
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = WHIFFS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> entry = it.next();
			ServerPlayer holder = server.getPlayerList().getPlayer(entry.getKey());
			if (holder == null) {
				it.remove();
				continue;
			}
			if (!holder.isAlive() || Downed.isDowned(holder)) {
				it.remove();
				holder.removeAttached(GRAB);
				continue;
			}
			if (holder.level().getGameTime() - entry.getValue() >= CHARGE_TICKS) {
				it.remove();
				miss(holder, true);
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = STUMBLES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> entry = it.next();
			ServerPlayer holder = server.getPlayerList().getPlayer(entry.getKey());
			if (holder == null || holder.level().getGameTime() >= entry.getValue() || !holder.isAlive()) {
				it.remove();
				if (holder != null) {
					Grab grab = holder.getAttached(GRAB);
					if (grab != null && grab.phase() == MISS) {
						holder.removeAttached(GRAB);
					}
				}
			}
		}
	}

	/** Why a hold can't go on this tick (for the log): who is gone, dead, downed or elsewhere. */
	private static String notFine(@Nullable ServerPlayer holder, @Nullable LivingEntity foe) {
		if (holder == null) {
			return "the holder left";
		}
		if (foe == null) {
			return "the held mob isn't in the holder's level any more (removed or unloaded)";
		}
		return GrabLog.who(foe) + " at " + GrabLog.at(foe.position()) + ": holder alive " + holder.isAlive() + ", held alive "
			+ foe.isAlive() + ", same level " + (foe.level() == holder.level()) + ", spectator " + holder.isSpectator()
			+ ", holder downed " + Downed.isDowned(holder) + ", held downed " + Downed.isDowned(foe) + ", holder carried "
			+ Carry.isCarried(holder) + ", holder carrying " + Carry.isCarrying(holder);
	}

	/** The grab lands: it's in your hands, limp if it can be. */
	private static void take(ServerPlayer holder, LivingEntity foe, State state, long now) {
		GrabLog.LOG.info("[grab] powers: {} grabs {}: holder at {}, held at {}, {} blocks apart, both hands {}, limp already {}",
			holder.getName().getString(), GrabLog.who(foe), GrabLog.at(holder.position()), GrabLog.at(foe.position()),
			GrabLog.blocks(holder.distanceTo(foe)), state.both, KitchenCompat.limp(foe));
		Vec3 was = foe.position();
		state.phase = HOLD;
		state.since = now;
		HELD_FOES.add(foe.getUUID());
		com.jaymospowers.core.Lessons.did(holder, "close.grab");
		if (FriendThrow.willing(holder, foe)) {
			FriendThrow.taken(foe);
		}
		if (state.both && foe instanceof ServerPlayer wearer) com.jaymospowers.power.nanite.server.SuitSkin.grab(wearer);
		// turned to face you before it goes limp, so its shoulders come to the right hands
		Vec3 face = holder.position().subtract(foe.position());
		float yaw = (float) (Mth.atan2(face.z, face.x) * Mth.RAD_TO_DEG) - 90.0F;
		foe.setYRot(yaw);
		foe.setYBodyRot(yaw);
		foe.setYHeadRot(yaw);
		calm(foe);
		boolean kept = hang(holder, foe, state, 0.0F);
		GrabLog.LOG.info("[grab] powers: {} is held {} after the grab, now at {} ({} blocks from where it was), in the hands {}",
			GrabLog.who(foe), state.limp ? "limp" : "upright", GrabLog.at(foe.position()), GrabLog.blocks(was.distanceTo(foe.position())),
			kept);
		sync(holder, foe, state);
		// (Andy, 2026-12-08) the grip's thud and a grunt; no swing of the hand: both arms are on it
		holder.level().playSound(null, foe.getX(), foe.getY(0.6), foe.getZ(), THUD, SoundSource.PLAYERS, 0.9F, 0.9F);
		holder.level().playSound(null, holder.getX(), holder.getEyeY(), holder.getZ(), GRUNT, SoundSource.PLAYERS, 0.7F,
			0.9F + holder.getRandom().nextFloat() * 0.2F);
	}

	/** Its mind off the fight. */
	private static void calm(LivingEntity foe) {
		DarktideStatus.stun(foe, 4);
		if (foe instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
	}

	/** Where {@code holder}'s hands are: right, then left (one hand: the main hand's, in both). {@code lift}: a slam's heave, 0-1. */
	static Vec3[] hands(Player holder, boolean both, float lift) {
		float scale = holder.getScale();
		float yaw = holder.getYRot() * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		double pitch = Mth.clamp(holder.getXRot(), -60.0F, 60.0F) / 60.0;
		double up = holder.getBbHeight() * HAND_HEIGHT - pitch * HAND_PITCH * scale;
		// heaved up over the head for a slam
		up = Mth.lerp(lift * lift, up, holder.getBbHeight() + SLAM_HIGH * scale);
		Vec3 middle = holder.position().add(ahead.scale(HAND_AHEAD * scale * (1.0 - 0.3 * lift))).add(0.0, up, 0.0);
		if (both) {
			return new Vec3[] {middle.add(right.scale(HAND_APART * scale)), middle.subtract(right.scale(HAND_APART * scale))};
		}
		double side = holder.getMainArm() == HumanoidArm.LEFT ? -ONE_HAND_SIDE : ONE_HAND_SIDE;
		Vec3 hand = middle.add(right.scale(side * scale));
		return new Vec3[] {hand, hand};
	}

	/** Holds {@code foe} in the hands this tick: limp from them, or upright in front. False if it has slipped out. */
	private static boolean hang(ServerPlayer holder, LivingEntity foe, State state, float lift) {
		Vec3[] hands = hands(holder, state.both, lift);
		if (foe instanceof Mob mob) {
			boolean limp = KitchenCompat.gripLimp(mob, state.both, hands[0], hands[1]);
			if (limp) {
				state.limp = true;
				DarktideStatus.stun(foe, 4);
				mob.getNavigation().stop();
				mob.setTarget(null);
				Vec3 mid = hands[0].add(hands[1]).scale(0.5);
				// give a freshly grabbed ragdoll a few ticks to lift off the ground into the hands before slip checks
				boolean kept = holder.level().getGameTime() - state.since < 5 || foe.getBoundingBox().distanceToSqr(mid) <= SLIP * SLIP;
				if (!kept) {
					GrabLog.LOG.info("[grab] powers: limp {} slips out of the hands: it's at {}, {} blocks from the hands at {}",
						GrabLog.who(foe), GrabLog.at(foe.position()), GrabLog.blocks(Math.sqrt(foe.getBoundingBox().distanceToSqr(mid))),
						GrabLog.at(mid));
				}
				return kept;
			}
			if (state.limp) {
				// stopped being limp under the hands (into water, downed): the hold ends
				GrabLog.LOG.info("[grab] powers: {} stopped being limp in the hands at {}", GrabLog.who(foe), GrabLog.at(foe.position()));
				return false;
			}
		}
		// the old upright hold
		Vec3 look = holder.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, holder.getYRot()) : flat.normalize();
		Vec3 at = holder.position().add(flat.scale(DISTANCE * holder.getScale())).add(0.0, lift * SLAM_HIGH, 0.0);
		Vec3 face = holder.position().subtract(at);
		float yaw = (float) (Mth.atan2(face.z, face.x) * Mth.RAD_TO_DEG) - 90.0F;
		if (foe instanceof ServerPlayer && KitchenCompat.limp(foe)) {
			// limp in Kitchen's ragdoll: their own client hangs the body from the hands (gripOn)
			foe.resetFallDistance();
			return holder.distanceTo(foe) < DISTANCE + SLIP;
		}
		if (foe instanceof ServerPlayer) {
			// a player's motion is their own client's: steered there, not put there
			Vec3 v = at.subtract(foe.position()).scale(PLAYER_STEER);
			double speed = v.length();
			foe.setDeltaMovement(speed > PLAYER_STEER_MAX ? v.scale(PLAYER_STEER_MAX / speed) : v);
			foe.syncVelocity = true;
			foe.needsSync = true;
			foe.resetFallDistance();
			return holder.distanceTo(foe) < DISTANCE + SLIP;
		}
		if (holder.level().noCollision(foe, foe.getBoundingBox().move(at.subtract(foe.position())))) {
			double jump = foe.position().distanceTo(at);
			if (jump > GrabLog.JUMP) {
				GrabLog.LOG.info("[grab] powers: upright {} put {} blocks in a tick, {} to {} in front of the holder", GrabLog.who(foe),
					GrabLog.blocks(jump), GrabLog.at(foe.position()), GrabLog.at(at));
			}
			foe.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		} else {
			foe.setYRot(yaw);
		}
		foe.setYHeadRot(yaw);
		foe.setYBodyRot(yaw);
		foe.needsSync = true;
		foe.resetFallDistance();
		calm(foe);
		foe.setDeltaMovement(0.0, Math.min(0.0, foe.getDeltaMovement().y), 0.0);
		foe.syncVelocity = true;
		return holder.distanceTo(foe) < DISTANCE + SLIP;
	}

	/** Attack or use went down or came up while holding. */
	static void pressed(ServerPlayer holder, int button, boolean down) {
		State state = HOLDS.get(holder.getUUID());
		if (state == null || state.phase != HOLD || button < 0 || button > 1) {
			return;
		}
		LivingEntity foe = holder.level().getEntity(state.foe) instanceof LivingEntity living ? living : null;
		if (foe == null) {
			return;
		}
		long now = holder.level().getGameTime();
		int wind = button == 0 ? WIND_ATTACK : WIND_THROW;
		// (Andy, 2026-12-07) use, not sneaking, on someone with a Reactor Implant in: torn out of their chest, Might 50 and up
		if (down && button == 1 && !holder.isShiftKeyDown() && state.wind == WIND_NONE && com.jaymospowers.rig.RigImplant.rip(holder, foe)) {
			HOLDS.remove(holder.getUUID());
			Vec3 ahead = Vec3.directionFromRotation(0.0F, holder.getYRot());
			release(holder, foe, state, ahead.x * PUNCH_SPEED_MIN, PUNCH_LIFT, ahead.z * PUNCH_SPEED_MIN);
			end(holder.getUUID(), state, holder, foe, LOCKED_TICKS);
			return;
		}
		if (down) {
			// a throw is sneak + use held, as every throw from your hands (carrying, a corpse in your arms)
			if (state.wind == WIND_NONE && (wind == WIND_ATTACK || holder.isShiftKeyDown())) {
				state.wind = wind;
				state.windSince = now;
				sync(holder, foe, state);
			}
			return;
		}
		if (state.wind != wind) {
			return;
		}
		long held = now - state.windSince;
		state.wind = WIND_NONE;
		float power = Mth.clamp((held - TAP_TICKS) / (float) (WIND_TICKS - TAP_TICKS), 0.0F, 1.0F);
		if (wind == WIND_THROW) {
			HOLDS.remove(holder.getUUID());
			throwIt(holder, foe, state, Mth.clamp(held / (float) WIND_TICKS, 0.0F, 1.0F));
			return;
		}
		if (held <= TAP_TICKS) {
			jab(holder, foe, state, now);
			sync(holder, foe, state);
			return;
		}
		if (holder.getXRot() >= SLAM_PITCH) {
			state.phase = SLAM;
			state.since = now;
			state.slamPower = power;
			sync(holder, foe, state);
			holder.level().playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 0.6F);
			return;
		}
		HOLDS.remove(holder.getUUID());
		// (Hellish Quart picks) a weapon in hand finishes the hold its own way
		if (weaponFinish(holder, foe, state, power)) {
			return;
		}
		punch(holder, foe, state, power);
	}

	/**
	 * (Hellish Quart picks, Andy, 2026-12-12) the charged blow from the hold, with a weapon in hand, is the weapon's own:
	 * a rapier or a dagger runs the foe through ({@link #RUN_THROUGH_MIN} to {@link #RUN_THROUGH_MAX} times its edge), an
	 * axe hooks the neck and drags it down at your feet, stunned as a slam leaves it, and a sword strikes with the pommel,
	 * rocking it back dazed ({@link #POMMEL_DAZE}). False for anything else, which punches.
	 */
	private static boolean weaponFinish(ServerPlayer holder, LivingEntity foe, State state, float power) {
		Style kind = Style.of(holder.getMainHandItem());
		if (kind == null) {
			return false;
		}
		ServerLevel level = holder.level();
		Vec3 ahead = Vec3.directionFromRotation(0.0F, holder.getYRot());
		switch (kind) {
			case RAPIER, DAGGER -> {
				// run through: the whole edge and more, and the foe slides off the blade where it stands
				blow(holder, BLOW_PUNCH);
				holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				release(holder, foe, state, ahead.x * 0.05, 0.0, ahead.z * 0.05);
				float edge = (float) Math.max(1.0, holder.getAttributeValue(Attributes.ATTACK_DAMAGE));
				foe.hurtServer(level, holder.damageSources().playerAttack(holder), edge * Mth.lerp(power, RUN_THROUGH_MIN, RUN_THROUGH_MAX));
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.1F, 0.7F);
			}
			case AXE -> {
				// the beard hooked round the neck: dragged in and down at your feet, and left stunned there
				blow(holder, BLOW_SLAM);
				holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				release(holder, foe, state, -ahead.x * HOOK_PULL, -SLAM_DOWN * 0.6, -ahead.z * HOOK_PULL);
				foe.hurtServer(level, holder.damageSources().playerAttack(holder), fist(holder, Mth.lerp(power, SLAM_MIN, SLAM_MAX)));
				if (foe instanceof Mob mob) {
					Wrestle.stun(mob, Wrestle.STUN_TICKS);
				}
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.1F, 0.6F);
			}
			case SWORD, GREATSWORD -> {
				// the pommel in the face: rocked back and dazed
				blow(holder, BLOW_PUNCH);
				holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				double speed = Mth.lerp(power, PUNCH_SPEED_MIN, PUNCH_SPEED_MAX) * 0.6;
				release(holder, foe, state, ahead.x * speed, PUNCH_LIFT * 0.5, ahead.z * speed);
				foe.hurtServer(level, holder.damageSources().playerAttack(holder), fist(holder, Mth.lerp(power, PUNCH_MIN, PUNCH_MAX)));
				Counters.daze(foe, POMMEL_DAZE);
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
			}
			default -> {
				return false;
			}
		}
		end(holder.getUUID(), state, holder, foe, LOCKED_TICKS);
		return true;
	}

	/** How hard {@code holder} hits bare-handed, with what's in hand counting for {@link #WEAPON_SHARE} of its edge. */
	private static float fist(ServerPlayer holder, float base) {
		double attack = holder.getAttributeValue(Attributes.ATTACK_DAMAGE);
		return base + (float) Math.max(0.0, attack - 1.0) * WEAPON_SHARE;
	}

	private static void jab(ServerPlayer holder, LivingEntity foe, State state, long now) {
		if (now < state.jabReady) {
			return;
		}
		state.jabReady = now + JAB_GAP;
		ServerLevel level = holder.level();
		blow(holder, BLOW_JAB);
		holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		foe.hurtServer(level, holder.damageSources().playerAttack(holder), fist(holder, JAB_DAMAGE));
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.9F, 1.1F);
	}

	private static void punch(ServerPlayer holder, LivingEntity foe, State state, float power) {
		ServerLevel level = holder.level();
		blow(holder, BLOW_PUNCH);
		holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, holder.getYRot());
		double speed = Mth.lerp(power, PUNCH_SPEED_MIN, PUNCH_SPEED_MAX);
		release(holder, foe, state, ahead.x * speed, PUNCH_LIFT, ahead.z * speed);
		foe.hurtServer(level, holder.damageSources().playerAttack(holder), fist(holder, Mth.lerp(power, PUNCH_MIN, PUNCH_MAX)));
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.8F - 0.2F * power);
		end(holder.getUUID(), state, holder, foe, LOCKED_TICKS);
	}

	/** The slam comes down: driven into the ground, hurt, and left stunned where it lies. */
	private static void slamDown(ServerPlayer holder, LivingEntity foe, State state) {
		ServerLevel level = holder.level();
		blow(holder, BLOW_SLAM);
		holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, holder.getYRot());
		release(holder, foe, state, ahead.x * 0.15, -SLAM_DOWN, ahead.z * 0.15);
		foe.hurtServer(level, holder.damageSources().playerAttack(holder), fist(holder, Mth.lerp(state.slamPower, SLAM_MIN, SLAM_MAX)));
		if (foe instanceof Mob mob) {
			Wrestle.stun(mob, Wrestle.STUN_TICKS);
		}
		BlockState ground = level.getBlockState(foe.blockPosition().below());
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), foe.getX(), foe.getY() + 0.1, foe.getZ(), 24, 0.4, 0.05, 0.4, 0.15);
		}
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.5F);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.GENERIC_BIG_FALL, SoundSource.HOSTILE, 1.0F, 0.8F);
		end(holder.getUUID(), state, holder, foe, LOCKED_TICKS);
	}

	/** Thrown along the look: harder for a longer wind-up ({@code power}) and for brawn to spare over its bulk. */
	private static void throwIt(ServerPlayer holder, LivingEntity foe, State state, float power) {
		ServerLevel level = holder.level();
		holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		int spare = foe instanceof Mob mob ? Wrestle.brawn(holder) - (Wrestle.need(mob) - Wrestle.BASE_BRAWN) : 0;
		double strength = Mth.clamp(1.0 + spare * THROW_BRAWN - THROW_BRAWN, THROW_BRAWN_MIN, THROW_BRAWN_MAX);
		// a small thing flies further than a big one
		double bulk = Mth.clamp(BlastGore.MAN_BULK / Math.max(0.1, BlastGore.bulk(foe)), 0.6, 1.5);
		// a Z Fighter's fists throw harder (ZFighterGrab)
		double fists = com.jaymospowers.power.zfighter.ZFighterGrab.grappleThrowScale(holder);
		boolean taught = com.jaymospowers.power.zfighter.solmere.SolmereCameDown.taught(holder);
		if (taught) {
			// (and so does anyone Dob taught)
			fists *= com.jaymospowers.power.zfighter.solmere.SolmereCameDown.THROW;
		}
		double speed = Math.min(THROW_CAP * fists, Mth.lerp(power, THROW_MIN, THROW_MAX) * strength * bulk * fists);
		boolean friend = FriendThrow.isWilling(foe);
		if (friend) {
			// a willing friend flies further, to land on a foe (FriendThrow)
			speed = FriendThrow.speed(speed);
		}
		Vec3 look = holder.getLookAngle();
		release(holder, foe, state, look.x * speed, Math.max(look.y * speed, 0.0) + THROW_LIFT, look.z * speed);
		if (friend) {
			FriendThrow.thrown(holder, foe);
		} else {
			com.jaymospowers.power.zfighter.ZFighterGrab.grappleThrow(holder, foe, power);
		}
		if (taught && !friend) {
			com.jaymospowers.power.zfighter.ZFighterImpact.thrown(foe, holder);
		}
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F + 0.3F * (1.0F - power));
		end(holder.getUUID(), state, holder, foe, LOCKED_TICKS);
	}

	/** Out of the hands at this speed (blocks a tick): limp, its body thrown; else the mob itself. */
	private static void release(ServerPlayer holder, LivingEntity foe, State state, double vx, double vy, double vz) {
		HELD_FOES.remove(foe.getUUID());
		if (state.limp && foe instanceof Mob mob) {
			KitchenCompat.letGoLimp(mob);
			if (KitchenCompat.throwLimp(mob, vx, vy, vz)) {
				return;
			}
		}
		if (foe instanceof ServerPlayer player && KitchenCompat.limp(player)) {
			// limp from the hands: their client flings the body (and they lie a moment where it lands)
			KitchenCompat.knockLimp(player, vx, vy, vz);
		}
		foe.setDeltaMovement(vx, vy, vz);
		foe.needsSync = true;
		foe.syncVelocity = true;
	}

	/** The held body wherever it is now, or null if no loaded level has it. */
	@Nullable
	private static LivingEntity heldAnywhere(MinecraftServer server, UUID id) {
		for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof LivingEntity living) {
				return living;
			}
		}
		return null;
	}

	/** The grapple is over (or missed): hands free, the window before the next. */
	private static void end(UUID holderId, State state, @Nullable ServerPlayer holder, @Nullable LivingEntity foe, int lock) {
		if (state.phase != CHARGE && foe != null) {
			GrabLog.LOG.info("[grab] powers: {} let go at {}, alive {}, held {}", GrabLog.who(foe), GrabLog.at(foe.position()),
				foe.isAlive(), state.limp ? "limp" : "upright");
		}
		HELD_FOES.remove(state.foe);
		FriendThrow.dropped(state.foe);
		if (holder != null) {
			LOCKED.put(holderId, holder.level().getGameTime() + lock);
			holder.removeAttached(GRAB);
		}
		if (foe instanceof Mob mob && state.limp) {
			KitchenCompat.letGoLimp(mob);
		} else if (foe != null && foe.isAlive() && state.phase != CHARGE && !state.limp) {
			foe.setDeltaMovement(Vec3.ZERO);
			foe.syncVelocity = true;
		}
	}
}
