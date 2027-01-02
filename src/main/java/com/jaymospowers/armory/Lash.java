package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Debris;
import com.jaymospowers.core.Shakes;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.15.148) The Web Whip's mechanics on a weapon: a head on a line, swung round you, hauled overhead and slammed down
 * (see {@code WebWhip}). Andy: "Can these mechanics replace the flail? And maybe add a single leather whip?"
 * <ul>
 * <li><b>Flail</b> (Balkon's, which used to throw its ball on every hit; mixin/WeaponModFlailMixin): hold use and the
 * ball whirls round over your head on its chain, faster the longer you hold ({@link #WINDUP}), clipping whatever it
 * passes. Let go and it's hauled up over your head and brought down where you look, harder the faster it spun, with a
 * puff of dust and a jolt. Its left-click swings are plain blunt blows.</li>
 * <li><b>Leather whip</b> ({@link LeatherWhipItem}): use cracks the lash out to where you look ({@link #WHIP_REACH}).
 * A creature it cracks is stung; keep holding and the lash wraps it and holds it to you. Let go: a light one is hauled
 * over your head and slammed down in front of you, a heavy one yanked off its feet toward you and left reeling. Andy:
 * "the whip should also allow you to climb up a wall rappel style, trusting that you hooked the edge of an up to 7 block
 * wall": crack it at a wall and keep holding, and it's hooked over the top ({@link #HOOK}); (0.16.24) you hang off it,
 * jump by jump up the wall and over the top (Sneak too: down again), and letting go drops you. A crack that lands on
 * dropped items flings them back to you.</li>
 * <li>(0.16.24) <b>Swipe</b> (both): Andy: "add a far less powerful aoe swipe with both that follows your swing with the
 * physics whip/flail. dealing damage when it connects. this attack deals more with the flail, but still less favorable
 * to getting momentum with a swing." A charged left-click sends the head round in front of you ({@link #SWEEP}) and it
 * clips whatever it passes ({@link #swipe}); the whirl and the slam still hit far harder.</li>
 * </ul>
 * The server runs it all; the head's path is worked out the same on both sides from the synced {@link State} (a player
 * attachment), so the chain or lash is drawn from the hand with no lag (client/armory/LashRenderer).
 * <p>
 * (0.19.73) Andy: "the flail and whip do not swing at the proper trajectory, it should be calculated everytime instead
 * of the same canned swing from right to left, also the right click wind up sould take into account where the head is,
 * and wind up accordingly everytime, working to the OVERHEAD swing ... a shorter axis overhead, that the player lowers
 * infront of themselves as it rounds, to deal damage while the button is held, some attacks can wrap around shields, and
 * will stop momentum upon a heavy enough hit." So every swing now starts from where the head really is (the client's
 * physics chain, sent with the press as {@link Aim}) and goes the way the mouse was moving:
 * <ul>
 * <li>A swipe's arc is laid through your chest along the mouse's flick (left, right, a chop down, an uppercut), from
 * the head's side round to the other ({@link #sweepShape}); no flick: from where the head hangs across to the far side,
 * so swing after swing goes back and forth.</li>
 * <li>The whirl sets off from the head, round the way you were turning, and works up from round the held-out hand to an
 * overhead whirl ({@link #whirlPoint}): its circle tilted down in front (lower the more you look down, higher behind
 * and drawn in shorter over your head), the arm dipping as the ball comes round the front, where it hits.</li>
 * <li>Let go and the ball carries on the way it was going, up over your head and down ({@link #STRIKE}).</li>
 * <li>The whirl (once it's going), the slam, a chop and the whip's crack wrap round a raised shield or guard
 * ({@link #WRAP_DAMAGE}); anything else is stopped by it. Hitting a guard, or something too heavy for the swing
 * ({@link #heft} against {@link #momentum}), stops the head dead: a swipe ends there, a whirl drops and winds up again
 * from where it stopped.</li>
 * </ul>
 */
public final class Lash {
	public static final byte FLAIL = 0, WHIP = 1;
	/** What the head is doing: whirling, coming down, flying back; (whip) cracking out, wrapped round, hauling. */
	public static final byte WHIRL = 0, STRIKE = 1, RETURN = 2, CRACK = 3, SNAG = 4, HEAVE = 5, YANK = 6, HOOK = 7, SWEEP = 8;
	/**
	 * The chain axe ({@code ChainAxeItem}): its head buried in what it struck, until it is worked free or ripped out; and
	 * flying out to where you looked as the whirl was let go ({@code shape.x}: the ticks its flight takes).
	 */
	public static final byte EMBED = 9, THROW = 10;
	/**
	 * The chain axe's left click: an overhead chop ({@link #hew}), the head swung up over you and brought down through
	 * where you aim.
	 */
	public static final byte HEW = 11;
	/**
	 * Balkon's flail's left click ({@link #windUp}): the ball wound up behind you while it's held, the swing it's let go
	 * into, and the short jab a tap throws.
	 */
	public static final byte WIND = 12, JAB = 13, SWING = 14;
	/**
	 * Chain axe chain-blade moves: yanking a hooked foe straight to you ({@link #PULL}), and a 360-degree spinning
	 * cyclone of chained blades all around you ({@link #CYCLONE}).
	 */
	public static final byte PULL = 15, CYCLONE = 16;

	// ---- the flail --------------------------------------------------------------------------------------------------
	/**
	 * The whirl: the ball's circle round the hand (blocks out, and how far below the hand the chain hangs it), and how
	 * fast it goes round (radians a tick). (0.16.2) Andy: "it should all animate together coming from the hand", so it
	 * goes round the held-out hand at chest height instead of floating over your head.
	 */
	public static final double WHIRL_RADIUS = 2.1, WHIRL_DROOP = 0.2, SPIN_START = 0.28, SPIN_FULL = 0.62;
	/**
	 * (0.16.2) The flail arm, everyone sees it (client/armory/LashPose) and the chain hangs off its hand: raised this far
	 * from hanging (radians) at rest, while it whirls, overhead before the slam and down after it, and out to its side.
	 * The arm's length and the shoulder (share of your height, and out to the side) place the hand.
	 */
	public static final float REST_RAISE = 0.31F, WHIRL_RAISE = 1.15F, OVERHEAD_RAISE = 2.9F, DROP_RAISE = 0.75F, ARM_OUT = 0.12F;
	public static final double ARM_LENGTH = 0.66, SHOULDER = 0.716, SHOULDER_OUT = 0.29;
	/** Ticks to full speed, the ticks the chain takes to pay out to its full circle, and the least spin worth a slam. */
	public static final int WINDUP = 30, PAY_OUT = 5, MIN_WINDUP = 6;
	/**
	 * (0.19.73) The overhead whirl it works up to by {@link #WINDUP}: the arm raised this far, the circle tilted down in
	 * front this much (radians) when you look level, this much more per radian you look down, between these; behind you
	 * it's drawn in to this share of its reach (the short axis over your head); and the arm dips this far as the ball
	 * comes round the front, the wrist turning this much with it.
	 */
	public static final float OVERHEAD_WHIRL_RAISE = 2.75F, WHIRL_DIP = 0.6F, WRIST = 0.12F;
	public static final double TILT_LEVEL = 0.35, TILT_PER_PITCH = 0.6, TILT_MIN = 0.0, TILT_MAX = 0.68, BACK_SHORT = 0.55;
	/** (0.19.73) Degrees the mouse must have turned over the last few ticks to set which way a swing goes. */
	public static final float TURN_MIN = 3.0F;
	/** (0.19.73) The furthest the ball's own speed (blocks) carries the slam's rise off its line. */
	static final double CARRY_MAX = 3.0;
	/** The whirl clips what it passes: this share of the flail's damage, this hard a shove, once per creature this often. */
	static final float GLANCE_SHARE = 0.35F;
	static final double GLANCE_PUSH = 0.6, BALL_RADIUS = 0.55;
	static final int GLANCE_EVERY = 10;
	/** The slam: how far ahead it can come down, the ticks it takes (up over your head, then down), the impact tick. */
	public static final double STRIKE_REACH = 4.2, OVER_UP = 1.9, OVER_BACK = 0.5;
	public static final int STRIKE_OVER = 4, STRIKE_TICKS = 8;
	/** Its damage: the flail's own times this, plus this much more at full spin; others this close take {@code SPLASH_SHARE}. */
	static final float SLAM_SHARE = 0.9F, SLAM_SPIN_BONUS = 0.8F, SPLASH_SHARE = 0.4F;
	static final double SLAM_HIT = 1.1, SPLASH = 1.6;
	/** Screen shake: yours at a slam, at full spin; a struck player's; anyone near's. */
	static final float SLAM_SHAKE = 1.1F, TARGET_SHAKE = 1.4F, NEAR_SHAKE = 0.4F;
	static final double NEAR_SHAKE_RANGE = 10.0;
	/** Hunger the whirl costs a tick, and the slam. */
	static final float WHIRL_EXHAUSTION = 0.01F, SLAM_EXHAUSTION = 0.3F;
	/** Ticks before the flail (or the whip) can be used again. */
	static final int FLAIL_COOLDOWN = 14, WHIP_COOLDOWN = 12;

	// ---- the flail's left click -------------------------------------------------------------------------------------
	/**
	 * Andy: "the flail needs to wind up a swing on left click hold, and a short jab with the weight follwing the cursor
	 * direction on tap". Balkon's flail's left click is its own (client/armory/FlailSwingClient sends it; no plain swing,
	 * hit or Better Combat attack goes with it, except with Sneak held):
	 * <ul>
	 * <li>Pressed, the ball is drawn up over your weapon shoulder ({@link #WIND}), the arm raised up and back
	 * ({@code WIND_RAISE}, {@code WIND_OUT}); held, it loops round behind the hand ({@code WIND_BACK} behind it,
	 * {@code WIND_LOOP} round), faster and faster, wound up fully after {@code WIND_FULL} ticks.</li>
	 * <li>Let go after at least {@code TAP_TICKS}: the swing ({@link #SWING}), the swipe's arc through your chest along
	 * the mouse's flick (no flick: from the weapon shoulder down across you, {@code SWING_ACROSS} across and
	 * {@code SWING_DOWN} down), {@code SWING_REACH} out, over {@code SWING_TICKS}. What it meets takes from
	 * {@code SWING_SHARE_MIN} to {@code SWING_SHARE_MAX} of the flail's blow by how far it was wound up, and is pushed off
	 * {@code SWING_PUSH} hard (more wound up, more); wound up past {@link #WRAP_SPIN} it comes round a guard, and like
	 * every swing it's stopped by something too heavy for it ({@link #momentum}).</li>
	 * <li>Let go sooner (a tap): the jab ({@link #JAB}), the ball thrown straight out {@code JAB_REACH} from the chest
	 * over {@code JAB_OUT} ticks and held out there till {@code JAB_TICKS}. It goes the way you look as it flies, so
	 * turning the mouse drags the weight after it. The first creature it meets takes {@code JAB_SHARE} of the blow (a
	 * guard stops it) and the ball stops there.</li>
	 * </ul>
	 * Locked on, both go at the picked region of the foe ({@code LockOn.aim}). Neither puts the flail on cooldown: the
	 * next press can follow the last swing as the ball comes back, from where it is.
	 */
	public static final int TAP_TICKS = 5, WIND_FULL = 24, WIND_LEAD = 3, WIND_MAX = 600;
	public static final float WIND_RAISE = 3.3F, WIND_OUT = 0.3F, JAB_RAISE = 1.45F;
	public static final double WIND_BACK = 0.9, WIND_LOOP = 0.6, WIND_SPIN_START = 0.15, WIND_SPIN_FULL = 0.5;
	public static final double SWING_REACH = 2.4, SWING_ACROSS = 0.8, SWING_DOWN = 0.6;
	public static final int SWING_TICKS = 5;
	static final float SWING_SHARE_MIN = 0.3F, SWING_SHARE_MAX = 1.1F;
	static final double SWING_PUSH = 0.45;
	public static final double JAB_REACH = 2.8;
	public static final int JAB_OUT = 3, JAB_TICKS = 6;
	static final float JAB_SHARE = 0.5F;
	static final double JAB_HIT = 0.5, JAB_PUSH = 0.3;

	// ---- the whip ---------------------------------------------------------------------------------------------------
	/** How far the lash reaches ((0.16.11) Andy chose 10 blocks), and the ticks it takes to crack out. */
	public static final double WHIP_REACH = 10.0;
	public static final int CRACK_TICKS = 4;
	/** The crack's sting, and the slam's. */
	static final float CRACK_DAMAGE = 4.0F, WHIP_SLAM_DAMAGE = 6.0F;
	/** Wrapped round: held this close (blocks, pulled in a little a tick past it), let go of after this long anyway. */
	static final double HOLD_SLACK = 3.5, HOLD_PULL = 0.18;
	static final int SNAG_MAX = 80;
	/**
	 * A creature this light can be hauled overhead (width × width × height, blocks³: a player 0.65, a pig 0.73, a sheep
	 * 1.05); heavier ones are yanked off their feet instead, this hard, and reel (slowed) this long.
	 */
	static final double LIFT_VOLUME = 0.9, YANK_PULL = 1.0, YANK_UP = 0.35;
	/** (0.16.11) A yank from further off pulls harder (this much more a block away), up to this hard: from the lash's full reach. */
	static final double YANK_PER_BLOCK = 0.12, YANK_MAX = 2.0;
	static final int REEL_TICKS = 40;
	/** The haul: over your head at this tick, slammed in front at the next (ticks since letting go). */
	public static final int HEAVE_OVER = 7, HEAVE_SLAM = 12, YANK_TICKS = 6;
	static final double HEAVE_REACH = 3.2, STEER = 0.75, MAX_SPEED = 2.6;
	/**
	 * (rappel) A wall whose top is at most this far above your feet can be climbed ((0.16.11) whatever the lash reaches);
	 * the lash, cracked anywhere on its face, hooks over the top. (0.16.24) You hang on it, taut (client/armory/
	 * LashRenderer.climb): each jump hauls you up a length, and with your hands at the lip you go up and over, pushed in
	 * this hard; on the ground (more than this below the lip) it pays out as you walk; with Sneak held you let yourself down
	 * this fast. The hook gives after this long anyway.
	 */
	public static final double CLIMB_HEIGHT = WHIP_REACH + 1.5, OVER_THE_TOP = 0.7, OVER_PUSH = 0.3, LOWER_SPEED = 0.1;
	static final int HOOK_MAX = 1200;
	/**
	 * (0.16.24) The swipe: a left-click at least this charged sends the head this far round in front of you (radians
	 * either side of where you look), over this many ticks, at this reach from the chest (the whip's lash further). What it
	 * clips takes this share of the flail's blow (the whirl's glance is {@link #GLANCE_SHARE} and more as it speeds up),
	 * or this much from the whip, both times the swing's charge, pushed off this hard.
	 */
	public static final double SWEEP_ARC = 1.25, SWEEP_FLAIL_REACH = 2.0, SWEEP_WHIP_REACH = 4.2;
	public static final int SWEEP_TICKS = 6;
	static final float SWEEP_MIN_CHARGE = 0.6F, SWEEP_SHARE = 0.22F, SWEEP_WHIP_DAMAGE = 1.5F;
	static final double SWEEP_HIT = 0.6, SWEEP_PUSH = 0.25;
	/**
	 * (0.19.73) A swipe's arc starts at least this far (radians) back round from in front of you, and no further than
	 * this; the head takes this many ticks to get onto it from where it was. One this near straight up and down (the
	 * flick's share that's up or down) is a chop, and comes over the top of a guard.
	 */
	public static final double SWEEP_BACK_MIN = 1.0, SWEEP_BACK_MAX = 2.6, CHOP = 0.7;
	public static final int SWEEP_LEAD = 2;
	/**
	 * (0.19.73) Momentum: a swing is stopped dead by something this heavy or heavier (bulk, width × width × height in
	 * blocks³, doubled per point of knockback resistance: a player 0.65, a cow 1.13, an iron golem 5.3): the flail's at
	 * no spin and the more full spin adds, the whip's the same. A guard that's wrapped round still takes this share.
	 */
	static final double FLAIL_MOMENTUM = 0.4, FLAIL_MOMENTUM_SPIN = 2.6, WHIP_MOMENTUM = 0.2, WHIP_MOMENTUM_SPIN = 1.0;
	static final float WRAP_SHARE = 0.75F;
	/** (0.19.73) The whirl wraps round a guard once it's this far up to speed. */
	static final float WRAP_SPIN = 0.5F;
	/** (0.19.73) A blow that came round a raised shield or guard (in #bypasses_shield). */
	public static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> WRAP_DAMAGE =
		net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE, JaymosPowers.id("lash_wrap"));
	/**
	 * (0.16.24) Andy: "also allow the whip to pull items in": a crack that lands on dropped items (within this of where
	 * it lands; the crack aims at one this near its line) flings them back to you, as the fishing rod does.
	 */
	static final double ITEM_GRAB = 1.2, ITEM_AIM = 0.7, ITEM_FLING = 0.1, ITEM_LOFT = 0.08;
	/** The head flies back to the hand in this many ticks. */
	public static final int RETURN_TICKS = 5;

	// ---- the chain axe's chop ---------------------------------------------------------------------------------------
	/**
	 * Andy: "it should deal damage when the axe head makes impact. so it should only do overhead strikes to maximize that
	 * chance." A left click (at least {@link #SWEEP_MIN_CHARGE} charged) swings the head up and over your head and brings
	 * it down through the spot you aim at ({@link #chopAim}): the locked foe's picked region, else the one you struck at,
	 * else {@code CHOP_REACH} ahead. That spot is at least {@code CHOP_NEAR} from the chest and at most {@code CHOP_FAR}.
	 * The arc runs from {@code CHOP_START} (radians, up and back from the spot) to {@code CHOP_END} past it, over
	 * {@code CHOP_TICKS}, speeding up as it falls. Only what the head itself meets is hurt ({@code CHOP_HIT}: how close
	 * it must pass), {@code CHOP_SHARE} of the axe's blow times the swing's charge; the first creature it meets, or the
	 * ground, stops it there. The haft's own blow does nothing.
	 */
	public static final double CHOP_REACH = 3.0, CHOP_NEAR = 1.6, CHOP_FAR = 4.0, CHOP_START = 2.6, CHOP_END = 0.7;
	public static final int CHOP_TICKS = 7;
	static final float CHOP_SHARE = 1.0F;
	static final double CHOP_HIT = 0.35;

	// ---- chain blades: pull & cyclone (chain axe) -------------------------------------------------------------------
	/** Pulling a hooked foe straight to you (Sneak+use while embedded, or Sneak+release throw). */
	public static final int PULL_TICKS = 6;
	static final double PULL_SPEED = 1.45, PULL_UP = 0.36, PULL_MAX = 2.4;
	static final float PULL_SHARE = 0.35F;
	/** How much of the chain pull a body too heavy to lift gets. */
	static final double PULL_HEAVY_SCALE = 0.2;
	static final int PULL_SLOW_TICKS = 30;
	/**
	 * Spinning cyclone of chained blades all around you (Sneak+left-click with Chain Axe). {@code CYCLONE_COOLDOWN} is the
	 * wait after the spin and return finish; {@link #cyclone} applies {@code CYCLONE_COOLDOWN + CYCLONE_TICKS + RETURN_TICKS}
	 * on cast so the wait counts from the end of the spin.
	 */
	public static final int CYCLONE_TICKS = 36, CYCLONE_HIT_EVERY = 6, CYCLONE_COOLDOWN = 80;
	public static final double CYCLONE_RADIUS = 3.6, CYCLONE_SPIN = 0.85;
	static final float CYCLONE_SHARE = 0.42F, CYCLONE_EXHAUSTION = 0.03F;
	static final double CYCLONE_PULL = 0.25, CYCLONE_TANGENT = 0.48, CYCLONE_LIFT = 0.12;
	static final int CYCLONE_COLOR = 0xE8EEF5;

	// ---- the burning chain (a Smoke user's) -------------------------------------------------------------------------
	/**
	 * A Smoke user's flail or whip burns: whatever the head hits is set alight for this many seconds, and one it holds
	 * (wrapped, or hauled) is kept alight, re-lit this often (ticks). The whirl then drags what it clips in toward you
	 * and swings it round the circle instead of knocking it off: this hard in ({@code DRAG_IN}), this hard along the ball's way
	 * ({@code DRAG_ROUND}), and a little up.
	 */
	static final float BURN_SECONDS = 4.0F;
	static final int BURN_EVERY = 20;
	static final double DRAG_IN = 0.55, DRAG_ROUND = 0.5, DRAG_LIFT = 0.15;
	/** How often (ticks) the glowing head throws embers, and how many. */
	static final int EMBER_EVERY = 2, EMBER_COUNT = 2;

	/**
	 * What a player's flail or whip is doing (synced to everyone near). {@code since}: the game tick it began;
	 * {@code target}: what it's wrapped round (-1: nothing); {@code from}: where the head was when it began; {@code aim}:
	 * where it's going (the slam's spot, the crack's). (0.19.73) {@code shape}: how this swing goes, worked out when it
	 * began: a whirl's (angle it set off at, round from in front toward your right; which way round, +1 or -1; how many
	 * times it's been stopped and wound up again), a slam's (the ball's speed when let go, blocks a tick), a swipe's (the
	 * way it travels, across and up as you see it; the angle it starts at).
	 */
	public record State(byte kind, byte phase, long since, int target, Vec3 from, Vec3 aim, Vec3 shape) {
		public static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE, State::kind,
			ByteBufCodecs.BYTE, State::phase,
			ByteBufCodecs.VAR_LONG, State::since,
			ByteBufCodecs.VAR_INT, State::target,
			Vec3.STREAM_CODEC, State::from,
			Vec3.STREAM_CODEC, State::aim,
			Vec3.STREAM_CODEC, State::shape,
			State::new);

		State to(byte phase, long now, int target, Vec3 from, Vec3 aim) {
			return to(phase, now, target, from, aim, Vec3.ZERO);
		}

		State to(byte phase, long now, int target, Vec3 from, Vec3 aim, Vec3 shape) {
			return new State(this.kind, phase, now, target, from, aim, shape);
		}
	}

	/**
	 * (0.19.73) Client → server, sent with a flail or whip's right- or left-click before the click itself: where its head
	 * really is (the client's physics chain, from your feet) and how far the mouse turned over the last few ticks
	 * (degrees: right, down), so the swing starts there and goes that way.
	 */
	public record Aim(Vec3 head, float turnYaw, float turnPitch) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Aim> TYPE = new Type<>(JaymosPowers.id("lash_aim"));
		public static final StreamCodec<ByteBuf, Aim> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, Aim::head,
			ByteBufCodecs.FLOAT, Aim::turnYaw,
			ByteBufCodecs.FLOAT, Aim::turnPitch,
			Aim::new);

		@Override
		public Type<Aim> type() {
			return TYPE;
		}

		/** No word from the client: the head hanging off the hand, the mouse still. */
		static Aim resting(Player player, byte kind) {
			Vec3 hang = hand(player, 1.0F).add(0.0, -(kind == FLAIL ? 0.55 : 1.2) * player.getScale(), 0.0);
			return new Aim(hang.subtract(player.position()), 0.0F, 0.0F);
		}
	}

	/**
	 * Client → server, after an {@link Aim}: Balkon's flail's left click pressed ({@code down}), or let go after
	 * {@code held} ticks (fewer than {@link #TAP_TICKS}: a jab).
	 */
	public record Swing(boolean down, int held) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Swing> TYPE = new Type<>(JaymosPowers.id("flail_swing"));
		public static final StreamCodec<ByteBuf, Swing> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, Swing::down,
			ByteBufCodecs.VAR_INT, Swing::held,
			Swing::new);

		@Override
		public Type<Swing> type() {
			return TYPE;
		}
	}

	/** (0.19.73) What the client said with its last press, and when (game time). */
	private record Pending(Aim aim, long at) {
	}

	private static final Map<UUID, Pending> AIMS = new HashMap<>();
	/** (0.19.73) A press's word is used if it came this recently (ticks). */
	private static final int AIM_FRESH = 4;
	/**
	 * (0.19.73) Set by the client: called as a flail or whip is pressed (right-click, before its packet goes), to tell
	 * the server where the head is and start drawing the swing.
	 */
	public static java.util.function.BiConsumer<Player, Byte> clientPress = (player, kind) -> {
	};

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("lash"),
		builder -> builder.syncWith(State.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Server: the players with a lash out, and what each has been doing that the clients needn't know. */
	private static final Map<UUID, Run> RUNS = new HashMap<>();
	/** Set while a buried chain axe is being ripped out: that wound is not one of the bare haft's blows. */
	private static boolean ripping;
	/** Set while a Cyclone or chain-pull blow is being dealt so {@code AirCombo} ignores it. */
	public static boolean noAirCombo;
	/** Chain axe hafts lying dropped with their heads still buried in something: dragged after it when the chain runs out. */
	private static final List<ItemEntity> HAFTS = new java.util.ArrayList<>();

	private static final class Run {
		final ServerPlayer player;
		/** The whirl's spin when it was let go (0-1), for the slam. */
		float spin;
		/** Creatures the whirl clipped, and when (game time). */
		final Map<Integer, Long> glanced = new HashMap<>();
		/** Whether the whip's target had gravity before it was hauled up. */
		boolean hadGravity = true;
		/** Still holding use (the whip waits for the crack to land before deciding to wrap). */
		boolean held = true;
		/** (0.16.24) A left-click swipe: no cooldown after it. */
		boolean swipe;
		/** The chain axe was ripped out of what it was buried in: a longer wait before it can be swung again. */
		boolean ripped;
		/** The chain axe started a spinning cyclone: cooldown (spin, return and {@link #CYCLONE_COOLDOWN}) was applied on cast. */
		boolean cyclone;

		Run(ServerPlayer player) {
			this.player = player;
		}
	}

	private Lash() {
	}

	static void init() {
		// (an NPC's flail, whirled and brought down by Kingdoms' fighters: NpcFlail)
		NpcFlail.init();
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Aim.TYPE, Aim.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Aim.TYPE, (payload, ctx) -> {
			Aim aim = payload;
			if (Double.isFinite(aim.head().lengthSqr()) && Float.isFinite(aim.turnYaw()) && Float.isFinite(aim.turnPitch())) {
				AIMS.put(ctx.player().getUUID(), new Pending(aim, ctx.player().level().getGameTime()));
			}
		});
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Swing.TYPE, Swing.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Swing.TYPE, (payload, ctx) -> {
			if (payload.down()) {
				windUp(ctx.player());
			} else {
				letSwing(ctx.player(), payload.held());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Lash::tick);
		// (0.16.24) a blow at someone swipes too (an air swing comes in through mixin/ServerGamePacketListenerImplMixin)
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer server && hand == InteractionHand.MAIN_HAND) {
				swipe(server, entity);
				if (entity instanceof LivingEntity && isChainAxe(server.getMainHandItem())) {
					// the chain axe's haft strikes no one: only its head hurts, where the chop lands; the swing is spent all the same
					server.resetAttackStrengthTicker();
					return InteractionResult.FAIL;
				}
			}
			return InteractionResult.PASS;
		});
		// a chain axe whose head is buried in something is a bare haft: its blows do nothing until the head is out
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			State state = !ripping && source.getDirectEntity() instanceof ServerPlayer player ? player.getAttached(STATE) : null;
			return state == null || state.phase() != EMBED || !source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			AIMS.remove(handler.player.getUUID());
			Run run = RUNS.remove(handler.player.getUUID());
			if (run != null) {
				// whatever the lash held up falls before they go
				letDown(run, handler.player.getAttached(STATE));
				end(run, null);
			}
		});
	}

	// ---- which items (both sides) -----------------------------------------------------------------------------------

	/**
	 * Whether {@code item} is swung as a flail: one of Balkon's flails (by id, so there's no compile dependency on
	 * WeaponMod), or our axe on a chain.
	 */
	public static boolean isFlail(Item item) {
		if (item instanceof com.jaymospowers.mortal.ChainAxeItem || item instanceof HuntersFlailItem || item instanceof MorningStarItem) {
			return true;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		return id.getNamespace().equals("weaponmod") && id.getPath().startsWith("flail");
	}

	public static boolean isChainAxe(ItemStack stack) {
		return stack.getItem() instanceof com.jaymospowers.mortal.ChainAxeItem;
	}

	public static boolean isFlail(ItemStack stack) {
		return !stack.isEmpty() && isFlail(stack.getItem());
	}

	/** Balkon's flail, a ball on a chain (not the chain axe): its left click winds up and swings, or jabs. */
	public static boolean isBallFlail(ItemStack stack) {
		return isFlail(stack) && !isChainAxe(stack);
	}

	public static boolean isWhip(ItemStack stack) {
		return stack.getItem() instanceof LeatherWhipItem;
	}

	/** The hellfire chains: a whip of burning chain ({@link HellfireChainsItem}). */
	public static boolean isHellfireChains(ItemStack stack) {
		return stack.getItem() instanceof HellfireChainsItem;
	}

	// ---- the item's hooks (both sides) ------------------------------------------------------------------------------

	/** Use pressed with a flail or whip: held for as long as use is (the release is what swings it). */
	public static InteractionResult use(Level level, Player player, InteractionHand hand, byte kind) {
		ItemStack stack = player.getItemInHand(hand);
		State now = player.getAttached(STATE);
		if (hand == InteractionHand.MAIN_HAND && now != null && now.phase() == EMBED) {
			// the chain axe's head is buried in something: this takes it out
			if (player instanceof ServerPlayer server) {
				pullOut(server, now);
			}
			return InteractionResult.SUCCESS;
		}
		if (hand != InteractionHand.MAIN_HAND || player.getCooldowns().isOnCooldown(stack) || now != null) {
			return InteractionResult.FAIL;
		}
		player.startUsingItem(hand);
		if (player instanceof ServerPlayer server) {
			begin(server, kind);
		} else if (level.isClientSide()) {
			clientPress.accept(player, kind);
		}
		return InteractionResult.CONSUME;
	}

	public static int useDuration() {
		return 72000;
	}

	public static ItemUseAnimation useAnimation(byte kind) {
		// (0.16.2) the flail's arm is posed by LashPose (the trident's raised arm floated the ball over the head)
		return ItemUseAnimation.NONE;
	}

	/** Use let go. */
	public static void release(Level level, LivingEntity entity) {
		if (entity instanceof ServerPlayer player) {
			Run run = RUNS.get(player.getUUID());
			if (run != null) {
				run.held = false;
				let(run);
			}
		}
	}

	// ---- the head's path (both sides) -------------------------------------------------------------------------------

	/** Where the head is at {@code time} (game ticks, with the partial tick on the client). */
	public static Vec3 head(Player player, State state, double time, float partialTick) {
		double t = Math.max(0.0, time - state.since());
		Vec3 feet = player.getPosition(partialTick);
		Vec3 hand = state.kind() == FLAIL ? armHand(player, partialTick, armRaise(state, t), ARM_OUT) : hand(player, partialTick);
		return switch (state.phase()) {
			case WHIRL -> {
				// (0.19.73) from wherever the head was, onto a circle that works up from the held-out hand to overhead
				Vec3 circle = whirlPoint(player, state, t, partialTick);
				double out = Mth.clamp(t / PAY_OUT, 0.0, 1.0);
				yield out < 1.0 ? state.from().lerp(circle, smooth(out)) : circle;
			}
			case STRIKE -> {
				Vec3 over = feet.add(0.0, player.getBbHeight() + OVER_UP, 0.0).subtract(ahead(player).scale(OVER_BACK));
				double fall = STRIKE_TICKS - 1 - STRIKE_OVER;
				Vec3 down = state.aim().subtract(over);
				if (t < STRIKE_OVER) {
					// (0.19.73) the ball carries on the way it was going as it's hauled up over your head, and leaves the top
					// already falling toward the spot
					Vec3 carry = state.shape().scale(STRIKE_OVER);
					if (carry.length() > CARRY_MAX) {
						carry = carry.scale(CARRY_MAX / carry.length());
					}
					yield hermite(state.from(), carry, over, down.scale(0.5 * STRIKE_OVER / fall), t / STRIKE_OVER);
				}
				double s = Math.min(1.0, (t - STRIKE_OVER) / fall);
				// brought down hard: it speeds up as it falls
				yield over.add(down.scale(0.5 * s + 0.5 * s * s));
			}
			case CRACK -> state.from().lerp(state.aim(), Math.min(1.0, t / CRACK_TICKS));
			case WIND -> {
				Vec3 loop = windPoint(player, t, partialTick);
				yield t < WIND_LEAD ? state.from().lerp(loop, smooth(t / WIND_LEAD)) : loop;
			}
			case JAB -> {
				// thrown out fast, easing as the chain runs out
				double s = 1.0 - Math.min(1.0, t / JAB_OUT);
				yield state.from().lerp(jabPoint(player, state, partialTick), 1.0 - s * s);
			}
			case SWEEP, SWING -> {
				Vec3 arc = sweepPoint(player, state, t, partialTick);
				yield t < SWEEP_LEAD ? state.from().lerp(arc, smooth(t / SWEEP_LEAD)) : arc;
			}
			case HOOK -> state.aim();
			case EMBED -> {
				Entity target = player.level().getEntity(state.target());
				yield target == null ? state.aim() : buriedAt(target, feet, partialTick);
			}
			case THROW -> state.from().lerp(state.aim(), Math.min(1.0, t / Math.max(1.0, state.shape().x)));
			case HEW -> {
				Vec3 arc = chopPoint(player, state, t, partialTick);
				yield t < SWEEP_LEAD ? state.from().lerp(arc, smooth(t / SWEEP_LEAD)) : arc;
			}
			case CYCLONE -> cyclonePoint(player, t, partialTick, 0.0);
			case PULL -> {
				Entity target = player.level().getEntity(state.target());
				yield target == null ? state.aim() : target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.55, 0.0);
			}
			case SNAG, HEAVE, YANK -> {
				Entity target = player.level().getEntity(state.target());
				yield target == null ? state.aim() : target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.55, 0.0);
			}
			default -> state.from().lerp(hand, smooth(Math.min(1.0, t / RETURN_TICKS)));
		};
	}

	/** Where a chain axe's head sits buried in {@code target}: in the side of it that faces {@code from}. */
	public static Vec3 buriedAt(Entity target, Vec3 from, float partialTick) {
		Vec3 middle = target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.6, 0.0);
		Vec3 out = from.subtract(target.getPosition(partialTick)).multiply(1.0, 0.0, 1.0);
		return out.lengthSqr() < 1.0E-4 ? middle : middle.add(out.normalize().scale(target.getBbWidth() * 0.5));
	}

	/**
	 * (0.16.24) The swipe's arc, {@code t} ticks in, in front of your chest and tilted with where you looked ({@code aim}:
	 * yaw and pitch in radians, then the reach), speeding up then easing off. (0.19.73) No longer always from your weapon
	 * side to the other: it lies along the way it travels ({@code shape}, see {@link #sweepShape}), from the angle it
	 * started at round to {@link #SWEEP_ARC} past in front.
	 */
	public static Vec3 sweepPoint(Player player, State state, double t, float partialTick) {
		double s = smooth(Mth.clamp(t / (state.phase() == SWING ? SWING_TICKS : SWEEP_TICKS), 0.0, 1.0));
		double a = Mth.lerp(s, state.shape().z, SWEEP_ARC);
		Vec3[] plane = sweepPlane(state.aim().x, state.aim().y, state.shape().x, state.shape().y);
		Vec3 chest = player.getEyePosition(partialTick).add(0.0, -0.4 * player.getScale(), 0.0);
		// a level sweep is a little low at the ends, highest across the front
		double droop = 0.25 * Math.abs(state.shape().x) * Math.abs(Math.sin(a));
		return chest.add(plane[0].scale(Math.cos(a) * state.aim().z)).add(plane[1].scale(Math.sin(a) * state.aim().z)).add(0.0, -droop, 0.0);
	}

	/**
	 * The flail's wind-up, {@code t} ticks in: the ball looping round behind the raised hand, upright along the way you
	 * face, up and back over the top and round under, speeding up ({@link #windAngle}).
	 */
	public static Vec3 windPoint(Player player, double t, float partialTick) {
		Vec3 hand = armHand(player, partialTick, WIND_RAISE, WIND_OUT);
		double yaw = player.getViewYRot(partialTick) * Mth.DEG_TO_RAD, scale = player.getScale();
		Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
		Vec3 center = hand.subtract(forward.scale(WIND_BACK * scale));
		double a = windAngle(t), r = WIND_LOOP * scale;
		return center.add(forward.scale(Math.cos(a) * r)).add(0.0, Math.sin(a) * r, 0.0);
	}

	/** How far round the wind-up's loop the ball is (radians: from the top toward the back), speeding up to full by {@link #WIND_FULL}. */
	public static double windAngle(double t) {
		double ramp = Math.min(t, WIND_FULL);
		double angle = WIND_SPIN_START * ramp + (WIND_SPIN_FULL - WIND_SPIN_START) * ramp * ramp / (2.0 * WIND_FULL);
		return Math.PI / 2.0 + angle + Math.max(0.0, t - WIND_FULL) * WIND_SPIN_FULL;
	}

	/** How far the flail is wound up after {@code t} ticks held, 0 (a tap's worth) to 1 (full). */
	public static float windCharge(double t) {
		return (float)Mth.clamp((t - TAP_TICKS) / (double)(WIND_FULL - TAP_TICKS), 0.0, 1.0);
	}

	/**
	 * Where the jab throws the ball: from the chest along {@code aim} (yaw, pitch in radians, then the reach), turned as
	 * far as you've turned since it began ({@code shape}: your look then, yaw and pitch in degrees), so it follows the
	 * mouse.
	 */
	public static Vec3 jabPoint(Player player, State state, float partialTick) {
		double yaw = state.aim().x + Mth.wrapDegrees(player.getViewYRot(partialTick) - state.shape().x) * Mth.DEG_TO_RAD;
		double pitch = Mth.clamp(state.aim().y + (player.getViewXRot(partialTick) - state.shape().y) * Mth.DEG_TO_RAD, -1.5, 1.5);
		Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
		return player.getEyePosition(partialTick).add(0.0, -0.4 * player.getScale(), 0.0).add(dir.scale(state.aim().z));
	}

	/**
	 * The chop's arc, {@code t} ticks in: in the upright plane through your chest and the spot it was aimed at
	 * ({@code aim}: yaw and pitch from the chest, in radians, then how far), from up behind your head ({@code shape.z})
	 * over the top and down through the spot, speeding up as it falls.
	 */
	public static Vec3 chopPoint(Player player, State state, double t, float partialTick) {
		double a = chopAngle(state, t);
		Vec3[] plane = sweepPlane(state.aim().x, state.aim().y, 0.0, -1.0);
		Vec3 chest = player.getEyePosition(partialTick).add(0.0, -0.4 * player.getScale(), 0.0);
		return chest.add(plane[0].scale(Math.cos(a) * state.aim().z)).add(plane[1].scale(Math.sin(a) * state.aim().z));
	}

	/** How far round the chop is, {@code t} ticks in (radians: negative is above the spot, 0 is the spot). */
	static double chopAngle(State state, double t) {
		double s = Mth.clamp(t / CHOP_TICKS, 0.0, 1.0);
		return Mth.lerp(s * s, state.shape().z, CHOP_END);
	}

	/** One blade tip of the Chain Axe's spinning cyclone, offset by {@code phaseOffset} radians. */
	public static Vec3 cyclonePoint(Player player, double t, float partialTick, double phaseOffset) {
		double out = Mth.clamp(t / 4.0, 0.0, 1.0);
		double r = Mth.lerp(out, 0.8, CYCLONE_RADIUS) * player.getScale();
		double a = t * CYCLONE_SPIN + phaseOffset;
		double y = player.getBbHeight() * 0.52 + 0.22 * Math.sin(t * 0.45 + phaseOffset);
		return player.getPosition(partialTick).add(Math.cos(a) * r, y, Math.sin(a) * r);
	}

	/** (0.19.73) A swipe's plane: ahead along yaw and pitch (radians), and the way it travels (across and up as you see it). */
	private static Vec3[] sweepPlane(double yaw, double pitch, double across, double up) {
		Vec3 forward = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
		Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
		Vec3 upward = right.cross(forward);
		Vec3 travel = right.scale(across).add(upward.scale(up));
		travel = travel.lengthSqr() < 1.0E-6 ? right : travel.normalize();
		return new Vec3[] {forward, travel};
	}

	/**
	 * (0.19.73) How a swipe goes, from where the head is ({@code head}) and how the mouse turned (degrees, right and down):
	 * along the flick, else from the side the head hangs on across to the other, a little downward. Starts round on the
	 * head's side of in front of you, at least {@link #SWEEP_BACK_MIN} back. Returns (across, up, start angle).
	 */
	static Vec3 sweepShape(Player player, Vec3 head, float turnYaw, float turnPitch) {
		return sweepShape(player, player.getYRot() * Mth.DEG_TO_RAD, player.getXRot() * Mth.DEG_TO_RAD, head, turnYaw, turnPitch, 0.97, -0.24);
	}

	/**
	 * A swipe's (or the flail's wound-up swing's) way, ahead along {@code yaw} and {@code pitch} (radians): with the mouse
	 * still, from the head's side across ({@code still}) and up ({@code stillUp}, negative: down).
	 */
	static Vec3 sweepShape(Player player, double yaw, double pitch, Vec3 head, float turnYaw, float turnPitch, double still, double stillUp) {
		double across, up;
		if (Math.abs(turnYaw) + Math.abs(turnPitch) >= TURN_MIN) {
			double length = Math.sqrt(turnYaw * turnYaw + turnPitch * turnPitch);
			across = turnYaw / length;
			up = -turnPitch / length;
		} else {
			Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
			double side = head.subtract(player.position()).dot(right);
			// hanging near the middle: the weapon side's forehand
			double from = Math.abs(side) > 0.1 ? Math.signum(side) : player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
			across = -from * still;
			up = stillUp;
		}
		Vec3[] plane = sweepPlane(yaw, pitch, across, up);
		Vec3 chest = player.getEyePosition().add(0.0, -0.4 * player.getScale(), 0.0);
		Vec3 h = head.subtract(chest);
		double at = Math.atan2(h.dot(plane[1]), h.dot(plane[0]));
		double start = Mth.clamp(Math.min(at, -SWEEP_BACK_MIN), -SWEEP_BACK_MAX, -SWEEP_BACK_MIN);
		return new Vec3(across, up, start);
	}

	/** (0.19.73) Whether a swipe is a chop (mostly straight up or down), which comes over the top of a guard. */
	static boolean chop(State state) {
		return Math.abs(state.shape().y) >= CHOP;
	}

	/**
	 * (0.19.73) The whirl's circle, {@code t} ticks in: round the weapon hand, which works up from held out at chest
	 * height to overhead as it gets up to speed ({@link #overhead}); overhead, the circle is tilted down in front (as far
	 * as you look down), drawn in shorter behind you, and the arm dips as the ball comes round the front.
	 */
	public static Vec3 whirlPoint(Player player, State state, double t, float partialTick) {
		double out = Mth.clamp(t / PAY_OUT, 0.0, 1.0);
		double k = overhead(t);
		double radius = Mth.lerp(out, 0.3, WHIRL_RADIUS);
		double phi = whirlAngle(state, t);
		float[] arm = whirlArm(state, t);
		Vec3 center = armHand(player, partialTick, arm[0], arm[1]).add(0.0, -WHIRL_DROOP * out * (1.0 - k), 0.0);
		double yaw = player.getViewYRot(partialTick) * Mth.DEG_TO_RAD;
		double tilt = k * tilt(player, partialTick);
		Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
		// ahead, tipped down by the tilt (so behind you it's tipped up, over your head)
		Vec3 ahead = new Vec3(-Math.sin(yaw) * Math.cos(tilt), -Math.sin(tilt), Math.cos(yaw) * Math.cos(tilt));
		double f = Math.cos(phi);
		double along = f * radius * (f < 0.0 ? Mth.lerp(k, 1.0, BACK_SHORT) : 1.0);
		return center.add(ahead.scale(along)).add(right.scale(Math.sin(phi) * radius));
	}

	/** (0.19.73) How far the whirl has worked up from round the held-out hand to overhead, 0 to 1. */
	public static double overhead(double t) {
		return smooth(Mth.clamp((t - PAY_OUT) / (double)(WINDUP - PAY_OUT), 0.0, 1.0));
	}

	/** (0.19.73) How far the overhead whirl tips down in front: more the further you look down. */
	private static double tilt(Player player, float partialTick) {
		double pitch = player.getViewXRot(partialTick) * Mth.DEG_TO_RAD;
		return Mth.clamp(TILT_LEVEL + TILT_PER_PITCH * pitch, TILT_MIN, TILT_MAX);
	}

	/** (0.19.73) Where the ball is round the whirl (radians from in front of you, toward your right) {@code t} ticks in. */
	public static double whirlAngle(State state, double t) {
		return state.shape().x + (state.shape().y < 0.0 ? -1.0 : 1.0) * spinAngle(t);
	}

	/**
	 * (0.19.73) The whirling arm, {@code t} ticks in: raised (radians from hanging) and out to the side, the wrist turning
	 * with the ball and, overhead, the arm dipping in front of you as the ball comes round the front.
	 */
	public static float[] whirlArm(State state, double t) {
		double phi = whirlAngle(state, t);
		float turn = WRIST * Mth.clamp((float)(t / PAY_OUT), 0.0F, 1.0F);
		double front = Math.max(0.0, Math.cos(phi));
		float raise = armRaise(state, t) + turn * (float)Math.cos(phi) - (float)(overhead(t) * WHIRL_DIP * front * front);
		return new float[] {raise, ARM_OUT + turn * (float)Math.sin(phi)};
	}

	/**
	 * (0.19.73) A whirl begun now with its head at {@code head}, the mouse having turned {@code turnYaw} degrees (right):
	 * it sets off from the head's side of you and goes round the way you were turning (still: the weapon side's forehand,
	 * coming across the front toward the off side). Both sides work it out the same.
	 */
	public static State whirlStart(Player player, long now, Vec3 head, float turnYaw) {
		double yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw)), forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
		Vec3 h = head.subtract(player.getEyePosition().add(0.0, -0.5 * player.getScale(), 0.0));
		double phi = Math.atan2(h.dot(right), h.dot(forward));
		int side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
		double sense = turnYaw >= TURN_MIN ? 1.0 : turnYaw <= -TURN_MIN ? -1.0 : -side;
		return new State(FLAIL, WHIRL, now, -1, head, Vec3.ZERO, new Vec3(phi, sense, 0.0));
	}

	/** (0.19.73) Hermite curve from {@code a} (leaving at {@code ta}) to {@code b} (arriving at {@code tb}), {@code s} 0-1. */
	private static Vec3 hermite(Vec3 a, Vec3 ta, Vec3 b, Vec3 tb, double s) {
		double s2 = s * s, s3 = s2 * s;
		return a.scale(2.0 * s3 - 3.0 * s2 + 1.0).add(ta.scale(s3 - 2.0 * s2 + s)).add(b.scale(3.0 * s2 - 2.0 * s3)).add(tb.scale(s3 - s2));
	}

	/** How far round the whirl has gone after {@code t} ticks (speeding up to full over {@link #WINDUP}). */
	public static double spinAngle(double t) {
		double ramp = Math.min(t, WINDUP);
		double angle = SPIN_START * ramp + (SPIN_FULL - SPIN_START) * ramp * ramp / (2.0 * WINDUP);
		return angle + Math.max(0.0, t - WINDUP) * SPIN_FULL;
	}

	/** The whirl's speed after {@code t} ticks, 0 (just started) to 1 (full). */
	public static float spin(double t) {
		return (float)Mth.clamp(t / WINDUP, 0.0, 1.0);
	}

	/**
	 * (0.16.2) How far the flail arm is raised from hanging (radians), {@code t} ticks into {@code state}: out to the
	 * whirl as the chain pays out, up overhead and down hard for the slam, and back to rest.
	 */
	public static float armRaise(State state, double t) {
		return switch (state.phase()) {
			case WHIRL -> Mth.lerp((float)overhead(t), Mth.lerp((float)smooth(Mth.clamp(t / PAY_OUT, 0.0, 1.0)), REST_RAISE, WHIRL_RAISE),
				OVERHEAD_WHIRL_RAISE);
			case STRIKE -> {
				if (t < STRIKE_OVER) {
					yield Mth.lerp((float)smooth(t / STRIKE_OVER), OVERHEAD_WHIRL_RAISE, OVERHEAD_RAISE);
				}
				float s = (float)Math.min(1.0, (t - STRIKE_OVER) / (STRIKE_TICKS - 1 - STRIKE_OVER));
				yield Mth.lerp(s * s, OVERHEAD_RAISE, DROP_RAISE);
			}
			// the flail's wind-up: up and back over the shoulder; the jab: thrown out in front; the swing: brought down from the wind-up
			case WIND -> Mth.lerp((float)smooth(Math.min(1.0, t / WIND_LEAD)), REST_RAISE, WIND_RAISE);
			case JAB -> Mth.lerp((float)smooth(Math.min(1.0, t / JAB_OUT)), REST_RAISE, JAB_RAISE);
			case SWING -> Mth.lerp((float)smooth(Math.min(1.0, t / SWING_TICKS)), WIND_RAISE, DROP_RAISE);
			// the chop: the arm goes up with the head, then comes down with it
			case HEW -> t < SWEEP_LEAD ? Mth.lerp((float)smooth(t / SWEEP_LEAD), REST_RAISE, OVERHEAD_RAISE)
				: Mth.lerp((float)Mth.clamp((chopAngle(state, t) - state.shape().z) / (CHOP_END - state.shape().z), 0.0, 1.0), OVERHEAD_RAISE, DROP_RAISE);
			case CYCLONE -> WHIRL_RAISE;
			case PULL -> DROP_RAISE;
			default -> Mth.lerp((float)smooth(Math.min(1.0, t / RETURN_TICKS)), DROP_RAISE, REST_RAISE);
		};
	}

	/**
	 * (0.16.2) The weapon hand at the end of an arm raised {@code raise} from hanging (radians, forward) and {@code out}
	 * to its side, from the shoulder: where the flail's chain leaves it (LashPose poses the arm the same way).
	 */
	public static Vec3 armHand(Player player, float partialTick, double raise, double out) {
		float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		double sin = Mth.sin(bodyYaw), cos = Mth.cos(bodyYaw), scale = player.getScale();
		int side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
		Vec3 forward = new Vec3(-sin, 0.0, cos), right = new Vec3(-cos * side, 0.0, -sin * side);
		Vec3 shoulder = player.getPosition(partialTick).add(0.0, player.getBbHeight() * SHOULDER, 0.0).add(right.scale(SHOULDER_OUT * scale));
		Vec3 arm = forward.scale(Math.sin(raise)).add(0.0, -Math.cos(raise), 0.0).scale(Math.cos(out)).add(right.scale(Math.sin(out)));
		return shoulder.add(arm.scale(ARM_LENGTH * scale));
	}

	/** Roughly where the weapon hand is (the client draws from the real hand instead). */
	public static Vec3 hand(Player player, float partialTick) {
		float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		double sin = Mth.sin(bodyYaw), cos = Mth.cos(bodyYaw);
		double right = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1) * 0.35 * player.getScale();
		double forward = 0.5 * player.getScale();
		return player.getEyePosition(partialTick).add(-cos * right - sin * forward, -0.5 * player.getScale(), -sin * right + cos * forward);
	}

	private static Vec3 ahead(Player player) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		return flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();
	}

	private static double smooth(double s) {
		return s * s * (3.0 - 2.0 * s);
	}

	// ---- server -----------------------------------------------------------------------------------------------------

	private static void begin(ServerPlayer player, byte kind) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Run run = new Run(player);
		RUNS.put(player.getUUID(), run);
		Aim press = press(player, kind);
		Vec3 hand = player.position().add(press.head());
		if (kind == FLAIL) {
			player.setAttached(STATE, whirlStart(player, now, hand, press.turnYaw()));
			flailThrown(player, true);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8F, 1.2F);
			return;
		}
		// the whip cracks out at once, to what's under the crosshair (or as far as it reaches)
		// (the hellfire chains lash shorter than the leather)
		double reach = isHellfireChains(player.getMainHandItem()) ? HellfireChainsItem.REACH : WHIP_REACH;
		HitResult aim = aim(player, reach);
		Vec3 at = aim == null ? player.getEyePosition().add(player.getLookAngle().scale(reach))
			: aim instanceof EntityHitResult hit ? hit.getEntity().getBoundingBox().getCenter() : aim.getLocation();
		int target = aim instanceof EntityHitResult hit ? hit.getEntity().getId() : -1;
		if (target < 0) {
			// (0.16.24) nothing alive under the crosshair: dropped items on the way are what it's cracked at
			ItemEntity item = aimItem(player, at);
			if (item != null) {
				at = item.position().add(0.0, item.getBbHeight() * 0.5, 0.0);
				target = item.getId();
			}
		}
		player.setAttached(STATE, new State(WHIP, CRACK, now, target, hand, at, Vec3.ZERO));
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.9F, 1.4F);
	}

	/**
	 * (0.19.73) What the client said with this press (where the head is, from your feet, and how the mouse turned), if it
	 * said it just now and the head's within reach of the hand; else the head hanging off the hand, the mouse still.
	 */
	private static Aim press(ServerPlayer player, byte kind) {
		Pending pending = AIMS.remove(player.getUUID());
		if (pending == null || player.level().getGameTime() - pending.at() > AIM_FRESH) {
			return Aim.resting(player, kind);
		}
		double reach = (kind == FLAIL ? WHIRL_RADIUS + 1.5 : WHIP_REACH + 1.5) * player.getScale();
		Aim aim = pending.aim();
		if (player.position().add(aim.head()).distanceTo(hand(player, 1.0F)) > reach) {
			aim = new Aim(Aim.resting(player, kind).head(), aim.turnYaw(), aim.turnPitch());
		}
		return new Aim(aim.head(), Mth.clamp(aim.turnYaw(), -180.0F, 180.0F), Mth.clamp(aim.turnPitch(), -180.0F, 180.0F));
	}

	private static void tick(MinecraftServer server) {
		hafts();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!RUNS.containsKey(player.getUUID()) && player.getMainHandItem().has(com.jaymospowers.mortal.Mortal.BURIED_IN)) {
				// a chain axe picked back up with its head still in something
				resume(player);
			}
		}
		if (RUNS.isEmpty()) {
			return;
		}
		for (Iterator<Run> it = RUNS.values().iterator(); it.hasNext(); ) {
			Run run = it.next();
			ServerPlayer player = run.player;
			State state = player.getAttached(STATE);
			ItemStack held = player.getMainHandItem();
			boolean right = state != null && (state.kind() == FLAIL ? isFlail(held) : isWhip(held));
			if (right && state.phase() == EMBED && !held.has(com.jaymospowers.mortal.Mortal.BURIED_IN)) {
				// another flail in hand is not the axe that is buried
				right = false;
			}
			if (state == null || !right || !player.isAlive() || player.isSpectator() || player.isRemoved()) {
				if (state != null && state.phase() == EMBED && !right && player.isAlive()) {
					// put away with the head still buried: the haft is let fall
					dropHaft(player);
				}
				it.remove();
				end(run, state);
				continue;
			}
			if (!step(run, state)) {
				it.remove();
				end(run, player.getAttached(STATE));
			}
		}
	}

	/** One tick of a lash; false once it's done. */
	private static boolean step(Run run, State state) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		long t = now - state.since();
		if (burning(player) && now % EMBER_EVERY == 0) {
			glow(level, head(player, state, now, 1.0F));
		}
		switch (state.phase()) {
			case WHIRL -> {
				if (run.held && !player.isUsingItem()) {
					// stopped using without a release (switched hands, a menu): it winds down
					run.held = false;
					let(run);
					return true;
				}
				whirl(run, state, t);
			}
			case STRIKE -> {
				if (t == STRIKE_TICKS - 1) {
					slam(run, state);
				}
				if (t >= STRIKE_TICKS) {
					back(player, state, now);
				}
			}
			case CRACK -> {
				if (t == CRACK_TICKS) {
					crack(run, state);
				}
			}
			case SNAG -> {
				Entity target = level.getEntity(state.target());
				if (!holdable(player, target) || t > SNAG_MAX || target.distanceTo(player) > WHIP_REACH * 1.5) {
					// it slips free
					back(player, state, now);
					level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.6F, 1.3F);
					return true;
				}
				if (run.held && !player.isUsingItem()) {
					run.held = false;
					let(run);
					return true;
				}
				hold(player, target);
				if (burning(player) && t % BURN_EVERY == 0) {
					target.igniteForSeconds(BURN_SECONDS);
				}
				if (t % BURN_EVERY == 0 && isHellfireChains(player.getMainHandItem()) && target instanceof LivingEntity bound) {
					// wound round in burning chain: bound where it stands
					HellfireChainsItem.bind(player, bound);
				}
			}
			case HEAVE -> {
				Entity target = level.getEntity(state.target());
				if (!holdable(player, target)) {
					// it got away mid-heave: it falls
					letDown(run, state);
					back(player, state, now);
					return true;
				}
				steer(target, heavePoint(player, state, target, t));
				if (t == HEAVE_OVER) {
					level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
				}
				if (t == HEAVE_SLAM) {
					heaveSlam(run, target);
				}
				if (t > HEAVE_SLAM) {
					back(player, state, now);
				}
			}
			case THROW -> {
				if (t >= state.shape().x) {
					land(run, state);
				}
			}
			case EMBED -> {
				if (!(level.getEntity(state.target()) instanceof LivingEntity target) || !target.isAlive()) {
					// what it was in is gone: it drops free
					back(player, state, now);
				} else if (target.distanceTo(player) > com.jaymospowers.mortal.ChainAxeItem.CHAIN) {
					// the chain ran out: it tears out by itself
					rip(run, state, target);
				}
			}
			case SWEEP, SWING -> {
				sweep(run, state, t);
				int ticks = state.phase() == SWING ? SWING_TICKS : SWEEP_TICKS;
				if (t >= ticks && player.getAttached(STATE) != null && player.getAttached(STATE).phase() == state.phase()) {
					back(player, state, now);
				}
			}
			case WIND -> {
				if (!run.held || t > WIND_MAX) {
					// (the let-go never came)
					back(player, state, now);
					return true;
				}
				wind(run, t);
			}
			case JAB -> {
				jabStep(run, state, t);
				if (t >= JAB_TICKS && player.getAttached(STATE) != null && player.getAttached(STATE).phase() == JAB) {
					back(player, state, now);
				}
			}
			case HEW -> {
				chopStep(run, state, t);
				if (t >= CHOP_TICKS && player.getAttached(STATE) != null && player.getAttached(STATE).phase() == HEW) {
					back(player, state, now);
				}
			}
			case CYCLONE -> {
				cycloneStep(run, state, t);
				if (t >= CYCLONE_TICKS && player.getAttached(STATE) != null && player.getAttached(STATE).phase() == CYCLONE) {
					back(player, state, now);
				}
			}
			case PULL -> {
				if (t >= PULL_TICKS) {
					back(player, state, now);
				}
			}
			case YANK -> {
				if (t >= YANK_TICKS) {
					back(player, state, now);
				}
			}
			case HOOK -> {
				// the climb itself is the climber's own (client/armory/LashRenderer.climb); here, only when it's over
				player.resetFallDistance();
				boolean over = player.onGround() && player.getY() >= state.aim().y - 0.1;
				if (over || t > HOOK_MAX || run.held && !player.isUsingItem()
					|| player.getEyePosition().distanceTo(state.aim()) > WHIP_REACH + 3.0) {
					run.held = false;
					back(player, state, now);
				}
			}
			default -> {
				if (t >= RETURN_TICKS) {
					return false;
				}
			}
		}
		return true;
	}

	/** Let go of use: the flail comes down, the whip hauls (or, if it hadn't caught anything, flies back). */
	private static void let(Run run) {
		ServerPlayer player = run.player;
		State state = player.getAttached(STATE);
		if (state == null) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		long t = now - state.since();
		Vec3 head = head(player, state, now, 1.0F);
		if (state.phase() == WHIRL) {
			if (t < MIN_WINDUP) {
				back(player, state, now);
				return;
			}
			run.spin = spin(t);
			if (isChainAxe(player.getMainHandItem())) {
				// the chain axe is let fly at what you look at, as far as its chain reaches
				HitResult aim = aim(player, com.jaymospowers.mortal.ChainAxeItem.CHAIN);
				Vec3 at = aim == null ? player.getEyePosition().add(player.getLookAngle().scale(com.jaymospowers.mortal.ChainAxeItem.CHAIN))
					: aim instanceof EntityHitResult hit ? hit.getEntity().getBoundingBox().getCenter() : aim.getLocation();
				double flight = Math.max(2.0, Math.ceil(head.distanceTo(at) / com.jaymospowers.mortal.ChainAxeItem.THROW_SPEED));
				double hookPull = player.isShiftKeyDown() ? 1.0 : 0.0;
				player.setAttached(STATE, state.to(THROW, now, aim instanceof EntityHitResult hit ? hit.getEntity().getId() : -1, head, at, new Vec3(flight, hookPull, 0.0)));
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
				return;
			}
			// (0.19.73) the ball's speed as it's let go: the slam carries on from it
			Vec3 speed = head.subtract(head(player, state, now - 1, 1.0F));
			player.setAttached(STATE, state.to(STRIKE, now, -1, head, strikeSpot(player), speed));
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
			return;
		}
		if (state.phase() == HOOK) {
			// let go of the lash: whatever height you're at, you drop
			back(player, state, now);
			return;
		}
		if (state.phase() != SNAG) {
			// (a crack still on its way decides when it lands)
			return;
		}
		Entity target = level.getEntity(state.target());
		if (!holdable(player, target)) {
			back(player, state, now);
			return;
		}
		if (liftable(target)) {
			run.hadGravity = !target.isNoGravity();
			com.jaymospowers.core.HeldAloft.lift(target);
			player.setAttached(STATE, state.to(HEAVE, now, target.getId(), target.position(), target.position()));
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.8F);
			return;
		}
		// too heavy to lift: yanked off its feet toward you, and left reeling
		Vec3 pull = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		double far = pull.length();
		pull = far < 1.0E-2 ? Vec3.ZERO : pull.scale(Math.min(YANK_MAX, YANK_PULL + far * YANK_PER_BLOCK) / far);
		shove(target, new Vec3(pull.x, YANK_UP, pull.z));
		if (target instanceof LivingEntity living) {
			living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, REEL_TICKS, 2), player);
		}
		player.setAttached(STATE, state.to(YANK, now, target.getId(), head, head));
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		if (isHellfireChains(player.getMainHandItem())) {
			// the chains fly apart off it as they let go
			HellfireChainsItem.burst(player, target);
		}
		Shakes.send(player, 0.4F, target.position());
	}

	/** The ball goes round: a whoosh each turn, rising as it speeds up, and it clips what it passes. */
	private static void whirl(Run run, State state, long t) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		player.causeFoodExhaustion(WHIRL_EXHAUSTION);
		float spin = spin(t);
		double turn = Math.PI * 2.0;
		if (Math.floor(spinAngle(t) / turn) != Math.floor(spinAngle(t - 1) / turn)) {
			level.playSound(null, player.getX(), player.getEyeY() + 0.5, player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS,
				0.4F + 0.4F * spin, 0.7F + 0.6F * spin);
			level.playSound(null, player.getX(), player.getEyeY() + 0.5, player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.3F, 1.4F);
		}
		if (t < PAY_OUT) {
			return;
		}
		Vec3 ball = head(player, state, level.getGameTime(), 1.0F);
		Vec3 last = head(player, state, level.getGameTime() - 1, 1.0F);
		AABB swept = new AABB(last, ball).inflate(BALL_RADIUS);
		long now = level.getGameTime();
		float damage = flailDamage(player) * GLANCE_SHARE * (0.5F + 0.5F * spin);
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, swept, e -> struck(player, e))) {
			Long when = run.glanced.get(other.getId());
			if (when != null && now - when < GLANCE_EVERY) {
				continue;
			}
			run.glanced.put(other.getId(), now);
			// (0.19.73) up to speed, the chain wraps round a raised guard; before that the guard stops it
			boolean guarded = guarding(other, player);
			boolean wrapped = guarded && spin >= WRAP_SPIN;
			if (strike(player, other, damage, wrapped)) {
				Vec3 push = other.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(GLANCE_PUSH * (0.5 + spin));
				if (burning(player)) {
					// the burning chain wraps what it clips: dragged in toward you and swung round the circle
					Vec3 inward = player.position().subtract(other.position()).multiply(1.0, 0.0, 1.0);
					Vec3 round = ball.subtract(last).multiply(1.0, 0.0, 1.0);
					inward = inward.lengthSqr() < 1.0E-4 ? Vec3.ZERO : inward.normalize().scale(DRAG_IN);
					round = round.lengthSqr() < 1.0E-4 ? Vec3.ZERO : round.normalize().scale(DRAG_ROUND * (0.5 + spin));
					push = inward.add(round);
					shove(other, new Vec3(push.x, DRAG_LIFT, push.z));
				} else {
					shove(other, new Vec3(push.x, 0.2, push.z));
				}
				level.playSound(null, other.getX(), other.getY(), other.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 1.0F);
			}
			if (guarded && !wrapped || heft(other) >= momentum(FLAIL, spin)) {
				stall(run, state, ball);
				return;
			}
		}
	}

	/**
	 * (0.19.73) The whirling ball met a guard or something too heavy for it: it stops dead there, and (still held) the
	 * whirl winds up again from where it stopped.
	 */
	private static void stall(Run run, State state, Vec3 ball) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		State fresh = whirlStart(player, now, ball, 0.0F);
		player.setAttached(STATE, fresh.to(WHIRL, now, -1, ball, Vec3.ZERO,
			new Vec3(fresh.shape().x, state.shape().y, state.shape().z + 1.0)));
		run.glanced.clear();
		level.playSound(null, ball.x, ball.y, ball.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, ball.x, ball.y, ball.z, SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 0.8F);
		level.sendParticles(ParticleTypes.CRIT, ball.x, ball.y, ball.z, 4, 0.15, 0.15, 0.15, 0.1);
	}

	/** Where a let-go flail comes down: what you're looking at within reach, else the ground that far ahead. */
	private static Vec3 strikeSpot(ServerPlayer player) {
		HitResult aim = aim(player, STRIKE_REACH);
		if (aim instanceof EntityHitResult hit) {
			Entity entity = hit.getEntity();
			return entity.position().add(0.0, Math.min(entity.getBbHeight() * 0.6, 1.4), 0.0);
		}
		if (aim != null) {
			return aim.getLocation();
		}
		Vec3 out = player.position().add(ahead(player).scale(STRIKE_REACH * 0.8)).add(0.0, 1.0, 0.0);
		return ground(player.level(), out);
	}

	/** The ball comes down: the blow, a splash for whoever's beside, dust and a jolt. */
	private static void slam(Run run, State state) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		Vec3 at = state.aim();
		float damage = flailDamage(player) * (SLAM_SHARE + SLAM_SPIN_BONUS * run.spin);
		LivingEntity struck = null;
		double best = SLAM_HIT * SLAM_HIT;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SPLASH), e -> struck(player, e))) {
			double d = other.getBoundingBox().distanceToSqr(at);
			if (d <= best) {
				best = d;
				struck = other;
			}
		}
		if (struck != null) {
			struck.damageCooldownTime = 0;
			// (0.19.73) it comes down over the top of a guard
			strike(player, struck, damage, guarding(struck, player));
			if (struck instanceof ServerPlayer other) {
				Shakes.send(other, TARGET_SHAKE * (0.5F + run.spin), other.position());
			}
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8 + (int)(10 * run.spin), 0.3, 0.3, 0.3, 0.25);
		}
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SPLASH), e -> struck(player, e))) {
			if (other == struck) {
				continue;
			}
			strike(player, other, damage * SPLASH_SHARE, guarding(other, player));
			Vec3 push = other.position().subtract(at).multiply(1.0, 0.0, 1.0);
			push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(0.4);
			shove(other, new Vec3(push.x, 0.25, push.z));
		}
		player.getMainHandItem().hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		player.causeFoodExhaustion(SLAM_EXHAUSTION);
		Vec3 ground = ground(level, at);
		boolean onGround = ground.distanceToSqr(at) < 1.5 * 1.5;
		if (onGround) {
			Debris.ring(level, BlockPos.containing(ground).below(), 1 + (run.spin > 0.6F ? 1 : 0), 0.7F + 0.5F * run.spin);
			level.sendParticles(ParticleTypes.POOF, ground.x, ground.y + 0.1, ground.z, 4 + (int)(6 * run.spin), 0.4, 0.05, 0.4, 0.02);
		}
		level.playSound(null, at.x, at.y, at.z, onGround ? SoundEvents.MACE_SMASH_GROUND : SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS,
			0.7F + 0.3F * run.spin, 1.1F - 0.2F * run.spin);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 0.9F);
		Shakes.send(player, SLAM_SHAKE * (0.4F + 0.6F * run.spin), at);
		for (ServerPlayer near : level.players()) {
			if (near != player && near != struck && near.distanceToSqr(at) < NEAR_SHAKE_RANGE * NEAR_SHAKE_RANGE) {
				Shakes.send(near, NEAR_SHAKE * run.spin, at);
			}
		}
	}

	/** The crack lands: a sharp snap, a sting for a creature there, and (still holding) the lash wraps it. */
	private static void crack(Run run, State state) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 at = state.aim();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.9F, 1.9F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.7F, 1.6F);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 5, 0.1, 0.1, 0.1, 0.15);
		player.getMainHandItem().hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		Entity target = level.getEntity(state.target());
		boolean caught = target instanceof LivingEntity && target.getBoundingBox().inflate(1.2).contains(at);
		if (!caught && (fling(player, at) || target instanceof ItemEntity)) {
			back(player, state, now);
			return;
		}
		if (caught) {
			if (target instanceof LivingEntity living && struck(player, living)) {
				living.damageCooldownTime = 0;
				// (0.19.73) the lash curls round a guard
				strike(player, living, CRACK_DAMAGE, guarding(living, player));
				if (isHellfireChains(player.getMainHandItem())) {
					// the hellfire chains set whatever they lash alight
					HellfireChainsItem.kindle(player, living);
				}
			}
			if (run.held && player.isUsingItem() && holdable(player, target)) {
				player.setAttached(STATE, state.to(SNAG, now, target.getId(), at, at));
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.9F, 1.2F);
				return;
			}
		} else {
			BlockPos pos = BlockPos.containing(at.add(player.getLookAngle().scale(0.1)));
			if (!level.getBlockState(pos).isAir()) {
				Debris.puff(level, pos, level.getBlockState(pos), 0.25F);
			}
			// (rappel) still holding, on a wall: it's hooked over the top, trusting it's there
			Vec3 lip = run.held && player.isUsingItem() ? lip(level, player, pos) : null;
			if (lip != null) {
				player.setAttached(STATE, state.to(HOOK, now, -1, at, lip));
				level.playSound(null, lip.x, lip.y, lip.z, SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.9F);
				return;
			}
		}
		back(player, state, now);
	}

	/** Wrapped round and held: kept within the lash's slack, drawn in a little if it pulls away. */
	private static void hold(ServerPlayer player, Entity target) {
		Vec3 to = player.position().subtract(target.position());
		double gap = to.length();
		if (gap > HOLD_SLACK) {
			Vec3 pull = to.scale(HOLD_PULL * (gap - HOLD_SLACK) / gap);
			Vec3 v = target.getDeltaMovement();
			// it can't walk off along the lash
			Vec3 dir = to.scale(1.0 / gap);
			double away = v.dot(dir);
			if (away < 0.0) {
				v = v.subtract(dir.scale(away));
			}
			shove(target, v.add(pull.x, Math.max(0.0, pull.y), pull.z).subtract(target.getDeltaMovement()));
		}
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
	}

	/** The haul's path for a light catch: from where it was, up over your head, then down in front of you. */
	private static Vec3 heavePoint(ServerPlayer player, State state, Entity target, long t) {
		Vec3 feet = player.position();
		double half = target.getBbHeight() * 0.5;
		Vec3 over = feet.add(0.0, player.getBbHeight() + 2.6 + half, 0.0).subtract(ahead(player).scale(0.6));
		Vec3 front = feet.add(ahead(player).scale(HEAVE_REACH + target.getBbWidth() * 0.5)).add(0.0, half - 0.6, 0.0);
		Vec3 from = state.from().add(0.0, half, 0.0);
		if (t <= HEAVE_OVER) {
			return from.lerp(over, smooth(t / (double)HEAVE_OVER));
		}
		return over.lerp(front, smooth(Math.min(1.0, (t - HEAVE_OVER) / (double)(HEAVE_SLAM - HEAVE_OVER))));
	}

	private static void steer(Entity target, Vec3 point) {
		Vec3 v = point.subtract(target.getBoundingBox().getCenter()).scale(STEER);
		double speed = v.length();
		if (speed > MAX_SPEED) {
			v = v.scale(MAX_SPEED / speed);
		}
		shove(target, v.subtract(target.getDeltaMovement()));
		target.resetFallDistance();
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
	}

	/** Hauled over and brought down: the blow, dust, a bounce, and every screen near it shakes. */
	private static void heaveSlam(Run run, Entity target) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		if (run.hadGravity) {
			com.jaymospowers.core.HeldAloft.release(target);
		}
		Vec3 ground = ground(level, target.position());
		if (target instanceof LivingEntity living) {
			living.damageCooldownTime = 0;
			living.hurtServer(level, level.damageSources().playerAttack(player), WHIP_SLAM_DAMAGE);
			if (burning(player)) {
				living.igniteForSeconds(BURN_SECONDS);
			}
		}
		if (target instanceof ServerPlayer struck) {
			Shakes.send(struck, TARGET_SHAKE, struck.position());
		}
		Debris.ring(level, BlockPos.containing(ground).below(), 1, 0.9F);
		level.sendParticles(ParticleTypes.POOF, ground.x, ground.y + 0.1, ground.z, 8, 0.4, 0.05, 0.4, 0.02);
		level.playSound(null, ground.x, ground.y, ground.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 0.9F, 1.0F);
		Shakes.send(player, SLAM_SHAKE * 0.8F, ground);
		for (ServerPlayer near : level.players()) {
			if (near != player && near != target && near.distanceToSqr(ground) < NEAR_SHAKE_RANGE * NEAR_SHAKE_RANGE) {
				Shakes.send(near, NEAR_SHAKE, ground);
			}
		}
		shove(target, target.getDeltaMovement().multiply(-0.8, 0.0, -0.8).add(0.0, 0.3 - target.getDeltaMovement().y, 0.0));
		if (isHellfireChains(player.getMainHandItem())) {
			// the chains fly apart off it as they let go
			HellfireChainsItem.burst(player, target);
		}
	}

	/**
	 * The thrown chain axe arrives: whoever it was thrown at (if they are still there, and no guard stops it) takes its
	 * blow, harder the faster it was whirling, and it stays in them; off a wall, a guard or nothing it comes back.
	 */
	private static void land(Run run, State state) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 at = state.aim();
		player.getMainHandItem().hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		player.causeFoodExhaustion(SLAM_EXHAUSTION);
		if (level.getEntity(state.target()) instanceof LivingEntity target && struck(player, target)
			&& target.getBoundingBox().distanceToSqr(at) < com.jaymospowers.mortal.ChainAxeItem.THROW_HIT * com.jaymospowers.mortal.ChainAxeItem.THROW_HIT) {
			boolean hookPull = state.shape().y > 0.5;
			target.damageCooldownTime = 0;
			boolean was = noAirCombo;
			if (hookPull) {
				noAirCombo = true;
			}
			boolean hit;
			try {
				hit = strike(player, target, flailDamage(player) * (SLAM_SHARE + SLAM_SPIN_BONUS * run.spin), false);
			} finally {
				noAirCombo = was;
			}
			if (hit && target.isAlive() && isChainAxe(player.getMainHandItem())) {
				if (hookPull) {
					chainPull(run, state, target);
					return;
				}
				player.getMainHandItem().set(com.jaymospowers.mortal.Mortal.BURIED_IN, target.getUUID());
				player.setAttached(STATE, state.to(EMBED, now, target.getId(), at, at));
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.25);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, 0.7F);
				return;
			}
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.9F, 0.9F);
		back(player, state, now);
	}

	/** A chain axe taken in hand with its head still buried: it is as it was before the haft was let fall. */
	private static void resume(ServerPlayer player) {
		ItemStack stack = player.getMainHandItem();
		ServerLevel level = player.level();
		if (!isChainAxe(stack) || !(level.getEntity(stack.get(com.jaymospowers.mortal.Mortal.BURIED_IN)) instanceof LivingEntity target) || !target.isAlive()) {
			stack.remove(com.jaymospowers.mortal.Mortal.BURIED_IN);
			return;
		}
		RUNS.put(player.getUUID(), new Run(player));
		Vec3 at = buriedAt(target, player.position(), 1.0F);
		player.setAttached(STATE, new State(FLAIL, EMBED, level.getGameTime(), target.getId(), at, at, Vec3.ZERO));
	}

	/** The chain axe whose head is buried is no longer in hand: its haft falls where you stand, the chain still on it. */
	private static void dropHaft(ServerPlayer player) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).has(com.jaymospowers.mortal.Mortal.BURIED_IN)) {
				ItemEntity haft = new ItemEntity(player.level(), player.getX(), player.getY() + 0.8, player.getZ(), inventory.removeItemNoUpdate(i));
				haft.setDeltaMovement(Vec3.ZERO);
				haft.setPickUpDelay(com.jaymospowers.mortal.ChainAxeItem.DROP_PICKUP);
				haft.setUnlimitedLifetime();
				player.level().addFreshEntity(haft);
				HAFTS.add(haft);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_FALL, SoundSource.PLAYERS, 1.0F, 0.9F);
				return;
			}
		}
	}

	/** Dropped hafts: one whose head's creature is gone is only an axe again; one left behind is dragged along by its chain. */
	private static void hafts() {
		for (Iterator<ItemEntity> it = HAFTS.iterator(); it.hasNext(); ) {
			ItemEntity haft = it.next();
			ItemStack stack = haft.getItem();
			if (haft.isRemoved() || !stack.has(com.jaymospowers.mortal.Mortal.BURIED_IN)) {
				it.remove();
			} else if (!(haft.level().getEntity(stack.get(com.jaymospowers.mortal.Mortal.BURIED_IN)) instanceof LivingEntity target) || !target.isAlive()) {
				stack.remove(com.jaymospowers.mortal.Mortal.BURIED_IN);
				haft.setItem(stack.copy());
				it.remove();
			} else {
				Vec3 gap = target.position().subtract(haft.position());
				double far = gap.length();
				if (far > com.jaymospowers.mortal.ChainAxeItem.CHAIN) {
					haft.setDeltaMovement(gap.scale(Math.min(com.jaymospowers.mortal.ChainAxeItem.DRAG_MOST, (far - com.jaymospowers.mortal.ChainAxeItem.CHAIN) * com.jaymospowers.mortal.ChainAxeItem.DRAG) / far).add(0.0, 0.08, 0.0));
				}
			}
		}
	}

	/**
	 * Use pressed with the chain axe's head buried in something: from beside it ({@code ChainAxeItem.FREE_RANGE}) the head
	 * is worked free and no more; from further off it is ripped out by the chain.
	 */
	private static void pullOut(ServerPlayer player, State state) {
		Run run = RUNS.get(player.getUUID());
		if (run == null) {
			return;
		}
		ServerLevel level = player.level();
		if (level.getEntity(state.target()) instanceof LivingEntity target && target.isAlive()) {
			if (player.isShiftKeyDown()) {
				chainPull(run, state, target);
				return;
			}
			if (target.distanceTo(player) > com.jaymospowers.mortal.ChainAxeItem.FREE_RANGE) {
				rip(run, state, target);
				return;
			}
		}
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
		back(player, state, level.getGameTime());
	}

	/** Yanks a hooked foe straight to the wielder on the chain and frees the embedded head. */
	private static void chainPull(Run run, State state, LivingEntity target) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 at = target.getBoundingBox().getCenter();
		if (state.phase() == EMBED) {
			player.getMainHandItem().remove(com.jaymospowers.mortal.Mortal.BURIED_IN);
			boolean was = noAirCombo;
			ripping = true;
			noAirCombo = true;
			try {
				target.damageCooldownTime = 0;
				target.hurtServer(level, level.damageSources().playerAttack(player), flailDamage(player) * PULL_SHARE);
			} finally {
				ripping = false;
				noAirCombo = was;
			}
		}
		Vec3 to = player.position().subtract(target.position());
		double flatDist = Math.hypot(to.x, to.z);
		// bosses are not pulled at all, and a body too heavy to lift (as the whip's yank judges) barely budges
		boolean pullable = holdable(player, target);
		if (pullable && flatDist > 0.4) {
			double speed = Math.min(PULL_MAX, PULL_SPEED + flatDist * 0.12);
			if (!liftable(target)) {
				speed *= PULL_HEAVY_SCALE;
			}
			Vec3 vel = new Vec3(to.x / flatDist * speed, Math.max(PULL_UP, Math.min(0.65, to.y * 0.18 + PULL_UP)), to.z / flatDist * speed);
			shove(target, vel.subtract(target.getDeltaMovement()));
		}
		if (pullable) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, PULL_SLOW_TICKS, 1), player);
		}
		player.setAttached(STATE, state.to(PULL, now, target.getId(), at, at));
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.25, 0.25, 0.25, 0.2);
		com.jaymospowers.core.fx.MagicFx.stroke(level, at, hand(player, 1.0F), 0.7F, CYCLONE_COLOR);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.1F, 1.2F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 1.1F);
		Shakes.send(player, 0.35F, at);
	}

	/** The buried head is torn out of {@code target} by the chain: a second wound, and a longer wait for the axe. */
	private static void rip(Run run, State state, LivingEntity target) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		Vec3 at = head(player, state, level.getGameTime(), 1.0F);
		ripping = true;
		try {
			target.damageCooldownTime = 0;
			target.hurtServer(level, level.damageSources().playerAttack(player), flailDamage(player) * com.jaymospowers.mortal.ChainAxeItem.RIP_SHARE);
		} finally {
			ripping = false;
		}
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.8F);
		player.getMainHandItem().hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		run.ripped = true;
		back(player, state, level.getGameTime());
	}

	/** The head flies back to the hand (a whip's catch, if any, is let go). */
	private static void back(ServerPlayer player, State state, long now) {
		Vec3 head = head(player, state, now, 1.0F);
		if (state.phase() == EMBED) {
			player.getMainHandItem().remove(com.jaymospowers.mortal.Mortal.BURIED_IN);
		}
		player.setAttached(STATE, state.to(RETURN, now, -1, head, head));
	}

	/** Mid-heave, the creature held up falls (its gravity back on). */
	private static void letDown(Run run, @Nullable State state) {
		if (state != null && state.phase() == HEAVE && run.hadGravity) {
			Entity target = run.player.level().getEntity(state.target());
			if (target != null) {
				com.jaymospowers.core.HeldAloft.release(target);
			}
		}
	}

	/** It's over: the lash is put away, the cooldown begins, anything held up falls. */
	private static void end(Run run, @Nullable State state) {
		ServerPlayer player = run.player;
		player.removeAttached(STATE);
		if (state == null) {
			return;
		}
		if (state.kind() == FLAIL) {
			flailThrown(player, false);
		}
		letDown(run, state);
		ItemStack held = player.getMainHandItem();
		if (!run.swipe && !run.cyclone && (state.kind() == FLAIL ? isFlail(held) : isWhip(held))) {
			int wait = run.ripped ? com.jaymospowers.mortal.ChainAxeItem.RIP_WAIT : state.kind() == FLAIL ? FLAIL_COOLDOWN : WHIP_COOLDOWN;
			player.getCooldowns().addCooldown(held, wait);
		}
	}

	/**
	 * (0.16.24) A left-click with a flail or whip out of use (an air swing, or a blow at {@code attacked}): charged
	 * enough, the head swipes round in front of you ({@link #SWEEP}), clipping all it passes but what you struck.
	 * Called before the swing's charge is spent.
	 */
	public static void swipe(ServerPlayer player, @Nullable Entity attacked) {
		ItemStack held = player.getMainHandItem();
		boolean flail = isFlail(held);
		State was = player.getAttached(STATE);
		Run last = RUNS.get(player.getUUID());
		// (0.19.73) a swipe can follow a swipe still coming back: it goes on from where the head is
		boolean following = was != null && was.phase() == RETURN && was.kind() == (flail ? FLAIL : WHIP) && last != null && last.swipe;
		if (!flail && !isWhip(held) || isBallFlail(held) || was != null && !following || player.isUsingItem() || player.isSpectator()
			|| player.getCooldowns().isOnCooldown(held) || player.getAttackStrengthScale(0.5F) < SWEEP_MIN_CHARGE) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		byte kind = flail ? FLAIL : WHIP;
		Aim press = press(player, kind);
		Vec3 head = following ? head(player, was, now, 1.0F) : player.position().add(press.head());
		if (isChainAxe(held)) {
			if (player.isShiftKeyDown()) {
				cyclone(player, head);
			} else {
				hew(player, attacked, head);
			}
			return;
		}
		Run run = new Run(player);
		run.held = false;
		run.swipe = true;
		run.spin = player.getAttackStrengthScale(0.5F);
		if (attacked != null) {
			run.glanced.put(attacked.getId(), now);
		}
		RUNS.put(player.getUUID(), run);
		Vec3 aim = new Vec3(player.getYRot() * Mth.DEG_TO_RAD, player.getXRot() * Mth.DEG_TO_RAD, flail ? SWEEP_FLAIL_REACH : SWEEP_WHIP_REACH);
		player.setAttached(STATE, new State(kind, SWEEP, now, -1, head, aim, sweepShape(player, head, press.turnYaw(), press.turnPitch())));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F,
			flail ? 0.8F : 1.3F);
		if (flail) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.4F, 1.2F);
		}
	}

	/** One tick of a swipe: whatever the head (and a whip's lash near it) passed through is struck, once. */
	private static void sweep(Run run, State state, long t) {
		if (t < 1) {
			return;
		}
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 hand = hand(player, 1.0F);
		Vec3 head = head(player, state, now, 1.0F), last = head(player, state, now - 1, 1.0F);
		boolean flail = state.kind() == FLAIL;
		AABB swept = new AABB(last, head).inflate(SWEEP_HIT);
		if (!flail) {
			// the lash's outer half sweeps too
			swept = swept.minmax(new AABB(hand.lerp(last, 0.5), hand.lerp(head, 0.5)).inflate(SWEEP_HIT * 0.5));
		}
		// the flail's wound-up swing hits as hard as it was wound up
		boolean swing = state.phase() == SWING;
		float damage = swing ? flailDamage(player) * Mth.lerp(run.spin, SWING_SHARE_MIN, SWING_SHARE_MAX)
			: (flail ? flailDamage(player) * SWEEP_SHARE : SWEEP_WHIP_DAMAGE) * run.spin;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, swept, e -> struck(player, e))) {
			if (run.glanced.containsKey(other.getId())) {
				continue;
			}
			run.glanced.put(other.getId(), now);
			// (0.19.73) a chop comes over the top of a guard, as a well wound-up swing comes round it; any other swipe is
			// stopped by it, as by anything too heavy
			boolean guarded = guarding(other, player);
			boolean wrapped = guarded && (chop(state) || swing && run.spin >= WRAP_SPIN);
			boolean stopped = guarded && !wrapped || heft(other) >= momentum(state.kind(), run.spin);
			if (strike(player, other, damage, wrapped)) {
				Vec3 push = head.subtract(last).multiply(1.0, 0.0, 1.0);
				push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(swing ? SWING_PUSH * (0.5 + run.spin) : SWEEP_PUSH);
				shove(other, new Vec3(push.x, 0.1, push.z));
				level.playSound(null, other.getX(), other.getY(), other.getZ(), flail ? SoundEvents.CHAIN_HIT : SoundEvents.PLAYER_ATTACK_CRIT,
					SoundSource.PLAYERS, 0.7F, flail ? 0.9F : 1.6F);
				Vec3 at = other.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
			if (stopped) {
				// the head stops dead there and drops back
				level.playSound(null, head.x, head.y, head.z, flail ? SoundEvents.CHAIN_HIT : SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.9F, 0.6F);
				back(player, state, now);
				return;
			}
		}
	}

	/**
	 * Balkon's flail's left click pressed ({@link Swing}): the ball is wound up from where it is ({@link #WIND}). Not with
	 * the flail busy, in use or cooling down; a press as the last swing's ball comes back goes on from where it is.
	 */
	static void windUp(ServerPlayer player) {
		Aim press = press(player, FLAIL);
		ItemStack held = player.getMainHandItem();
		State was = player.getAttached(STATE);
		Run last = RUNS.get(player.getUUID());
		boolean following = was != null && was.phase() == RETURN && was.kind() == FLAIL && last != null && last.swipe;
		if (!isBallFlail(held) || was != null && !following || player.isUsingItem() || player.isSpectator() || player.getCooldowns().isOnCooldown(held)) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 head = following ? head(player, was, now, 1.0F) : player.position().add(press.head());
		Run run = new Run(player);
		run.swipe = true;
		RUNS.put(player.getUUID(), run);
		player.setAttached(STATE, new State(FLAIL, WIND, now, -1, head, Vec3.ZERO, Vec3.ZERO));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.6F, 1.3F);
	}

	/**
	 * Balkon's flail's left click let go after {@code heldTicks}: a tap jabs ({@link #JAB}), a hold swings as hard as it
	 * was wound up ({@link #SWING}), from where the ball is, at the locked foe's picked region or where you look.
	 */
	static void letSwing(ServerPlayer player, int heldTicks) {
		Aim press = press(player, FLAIL);
		Run run = RUNS.get(player.getUUID());
		State state = player.getAttached(STATE);
		if (run == null || state == null || state.phase() != WIND) {
			return;
		}
		run.held = false;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 head = head(player, state, now, 1.0F);
		Vec3 dir = com.jaymospowers.core.LockOn.aim(player);
		double yaw = Math.atan2(-dir.x, dir.z), pitch = -Math.asin(Mth.clamp(dir.y, -1.0, 1.0));
		if (heldTicks < TAP_TICKS) {
			player.setAttached(STATE, state.to(JAB, now, -1, head, new Vec3(yaw, pitch, JAB_REACH * player.getScale()),
				new Vec3(player.getYRot(), player.getXRot(), 0.0)));
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.7F, 0.8F);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.4F, 1.3F);
			return;
		}
		run.spin = windCharge(now - state.since());
		Vec3 shape = sweepShape(player, yaw, pitch, head, press.turnYaw(), press.turnPitch(), SWING_ACROSS, -SWING_DOWN);
		player.setAttached(STATE, new State(FLAIL, SWING, now, -1, head, new Vec3(yaw, pitch, SWING_REACH * player.getScale()), shape));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS,
			0.6F + 0.4F * run.spin, 0.7F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.5F, 1.0F);
	}

	/** One tick of the wind-up: it costs a little, and whooshes each time round. */
	private static void wind(Run run, long t) {
		ServerPlayer player = run.player;
		player.causeFoodExhaustion(WHIRL_EXHAUSTION);
		double turn = Math.PI * 2.0;
		if (t > WIND_LEAD && Math.floor(windAngle(t) / turn) != Math.floor(windAngle(t - 1) / turn)) {
			float charge = windCharge(t);
			player.level().playSound(null, player.getX(), player.getEyeY() + 0.5, player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.PLAYERS, 0.3F + 0.3F * charge, 0.6F + 0.5F * charge);
		}
	}

	/** One tick of the jab: the first creature the ball passed through is struck, and the ball stops in it. */
	private static void jabStep(Run run, State state, long t) {
		if (t < 1) {
			return;
		}
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 head = head(player, state, now, 1.0F), last = head(player, state, now - 1, 1.0F);
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(last, head).inflate(JAB_HIT), e -> struck(player, e))) {
			if (strike(player, other, flailDamage(player) * JAB_SHARE, false)) {
				Vec3 push = other.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(JAB_PUSH);
				shove(other, new Vec3(push.x, 0.05, push.z));
				Vec3 at = other.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 3, 0.15, 0.15, 0.15, 0.1);
			}
			level.playSound(null, other.getX(), other.getY(), other.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 0.9F);
			back(player, state, now);
			return;
		}
	}

	/**
	 * The chain axe's left click ({@link #HEW}): from where the head is ({@code head}), up over your head and down through
	 * {@link #chopAim}. What {@code attacked} (struck at, or null) is hit by only if the head meets it.
	 */
	private static void hew(ServerPlayer player, @Nullable Entity attacked, Vec3 head) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Run run = new Run(player);
		run.held = false;
		run.swipe = true;
		run.spin = player.getAttackStrengthScale(0.5F);
		RUNS.put(player.getUUID(), run);
		Vec3 chest = player.getEyePosition().add(0.0, -0.4 * player.getScale(), 0.0);
		Vec3 to = chopAim(player, attacked).subtract(chest);
		double far = Mth.clamp(to.length(), CHOP_NEAR, CHOP_FAR);
		Vec3 dir = to.lengthSqr() < 1.0E-4 ? player.getLookAngle() : to.normalize();
		Vec3 aim = new Vec3(Math.atan2(-dir.x, dir.z), -Math.asin(Mth.clamp(dir.y, -1.0, 1.0)), far);
		player.setAttached(STATE, new State(FLAIL, HEW, now, -1, head, aim, new Vec3(0.0, -1.0, -CHOP_START)));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 0.7F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.4F, 1.1F);
	}

	/**
	 * Where the chop comes down: the picked region of the foe you're locked on to, else the middle of the one you struck
	 * at, else {@link #CHOP_REACH} ahead of your eyes.
	 */
	private static Vec3 chopAim(ServerPlayer player, @Nullable Entity attacked) {
		Vec3 eye = player.getEyePosition();
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked != null) {
			return eye.add(com.jaymospowers.core.LockOn.aim(player).scale(eye.distanceTo(locked.getBoundingBox().getCenter())));
		}
		if (attacked != null) {
			return attacked.getBoundingBox().getCenter();
		}
		return eye.add(player.getLookAngle().scale(CHOP_REACH));
	}

	/**
	 * One tick of a chop: the first creature the head passed through is struck (round its guard: a chop comes over the
	 * top), with a point of wear on the axe, and the head stops in it; failing that, ground it came down into stops it.
	 */
	private static void chopStep(Run run, State state, long t) {
		if (t < 1) {
			return;
		}
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 head = head(player, state, now, 1.0F), last = head(player, state, now - 1, 1.0F);
		LivingEntity hit = null;
		double nearest = Double.MAX_VALUE;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(last, head).inflate(CHOP_HIT), e -> struck(player, e))) {
			AABB box = other.getBoundingBox().inflate(CHOP_HIT);
			java.util.Optional<Vec3> at = box.contains(last) ? java.util.Optional.of(last) : box.clip(last, head);
			if (at.isPresent() && at.get().distanceToSqr(last) < nearest) {
				nearest = at.get().distanceToSqr(last);
				hit = other;
			}
		}
		if (hit != null) {
			if (strike(player, hit, flailDamage(player) * CHOP_SHARE * run.spin, guarding(hit, player))) {
				player.getMainHandItem().hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
				Vec3 at = hit.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.1);
			}
			level.playSound(null, hit.getX(), hit.getY(), hit.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 0.8F);
			level.playSound(null, hit.getX(), hit.getY(), hit.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6F, 0.9F);
			back(player, state, now);
			return;
		}
		if (chopAngle(state, t) > -0.5 && solid(level, BlockPos.containing(head))) {
			// it came down into the ground short of anyone
			level.playSound(null, head.x, head.y, head.z, SoundEvents.AXE_STRIP, SoundSource.PLAYERS, 0.8F, 0.7F);
			level.sendParticles(ParticleTypes.CRIT, head.x, head.y, head.z, 4, 0.1, 0.05, 0.1, 0.05);
			back(player, state, now);
		}
	}

	/**
	 * Sneak + charged left-click with the Chain Axe: launches a 360-degree spinning cyclone of chained blades around you.
	 * The item cooldown is applied on cast and includes {@link #CYCLONE_TICKS} and {@link #RETURN_TICKS} so
	 * {@link #CYCLONE_COOLDOWN} counts from the end of the spin and return.
	 */
	private static void cyclone(ServerPlayer player, Vec3 head) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		ItemStack held = player.getMainHandItem();
		Run run = new Run(player);
		run.held = false;
		run.swipe = false;
		run.cyclone = true;
		RUNS.put(player.getUUID(), run);
		player.setAttached(STATE, new State(FLAIL, CYCLONE, now, -1, head, Vec3.ZERO, Vec3.ZERO));
		player.getCooldowns().addCooldown(held, CYCLONE_COOLDOWN + CYCLONE_TICKS + RETURN_TICKS);
		held.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		com.jaymospowers.core.fx.MagicFx.ring(level, player.position().add(0.0, 0.25, 0.0), (float)CYCLONE_RADIUS, CYCLONE_COLOR);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.1F, 0.75F);
	}

	/** One tick of the Chain Axe spinning cyclone: twin sweeping arcs slicing and swirling all nearby foes. */
	private static void cycloneStep(Run run, State state, long t) {
		ServerPlayer player = run.player;
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (!player.isCreative()) {
			player.causeFoodExhaustion(CYCLONE_EXHAUSTION);
		}
		if (t >= 1) {
			Vec3 a0 = cyclonePoint(player, t - 1, 1.0F, 0.0);
			Vec3 a1 = cyclonePoint(player, t, 1.0F, 0.0);
			Vec3 b0 = cyclonePoint(player, t - 1, 1.0F, Math.PI);
			Vec3 b1 = cyclonePoint(player, t, 1.0F, Math.PI);
			if (t % 2 == 0) {
				com.jaymospowers.core.fx.MagicFx.stroke(level, a0, a1, 0.85F, CYCLONE_COLOR);
				com.jaymospowers.core.fx.MagicFx.stroke(level, b0, b1, 0.85F, CYCLONE_COLOR);
			}
			if (t % 4 == 0) {
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, a1.x, a1.y, a1.z, 1, 0.0, 0.0, 0.0, 0.0);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, b1.x, b1.y, b1.z, 1, 0.0, 0.0, 0.0, 0.0);
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.85F, 0.9F + 0.15F * (t % 8 == 0 ? 1.0F : 0.0F));
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.55F, 1.35F);
			}
		}
		double radius = CYCLONE_RADIUS * player.getScale();
		float damage = flailDamage(player) * CYCLONE_SHARE;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius, 1.2, radius),
			e -> struck(player, e))) {
			Vec3 diff = other.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double dist = diff.length();
			if (dist > radius + other.getBbWidth() * 0.5) {
				continue;
			}
			Long last = run.glanced.get(other.getId());
			if (last != null && now - last < CYCLONE_HIT_EVERY) {
				continue;
			}
			run.glanced.put(other.getId(), now);
			other.damageCooldownTime = 0;
			boolean was = noAirCombo;
			noAirCombo = true;
			boolean hit;
			try {
				hit = strike(player, other, damage, guarding(other, player));
			} finally {
				noAirCombo = was;
			}
			if (hit) {
				Vec3 out = dist < 1.0E-3 ? ahead(player) : diff.scale(1.0 / dist);
				Vec3 tangent = new Vec3(-out.z, 0.0, out.x);
				Vec3 push = tangent.scale(CYCLONE_TANGENT).subtract(out.scale(CYCLONE_PULL));
				shove(other, new Vec3(push.x, CYCLONE_LIFT, push.z));
				Vec3 mid = other.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.CRIT, mid.x, mid.y, mid.z, 4, 0.2, 0.2, 0.2, 0.15);
			}
		}
	}

	/** (0.16.24) A crack landed at {@code at}: dropped items there fly back to you. Whether there were any. */
	private static boolean fling(ServerPlayer player, Vec3 at) {
		List<ItemEntity> items = player.level().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(ITEM_GRAB), Entity::isAlive);
		for (ItemEntity item : items) {
			Vec3 to = player.position().subtract(item.position());
			// the fishing rod's toss: most of the way each tick, lofted by how far
			shove(item, new Vec3(to.x * ITEM_FLING, to.y * ITEM_FLING + Math.sqrt(to.length()) * ITEM_LOFT, to.z * ITEM_FLING)
				.subtract(item.getDeltaMovement()));
		}
		if (!items.isEmpty()) {
			player.level().playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 0.8F);
		}
		return !items.isEmpty();
	}

	/** (0.16.24) The nearest dropped item along the line from your eye to {@code end}, within {@link #ITEM_AIM} of it. */
	private static @Nullable ItemEntity aimItem(Player player, Vec3 end) {
		Vec3 eye = player.getEyePosition();
		Vec3 line = end.subtract(eye);
		double length = line.length();
		if (length < 1.0E-4) {
			return null;
		}
		Vec3 dir = line.scale(1.0 / length);
		ItemEntity best = null;
		double nearest = Double.MAX_VALUE;
		for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, new AABB(eye, end).inflate(ITEM_AIM), Entity::isAlive)) {
			Vec3 at = item.position().add(0.0, item.getBbHeight() * 0.5, 0.0).subtract(eye);
			double along = Mth.clamp(at.dot(dir), 0.0, length);
			if (at.subtract(dir.scale(along)).length() <= ITEM_AIM && along < nearest) {
				nearest = along;
				best = item;
			}
		}
		return best;
	}

	/** (0.16.24) Hanging off a hooked lash (the server mustn't take it for flying). */
	public static boolean hooked(Player player) {
		State state = player.getAttached(STATE);
		return state != null && state.phase() == HOOK;
	}

	// ---- helpers ----------------------------------------------------------------------------------------------------

	/** What's under the crosshair within {@code range}: a creature the lash could strike, else a block (null: neither). */
	private static @Nullable HitResult aim(Player player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		BlockHitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		AABB box = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box.inflate(0.3),
			e -> e instanceof LivingEntity living && struck(player, living), eye.distanceToSqr(end));
		if (hit != null) {
			return hit;
		}
		return block.getType() == HitResult.Type.MISS ? null : block;
	}

	/**
	 * (rappel) The top of the wall {@code hit} is part of, if the lash could hook over it: straight up from {@code hit},
	 * solid all the way to a top with two blocks of room over it, no more than {@link #CLIMB_HEIGHT} above your feet and
	 * within the lash's reach. Its lip: the top's edge on your side.
	 */
	private static @Nullable Vec3 lip(Level level, Player player, BlockPos hit) {
		double feet = player.getY();
		for (BlockPos pos = hit; pos.getY() <= Mth.floor(feet + CLIMB_HEIGHT); pos = pos.above()) {
			if (!solid(level, pos)) {
				// a gap: not one wall
				return null;
			}
			if (solid(level, pos.above()) || solid(level, pos.above(2))) {
				continue;
			}
			double top = pos.getY() + level.getBlockState(pos).getCollisionShape(level, pos).max(net.minecraft.core.Direction.Axis.Y);
			if (top - feet > CLIMB_HEIGHT || top - feet < 1.0) {
				return null;
			}
			Vec3 middle = Vec3.atBottomCenterOf(pos);
			net.minecraft.core.Direction side = net.minecraft.core.Direction.getApproximateNearest(player.getX() - middle.x, 0.0, player.getZ() - middle.z);
			Vec3 lip = new Vec3(middle.x + side.getStepX() * 0.5, top, middle.z + side.getStepZ() * 0.5);
			return lip.distanceTo(player.getEyePosition()) <= WHIP_REACH + 1.5 ? lip : null;
		}
		return null;
	}

	private static boolean solid(Level level, BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** Whether {@code player}'s flail is being wound up or swung, whirled, or on its way back. */
	static boolean swinging(Player player) {
		State state = player.getAttached(STATE);
		return state != null && state.kind() == FLAIL;
	}

	/** Something a swung head can hit: alive, not you or your mount, not a stand, not someone in creative. */
	public static boolean struck(Player player, LivingEntity entity) {
		return entity != player && entity.isAlive() && !entity.isSpectator() && entity.isAttackable() && !(entity instanceof ArmorStand)
			&& entity != player.getVehicle() && !player.hasPassenger(entity) && !player.isAlliedTo(entity)
			&& !(entity instanceof Player other && (other.isCreative() || other.isSpectator()));
	}

	/**
	 * (0.19.73) Whether {@code other} has a shield or guard raised toward {@code player} (what a swing would be stopped by,
	 * unless it wraps round).
	 */
	private static boolean guarding(LivingEntity other, Player player) {
		if (!other.isBlocking()) {
			return false;
		}
		Vec3 to = player.position().subtract(other.position()).multiply(1.0, 0.0, 1.0);
		Vec3 facing = other.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() < 1.0E-4 || facing.lengthSqr() < 1.0E-4 || to.normalize().dot(facing.normalize()) > 0.0;
	}

	/**
	 * (0.19.73) A head's blow on {@code other}: round its guard ({@code wrapped}: a {@link #WRAP_DAMAGE} blow, a share
	 * lighter, with a rattle of chain or lash) or a plain one. Whether it was hurt.
	 */
	private static boolean strike(ServerPlayer player, LivingEntity other, float damage, boolean wrapped) {
		ServerLevel level = player.level();
		// built up behind a shield, or a Morning Star's plain, weaker blow
		damage = FlailBuildUp.adjust(player, other, damage);
		if (!wrapped) {
			boolean hurt = other.hurtServer(level, level.damageSources().playerAttack(player), damage);
			if (hurt && burning(player)) {
				other.igniteForSeconds(BURN_SECONDS);
			}
			if (hurt) {
				NamedArms.heavyImpact(player, other, damage);
			}
			return hurt;
		}
		boolean flail = isFlail(player.getMainHandItem());
		level.playSound(null, other.getX(), other.getEyeY(), other.getZ(), flail ? SoundEvents.CHAIN_HIT : SoundEvents.LEAD_TIED,
			SoundSource.PLAYERS, 0.9F, flail ? 0.75F : 1.3F);
		boolean hurt = other.hurtServer(level, level.damageSources().source(WRAP_DAMAGE, player), damage * WRAP_SHARE);
		if (hurt && burning(player)) {
			other.igniteForSeconds(BURN_SECONDS);
		}
		return hurt;
	}

	/** Whether {@code player}'s flail or whip burns: they are a Smoke user. */
	public static boolean burning(Player player) {
		return com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.smoke.SmokePower.INSTANCE) || isHellfireChains(player.getMainHandItem());
	}

	/** The burning head's glow: embers and a lick of flame where it is. */
	private static void glow(ServerLevel level, Vec3 at) {
		level.sendParticles(com.jaymospowers.core.fx.MagicFx.mote(com.jaymospowers.core.fx.MagicFx.EMBER_COLOR, 0.5F), at.x, at.y, at.z, EMBER_COUNT, 0.15, 0.15, 0.15, 0.02);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 1, 0.1, 0.1, 0.1, 0.01);
	}

	/** (0.19.73) How heavy something is to a swung head: its bulk, doubled per point of knockback resistance. */
	private static double heft(LivingEntity other) {
		double bulk = other.getBbWidth() * other.getBbWidth() * other.getBbHeight();
		return bulk * (1.0 + 2.0 * Math.max(0.0, other.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
	}

	/** (0.19.73) How heavy a thing a flail's or whip's head ({@code kind}) at {@code spin} (0-1) carries on through. */
	private static double momentum(byte kind, float spin) {
		return kind == FLAIL ? FLAIL_MOMENTUM + FLAIL_MOMENTUM_SPIN * spin : WHIP_MOMENTUM + WHIP_MOMENTUM_SPIN * spin;
	}

	/** Something the whip can wrap and hold: a living creature it can strike, not a boss. */
	private static boolean holdable(Player player, @Nullable Entity target) {
		return target instanceof LivingEntity living && struck(player, living) && !(target instanceof EnderDragon) && !(target instanceof WitherBoss);
	}

	private static boolean liftable(Entity target) {
		return target.getBbWidth() * target.getBbWidth() * target.getBbHeight() <= LIFT_VOLUME;
	}

	/** The flail's own blow (its attack damage, as held). */
	private static float flailDamage(ServerPlayer player) {
		return (float)Math.max(2.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
	}

	/** Adds {@code dv} to the entity's motion, and tells its client (a player's own motion is theirs to move). */
	private static void shove(Entity entity, Vec3 dv) {
		entity.setDeltaMovement(entity.getDeltaMovement().add(dv));
		entity.needsSync = true;
		entity.syncVelocity = true;
		if (entity instanceof ServerPlayer other) {
			ServerPlayNetworking.send(other, new com.jaymospowers.power.web.WebNet.Shove(dv));
		}
	}

	/** The top of the ground under {@code at} (within a few blocks down; else {@code at} itself). */
	private static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockHitResult hit = level.clip(new ClipContext(at.add(0.0, 1.0, 0.0), at.add(0.0, -4.0, 0.0), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
	}

	/**
	 * Balkon's flail draws its ball-less model while its ball is out (its {@code PlayerWeaponData.setFlailThrown}): so
	 * the ball isn't in the hand and on the chain at once. Reached by name, as nothing here compiles against WeaponMod.
	 */
	public static void flailThrown(ServerPlayer player, boolean thrown) {
		try {
			Class.forName("ckathode.weaponmod.PlayerWeaponData").getMethod("setFlailThrown", Player.class, boolean.class)
				.invoke(null, player, thrown);
		} catch (ReflectiveOperationException | LinkageError e) {
			// an older WeaponMod: the ball just shows in the hand too
		}
	}
}
