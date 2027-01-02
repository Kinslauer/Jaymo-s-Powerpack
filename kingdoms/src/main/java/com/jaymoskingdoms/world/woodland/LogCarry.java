package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.Theft;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Carrying felled logs (Andy, 2026-12-22: "make it so players and npcs can carry felled tree logs, either up to 5 length
 * depending on strength, or any size with two people, one either end, otherwise a single person could drag it slowly",
 * then his picks). A lying {@link FallingTree} (a settled one wakes, a Felled one becomes ours) is taken hold of with
 * right click held {@link #GRAB_TICKS} on one of its logs, the main hand empty:
 * <ul>
 * <li><b>Alone</b>, a log of no more than {@link #limit} logs (every log counts, branches too) goes on your shoulder at its
 * middle, or across your arms at the waist (a tap of right click changes grip). Anything heavier you drag by its nearer
 * end, slowly: walking backwards with both hands on it, or (the other grip) forward with it over your shoulder.</li>
 * <li><b>In twos</b>, any size: one at each end, each with it on a shoulder (or across the arms), each end following its
 * carrier. Get more than {@link #PAIR_SLACK} blocks further apart or closer than its length and whoever pulled away loses
 * grip: the other is left dragging it, or carrying it if it's light enough. A third and fourth can take hold along the
 * middle, and every extra pair of hands makes it go quicker.</li>
 * <li>Tap left click to set it down (it lies where it's put, across a gap too, and turns to blocks as any fallen tree
 * does); hold right click to charge a heave that throws it ahead, hurting whoever it lands on.</li>
 * <li>It swings with you and won't pass through walls: turning knocks people aside (a blow if it's moving fast), and a
 * long one stops you at a doorway until it's turned lengthways. Two or more running it into a door, gate or trapdoor
 * break it in a few blows (a crime where a realm's law holds, unless you're at war with it: {@link Theft#rammed}).</li>
 * <li>No sprinting; no jumping either, short of Might {@link #STRONG_MIGHT} or an ape's or giant's size (you still step
 * up a block). Carrying and dragging spend wind ({@link KitchenCompat#spendWind}): winded alone you set it down, winded
 * dragging it won't budge, winded in a pair your end drops.</li>
 * <li>The strong (Might {@link #STRONG_MIGHT}), apes and giants hold left click to swing a log they carry alone; the
 * strong swing once and it falls from their hands (Andy's pick), apes and giants keep hold.</li>
 * </ul>
 * Who holds what is kept on the tree ({@link #CARRIED}, every screen draws the log from its carriers' own movement:
 * {@link #place}) and on each carrier ({@link #HOLDING}, for their pose).
 */
public final class LogCarry {
	/** How a log is held: on a shoulder, across the arms at the waist, dragged walking backwards, dragged over a shoulder. */
	public static final byte SHOULDER = 0, ARMS = 1, DRAG_BACK = 2, DRAG_OVER = 3;
	/** Right click held this long (ticks) on a lying log with an empty main hand takes hold of it (as long as a body drag). */
	public static final int GRAB_TICKS = 16;
	/** Left click held this long (ticks) while carrying swings the log; a shorter tap sets it down. Right click under this is a grip change. */
	public static final int SWING_HOLD = 6, TAP_TICKS = 5;
	/** A heave is fully charged after right click has been held this long (ticks) past a tap. */
	public static final int HEAVE_FULL = 16;
	/** How far from the eyes (blocks) a log can be taken hold of. */
	public static final double GRAB_REACH = 4.5;
	/** Everyone shoulders this many logs alone; each step more one more, never past {@link #MOST_ALONE}. */
	static final int BASE_LOGS = 2, MOST_ALONE = 5;
	/** Might for each step (at most {@link #MIGHT_STEPS} of them). */
	static final int MIGHT_STEP = 20, MIGHT_STEPS = 3;
	/** Might from which you still jump, and can swing a log you carry. */
	static final int STRONG_MIGHT = 60;
	/** An ape or a giant: this tall (blocks) or more. A big form (this much bigger than a person) is a step. */
	static final float GIANT_HEIGHT = 3.6F, BIG_SCALE = 1.5F;
	/** At most this many hands on one log: two ends and two along the middle. */
	static final int MOST_HANDS = 4;
	/** Hands on a log at least this far apart along it (blocks): a log shorter than this is one person's. */
	static final float APART = 1.5F;
	/** A pair can't pull it out of anyone's grip this long (ticks) after someone takes hold. */
	static final int JOIN_SETTLE = 20;
	/** In twos: further apart or closer than the log's span by more than this (blocks), whoever pulled away loses grip. */
	static final double PAIR_SLACK = 1.5;
	/** A hand this far (blocks) from where it holds the log is pulled back ({@link #TUG} of the gap a tick); further than {@link #LOSE} it lets go. */
	static final double TUG_FROM = 0.4, TUG = 0.3, LOSE = 2.0;
	static final int TUG_EVERY = 4;
	/** How fast a grip slides along the log to its place (blocks a tick), and how long a lift takes (ticks). */
	static final float SLIDE = 0.35F;
	public static final int LIFT_TICKS = 8;
	/** Walking pace (a share): alone light to at your limit; in twos, 5 logs to {@link #LONG_LOGS}, each helper more, up to the most. */
	static final double CARRY_LIGHT = 0.85, CARRY_FULL = 0.65, PAIR_SHORT = 0.8, PAIR_LONG = 0.5, HELPER = 0.08, PAIR_MOST = 0.9;
	/** Dragging alone: 5 logs to {@link #LONG_LOGS}, each strength step a little quicker, up to the most. */
	static final double DRAG_SHORT = 0.4, DRAG_LONG = 0.15, DRAG_STEP = 0.05, DRAG_MOST = 0.55;
	static final int SHORT_LOGS = 5, LONG_LOGS = 25;
	/** Wind a second (a second's sprint is 1): alone light, alone at your limit, dragging; a heave (full), a swing. Standing still, half. */
	static final float WIND_LIGHT = 0.15F, WIND_FULL = 0.45F, WIND_DRAG = 0.6F, WIND_HEAVE = 1.5F, WIND_SWING = 2.0F;
	/** Winded while dragging: it won't budge for this long (ticks) before you try again. */
	static final int WINDED_TICKS = 20;
	/** A heave: speed (blocks a tick) untouched and fully charged, more per strength step, and its lift. */
	static final double HEAVE_SLOW = 0.25, HEAVE_FAST = 0.7, HEAVE_STEP = 0.15, HEAVE_LIFT = 0.12;
	/** Bumping: a log moving this fast (blocks a tick) where it meets someone strikes them; the push, and a blow's damage. */
	static final double BUMP_PUSH = 0.8, BUMP_HURTS = 0.3;
	static final float BUMP_DAMAGE = 2.0F, BUMP_PER_SPEED = 6.0F;
	static final int BUMP_AGAIN = 10;
	/** A ram: the log moving this fast along itself (blocks a tick) strikes a door; blows to break wood, and iron; time between blows. */
	static final double RAM_SPEED = 0.07;
	static final int RAM_WOOD = 3, RAM_IRON = 6, RAM_AGAIN = 10;
	/** A swing (ticks): drawn back, swept across, brought back (apes and giants). Its sweep (degrees each side). */
	public static final int SWING_WIND = 3, SWING_SWEEP = 6, SWING_BACK = 4;
	public static final float SWING_ARC = 75.0F;
	/** A swing's blow: base, per log, the most; and its knock. */
	static final float SWING_BASE = 4.0F, SWING_PER_LOG = 1.0F, SWING_MOST = 24.0F;
	static final double SWING_KNOCK = 0.6;
	/** Lowering it to the ground once let go of (blocks a tick), and as it falls from a swing. */
	static final double LOWER = 0.2, FALL = 0.4;

	private static final Identifier SLOW = JaymosKingdoms.id("log_carry_pace"), NO_JUMP = JaymosKingdoms.id("log_carry_jump"),
		STEP = JaymosKingdoms.id("log_carry_step");

	// ---- what every screen knows -------------------------------------------------------------------------------------

	/** One hand on a log: whose (entity id), where along the log ({@code t}: blocks from its cut, as a piece's y + 0.5), and how. */
	public record Grip(int id, float t, byte hold) {
		public static final StreamCodec<ByteBuf, Grip> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Grip::id,
			ByteBufCodecs.FLOAT, Grip::t, ByteBufCodecs.BYTE, Grip::hold, Grip::new);
	}

	/** A carried log's hands, and when it was lifted (game time: it rises from where it lay over {@link #LIFT_TICKS}). */
	public record Carried(List<Grip> grips, long liftAt) {
		public static final StreamCodec<ByteBuf, Carried> STREAM_CODEC = StreamCodec.composite(Grip.STREAM_CODEC.apply(ByteBufCodecs.list()),
			Carried::grips, ByteBufCodecs.VAR_LONG, Carried::liftAt, Carried::new);
	}

	/** On a log being carried: its hands. */
	public static final AttachmentType<Carried> CARRIED = AttachmentRegistry.create(JaymosKingdoms.id("log_carried"),
		builder -> builder.syncWith(Carried.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** On whoever holds a log: which (entity id), how, and when a swing of it began (game time, 0 none). */
	public record Holding(int tree, byte hold, long swingAt, boolean giant) {
		public static final StreamCodec<ByteBuf, Holding> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Holding::tree,
			ByteBufCodecs.BYTE, Holding::hold, ByteBufCodecs.VAR_LONG, Holding::swingAt, ByteBufCodecs.BOOL, Holding::giant, Holding::new);
	}

	public static final AttachmentType<Holding> HOLDING = AttachmentRegistry.create(JaymosKingdoms.id("log_holding"),
		builder -> builder.syncWith(Holding.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** What was in a carrier's off hand, put away while they hold a log (kept with them, so a crash loses nothing). */
	public static final AttachmentType<ItemStack> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("log_kept_off_hand"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC));

	/** Player → server: take hold of the log at {@code at} (a block's inside, or a point on {@code entity}, -1 for none). */
	public record Grab(int entity, double x, double y, double z) implements CustomPacketPayload {
		public static final Type<Grab> TYPE = new Type<>(JaymosKingdoms.id("log_grab"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Grab> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.entity);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
		}, buf -> new Grab(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble()));

		@Override
		public Type<Grab> type() {
			return TYPE;
		}
	}

	/** What a carrier does with their log: set it down, change grip, heave it ({@code charge} 0..1), swing it. */
	public static final byte DROP = 0, GRIP = 1, HEAVE = 2, SWING = 3;

	/** Player → server: {@link #DROP}, {@link #GRIP}, {@link #HEAVE} or {@link #SWING}. */
	public record Act(byte act, float charge) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("log_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeByte(p.act);
			buf.writeFloat(p.charge);
		}, buf -> new Act(buf.readByte(), buf.readFloat()));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	// ---- the server's hold on it -------------------------------------------------------------------------------------

	/** A hand on a carried log (server). */
	public static final class Hand {
		final LivingEntity who;
		public float t, target;
		public byte hold;
		/** Wind owed (spent a whole one at a time), and until when dragging is winded. */
		float wind;
		long windedUntil;
		Vec3 lastFeet;

		Hand(LivingEntity who, float t, byte hold) {
			this.who = who;
			this.t = t;
			this.target = t;
			this.hold = hold;
			this.lastFeet = who.position();
		}
	}

	/** A log being carried (server): its hands, where it was last put, its dragged end, the ram and the bumps. */
	public static final class Load {
		public final List<Hand> hands = new ArrayList<>();
		long liftAt;
		@Nullable public Place last;
		@Nullable public Vec3 far;
		boolean changed = true;
		/** When someone last took hold (the hands settle on it a moment before a pair can pull it out of one's grip). */
		long joinedAt;
		/** Let go of: lowered (or, from a swing, falling) to the ground. */
		boolean lowering, falling;
		final Map<BlockPos, Integer> ram = new HashMap<>();
		long ramAt;
		final Map<UUID, Long> bumped = new HashMap<>();
		final Set<UUID> struck = new HashSet<>();

		@Nullable public Hand of(LivingEntity who) {
			for (Hand h : this.hands) {
				if (h.who == who) {
					return h;
				}
			}
			return null;
		}
	}

	/** Where a log lies: its cut's place, its lean and its heading (as {@link FallingTree#turn}). */
	public record Place(Vec3 pos, float lean, float heading) {
	}

	/** Everyone holding a log, and which (to let go of logs that went away under them). */
	private static final Map<LivingEntity, FallingTree> HOLDERS = new WeakHashMap<>();

	private LogCarry() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Grab.TYPE, Grab.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Grab.TYPE, (payload, context) -> grab(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> act(context.player(), payload.act(), payload.charge()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			// a log gone (chopped, burnt, unloaded) out of someone's hands: they let go; an off hand put away comes back
			HOLDERS.entrySet().removeIf(e -> {
				LivingEntity who = e.getKey();
				FallingTree tree = e.getValue();
				if (tree.isAlive() && tree.load != null && tree.load.of(who) != null && who.isAlive()) {
					return false;
				}
				free(who);
				return true;
			});
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(KEPT) && !HOLDERS.containsKey(player) && player.isAlive()) {
					giveBack(player);
				}
			}
		});
		// dying with a log on the shoulder: the off hand comes back first, so it's dropped (or kept) like the rest
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof Player && entity.hasAttached(KEPT)) {
				giveBack(entity);
			}
			return true;
		});
	}

	// ---- how much, how strong ----------------------------------------------------------------------------------------

	/** How many logs {@code who} can carry alone (Andy's pick: 2, one more at Might 20, 40, 60 and for each strength). */
	public static int limit(LivingEntity who) {
		return Math.min(MOST_ALONE, BASE_LOGS + steps(who));
	}

	/** Strength steps: Might 20, 40 and 60, a Strength effect, Packhorse, a Z Fighter, a big form or a big body. */
	static int steps(LivingEntity who) {
		int steps = 0;
		if (who instanceof Player player) {
			steps += Math.min(MIGHT_STEPS, Math.max(0, Stats.value(player, Stats.Stat.MIGHT)) / MIGHT_STEP);
			if (Skills.rank(player, Skills.Perk.PACKHORSE) > 0) {
				steps++;
			}
			if ("zfighter".equals(PowersCompat.power(player))) {
				steps++;
			}
		} else {
			// (folk with no Might of their own: woodcutters, guards and builders carry as Might 40, other grown folk as Might 20)
			steps += LogHauls.folkSteps(who);
		}
		if (who.hasEffect(MobEffects.STRENGTH)) {
			steps++;
		}
		if (who.getScale() >= BIG_SCALE || who.getBbHeight() >= FallingTree.MAN_HEIGHT * BIG_SCALE) {
			steps++;
		}
		return steps;
	}

	/** An ape or a giant: big enough to swing a log again and again. */
	public static boolean giant(LivingEntity who) {
		return who.getBbHeight() >= GIANT_HEIGHT;
	}

	/** Strong enough to jump with a log, and to swing one (once). */
	public static boolean strong(LivingEntity who) {
		return giant(who) || who instanceof Player player && Stats.value(player, Stats.Stat.MIGHT) >= STRONG_MIGHT;
	}

	/** The log's logs along it: the lowest middle, the highest, their mean, and how many ({@code t} as a piece's y + 0.5). */
	public static float[] span(List<FallingTree.Piece> pieces) {
		float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, sum = 0.0F;
		int n = 0;
		for (FallingTree.Piece p : pieces) {
			if (!p.blockState().is(BlockTags.LOGS)) {
				continue;
			}
			float t = p.y() + 0.5F;
			lo = Math.min(lo, t);
			hi = Math.max(hi, t);
			sum += t;
			n++;
		}
		return n == 0 ? new float[] {0.5F, 0.5F, 0.5F, 0} : new float[] {lo, hi, sum / n, n};
	}

	// ---- where it is ---------------------------------------------------------------------------------------------------

	/** The way the log runs (from its cut toward its top) leaning {@code lean} toward {@code heading}. */
	public static Vec3 axis(float lean, float heading) {
		Vector3f v = FallingTree.turn(lean, heading).transform(new Vector3f(0.0F, 1.0F, 0.0F));
		return new Vec3(v.x, v.y, v.z);
	}

	/** A place with its cut at {@code pos} and running along {@code a} (of length 1). */
	static Place along(Vec3 pos, Vec3 a, float headingIfUpright) {
		float lean = (float)(Math.acos(Mth.clamp(a.y, -1.0, 1.0)) * Mth.RAD_TO_DEG);
		double flat = Math.sqrt(a.x * a.x + a.z * a.z);
		float heading = flat < 1.0E-4 ? headingIfUpright : (float)Math.atan2(a.z, a.x);
		return new Place(pos, lean, heading);
	}

	/** The way {@code yaw} (the game's, degrees) faces, level. */
	static Vec3 facing(float yaw) {
		float r = yaw * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(r), 0.0, Mth.cos(r));
	}

	/** To the right of {@code yaw}, level. */
	static Vec3 right(float yaw) {
		float r = yaw * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.cos(r), 0.0, -Mth.sin(r));
	}

	/**
	 * Where {@code who}, standing at {@code feet} facing {@code yaw} (where they look), holds a log held {@code hold}: the middle of
	 * the log block in their grip. A log is a block thick whatever the carrier's size; the carrier's own reach scales.
	 */
	public static Vec3 grip(LivingEntity who, byte hold, Vec3 feet, float yaw) {
		double s = Mth.clamp(who.getBbHeight() / FallingTree.MAN_HEIGHT, 0.4, 30.0);
		Vec3 f = facing(yaw), r = right(yaw);
		return switch (hold) {
			// on the right shoulder, beside the head
			case SHOULDER -> feet.add(0.0, 1.42 * s + 0.5, 0.0).add(r.scale(0.3 * s + 0.45));
			// across the forearms at the waist, just out in front
			case ARMS -> feet.add(0.0, 0.95 * s, 0.0).add(f.scale(0.3 * s + 0.5));
			// both hands on its end at the waist, facing it
			case DRAG_BACK -> feet.add(0.0, 0.8 * s, 0.0).add(f.scale(0.3 * s + 0.5));
			// its end over the shoulder, trailing behind
			default -> feet.add(0.0, 1.3 * s, 0.0).add(f.scale(-(0.15 * s + 0.5)));
		};
	}

	/** Looks up an entity (by id), and where it stands and faces now ({@code partial} into the tick, on a screen). */
	public interface Bodies {
		@Nullable Entity get(int id);

		Vec3 feet(LivingEntity who);

		float yaw(LivingEntity who);
	}

	/**
	 * Where the log held by {@code grips} lies, from where its carriers stand and face: on one carrier's shoulder or arms
	 * (along their facing on the shoulder, across them in the arms), between two ends, or dragged from one end ({@code far}:
	 * where its other end lies, on the server; on a screen, the way it already runs). A swing ({@link Holding#swingAt}) is
	 * drawn back, swept across and (apes and giants) brought back. Null if a hand isn't there to hold it.
	 */
	public static @Nullable Place place(FallingTree tree, List<Grip> grips, Bodies bodies, @Nullable Vec3 far, double time) {
		if (grips.isEmpty()) {
			return null;
		}
		float[] span = span(tree.pieces());
		if (grips.size() == 1) {
			Grip g = grips.get(0);
			if (!(bodies.get(g.id()) instanceof LivingEntity who)) {
				return null;
			}
			Vec3 feet = bodies.feet(who);
			float yaw = bodies.yaw(who);
			Vec3 at = grip(who, g.hold(), feet, yaw);
			if (g.hold() == DRAG_BACK || g.hold() == DRAG_OVER) {
				float farT = g.t() - span[0] <= span[1] - g.t() ? span[1] : span[0];
				Vec3 a;
				if (far != null && far.distanceToSqr(at) > 1.0E-4) {
					Vec3 toFar = far.subtract(at).normalize();
					a = farT >= g.t() ? toFar : toFar.scale(-1.0);
				} else {
					a = axis(tree.lean(), tree.heading());
				}
				return along(at.subtract(a.scale(g.t())), a, tree.heading());
			}
			Vec3 a = g.hold() == ARMS ? right(yaw) : facing(yaw);
			Place carry = along(at.subtract(a.scale(g.t())), a, tree.heading());
			Holding holding = who.getAttached(HOLDING);
			if (holding == null || holding.swingAt() <= 0L) {
				return carry;
			}
			return swing(who, carry, feet, yaw, span, holding, time);
		}
		// in twos (and more): from one end to the other; those along the middle hold where they are
		Grip lo = grips.get(0), hi = grips.get(0);
		for (Grip g : grips) {
			if (g.t() < lo.t()) {
				lo = g;
			}
			if (g.t() > hi.t()) {
				hi = g;
			}
		}
		if (lo == hi || !(bodies.get(lo.id()) instanceof LivingEntity a) || !(bodies.get(hi.id()) instanceof LivingEntity b)) {
			return null;
		}
		Vec3 ga = grip(a, lo.hold(), bodies.feet(a), bodies.yaw(a));
		Vec3 gb = grip(b, hi.hold(), bodies.feet(b), bodies.yaw(b));
		Vec3 d = gb.subtract(ga);
		Vec3 dir = d.lengthSqr() < 1.0E-6 ? facing(bodies.yaw(a)) : d.normalize();
		Vec3 mid = ga.add(gb).scale(0.5);
		return along(mid.subtract(dir.scale((lo.t() + hi.t()) / 2.0)), dir, tree.heading());
	}

	/**
	 * A swing: drawn back over {@link #SWING_WIND} ticks to the right, gripped near its foot; swept {@link #SWING_ARC} each
	 * side across the front over {@link #SWING_SWEEP}; apes and giants bring it back to the shoulder over {@link #SWING_BACK}.
	 */
	private static Place swing(LivingEntity who, Place carry, Vec3 feet, float yaw, float[] span, Holding holding, double time) {
		double k = time - holding.swingAt();
		double s = Mth.clamp(who.getBbHeight() / FallingTree.MAN_HEIGHT, 0.4, 30.0);
		Vec3 hands = feet.add(0.0, 1.15 * s, 0.0).add(facing(yaw).scale(0.25 * s + 0.5));
		float angle;
		double blend;
		if (k < SWING_WIND) {
			blend = k / SWING_WIND;
			angle = SWING_ARC;
		} else if (k < SWING_WIND + SWING_SWEEP) {
			blend = 1.0;
			// (eased: it starts heavy, comes through fast, and slows at the end of its arc)
			double f = (k - SWING_WIND) / SWING_SWEEP;
			angle = (float)Mth.lerp(f * f * (3.0 - 2.0 * f), SWING_ARC, -SWING_ARC);
		} else {
			angle = -SWING_ARC;
			blend = holding.giant() ? 1.0 - Mth.clamp((k - SWING_WIND - SWING_SWEEP) / SWING_BACK, 0.0, 1.0) : 1.0;
		}
		Vec3 f = facing(yaw), r = right(yaw);
		double rad = angle * Mth.DEG_TO_RAD;
		Vec3 out = f.scale(Math.cos(rad)).add(r.scale(Math.sin(rad)));
		// (held by its foot, the rest out ahead, tipped a little down)
		Vec3 a = out.add(0.0, -0.08, 0.0).normalize();
		Place swung = along(hands.subtract(a.scale(span[0])), a, carry.heading());
		return blend(carry, swung, (float)(blend * blend * (3.0 - 2.0 * blend)));
	}

	/** Between two places, {@code w} of the way. */
	public static Place blend(Place from, Place to, float w) {
		if (w <= 0.0F) {
			return from;
		}
		if (w >= 1.0F) {
			return to;
		}
		float dh = Mth.wrapDegrees((to.heading() - from.heading()) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
		return new Place(from.pos().lerp(to.pos(), w), Mth.lerp(w, from.lean(), to.lean()), from.heading() + dh * w);
	}

	/** Where each of its logs' middles would be, placed so. */
	static List<Vec3> logsAt(FallingTree tree, Place place) {
		Quaternionf turn = FallingTree.turn(place.lean(), place.heading());
		List<Vec3> out = new ArrayList<>();
		for (FallingTree.Piece p : tree.pieces()) {
			if (p.blockState().is(BlockTags.LOGS)) {
				Vector3f v = turn.transform(new Vector3f(p.x(), p.y() + 0.5F, p.z()));
				out.add(place.pos().add(v.x, v.y, v.z));
			}
		}
		return out;
	}

	/** Where {@code t} along the log is, placed so. */
	public static Vec3 pointAt(Place place, float t) {
		return place.pos().add(axis(place.lean(), place.heading()).scale(t));
	}

	// ---- taking hold ---------------------------------------------------------------------------------------------------

	private static void grab(ServerPlayer player, Grab payload) {
		if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isSleeping() || HOLDERS.containsKey(player)
			|| !player.getMainHandItem().isEmpty() || Downed.isDowned(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = new Vec3(payload.x(), payload.y(), payload.z());
		Vec3 eye = player.getEyePosition();
		if (at.distanceTo(eye) > GRAB_REACH + 1.5) {
			return;
		}
		FallingTree tree = null;
		Entity aimed = payload.entity() >= 0 ? level.getEntity(payload.entity()) : null;
		if (aimed instanceof FallingTree t && t.isAlive() && t.distanceToSqr(player) < 48.0 * 48.0) {
			tree = t;
		} else if (aimed != null && FelledCompat.isTree(aimed) && aimed.isAlive() && aimed.distanceToSqr(player) < 48.0 * 48.0) {
			// one the Felled mod brought down becomes ours in your hands, as in a giant's
			tree = FelledCompat.adopt(level, aimed);
			if (tree != null) {
				tree.layFlat();
			}
		}
		if (tree == null) {
			tree = carriedAt(level, at);
		}
		if (tree == null) {
			BlockPos pos = BlockPos.containing(at);
			if (SettledTrees.settled(level, pos)) {
				SettledTrees.wake(level, pos);
			}
			FallingTree.LogHit hit = FallingTree.logAt(level, at);
			tree = hit == null ? null : hit.tree();
		}
		if (tree == null) {
			FelledCompat.Cell cell = FelledCompat.logAt(level, at);
			if (cell != null) {
				tree = FelledCompat.adopt(level, cell.tree());
				if (tree != null) {
					tree.layFlat();
				}
			}
		}
		if (tree == null || !take(level, tree, player)) {
			// (nothing to take, or too little room to lift it: a strain and no more)
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOD_STEP, SoundSource.PLAYERS, 0.6F, 0.6F);
		}
	}

	/** A log being carried that has a log within a block of {@code at}; null if none. */
	static @Nullable FallingTree carriedAt(ServerLevel level, Vec3 at) {
		for (FallingTree t : level.getEntitiesOfClass(FallingTree.class, new AABB(at, at).inflate(24.0), t -> t.isAlive() && t.load != null)) {
			if (t.load.last == null) {
				continue;
			}
			for (Vec3 log : logsAt(t, t.load.last)) {
				if (log.distanceToSqr(at) < 1.5 * 1.5) {
					return t;
				}
			}
		}
		return null;
	}

	/**
	 * {@code who} takes hold of {@code tree}: alone, on the shoulder if it's light enough for them, else by its nearer end to
	 * drag; with someone already holding it, where they stand along it (its end, if they're near one: both lift it). False
	 * (and nothing changed) if there's no hold to be had, no room for another pair of hands, or no room to lift it.
	 */
	public static boolean take(ServerLevel level, FallingTree tree, LivingEntity who) {
		if (HOLDERS.containsKey(who) || who.isBaby()) {
			return false;
		}
		Load load = tree.load;
		boolean fresh = load == null;
		Place lying = new Place(tree.position(), tree.lean(), tree.heading());
		if (fresh) {
			if (!tree.liftable()) {
				return false;
			}
			load = new Load();
		} else if (load.hands.size() >= MOST_HANDS || load.of(who) != null || load.lowering || swinging(load)) {
			return false;
		}
		Place now = fresh ? lying : load.last;
		if (now == null) {
			return false;
		}
		float[] span = span(tree.pieces());
		float t;
		if (fresh) {
			t = (float)Mth.clamp(project(now, who.position()), span[0], span[1]);
		} else {
			Float free = freeHold(load, span, project(now, who.position()));
			if (free == null) {
				return false;
			}
			t = free;
		}
		Hand hand = new Hand(who, t, SHOULDER);
		load.hands.add(hand);
		if (fresh) {
			load.liftAt = level.getGameTime();
			tree.startCarry(load);
		}
		arrange(level, tree, load, now);
		if (fresh) {
			// (a lone hand goes straight to where it holds)
			hand.t = hand.target;
		}
		Place next = place(tree, grips(load, true), serverBodies(level), load.far, level.getGameTime());
		if (next == null || blocked(level, tree, next, load)) {
			// lifted alone into a wall: try it across the arms
			if (next != null && load.hands.size() == 1 && hand.hold == SHOULDER) {
				hand.hold = ARMS;
				next = place(tree, grips(load, true), serverBodies(level), load.far, level.getGameTime());
			}
			if (next == null || blocked(level, tree, next, load)) {
				load.hands.remove(hand);
				if (fresh) {
					tree.endCarry();
					tree.restDown();
				} else {
					arrange(level, tree, load, now);
				}
				return false;
			}
		}
		if (fresh) {
			tree.shakeLeaves(level);
			load.last = lying;
		}
		HOLDERS.put(who, tree);
		load.joinedAt = level.getGameTime();
		// the off hand is put away while you hold it
		if (who instanceof Player && !who.getOffhandItem().isEmpty()) {
			who.setAttached(KEPT, who.getOffhandItem().copy());
			who.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		load.changed = true;
		holding(who, tree, hand.hold, 0L);
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 0.9F, 0.7F);
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ROOTED_DIRT_STEP, SoundSource.PLAYERS, 0.7F, 0.8F);
		return true;
	}

	/**
	 * Where along it another pair of hands can hold, standing {@code along} it: its end if they're within a third of its length
	 * of one, else where they stand; never within {@link #APART} of a hand already on it (then the free end furthest from
	 * the others, if there's one). Null if there's no room for them (a log too short for two, or every place taken).
	 */
	static @Nullable Float freeHold(Load load, float[] span, double along) {
		float lo = span[0], hi = span[1], length = hi - lo;
		if (length < APART) {
			return null;
		}
		float t = (float)Mth.clamp(along, lo, hi);
		if (t - lo < length / 3.0F) {
			t = lo;
		} else if (hi - t < length / 3.0F) {
			t = hi;
		}
		if (!crowded(load, t)) {
			return t;
		}
		double mean = 0.0;
		for (Hand h : load.hands) {
			mean += h.t;
		}
		mean /= Math.max(1, load.hands.size());
		float far = Math.abs(lo - mean) >= Math.abs(hi - mean) ? lo : hi, near = far == lo ? hi : lo;
		if (!crowded(load, far)) {
			return far;
		}
		return crowded(load, near) ? null : near;
	}

	private static boolean crowded(Load load, float t) {
		for (Hand h : load.hands) {
			if (Math.abs(h.target - t) < APART) {
				return true;
			}
		}
		return false;
	}

	/** How far from where it runs {@code at} stands (blocks from its cut). */
	static double project(Place place, Vec3 at) {
		Vec3 a = axis(place.lean(), place.heading());
		return at.subtract(place.pos()).dot(a);
	}

	/**
	 * Who holds where. Alone: the middle if it's light enough for them (on the shoulder, or across the arms), else its nearer
	 * end to drag. Two or more: each where they took hold (dragging holds become shoulders once someone else lifts too).
	 */
	static void arrange(ServerLevel level, FallingTree tree, Load load, Place now) {
		float[] span = span(tree.pieces());
		int logs = (int)span[3];
		if (load.hands.size() == 1) {
			Hand h = load.hands.get(0);
			boolean drag = logs > limit(h.who);
			if (drag) {
				if (h.hold != DRAG_BACK && h.hold != DRAG_OVER) {
					// (folk drag it forward over the shoulder, the way they're going; a player walks backwards with it first)
					h.hold = h.who instanceof Player ? DRAG_BACK : DRAG_OVER;
				}
				double along = h.t;
				h.target = Math.abs(along - span[0]) <= Math.abs(span[1] - along) ? span[0] : span[1];
				if (load.far == null) {
					float farT = h.target == span[0] ? span[1] : span[0];
					load.far = pointAt(now, farT);
				}
			} else {
				if (h.hold == DRAG_BACK || h.hold == DRAG_OVER) {
					h.hold = SHOULDER;
				}
				h.target = span[2];
				load.far = null;
			}
		} else {
			load.far = null;
			for (Hand h : load.hands) {
				if (h.hold == DRAG_BACK || h.hold == DRAG_OVER) {
					h.hold = SHOULDER;
				}
				h.target = h.t;
			}
		}
		load.changed = true;
		for (Hand h : load.hands) {
			holding(h.who, tree, h.hold, 0L);
		}
	}

	/** The hands as grips, at their slide ({@code now}) or where they're sliding to. */
	static List<Grip> grips(Load load, boolean target) {
		List<Grip> out = new ArrayList<>(load.hands.size());
		for (Hand h : load.hands) {
			out.add(new Grip(h.who.getId(), target ? h.target : h.t, h.hold));
		}
		return out;
	}

	static Bodies serverBodies(ServerLevel level) {
		return new Bodies() {
			@Override
			public @Nullable Entity get(int id) {
				return level.getEntity(id);
			}

			@Override
			public Vec3 feet(LivingEntity who) {
				return who.position();
			}

			@Override
			public float yaw(LivingEntity who) {
				return who.getYRot();
			}
		};
	}

	private static boolean swinging(Load load) {
		for (Hand h : load.hands) {
			Holding holding = h.who.getAttached(HOLDING);
			if (holding != null && holding.swingAt() > 0L) {
				return true;
			}
		}
		return false;
	}

	private static void holding(LivingEntity who, FallingTree tree, byte hold, long swingAt) {
		Holding was = who.getAttached(HOLDING);
		Holding now = new Holding(tree.getId(), hold, swingAt, giant(who));
		if (!now.equals(was)) {
			who.setAttached(HOLDING, now);
		}
	}

	// ---- what a carrier does -------------------------------------------------------------------------------------------

	public static void act(ServerPlayer player, byte act, float charge) {
		FallingTree tree = HOLDERS.get(player);
		if (tree == null || tree.load == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Load load = tree.load;
		Hand hand = load.of(player);
		if (hand == null || swinging(load)) {
			return;
		}
		switch (act) {
			case DROP -> letGo(level, tree, player);
			case GRIP -> {
				byte was = hand.hold;
				hand.hold = switch (was) {
					case SHOULDER -> ARMS;
					case ARMS -> SHOULDER;
					case DRAG_BACK -> DRAG_OVER;
					default -> DRAG_BACK;
				};
				Place next = place(tree, grips(load, false), serverBodies(level), load.far, level.getGameTime());
				if (next == null || blocked(level, tree, next, load)) {
					hand.hold = was;
					return;
				}
				load.changed = true;
				holding(player, tree, hand.hold, 0L);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOD_STEP, SoundSource.PLAYERS, 0.7F, 0.9F);
			}
			case HEAVE -> heave(level, tree, player, Mth.clamp(charge, 0.0F, 1.0F));
			case SWING -> startSwing(level, tree, player);
			default -> {
			}
		}
	}

	/** {@code who} lets go of their part of it; the rest hold on (and take what they can), or it's lowered to the ground. */
	public static void letGo(ServerLevel level, FallingTree tree, LivingEntity who) {
		Load load = tree.load;
		Hand hand = load == null ? null : load.of(who);
		if (hand == null) {
			return;
		}
		load.hands.remove(hand);
		HOLDERS.remove(who);
		free(who);
		if (load.hands.isEmpty()) {
			load.lowering = true;
		} else if (load.last != null) {
			arrange(level, tree, load, load.last);
		}
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.WOOD_FALL, SoundSource.PLAYERS, 0.8F, 0.8F);
	}

	/** Thrown ahead from the shoulder, further the harder the heave and the stronger the carrier; it strikes whoever it lands on. */
	private static void heave(ServerLevel level, FallingTree tree, ServerPlayer player, float charge) {
		Load load = tree.load;
		if (load == null || load.hands.size() != 1 || load.far != null) {
			return;
		}
		if (!KitchenCompat.spendWind(player, WIND_HEAVE * (0.3F + 0.7F * charge))) {
			// (winded: it barely leaves the shoulder)
			charge *= 0.3F;
		}
		double speed = Mth.lerp(charge, HEAVE_SLOW, HEAVE_FAST) * (1.0 + HEAVE_STEP * steps(player));
		Vec3 v = player.getViewVector(1.0F).multiply(1.0, 0.5, 1.0).normalize().scale(speed).add(0.0, HEAVE_LIFT * (0.5 + charge), 0.0);
		forget(tree);
		FallingTree.hurl(tree, v, 0.0F, player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	private static void startSwing(ServerLevel level, FallingTree tree, ServerPlayer player) {
		Load load = tree.load;
		if (load == null || load.hands.size() != 1 || load.far != null) {
			return;
		}
		if (!strong(player)) {
			// (left click held by one not strong enough to swing it: it's set down)
			letGo(level, tree, player);
			return;
		}
		if (!KitchenCompat.spendWind(player, giant(player) ? WIND_SWING / 2.0F : WIND_SWING)) {
			return;
		}
		load.struck.clear();
		load.hands.get(0).t = load.hands.get(0).target;
		holding(player, tree, load.hands.get(0).hold, level.getGameTime());
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.5F);
	}

	// ---- every tick it's carried ---------------------------------------------------------------------------------------

	/** The carried {@code tree}'s tick (from {@link FallingTree#tick}). */
	static void tick(ServerLevel level, FallingTree tree) {
		Load load = tree.load;
		if (load.lowering) {
			lower(level, tree, load);
			return;
		}
		long time = level.getGameTime();
		for (Iterator<Hand> it = load.hands.iterator(); it.hasNext();) {
			Hand h = it.next();
			if (!holdsOn(level, tree, h)) {
				it.remove();
				HOLDERS.remove(h.who);
				free(h.who);
				load.changed = true;
			}
		}
		if (load.hands.isEmpty()) {
			load.lowering = true;
			return;
		}
		Place before = load.last != null ? load.last : new Place(tree.position(), tree.lean(), tree.heading());
		float[] span = span(tree.pieces());
		int logs = (int)span[3];
		// a light log lifted alone that's grown too heavy (the Strength wore off): dragged now
		if (load.hands.size() == 1 && load.far == null && logs > limit(load.hands.get(0).who)) {
			arrange(level, tree, load, before);
		}
		for (Hand h : load.hands) {
			if (h.t != h.target) {
				h.t = h.t < h.target ? Math.min(h.target, h.t + SLIDE) : Math.max(h.target, h.t - SLIDE);
				load.changed = true;
			}
		}
		boolean drag = load.far != null;
		Hand lone = load.hands.size() == 1 ? load.hands.get(0) : null;
		Holding swingOf = lone == null ? null : lone.who.getAttached(HOLDING);
		boolean swing = swingOf != null && swingOf.swingAt() > 0L;
		if (drag) {
			dragFar(level, tree, load, lone, span, time);
		}
		Place next = place(tree, grips(load, false), serverBodies(level), load.far, time);
		if (next == null) {
			load.lowering = true;
			for (Hand h : List.copyOf(load.hands)) {
				HOLDERS.remove(h.who);
				free(h.who);
			}
			load.hands.clear();
			return;
		}
		// lifting: it rises from where it lay
		float lift = Mth.clamp((float)(time - load.liftAt) / LIFT_TICKS, 0.0F, 1.0F);
		if (lift < 1.0F && load.last != null) {
			next = blend(load.last, next, lift);
		}
		if (load.hands.size() >= 2) {
			ram(level, tree, load, before, next, span);
		}
		boolean stuck = !swing && lift >= 1.0F && blocked(level, tree, next, load);
		if (drag && lone != null && lone.windedUntil > time) {
			stuck = true;
		}
		if (stuck) {
			next = before;
		} else if (lift >= 1.0F || load.last == null) {
			bump(level, tree, load, before, next);
		}
		tree.lay(next);
		load.last = next;
		if (swing) {
			swingTick(level, tree, load, lone, swingOf, next, (int)span[3], time);
			if (tree.load == null || load.lowering) {
				return;
			}
		}
		// hands that walked away from it are pulled back; too far, or a pair pulled apart, they lose it (not while it rises)
		if (lift >= 1.0F && !swing) {
			reach(level, tree, load, next, span);
		}
		if (load.hands.isEmpty()) {
			load.lowering = true;
			return;
		}
		pace(load, logs, drag);
		winds(level, tree, load, logs, drag, time);
		if (load.changed) {
			tree.setAttached(CARRIED, new Carried(grips(load, false), load.liftAt));
			load.changed = false;
		}
		sounds(level, tree, load, next, drag, time);
		for (Hand h : load.hands) {
			h.lastFeet = h.who.position();
		}
	}

	/** Whether {@code h} can still hold on: there, alive, awake, on their feet and their main hand still free. */
	private static boolean holdsOn(ServerLevel level, FallingTree tree, Hand h) {
		LivingEntity who = h.who;
		if (!who.isAlive() || who.isRemoved() || who.level() != level || who.isPassenger() || who.isSleeping() || who.isSpectator()
			|| Downed.isDowned(who) || who.distanceToSqr(tree) > 64.0 * 64.0) {
			return false;
		}
		if (who instanceof Player player && !player.getMainHandItem().isEmpty()) {
			return false;
		}
		Holding holding = who.getAttached(HOLDING);
		return holding != null && holding.tree() == tree.getId();
	}

	/**
	 * Dragged: its far end follows the hand that drags it, like a trailer, resting on the ground. It bumps up a block, no
	 * higher; with more than that in its way (or the dragger winded) it stays.
	 */
	private static void dragFar(ServerLevel level, FallingTree tree, Load load, Hand hand, float[] span, long time) {
		if (hand == null || load.far == null) {
			return;
		}
		if (hand.windedUntil > time) {
			return;
		}
		Vec3 at = grip(hand.who, hand.hold, hand.who.position(), hand.who.getYRot());
		float farT = hand.target == span[0] ? span[1] : span[0];
		double length = Math.abs(farT - hand.t);
		Vec3 far = load.far;
		double dx = far.x - at.x, dz = far.z - at.z;
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (flat < 1.0E-3) {
			return;
		}
		double y = far.y;
		Vec3 next = far;
		for (int i = 0; i < 2; i++) {
			double dy = y - at.y;
			double reach = Math.sqrt(Math.max(0.0, length * length - dy * dy));
			next = new Vec3(at.x + dx / flat * reach, y, at.z + dz / flat * reach);
			Double ground = groundUnder(level, next, far.y);
			if (ground == null) {
				// more than a block up in its way: it won't come
				return;
			}
			y = ground;
		}
		load.far = new Vec3(next.x, y, next.z);
	}

	/**
	 * Where a dragged end's middle rests over {@code at}: half a block over the ground, which may rise a block above
	 * {@code was} (bumped up a step) or fall away; null if what's there is higher than a step.
	 */
	private static @Nullable Double groundUnder(ServerLevel level, Vec3 at, double was) {
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		int cell = Mth.floor(was);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		if (solid(level, pos.set(x, cell, z)) && solid(level, pos.set(x, cell + 1, z))) {
			return null;
		}
		for (int y = cell; y >= cell - 7; y--) {
			if (solid(level, pos.set(x, y, z)) && !solid(level, pos.set(x, y + 1, z))) {
				return y + 1.5;
			}
		}
		return was - 1.0;
	}

	/** Whether a log can't be where {@code pos} is: something solid there (leaves and plants give way). */
	static boolean solid(ServerLevel level, BlockPos pos) {
		BlockState there = level.getBlockState(pos);
		return !there.isAir() && !(there.getBlock() instanceof LeavesBlock) && !there.getCollisionShape(level, pos).isEmpty();
	}

	/** Whether any of its logs, placed so, would be in something solid. */
	static boolean blocked(ServerLevel level, FallingTree tree, Place place, Load load) {
		boolean drag = load.far != null;
		for (Vec3 at : logsAt(tree, place)) {
			BlockPos pos = BlockPos.containing(at);
			if (solid(level, pos)) {
				// (a dragged log rides over the ground under it: only a wall, two blocks high, stops it)
				if (drag && !solid(level, pos.above())) {
					continue;
				}
				return true;
			}
		}
		return false;
	}

	/** Those it meets as it moves are knocked aside, struck if it's moving fast where it meets them. */
	private static void bump(ServerLevel level, FallingTree tree, Load load, Place from, Place to) {
		List<Vec3> was = logsAt(tree, from), now = logsAt(tree, to);
		if (now.isEmpty() || was.size() != now.size()) {
			return;
		}
		AABB all = null;
		for (Vec3 at : now) {
			AABB box = new AABB(at, at).inflate(0.5);
			all = all == null ? box : all.minmax(box);
		}
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, all, e -> e.isAlive() && !e.isSpectator() && load.of(e) == null);
		if (near.isEmpty()) {
			return;
		}
		long time = level.getGameTime();
		LivingEntity by = load.hands.isEmpty() ? null : load.hands.get(0).who;
		for (LivingEntity e : near) {
			AABB body = e.getBoundingBox();
			for (int i = 0; i < now.size(); i++) {
				if (!new AABB(now.get(i), now.get(i)).inflate(0.5).intersects(body)) {
					continue;
				}
				Vec3 move = now.get(i).subtract(was.get(i));
				double speed = Math.sqrt(move.x * move.x + move.z * move.z);
				if (speed < 0.02) {
					continue;
				}
				e.push(move.x / speed * Math.min(speed, 0.5) * BUMP_PUSH, 0.05, move.z / speed * Math.min(speed, 0.5) * BUMP_PUSH);
				e.needsSync = true;
				Long last = load.bumped.get(e.getUUID());
				if (speed >= BUMP_HURTS && (last == null || time - last >= BUMP_AGAIN)) {
					load.bumped.put(e.getUUID(), time);
					e.hurtServer(level, source(level, tree, by), BUMP_DAMAGE + (float)speed * BUMP_PER_SPEED);
					level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
				}
				break;
			}
		}
		if (load.bumped.size() > 32) {
			load.bumped.entrySet().removeIf(e -> time - e.getValue() > BUMP_AGAIN);
		}
	}

	private static DamageSource source(ServerLevel level, FallingTree tree, @Nullable LivingEntity by) {
		if (by instanceof Player player) {
			return level.damageSources().playerAttack(player);
		}
		return by != null ? level.damageSources().mobAttack(by) : level.damageSources().fallingBlock(tree);
	}

	/**
	 * Run along itself into a door, gate or trapdoor by two or more: a blow, and after {@link #RAM_WOOD} ({@link #RAM_IRON}
	 * for iron) it gives. Breaking in is a crime for every player on it where a realm's law holds ({@link Theft#rammed}).
	 */
	private static void ram(ServerLevel level, FallingTree tree, Load load, Place from, Place to, float[] span) {
		long time = level.getGameTime();
		if (time - load.ramAt < RAM_AGAIN || load.hands.stream().noneMatch(h -> h.who instanceof ServerPlayer)) {
			// (only a player's crew rams: folk carrying a log home walk round a shut door, they don't break it in)
			return;
		}
		Vec3 a = axis(to.lean(), to.heading());
		Vec3 midFrom = pointAt(from, span[2]), midTo = pointAt(to, span[2]);
		double along = midTo.subtract(midFrom).dot(a);
		if (Math.abs(along) < RAM_SPEED) {
			return;
		}
		BlockPos pos = null;
		BlockState state = null;
		Vec3 tip = null;
		for (float past : new float[] {0.2F, 0.9F}) {
			Vec3 at = pointAt(to, along > 0.0 ? span[1] + past : span[0] - past);
			for (BlockPos p : new BlockPos[] {BlockPos.containing(at), BlockPos.containing(at).below()}) {
				BlockState there = level.getBlockState(p);
				if ((there.is(BlockTags.DOORS) || there.is(BlockTags.FENCE_GATES) || there.is(BlockTags.TRAPDOORS))
					&& !there.getValueOrElse(BlockStateProperties.OPEN, false)) {
					pos = p;
					state = there;
					tip = at;
					break;
				}
			}
			if (pos != null) {
				break;
			}
		}
		if (pos == null) {
			return;
		}
		boolean iron = state.is(Blocks.IRON_DOOR) || state.is(Blocks.IRON_TRAPDOOR) || !state.is(BlockTags.WOODEN_DOORS)
			&& state.is(BlockTags.DOORS);
		load.ramAt = time;
		int blows = load.ram.merge(pos.immutable(), 1, Integer::sum);
		level.playSound(null, pos, iron ? SoundEvents.ZOMBIE_ATTACK_IRON_DOOR : SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 1.2F, 0.7F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), tip.x, tip.y, tip.z, 12, 0.3, 0.3, 0.3, 0.1);
		level.destroyBlockProgress(tree.getId(), pos, Math.min(9, blows * 10 / (iron ? RAM_IRON : RAM_WOOD)));
		// (the blow throws them back a step)
		for (Hand h : load.hands) {
			h.who.push(-a.x * Math.signum(along) * 0.3, 0.0, -a.z * Math.signum(along) * 0.3);
			h.who.needsSync = true;
			h.who.syncVelocity = true;
		}
		if (blows < (iron ? RAM_IRON : RAM_WOOD)) {
			return;
		}
		load.ram.remove(pos);
		Entity breaker = null;
		for (Hand h : load.hands) {
			if (h.who instanceof ServerPlayer player) {
				Theft.rammed(player, level, pos, state);
				breaker = breaker == null ? player : breaker;
			}
		}
		level.destroyBlockProgress(tree.getId(), pos, -1);
		level.destroyBlock(pos, true, breaker != null ? breaker : load.hands.get(0).who, 512);
		level.playSound(null, pos, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 1.2F, 0.8F);
	}

	/** A swing's blows: everyone its logs sweep through, once each; the strong let it fall as it ends, apes and giants keep it. */
	private static void swingTick(ServerLevel level, FallingTree tree, Load load, Hand hand, Holding holding, Place now, int logs, long time) {
		long k = time - holding.swingAt();
		LivingEntity who = hand.who;
		if (k >= SWING_WIND && k <= SWING_WIND + SWING_SWEEP) {
			float scale = (float)Math.sqrt(Math.max(1.0, who.getBbHeight() / FallingTree.MAN_HEIGHT));
			float damage = Math.min(SWING_MOST, (SWING_BASE + SWING_PER_LOG * logs) * scale);
			Vec3 side = right(who.getYRot()).scale(-1.0);
			for (Vec3 at : logsAt(tree, now)) {
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(0.7),
					e -> e != who && e.isAlive() && !e.isSpectator() && !load.struck.contains(e.getUUID()))) {
					load.struck.add(e.getUUID());
					if (e.hurtServer(level, source(level, tree, who), damage)) {
						e.push(side.x * SWING_KNOCK * scale, 0.25, side.z * SWING_KNOCK * scale);
						e.needsSync = true;
						level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
					}
				}
			}
		}
		if (k == SWING_WIND + SWING_SWEEP && !holding.giant()) {
			// (Andy's pick: the strong swing it once, and it falls from their hands)
			load.hands.remove(hand);
			HOLDERS.remove(who);
			free(who);
			load.lowering = true;
			load.falling = true;
			return;
		}
		if (k >= SWING_WIND + SWING_SWEEP + SWING_BACK) {
			holding(who, tree, hand.hold, 0L);
		}
	}

	/**
	 * Hands pulled back toward where they hold it, and let go past {@link #LOSE}; in twos, whoever pulled away once the two
	 * are more than {@link #PAIR_SLACK} off its span.
	 */
	private static void reach(ServerLevel level, FallingTree tree, Load load, Place place, float[] span) {
		if (load.hands.size() >= 2 && level.getGameTime() - load.joinedAt > JOIN_SETTLE) {
			Hand lo = null, hi = null;
			for (Hand h : load.hands) {
				if (lo == null || h.target < lo.target) {
					lo = h;
				}
				if (hi == null || h.target > hi.target) {
					hi = h;
				}
			}
			if (lo != null && hi != null && lo != hi) {
				Vec3 ga = grip(lo.who, lo.hold, lo.who.position(), lo.who.getYRot());
				Vec3 gb = grip(hi.who, hi.hold, hi.who.position(), hi.who.getYRot());
				double off = ga.distanceTo(gb) - Math.abs(hi.t - lo.t);
				if (Math.abs(off) > PAIR_SLACK) {
					Hand away = lo.who.position().distanceToSqr(lo.lastFeet) >= hi.who.position().distanceToSqr(hi.lastFeet) ? lo : hi;
					letGo(level, tree, away.who);
					return;
				}
			}
		}
		for (Hand h : List.copyOf(load.hands)) {
			Vec3 held = pointAt(place, h.t);
			Vec3 at = grip(h.who, h.hold, h.who.position(), h.who.getYRot());
			Vec3 gap = held.subtract(at);
			double d = Math.sqrt(gap.x * gap.x + gap.z * gap.z);
			if (d > LOSE) {
				letGo(level, tree, h.who);
			} else if (d > TUG_FROM) {
				Vec3 tug = new Vec3(gap.x / d * (d - TUG_FROM) * TUG, 0.0, gap.z / d * (d - TUG_FROM) * TUG);
				if (!(h.who instanceof ServerPlayer carrier)) {
					h.who.push(tug);
					h.who.needsSync = true;
				} else if (carrier.tickCount % TUG_EVERY == 0) {
					// (one pull that ends at the log, then time for it to arrive: pulled every tick they'd be thrown past it)
					carrier.setDeltaMovement(com.jaymoskingdoms.Tug.motion(carrier).add(tug));
					carrier.syncVelocity = true;
				}
			}
		}
	}

	/** Walking pace, jumping and stepping for each hand. */
	private static void pace(Load load, int logs, boolean drag) {
		double longness = Mth.clamp((logs - SHORT_LOGS) / (double)(LONG_LOGS - SHORT_LOGS), 0.0, 1.0);
		for (Hand h : load.hands) {
			double f;
			if (drag) {
				f = Math.min(DRAG_MOST, Mth.lerp(longness, DRAG_SHORT, DRAG_LONG) + DRAG_STEP * steps(h.who));
			} else if (load.hands.size() == 1) {
				int limit = limit(h.who);
				f = limit <= 1 ? CARRY_FULL : Mth.lerp(Mth.clamp((logs - 1) / (double)(limit - 1), 0.0, 1.0), CARRY_LIGHT, CARRY_FULL);
			} else {
				f = Math.min(PAIR_MOST, Mth.lerp(longness, PAIR_SHORT, PAIR_LONG) + HELPER * (load.hands.size() - 2));
			}
			modifier(h.who, Attributes.MOVEMENT_SPEED, SLOW, f - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			if (strong(h.who)) {
				remove(h.who, Attributes.JUMP_STRENGTH, NO_JUMP);
				remove(h.who, Attributes.STEP_HEIGHT, STEP);
			} else {
				modifier(h.who, Attributes.JUMP_STRENGTH, NO_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				modifier(h.who, Attributes.STEP_HEIGHT, STEP, 0.5, AttributeModifier.Operation.ADD_VALUE);
			}
		}
	}

	private static void modifier(LivingEntity who, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation op) {
		AttributeInstance a = who.getAttribute(attribute);
		if (a == null) {
			return;
		}
		AttributeModifier was = a.getModifier(id);
		if (was == null || Math.abs(was.amount() - amount) > 1.0E-3) {
			a.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}

	private static void remove(LivingEntity who, Holder<Attribute> attribute, Identifier id) {
		AttributeInstance a = who.getAttribute(attribute);
		if (a != null && a.hasModifier(id)) {
			a.removeModifier(id);
		}
	}

	/**
	 * Wind, for players: alone more the nearer your limit, dragging more still (only while it moves), in twos the load shared.
	 * Standing still costs half. Winded alone you set it down; winded dragging it won't budge a while; winded in twos your end drops.
	 */
	private static void winds(ServerLevel level, FallingTree tree, Load load, int logs, boolean drag, long time) {
		for (Hand h : List.copyOf(load.hands)) {
			if (!(h.who instanceof ServerPlayer player)) {
				continue;
			}
			boolean moving = player.position().distanceToSqr(h.lastFeet) > 0.0004;
			float rate;
			if (drag) {
				if (!moving) {
					continue;
				}
				rate = WIND_DRAG * (1.0F + Math.max(0, logs - SHORT_LOGS) / 20.0F);
			} else if (load.hands.size() == 1) {
				int limit = limit(player);
				rate = limit <= 1 ? WIND_FULL : Mth.lerp(Mth.clamp((logs - 1) / (float)(limit - 1), 0.0F, 1.0F), WIND_LIGHT, WIND_FULL);
			} else {
				rate = WIND_FULL * Math.min(2.0F, logs / (float)SHORT_LOGS) / load.hands.size();
			}
			if (!moving) {
				rate *= 0.5F;
			}
			h.wind += rate / 20.0F;
			if (h.wind < 1.0F) {
				continue;
			}
			float whole = (float)Math.floor(h.wind);
			h.wind -= whole;
			if (KitchenCompat.spendWind(player, whole)) {
				continue;
			}
			if (drag) {
				h.windedUntil = time + WINDED_TICKS;
			} else {
				letGo(level, tree, player);
			}
		}
	}

	/** Its creak as it's carried, the scrape as it's dragged. */
	private static void sounds(ServerLevel level, FallingTree tree, Load load, Place now, boolean drag, long time) {
		if (drag && load.far != null && time % 8 == 0) {
			Hand h = load.hands.get(0);
			if (h.who.position().distanceToSqr(h.lastFeet) > 0.0004) {
				Vec3 far = load.far;
				BlockPos under = BlockPos.containing(far.x, far.y - 1.0, far.z);
				BlockState ground = level.getBlockState(under);
				level.playSound(null, far.x, far.y, far.z, SoundEvents.ROOTED_DIRT_STEP, SoundSource.BLOCKS, 0.7F, 0.6F);
				if (!ground.isAir()) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), far.x, far.y - 0.4, far.z, 4, 0.3, 0.05, 0.3, 0.05);
				}
			}
		} else if (!drag && time % 50 == tree.getId() % 50) {
			Vec3 mid = pointAt(now, span(tree.pieces())[2]);
			level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.WOOD_STEP, SoundSource.PLAYERS, 0.35F, 0.55F);
		}
	}

	/** Let go of: lowered (or dropped, from a swing) level onto what's under it, where it lies as a fallen tree. */
	private static void lower(ServerLevel level, FallingTree tree, Load load) {
		Carried carried = tree.getAttached(CARRIED);
		if (carried != null && !carried.grips().isEmpty()) {
			// (out of everyone's hands: every screen draws it where the world has it now)
			tree.setAttached(CARRIED, new Carried(List.of(), load.liftAt));
		}
		Place now = load.last != null ? load.last : new Place(tree.position(), tree.lean(), tree.heading());
		double gap = Double.MAX_VALUE;
		for (Vec3 at : logsAt(tree, now)) {
			double floor = floorUnder(level, at);
			if (!Double.isNaN(floor)) {
				gap = Math.min(gap, at.y - 0.5 - floor);
			}
		}
		if (gap == Double.MAX_VALUE) {
			// (nothing under it for a long way: let go over a drop, it falls as any fallen tree with nothing under it does)
			gap = 0.0;
		}
		double step = load.falling ? FALL : LOWER;
		float lean = now.lean() + (90.0F - now.lean()) * 0.4F;
		if (gap <= step + 0.01) {
			Place rest = new Place(now.pos().add(0.0, -Math.max(0.0, Math.min(gap, 8.0)), 0.0), 90.0F, now.heading());
			tree.lay(rest);
			forget(tree);
			tree.restDown();
			level.playSound(null, rest.pos().x, rest.pos().y, rest.pos().z, SoundEvents.WOOD_FALL, SoundSource.BLOCKS, load.falling ? 1.4F : 0.8F, 0.6F);
			return;
		}
		Place next = new Place(now.pos().add(0.0, -step, 0.0), Math.abs(lean - 90.0F) < 0.5F ? 90.0F : lean, now.heading());
		if (load.falling) {
			// (falling from a swing, it strikes whoever is under it as it comes down)
			for (Vec3 at : logsAt(tree, next)) {
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(0.4),
					e -> e.isAlive() && !e.isSpectator() && !load.struck.contains(e.getUUID()))) {
					load.struck.add(e.getUUID());
					e.hurtServer(level, level.damageSources().fallingBlock(tree), BUMP_DAMAGE * 2.0F);
				}
			}
		}
		tree.lay(next);
		load.last = next;
	}

	/** The top of what's solid under {@code at} (within 8 blocks; leaves and plants give way); NaN if nothing is. */
	private static double floorUnder(ServerLevel level, Vec3 at) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(at.x), Mth.floor(at.y), Mth.floor(at.z));
		for (int i = 0; i < 9; i++) {
			if (solid(level, pos)) {
				return pos.getY() + level.getBlockState(pos).getCollisionShape(level, pos).max(net.minecraft.core.Direction.Axis.Y);
			}
			pos.move(0, -1, 0);
		}
		return Double.NaN;
	}

	/** Everyone holding {@code tree} lets go at once (it's thrown, torn away or gone); it's no longer carried. */
	static void forget(FallingTree tree) {
		Load load = tree.load;
		if (load == null) {
			return;
		}
		for (Hand h : load.hands) {
			HOLDERS.remove(h.who);
			free(h.who);
		}
		load.hands.clear();
		tree.endCarry();
	}

	/** {@code who} no longer holds a log: their pace and jump back, their off hand back. */
	static void free(LivingEntity who) {
		who.removeAttached(HOLDING);
		remove(who, Attributes.MOVEMENT_SPEED, SLOW);
		remove(who, Attributes.JUMP_STRENGTH, NO_JUMP);
		remove(who, Attributes.STEP_HEIGHT, STEP);
		giveBack(who);
	}

	/** The off hand put away comes back (into a pack if the hand's been filled since, or at their feet). */
	private static void giveBack(LivingEntity who) {
		ItemStack kept = who.getAttached(KEPT);
		if (kept == null) {
			return;
		}
		who.removeAttached(KEPT);
		if (kept.isEmpty()) {
			return;
		}
		if (who.getOffhandItem().isEmpty()) {
			who.setItemSlot(EquipmentSlot.OFFHAND, kept);
		} else if (who instanceof Player player && !player.getInventory().add(kept)) {
			player.drop(kept, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** Whether {@code who} holds a log now. */
	public static boolean holds(LivingEntity who) {
		return HOLDERS.containsKey(who);
	}

	/** The log {@code who} holds now, or null. */
	public static @Nullable FallingTree held(LivingEntity who) {
		return HOLDERS.get(who);
	}
}
