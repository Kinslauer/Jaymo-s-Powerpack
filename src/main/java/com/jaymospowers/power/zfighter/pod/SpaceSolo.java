package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterRaiders;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.solmere.SolmereThrone;
import com.jaymospowers.wreaths.WreathFlight;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Somebody flying through deep space on a sigil wreath, with no ship round them, and the fights they get into there. They fly among the
 * same raiders, cutters and rocks as the ships do ({@link SpaceField}). Whatever is kept near the middle of their view is locked on to, and
 * then their bolts find it. A raider that keeps its nose on them locks on in its turn, and looses one that follows them: they throw
 * themselves aside at the last moment ({@link #slip}) or take it on their shield of light. What the wreath's moves cost and look like is
 * {@code wreaths.WreathDuel}'s.
 */
public final class SpaceSolo implements Afloat {
	// ---- tuning ----
	/** How far off a ship is seen, a rock or a bolt, and locked on to; and how far it can get before the lock is lost (blocks). */
	static final double VIEW = 900.0, SMALL_VIEW = 420.0, LOCKS = 420.0, LOSES = 520.0;
	/** How near the middle of the view it must be to begin a lock, and to keep one (cosines). */
	static final double BEGINS = Math.cos(Math.toRadians(11.0)), KEEPS = Math.cos(Math.toRadians(28.0)), TAKES = Math.cos(Math.toRadians(4.0));
	/** How long a lock takes (ticks), theirs, and a raider's on them; how much quicker one of those goes than it came. */
	static final int LOCK = 12, THEIR_LOCK = 50;
	static final float EASES = 1.4F;
	/** A bolt of theirs: how much faster than them it goes (blocks a tick), how long for, how hard it turns, and how near is a hit. */
	static final double BOLT_SPEED = 7.0, BOLT_TURN = 0.3, BOLT_NEAR = 2.5;
	static final int BOLT_LIFE = 80;
	/** One that follows them: how fast, and faster by this share of how fast they go, at most; how long it goes on; how hard it turns. */
	static final double SEEKER_SPEED = 3.4, SEEKER_SHARE = 0.6, SEEKER_MOST = 6.0, SEEKER_TURN = 0.16;
	static final int SEEKER_LIFE = 200;
	/** Throwing themselves aside only shakes off one that's this near (blocks). */
	public static final double SLIPS = 130.0;
	/** How near a bolt is to have hit them, and how hard it does. */
	static final double STRUCK = 2.6;
	static final float HURT = 5.0F, SEEKER_HURT = 13.0F;
	/** Raiders find somebody out in the dark about this often (ticks, a base and a spread), this far off, if they aren't going faster than this. */
	static final int FOUND_EVERY = 3600, FOUND_SPREAD = 4200;
	/** How near the raiders' hoard they take it (blocks). */
	static final double TAKES_AT = 8.0;
	static final double FOUND_AT = 380.0, FOUND_SLOWER = 5.0;

	final ServerPlayer player;
	private Vec3 at, going = Vec3.ZERO;
	/** What they're locking on to, and for how long now. */
	private @Nullable SpaceBody mark;
	private int held;
	/** How near a raider is to a lock on them (0 to 1), and which had its nose on them this tick. */
	private float marked;
	private @Nullable SpaceBody marker;
	private int found = -1;
	private boolean told;

	private SpaceSolo(ServerPlayer player) {
		this.player = player;
		this.at = middle(player);
	}

	/**
	 * Server to client, each tick there's anything near: what is out there, the id of what they're locking on to (-1: nothing) and how far
	 * the lock has got, how far a raider's lock on them has, and whether one that follows them is near enough to dodge.
	 */
	public record Near(List<PodFlight.Obj> objs, int mark, float lock, float marked, boolean dodge) implements CustomPacketPayload {
		public static final Type<Near> TYPE = new Type<>(JaymosPowers.id("space_solo"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Near> CODEC = CustomPacketPayload.codec((p, buf) -> {
			PodFlight.write(buf, p.objs);
			buf.writeVarInt(p.mark + 1);
			buf.writeFloat(p.lock);
			buf.writeFloat(p.marked);
			buf.writeBoolean(p.dodge);
		}, buf -> new Near(PodFlight.read(buf), buf.readVarInt() - 1, buf.readFloat(), buf.readFloat(), buf.readBoolean()));

		@Override
		public Type<Near> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Near.TYPE, Near.CODEC);
	}

	private static Vec3 middle(ServerPlayer player) {
		return player.position().add(0.0, player.getBbHeight() * 0.55, 0.0);
	}

	private static boolean out(ServerPlayer player) {
		return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isPassenger() && player.level().dimension() == SpaceFlight.DEEP_SPACE
			&& WreathFlight.flying(player);
	}

	/** Whoever is out there on a wreath this tick, in {@code field}. */
	static void gather(ServerLevel space, SpaceField field) {
		field.solos.removeIf(solo -> !out(solo.player) || solo.player.level() != space);
		for (ServerPlayer player : space.players()) {
			if (out(player) && of(player) == null) {
				field.solos.add(new SpaceSolo(player));
			}
		}
	}

	static @Nullable SpaceSolo of(ServerPlayer player) {
		for (SpaceSolo solo : SpaceField.FIELD.solos) {
			if (solo.player == player) {
				return solo;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- where they are

	@Override
	public Vec3 shipPos() {
		return this.at;
	}

	@Override
	public Vec3 velocity() {
		return this.going;
	}

	@Override
	public Vec3 nose() {
		return this.player.getLookAngle();
	}

	@Override
	public boolean throned() {
		return SolmereThrone.holds(this.player);
	}

	// ---------------------------------------------------------------- every tick

	/** Before what is out there moves. */
	void begin(SpaceField field) {
		Vec3 now = middle(this.player), step = now.subtract(this.at);
		// (brought somewhere else: that wasn't flying; and where they are comes in fits and starts, so it's evened out)
		this.going = step.length() > 30.0 ? Vec3.ZERO : this.going.lerp(step, 0.4);
		this.at = now;
		this.marker = null;
		mark(field);
		found(field);
	}

	/** Whether {@code b} is a ship they may fight: a raider, the Solmeri's raid ship and hers, or a cutter that has come for them. */
	private boolean foe(SpaceBody b) {
		return !b.done && (b.kind == PodFlight.RAIDER || b.kind == PodFlight.LINER || b.kind == PodFlight.BREACHER || b.kind == PodFlight.RAID_SHIP && b.look == RaidShips.FLYING
			|| b.kind == PodFlight.CUTTER && b.after == this);
	}

	/** How near the middle of their view {@code b} is (a cosine), a big ship nearer than a small one; less than -1 past {@code range}. */
	private double toward(SpaceBody b, double range) {
		Vec3 rel = b.pos().subtract(this.at);
		double d = rel.length();
		if (d > range + b.r || !FarShore.together(b.pos(), this.at)) {
			return -2.0;
		}
		double off = Math.acos(Math.max(-1.0, Math.min(1.0, rel.dot(nose()) / Math.max(0.01, d))));
		return Math.cos(Math.max(0.0, off - Math.atan2(b.r, d)));
	}

	private void mark(SpaceField field) {
		if (this.mark != null && (!foe(this.mark) || toward(this.mark, LOSES) < KEEPS)) {
			this.mark = null;
		}
		SpaceBody best = null;
		double near = BEGINS;
		for (SpaceBody b : field.bodies) {
			if (foe(b) && toward(b, LOCKS) > near) {
				near = toward(b, LOCKS);
				best = b;
			}
		}
		// (another put right in the middle takes its place)
		if (best != null && best != this.mark && (this.mark == null || near > TAKES && toward(this.mark, LOSES) < BEGINS)) {
			this.mark = best;
			this.held = 0;
		}
		this.held = this.mark == null ? 0 : Math.min(LOCK, this.held + 1);
	}

	private void found(SpaceField field) {
		if (this.player.isCreative() || Hollow.over(this.at) || RaidShips.byWorld(this.at) || !ZFighterRaiders.raids(this.player)) {
			return;
		}
		if (this.found < 0) {
			this.found = FOUND_EVERY + field.random.nextInt(FOUND_SPREAD);
		}
		if (this.found > 0) {
			this.found--;
		} else if (this.going.length() < FOUND_SLOWER && !field.raidersBy(this.at, VIEW)) {
			this.found = -1;
			hunted(field, 1 + field.random.nextInt(3));
		}
	}

	/** {@code many} raiders come out of the dark for them, a chief with three. */
	void hunted(SpaceField field, int many) {
		double a = field.random.nextDouble() * Math.PI * 2.0;
		Vec3 from = this.at.add(Math.cos(a) * FOUND_AT, (field.random.nextDouble() - 0.5) * 120.0, Math.sin(a) * FOUND_AT);
		for (int i = 0; i < many; i++) {
			field.raider(from.add(i * 40.0, i % 2 * 24.0, 0.0), i == 2);
		}
	}

	/** {@code b} has its nose on them, near enough to shoot. */
	void marked(SpaceBody b) {
		this.marker = b;
	}

	/** After what is out there has moved: a raider's lock comes or goes, and they're told what they see. */
	void end(ServerLevel space, SpaceField field) {
		if (this.marker != null) {
			this.marked = Math.min(1.0F, this.marked + 1.0F / THEIR_LOCK);
			if (this.marked >= 1.0F) {
				this.marked = 0.0F;
				seeker(space, field, this.marker);
			}
		} else {
			this.marked = Math.max(0.0F, this.marked - EASES / THEIR_LOCK);
		}
		boolean dodge = false;
		List<PodFlight.Obj> objs = new ArrayList<>();
		for (SpaceBody b : field.bodies) {
			if (b.done && b.kind != PodFlight.WRECK) {
				continue;
			}
			double off = b.pos().distanceTo(this.at) - b.r;
			dodge |= b.seeks == this && off < SLIPS;
			if (b.kind == PodFlight.WRECK && b.look == SpaceSignals.LOOK_HOARD && !b.done && off < TAKES_AT) {
				// (what the raiders had by their rock: there's nothing to strip, only to take)
				b.done = true;
				PodLoot.hoard(this.player, field.random);
				MagicFx.blast(space, b.pos(), 2.0F, PodSpace.CANNON_RGB);
			}
			boolean small = b.kind == PodFlight.ROCK || b.kind == PodFlight.BOLT;
			if ((small ? off < SMALL_VIEW : off < VIEW || b.kind == PodFlight.LINER) && FarShore.together(b.pos(), this.at)) {
				objs.add(b.seen(this));
			}
		}
		// (and the raiders' rocks and the wrecks that stay put)
		for (int i = 0; i < SpacePlaces.ALL.size(); i++) {
			SpacePlaces.Place place = SpacePlaces.ALL.get(i);
			Vec3 centre = place.centre();
			if (place.r() > 0.0 && place.kind() != SpacePlaces.Kind.HULK && centre.distanceTo(this.at) < VIEW && FarShore.together(centre, this.at)) {
				objs.add(new PodFlight.Obj(-1 - i, PodFlight.PLACE, (float) centre.x, (float) centre.y, (float) centre.z, (float) place.r(), 1.0F, i + 1));
			}
		}
		if ((!objs.isEmpty() || this.told) && ServerPlayNetworking.canSend(this.player, Near.TYPE)) {
			ServerPlayNetworking.send(this.player, new Near(objs, this.mark == null ? -1 : this.mark.id, this.held / (float) LOCK, this.marked, dodge));
		}
		this.told = !objs.isEmpty();
	}

	// ---------------------------------------------------------------- what comes at them

	private void seeker(ServerLevel space, SpaceField field, SpaceBody from) {
		SpaceBody bolt = field.add(PodFlight.BOLT, from.x, from.y, from.z, 2.4);
		bolt.drift(this.at.subtract(from.pos()).normalize().scale(Math.min(SEEKER_MOST, SEEKER_SPEED + this.going.length() * SEEKER_SHARE)));
		bolt.life = SEEKER_LIFE;
		bolt.seeks = this;
		space.playSound(null, from.x, from.y, from.z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 2.0F, 0.6F);
	}

	/** A bolt that isn't a friend's, this tick: whether it hit them. */
	boolean struck(ServerLevel space, SpaceBody bolt) {
		Vec3 to = bolt.pos(), from = to.subtract(bolt.vx, bolt.vy, bolt.vz);
		if (off(this.at, from.subtract(this.going), to) > STRUCK) {
			return false;
		}
		bolt.done = true;
		MagicFx.blast(space, this.at, bolt.seeks == this ? 4.0F : 2.0F, PodSpace.BOLT_RGB);
		space.playSound(null, this.at.x, this.at.y, this.at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.8F, 1.4F);
		this.player.hurtServer(space, space.damageSources().explosion(null, null), bolt.seeks == this ? SEEKER_HURT : HURT);
		return true;
	}

	/** How near {@code at} is to the line from {@code a} to {@code b}. */
	static double off(Vec3 at, Vec3 a, Vec3 b) {
		Vec3 way = b.subtract(a);
		double long2 = way.lengthSqr(), t = long2 < 1.0E-6 ? 0.0 : Math.max(0.0, Math.min(1.0, at.subtract(a).dot(way) / long2));
		return at.distanceTo(a.add(way.scale(t)));
	}

	/** {@code b} turned toward {@code to}, by {@code share} of the way, as fast as it goes. */
	static void turn(SpaceBody b, Vec3 to, double share) {
		Vec3 way = new Vec3(b.vx, b.vy, b.vz), want = to.subtract(b.pos());
		double pace = way.length();
		if (want.lengthSqr() < 1.0E-4 || pace < 1.0E-4) {
			return;
		}
		Vec3 now = way.scale(1.0 / pace).lerp(want.normalize(), share);
		b.drift(now.lengthSqr() < 1.0E-4 ? way : now.normalize().scale(pace));
	}

	// ---------------------------------------------------------------- the wreath's moves

	/** Whether {@code player} is out there on a wreath, where the ships fight. */
	public static boolean fights(ServerPlayer player) {
		return of(player) != null;
	}

	/** Throws a bolt of {@code strength} from each hand, in the wreath's own light ({@code wreath}: its ordinal), after what they're locked on to or straight ahead. False when they aren't out there. */
	public static boolean bolts(ServerPlayer player, int wreath, float strength) {
		SpaceSolo solo = of(player);
		if (solo == null) {
			return false;
		}
		Vec3 look = solo.nose(), side = look.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		for (int hand = -1; hand <= 1; hand += 2) {
			Vec3 from = solo.at.add(look.scale(1.6)).add(side.scale(hand * 0.9));
			SpaceBody bolt = SpaceField.FIELD.add(PodFlight.BOLT, from.x, from.y, from.z, 1.5);
			// (out to each side, and in on it)
			bolt.drift(look.scale(BOLT_SPEED + solo.going.length()).add(side.scale(hand * (solo.locked() ? 1.4 : 0.0))));
			bolt.life = BOLT_LIFE;
			bolt.friend = true;
			bolt.look = wreath + 1;
			bolt.hp = strength;
			bolt.by = player;
			bolt.finds = solo.locked() ? solo.mark : null;
		}
		return true;
	}

	private boolean locked() {
		return this.mark != null && this.held >= LOCK;
	}

	/** Throwing themselves aside: a raider's lock is broken, and one near enough to be dodged goes by. How many did. */
	public static int slip(ServerPlayer player) {
		SpaceSolo solo = of(player);
		if (solo == null) {
			return 0;
		}
		solo.marked = 0.0F;
		int many = 0;
		for (SpaceBody b : SpaceField.FIELD.bodies) {
			if (b.seeks == solo && !b.done && b.pos().distanceTo(solo.at) < SLIPS) {
				b.seeks = null;
				b.life = Math.min(b.life, 60);
				many++;
			}
		}
		return many;
	}

	/** The wreath's beam from {@code from} to {@code to} on the ships out there, {@code amount} of it. */
	public static void beam(ServerPlayer player, Vec3 from, Vec3 to, float amount) {
		SpaceSolo solo = of(player);
		if (solo == null) {
			return;
		}
		for (SpaceBody b : List.copyOf(SpaceField.FIELD.bodies)) {
			if (solo.foe(b) && off(b.pos(), from, to) < b.r) {
				MagicFx.blast(player.level(), b.pos(), 1.5F, PodSpace.CANNON_RGB);
				SpaceField.FIELD.wounded(player.level(), b, amount, player);
			}
		}
	}

	/** An op's test: {@code many} raiders come for {@code player} now. False when they aren't out there on a wreath. */
	public static boolean raidersNow(ServerPlayer player, int many) {
		SpaceSolo solo = of(player);
		if (solo == null) {
			return false;
		}
		solo.hunted(SpaceField.FIELD, many);
		return true;
	}

	/** One of their bolts, this tick: after what it was thrown at, or whatever it meets. */
	static void flies(ServerLevel space, SpaceField field, SpaceBody bolt) {
		if (bolt.finds != null && bolt.finds.done) {
			bolt.finds = null;
		}
		if (bolt.finds != null) {
			turn(bolt, bolt.finds.pos().add(bolt.finds.vx, bolt.finds.vy, bolt.finds.vz), BOLT_TURN);
		}
		Vec3 from = bolt.pos();
		bolt.x += bolt.vx;
		bolt.y += bolt.vy;
		bolt.z += bolt.vz;
		SpaceSolo solo = bolt.by == null ? null : of(bolt.by);
		if (--bolt.life <= 0 || solo == null) {
			bolt.done = true;
			return;
		}
		for (SpaceBody b : field.bodies) {
			if (b != bolt && solo.foe(b) && off(b.pos(), from, bolt.pos()) < b.r + BOLT_NEAR) {
				bolt.done = true;
				MagicFx.blast(space, b.pos(), 2.0F, PodSpace.CANNON_RGB);
				field.wounded(space, b, bolt.hp, bolt.by);
				return;
			}
		}
	}
}
