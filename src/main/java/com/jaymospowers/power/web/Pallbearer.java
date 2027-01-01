package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.BossBars;
import com.jaymospowers.core.GiantTrample;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.web.pall.PallBody;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The Pallbearer (Andy's pick, 2026-12-30: "when he comes down to fight, something about 100 blocks tall comes over the hill wearing the
 * black"): a faceless giant the {@link ReefKing} keeps, {@link PallBody#HEIGHT} blocks tall in black plates. It comes only on the last
 * nights, once the sky is all shut, and walks beside him.
 * <ul>
 * <li><b>Its feet</b> stay where they're planted ({@link PallBody}), and each step breaks what stands under it: plants, fences, trees and
 * houses ({@link #tramples}), where mobs may break things. What holds something (a chest, a barrel) is left.</li>
 * <li><b>The stamp</b>: a foot goes up over a marked place and comes down, and a ring runs out from it that throws down whoever it meets on
 * the ground ({@link #RING}): a jump clears it. <b>The swat</b>: whoever is up in the air within its reach is knocked out of it, and off
 * whatever they ride.</li>
 * <li><b>Bringing it down</b>: only its ankles and knees can be hurt ({@link PallJoint}); light, lightning and a loud noise hurt it twice as
 * much. With one knee broken it limps, with both it's down on them for {@link #DOWN}, and gets up again.</li>
 * <li><b>Walking it</b>: while it's down a Tinkerer or anybody with nanites in them can put a hand on its chest and climb in. For
 * {@link #WALKED} it goes where they go, stamps and swats for them, and then the black falls off it and it comes apart. It comes apart at
 * once if he's beaten or the sky breaks.</li>
 * </ul>
 * There's never more than one, it's never saved, and with him still up after a restart it comes again.
 */
public class Pallbearer extends Entity {
	// ---- tuning ----
	/** What each leg takes before its knee breaks, what it has when it gets up again, and the most one blow does it. */
	static final float LEG = 420.0F, AGAIN = 0.6F, MOST = 90.0F;
	/** A blow on an ankle does this much of what it does a knee; light, lightning and noise do this much more; a loud noise by itself does this. */
	static final float ANKLE = 0.6F, TWICE = 2.0F, NOISE = 22.0F;
	/** How fast it goes while a foot's in the air (blocks a tick), limping, and how fast it turns (degrees a tick). */
	static final double SPEED = 0.42, LIMPS = 0.6;
	static final float TURNS = 1.1F;
	/** A step (ticks), and how long it stands between two. */
	public static final int STEP = 30, STANDS = 5;
	/** The stamp: up, and down (ticks); how wide the foot falls and how far the ring runs (blocks); their blows. */
	public static final int LIFTS = 32, FALLS = 6;
	static final double UNDER = 10.0, RING = 32.0;
	static final float UNDER_BLOW = 24.0F, RING_BLOW = 5.0F, STEP_BLOW = 12.0F;
	/** How fast the ring runs (blocks a tick), and how high over it you have to be. */
	static final double RUNS = 2.3, CLEARS = 0.9;
	/** The swat: drawn back, through and home again (ticks); how far it reaches, how near the hand strikes, its blow. */
	public static final int DRAWN = 20, THROUGH = 9, HOME = 16;
	static final double REACH = 62.0, PALM = 9.0;
	static final float SWAT_BLOW = 14.0F;
	/** Between two of its moves, and the same for whoever walks it (ticks). */
	static final int RESTS = 130, RESTS_WALKED = 44;
	/** Going down and getting up (ticks); how long it's down; how long it's walked; and how long it takes to come apart. */
	public static final int SINKS = 44, RISES = 60, APART = 90;
	static final int DOWN = 3600, WALKED = 3600;
	/** How far off it comes from (blocks), how far from him it goes, and how near whoever it's after it stands. */
	static final double FROM = 112.0, LEAST = 48.0, LEASH = 70.0, STANDS_OFF = 16.0;
	/** A step breaks this many blocks at the most, this high over the ground; nothing this hard. */
	static final int BREAKS = 420, TRAMPLES_UP = 15;
	static final float HARDEST = 50.0F;
	private static final double FOOT_WIDE = 6.0, FOOT_BACK = 7.0, FOOT_FRONT = 17.0;
	private static final int RED = 0xE02234;

	public static final int WALK = 0, STAMP = 1, SWAT = 2, KNEEL = 3, RISE = 4, COMES_APART = 5;

	public static EntityType<Pallbearer> TYPE;
	public static EntityType<PallJoint> JOINT;

	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Pallbearer.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SIDE = SynchedEntityData.defineId(Pallbearer.class, EntityDataSerializers.INT);
	/** Which knees are broken (1 the left, 2 the right). */
	private static final EntityDataAccessor<Integer> BROKEN = SynchedEntityData.defineId(Pallbearer.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Vector3fc> LEFT = SynchedEntityData.defineId(Pallbearer.class, EntityDataSerializers.VECTOR3);
	private static final EntityDataAccessor<Vector3fc> RIGHT = SynchedEntityData.defineId(Pallbearer.class, EntityDataSerializers.VECTOR3);
	private static final EntityDataAccessor<Vector3fc> SWATS = SynchedEntityData.defineId(Pallbearer.class, EntityDataSerializers.VECTOR3);

	/** From whoever's walking it: 0 a stamp, 1 a swat. */
	public record Bids(int move) implements CustomPacketPayload {
		public static final Type<Bids> TYPE = new Type<>(JaymosPowers.id("pallbearer_bids"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Bids> CODEC = StreamCodec.of((buf, bids) -> buf.writeByte(bids.move), buf -> new Bids(buf.readByte()));

		@Override
		public Type<Bids> type() {
			return TYPE;
		}
	}

	// ---- both sides: how it stands ----
	/** Each foot: where it's from and going to (in the world), and how long it has been on its way; one that's down has been {@link #STEP} or more. */
	private final Vector3f[] from = {new Vector3f(), new Vector3f()}, to = {new Vector3f(), new Vector3f()};
	private final int[] moved = {1000, 1000};
	/** How high each foot goes this time (blocks), and for how long. */
	private final float[] lifts = new float[2];
	private final int[] takes = {STEP, STEP};
	public int stateTicks;
	private final PallBody.Stance stance = new PallBody.Stance();
	private final PallBody body = new PallBody();

	// ---- the server's ----
	private final PallJoint[] joints = new PallJoint[PallJoint.MANY];
	private final float[] leg = {LEG, LEG};
	private final Set<Integer> struck = new HashSet<>();
	private @Nullable ServerBossEvent bar;
	private @Nullable Vec3 goal, ring;
	private double ringAt;
	private int rests = 60, stands, left, noisy, lonely, next;
	/** Somebody has walked it, or is: once they're done it's done. */
	private boolean spent, stale;
	/** It came with him, so it goes when he does (an operator's own stays). */
	private boolean his;
	private @Nullable Mob king;

	public Pallbearer(EntityType<? extends Pallbearer> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	static void register() {
		var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, JaymosPowers.id("pallbearer"));
		// (not noSave: the game lets nobody ride what couldn't be saved. shouldBeSaved keeps it out of the world's own files)
		TYPE = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<Pallbearer>of(Pallbearer::new, net.minecraft.world.entity.MobCategory.MISC).fireImmune().sized(2.0F, 4.0F).clientTrackingRange(24).updateInterval(1).build(key));
		var joint = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, JaymosPowers.id("pallbearer_joint"));
		JOINT = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE, joint,
			EntityType.Builder.<PallJoint>of(PallJoint::new, net.minecraft.world.entity.MobCategory.MISC).noSave().noSummon().fireImmune().sized(PallJoint.WIDE, PallJoint.HIGH).clientTrackingRange(12)
				.updateInterval(1).build(joint));
		net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry.register(JOINT, PallJoint.createAttributes());
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Bids.TYPE, Bids.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Bids.TYPE, (bids, context) -> {
			if (context.player().getVehicle() instanceof Pallbearer giant) {
				giant.bid(context.player(), bids.move());
			}
		});
	}

	// ---- its coming and going ----------------------------------------------------------------------------------------

	/** The one that's up on {@code level}, or null. */
	static @Nullable Pallbearer on(ServerLevel level) {
		for (Pallbearer giant : level.getEntities(TYPE, giant -> !giant.isRemoved())) {
			return giant;
		}
		return null;
	}

	/** (Once a second under the black.) With him down here and no sky left, it comes to him. */
	static void look(ServerLevel home) {
		Mob king = BlackShell.over(home.getServer()) < 1.0F ? null : ReefKing.himself(home);
		if (king != null && !king.hasAttached(ReefKing.BORNE) && on(home) == null) {
			comes(home, king);
		}
	}

	/** It comes over the hill to {@code king}: from the highest ground there is, far off. Null if none of that land is about. */
	static @Nullable Pallbearer comes(ServerLevel level, Mob king) {
		Vec3 best = null;
		double high = Double.NEGATIVE_INFINITY;
		double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
		for (double off = FROM; off >= LEAST && best == null; off -= 16.0) {
			for (int i = 0; i < 12; i++) {
				double a = turn + i * Math.PI / 6.0;
				BlockPos at = BlockPos.containing(king.getX() + Math.cos(a) * off, king.getY(), king.getZ() + Math.sin(a) * off);
				if (!level.isPositionEntityTicking(at)) {
					continue;
				}
				double y = earth(level, at.getX(), at.getZ(), king.getY());
				if (y > high) {
					high = y;
					best = new Vec3(at.getX() + 0.5, y, at.getZ() + 0.5);
				}
			}
		}
		Pallbearer giant = best == null ? null : raise(level, best, king.position());
		if (giant != null) {
			giant.king = king;
			giant.his = true;
			for (ServerPlayer player : level.players()) {
				if (player.position().distanceTo(king.position()) < 160.0) {
					level.playSound(null, player.getX(), player.getY() + 10.0, player.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 4.0F, 0.5F);
				}
			}
		}
		return giant;
	}

	/** One gets up off its knees at {@code at}, facing {@code facing}. */
	static @Nullable Pallbearer raise(ServerLevel level, Vec3 at, Vec3 facing) {
		Pallbearer giant = TYPE.create(level, EntitySpawnReason.EVENT);
		if (giant == null) {
			return null;
		}
		float yaw = (float) (Mth.atan2(facing.z - at.z, facing.x - at.x) * Mth.RAD_TO_DEG) - 90.0F;
		giant.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		for (int side = 0; side < 2; side++) {
			Vec3 home = giant.home(side, at, yaw, 0.0);
			giant.plant(side, new Vec3(home.x, earth(level, home.x, home.z, at.y), home.z));
		}
		giant.state(RISE);
		return level.addFreshEntity(giant) ? giant : null;
	}

	/** He's beaten, or the sky has broken: it comes apart where it stands. */
	static void over(ServerLevel level) {
		Pallbearer giant = on(level);
		if (giant != null) {
			giant.ends(level);
		}
	}

	private void ends(ServerLevel level) {
		if (this.state() == COMES_APART) {
			return;
		}
		this.spent = true;
		if (this.king != null) {
			this.king.setAttached(ReefKing.BORNE, true);
		}
		for (Entity on : java.util.List.copyOf(this.getPassengers())) {
			on.stopRiding();
			this.lowers(on);
		}
		this.state(COMES_APART);
		this.sound(SoundEvents.WARDEN_DEATH, 6.0F, 0.45F);
		this.sound(SoundEvents.SHIELD_BREAK.value(), 6.0F, 0.4F);
		Vec3 middle = this.position().add(0.0, PallBody.HEIGHT * 0.6, 0.0);
		MagicFx.blast(level, middle, 26.0F, ReefKing.BLACK, 24);
		MagicFx.shardBurst(level, middle, 18, 26.0F, 3.0F, ReefKing.BLACK, 60);
		Shakes.around(level, this.position(), 140.0, 1.2F);
	}

	/** Somebody who was up in it comes down softly. */
	private void lowers(Entity on) {
		on.resetFallDistance();
		if (on instanceof LivingEntity body) {
			body.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 600, 0, false, false));
		}
	}

	// ---- its stance (both sides) --------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(STATE, RISE);
		builder.define(SIDE, 0);
		builder.define(BROKEN, 0);
		builder.define(LEFT, new Vector3f());
		builder.define(RIGHT, new Vector3f());
		builder.define(SWATS, new Vector3f());
	}

	public int state() {
		return this.entityData.get(STATE);
	}

	/** The foot or the hand it's using (0 the left). */
	public int side() {
		return this.entityData.get(SIDE);
	}

	private void state(int state) {
		this.entityData.set(STATE, state);
		this.stateTicks = 0;
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (!this.level().isClientSide()) {
			return;
		}
		if (STATE.equals(accessor)) {
			this.stateTicks = 0;
		} else if (LEFT.equals(accessor) || RIGHT.equals(accessor)) {
			int side = LEFT.equals(accessor) ? 0 : 1;
			Vector3f at = new Vector3f(this.entityData.get(side == 0 ? LEFT : RIGHT));
			if (this.to[side].lengthSquared() == 0.0F || this.to[side].distanceSquared(at) > 90.0F * 90.0F) {
				this.from[side].set(at);
				this.to[side].set(at);
				this.moved[side] = 1000;
			} else {
				this.sets(side, at, this.state() == STAMP && side == this.side());
			}
		}
	}

	/** Foot {@code side} sets off for {@code at}. */
	private void sets(int side, Vector3f at, boolean stamp) {
		this.from[side].set(this.foot(side, 0.0F));
		this.to[side].set(at);
		this.moved[side] = 0;
		this.takes[side] = stamp ? LIFTS + FALLS : STEP;
		this.lifts[side] = stamp ? 30.0F : 8.0F;
	}

	/** (The server.) Foot {@code side} is down at {@code at}, without a step to it. */
	private void plant(int side, Vec3 at) {
		Vector3f there = at.toVector3f();
		this.from[side].set(there);
		this.to[side].set(there);
		this.moved[side] = 1000;
		this.entityData.set(side == 0 ? LEFT : RIGHT, new Vector3f(there));
	}

	private boolean swinging(int side) {
		return this.moved[side] < this.takes[side];
	}

	/** Where foot {@code side} is, in the world. */
	private Vector3f foot(int side, float partial) {
		float t = this.moved[side] + partial;
		if (t >= this.takes[side]) {
			return new Vector3f(this.to[side]);
		}
		boolean stamp = this.takes[side] != STEP;
		float along, up;
		if (stamp) {
			// up slowly over the place, and down hard
			along = ease(Math.min(1.0F, t / (LIFTS * 0.85F)));
			up = t < LIFTS ? Mth.sin(t / LIFTS * Mth.HALF_PI) : 1.0F - sq((t - LIFTS) / FALLS);
		} else {
			along = ease(t / STEP);
			up = Mth.sin(t / STEP * Mth.PI);
		}
		return new Vector3f(this.from[side]).lerp(this.to[side], along).add(0.0F, up * this.lifts[side], 0.0F);
	}

	private static float ease(float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	private static float sq(float t) {
		return t * t;
	}

	/** From the world to its own space, in its model's units. */
	private Vector3f local(Vector3f world, Vec3 at, float yaw) {
		float x = (float) (world.x - at.x), z = (float) (world.z - at.z), a = yaw * Mth.DEG_TO_RAD, c = Mth.cos(a), s = Mth.sin(a);
		return new Vector3f(c * x + s * z, (float) (world.y - at.y), -s * x + c * z).div(PallBody.UNIT);
	}

	/** From its own space to the world, standing at {@code at} turned {@code yaw}. */
	private static Vec3 world(Vector3f local, Vec3 at, float yaw) {
		float a = yaw * Mth.DEG_TO_RAD, c = Mth.cos(a), s = Mth.sin(a), x = local.x * PallBody.UNIT, z = local.z * PallBody.UNIT;
		return at.add(c * x - s * z, local.y * PallBody.UNIT, s * x + c * z);
	}

	/** Its bones as they are now, standing at {@code at} turned {@code yaw}: one body, used afresh each time it's asked for. */
	public PallBody bones(Vec3 at, float yaw, float partial) {
		PallBody.Stance s = this.stance;
		float t = this.stateTicks + partial;
		int state = this.state(), side = this.side();
		float[] up = new float[2];
		for (int i = 0; i < 2; i++) {
			Vector3f foot = this.foot(i, partial);
			up[i] = this.swinging(i) ? (foot.y - Mth.lerp(0.5F, this.from[i].y, this.to[i].y)) / Math.max(1.0F, this.lifts[i]) : 0.0F;
			s.feet[i].set(this.local(foot, at, yaw));
			// (its heel leaves first, its toes come up before it lands)
			float through = Mth.clamp((this.moved[i] + partial) / this.takes[i], 0.0F, 1.0F);
			s.tips[i] = this.swinging(i) ? Mth.sin(through * Mth.TWO_PI) * (through < 0.5F ? 0.5F : 0.3F) : 0.0F;
			s.reach[i] = 0.0F;
		}
		float ahead = (s.feet[0].z - s.feet[1].z) / 60.0F;
		s.swing[0] = -ahead * 0.55F;
		s.swing[1] = ahead * 0.55F;
		s.twist = -ahead * 0.16F;
		s.lean = 0.09F;
		s.nod = 0.0F;
		// it comes down into each step, and leans over the foot that's down
		float settle = 0.0F;
		for (int i = 0; i < 2; i++) {
			float since = this.moved[i] + partial - this.takes[i];
			if (since >= 0.0F && since < 14.0F) {
				settle += Mth.sin(since / 14.0F * Mth.PI) * (this.takes[i] == STEP ? 2.5F : 9.0F);
			}
		}
		s.sinks = settle + ((this.entityData.get(BROKEN) != 0) ? 3.0F : 0.0F);
		s.tilt = (Mth.clamp(up[1], 0.0F, 1.0F) - Mth.clamp(up[0], 0.0F, 1.0F)) * -0.05F;
		s.kneel = 0.0F;
		s.apart = 0.0F;
		switch (state) {
			case STAMP -> {
				float raised = Mth.clamp(up[side], 0.0F, 1.0F);
				s.lean = Mth.lerp(raised, 0.24F, -0.06F);
				s.nod = 0.25F;
				s.swing[1 - side] = 0.5F * raised;
				s.swing[side] = -0.4F * raised;
			}
			case SWAT -> {
				s.reach[side] = Mth.clamp(t < DRAWN ? ease(t / DRAWN) * 1.0F : 1.0F - ease(Mth.clamp((t - DRAWN - THROUGH) / HOME, 0.0F, 1.0F)), 0.0F, 1.0F);
				s.hands[side].set(this.local(this.hand(t), at, yaw));
				float way = side == 0 ? 1.0F : -1.0F;
				float through = Mth.clamp((t - DRAWN) / THROUGH, 0.0F, 1.0F);
				s.twist = way * 0.4F * s.reach[side] * (1.0F - 2.0F * through);
				s.nod = -0.2F * s.reach[side];
			}
			case KNEEL -> s.kneel = Mth.clamp(t / SINKS, 0.0F, 1.0F);
			case RISE -> s.kneel = 1.0F - Mth.clamp(t / RISES, 0.0F, 1.0F);
			case COMES_APART -> {
				s.apart = Mth.clamp(t / APART, 0.0F, 1.0F);
				s.lean = 0.3F * s.apart;
			}
			default -> {
			}
		}
		this.body.pose(s);
		return this.body;
	}

	/** Where the hand that's swatting is {@code t} ticks into it, in the world: out wide and up, then across through the place it's after. */
	private Vector3f hand(float t) {
		Vector3f at = new Vector3f(this.entityData.get(SWATS));
		Vec3 middle = this.position();
		float dx = (float) (at.x - middle.x), dz = (float) (at.z - middle.z);
		float way = this.side() == 0 ? -1.0F : 1.0F;
		float through = Mth.clamp((t - DRAWN) / THROUGH, 0.0F, 1.0F);
		// (from 70 degrees to its own side, to 50 past)
		float a = way * (t < DRAWN ? 1.2F : Mth.lerp(ease(through), 1.2F, -0.85F)), c = Mth.cos(a), s = Mth.sin(a);
		float lift = t < DRAWN ? 10.0F : 10.0F * (1.0F - through);
		return new Vector3f((float) middle.x + c * dx - s * dz, at.y + lift, (float) middle.z + s * dx + c * dz);
	}

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 3);
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		this.stateTicks++;
		this.moved[0]++;
		this.moved[1]++;
		if (!(this.level() instanceof ServerLevel level)) {
			this.getInterpolation().interpolate();
			return;
		}
		if (this.stale) {
			this.ejectPassengers();
			this.discard();
			return;
		}
		if (this.noisy > 0) {
			this.noisy--;
		}
		for (int side = 0; side < 2; side++) {
			if (this.moved[side] == this.takes[side]) {
				this.lands(level, side);
			}
		}
		this.ring(level);
		Player rider = this.getFirstPassenger() instanceof Player player ? player : null;
		switch (this.state()) {
			case COMES_APART -> {
				if (this.stateTicks % 6 == 0) {
					Vec3 at = this.position().add(this.random.nextGaussian() * 9.0, PallBody.HEIGHT * Math.max(0.05, 0.9 - this.stateTicks / (double) APART), this.random.nextGaussian() * 9.0);
					MagicFx.blast(level, at, 9.0F, ReefKing.BLACK);
				}
				if (this.stateTicks >= APART) {
					this.discard();
				}
				return;
			}
			case KNEEL -> {
				if (this.stateTicks == SINKS) {
					this.thuds(level, this.position(), 1.4F);
				}
				if (this.stateTicks % 20 == 0 && this.stateTicks > SINKS) {
					// (its chest stands open)
					Vec3 at = this.chest();
					MagicFx.sigil(level, at.add(0.0, 0.15, 0.0), 4.5F, RED, 22);
					level.sendParticles(MagicFx.spark(RED, 1.6F), at.x, at.y + 2.5, at.z, 10, 2.0, 1.5, 2.0, 0.02);
				}
				if (this.stateTicks >= DOWN) {
					this.getsUp(level);
				}
			}
			case RISE -> {
				if (this.stateTicks >= RISES) {
					this.state(WALK);
				}
			}
			default -> this.acts(level, rider);
		}
		this.joints(level);
		this.bar(level);
		if (this.tickCount % 20 == 0) {
			this.keeps(level);
		}
	}

	/** Whether there's still anything to keep it up: him, and the sky. */
	private void keeps(ServerLevel level) {
		if (this.spent && this.getPassengers().isEmpty()) {
			this.ends(level);
			return;
		}
		if (this.king != null && (this.king.isRemoved() || Downed.isDowned(this.king) || !this.king.isAlive())) {
			this.king = null;
		}
		if (this.king == null) {
			this.king = ReefKing.himself(level);
		}
		this.lonely = this.his && this.king == null && this.getPassengers().isEmpty() ? this.lonely + 1 : 0;
		if (this.lonely > 20) {
			this.ends(level);
		}
	}

	private void getsUp(ServerLevel level) {
		this.leg[0] = this.leg[1] = LEG * AGAIN;
		this.entityData.set(BROKEN, 0);
		for (int side = 0; side < 2; side++) {
			Vec3 home = this.home(side, this.position(), this.getYRot(), 0.0);
			this.plant(side, new Vec3(home.x, earth(level, home.x, home.z, this.getY()), home.z));
		}
		this.state(RISE);
		this.rests = RESTS;
		this.sound(SoundEvents.WARDEN_EMERGE, 5.0F, 0.5F);
	}

	/** On its feet: where it's going, its next step, and its moves. */
	private void acts(ServerLevel level, @Nullable Player rider) {
		int state = this.state();
		if (state == SWAT) {
			this.swats(level);
			if (this.stateTicks >= DRAWN + THROUGH + HOME) {
				this.state(WALK);
			}
			return;
		}
		if (state == STAMP) {
			if (this.stateTicks >= LIFTS + FALLS + 16) {
				this.state(WALK);
			}
			return;
		}
		if (this.rests > 0) {
			this.rests--;
		}
		if (rider instanceof ServerPlayer walker) {
			this.walked(level, walker);
		} else {
			this.follows(level);
		}
		if (this.state() == WALK) {
			this.steps(level);
		}
	}

	/** By itself: it keeps near him, goes for whoever's near him, stamps at who's under it and swats who's over them. */
	private void follows(ServerLevel level) {
		if (this.tickCount % 10 == 0) {
			Mob king = this.king;
			Vec3 about = king != null ? king.position() : this.position();
			ServerPlayer after = null;
			double best = LEASH * LEASH;
			for (ServerPlayer player : level.players()) {
				double d = player.position().subtract(about).horizontalDistanceSqr();
				if (d < best && player.isAlive() && !player.isCreative() && !player.isSpectator() && !Downed.isDowned(player)) {
					after = player;
					best = d;
				}
			}
			this.goal = after != null ? after.position() : king != null ? about : null;
			if (after != null && this.rests <= 0 && !this.swinging(0) && !this.swinging(1)) {
				if (this.up(level, after)) {
					if (this.swat(level, after.position().add(0.0, 1.0, 0.0))) {
						this.rests = RESTS;
					}
				} else if (this.stamp(level, after.position())) {
					this.rests = RESTS;
				}
			}
		}
	}

	/** Whether {@code body} is up in the air, high enough for a hand rather than a foot. */
	private boolean up(ServerLevel level, Entity body) {
		return body.getY() - earth(level, body.getX(), body.getZ(), body.getY()) > 11.0;
	}

	/** Somebody's walking it: their keys, and how long they have left. */
	private void walked(ServerLevel level, ServerPlayer walker) {
		walker.resetFallDistance();
		Input keys = walker.getLastClientInput();
		double x = (keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0), z = (keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0);
		if (x == 0.0 && z == 0.0) {
			this.goal = null;
			this.turns(walker.getYRot());
		} else {
			float a = walker.getYRot() * Mth.DEG_TO_RAD;
			this.goal = this.position().add(new Vec3(x * Mth.cos(a) - z * Mth.sin(a), 0.0, x * Mth.sin(a) + z * Mth.cos(a)).normalize().scale(60.0));
		}
		if (this.left % 200 == 0) {
			walker.sendOverlayMessage(Component.translatable("message.jaymospowers.pallbearer.left", this.left / 20).withStyle(ChatFormatting.DARK_RED));
		}
		// (he tears at it, and so at them)
		if (this.king != null && this.left % 90 == 45 && this.king.distanceToSqr(this) < 70.0 * 70.0) {
			Vec3 hand = this.king.position().add(0.0, 3.0, 0.0), at = this.position().add(0.0, PallBody.HEIGHT * 0.7, 0.0);
			MagicFx.shard(level, hand, at, 2.4F, ReefKing.BLACK, 12);
			level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.HOSTILE, 4.0F, 0.5F);
			Shakes.send(walker, 0.5F);
			walker.hurtServer(level, level.damageSources().mobAttack(this.king), 3.0F);
			this.left -= 60;
		}
		if (--this.left <= 0) {
			this.ends(level);
		}
	}

	/** Whoever walks it has asked for a stamp or a swat. */
	void bid(ServerPlayer walker, int move) {
		if (!(this.level() instanceof ServerLevel level) || this.state() != WALK || this.rests > 0 || this.swinging(0) || this.swinging(1)) {
			return;
		}
		Vec3 look = walker.getLookAngle(), flat = new Vec3(look.x, 0.0, look.z).normalize();
		if (move == 0) {
			// (where they're looking on the ground, as far as it can step)
			double out = look.y < -0.2 ? Math.clamp(-look.horizontalDistance() / look.y * PallBody.HEIGHT, 8.0, 30.0) : 24.0;
			Vec3 at = this.position().add(flat.scale(out));
			LivingEntity near = this.foe(level, at, 16.0, false);
			if (this.stamp(level, near != null ? near.position() : at)) {
				this.rests = RESTS_WALKED;
			}
		} else {
			Vec3 eye = walker.getEyePosition(), at = eye.add(look.scale(40.0));
			LivingEntity near = this.foe(level, at, 34.0, true);
			if (this.swat(level, near != null ? near.position() : at)) {
				this.rests = RESTS_WALKED;
			}
		}
	}

	/** The nearest to {@code at} of what whoever walks it is fighting: his, and any other monster. */
	private @Nullable LivingEntity foe(ServerLevel level, Vec3 at, double within, boolean up) {
		LivingEntity best = null;
		double near = within * within;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(within, up ? within : 40.0, within), e -> e.isAlive() && this.strikes(e))) {
			double d = e.position().distanceToSqr(up ? at : new Vec3(at.x, e.getY(), at.z));
			if (d < near && (!up || this.up(level, e))) {
				best = e;
				near = d;
			}
		}
		return best;
	}

	/** Whether its blows are for {@code body}: by itself, all but his; walked, his and every monster. */
	private boolean strikes(LivingEntity body) {
		if (body instanceof PallJoint || body.isPassengerOfSameVehicle(this) || body instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return false;
		}
		return this.getFirstPassenger() instanceof Player ? ReefWorld.lives(body) || body instanceof Enemy : !ReefWorld.lives(body);
	}

	private DamageSource blow(ServerLevel level) {
		return this.getFirstPassenger() instanceof Player player ? level.damageSources().playerAttack(player) : this.king != null ? level.damageSources().mobAttack(this.king) : level.damageSources().generic();
	}

	// ---- walking ------------------------------------------------------------------------------------------------------

	private void turns(float yaw) {
		this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, TURNS));
	}

	/** Where foot {@code side} belongs, standing at {@code at} turned {@code yaw}, this far on. */
	private Vec3 home(int side, Vec3 at, float yaw, double on) {
		float a = yaw * Mth.DEG_TO_RAD, c = Mth.cos(a), s = Mth.sin(a);
		double x = (side == 0 ? 1.0 : -1.0) * PallBody.HIPS * PallBody.UNIT;
		return at.add(c * x - s * on, 0.0, s * x + c * on);
	}

	private void steps(ServerLevel level) {
		boolean walker = this.getFirstPassenger() instanceof Player;
		Vec3 way = this.goal == null ? Vec3.ZERO : this.goal.subtract(this.position()).multiply(1.0, 0.0, 1.0);
		double far = way.length();
		boolean goes = far > (walker ? 1.0 : STANDS_OFF);
		if (far > 2.0) {
			this.turns((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F);
		}
		double speed = SPEED * (this.entityData.get(BROKEN) != 0 ? LIMPS : 1.0);
		float a = this.getYRot() * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(a), 0.0, Mth.cos(a));
		// (turned away from where it's going, it turns on the spot first)
		double straight = far < 1.0E-3 ? 0.0 : Math.max(0.0, way.scale(1.0 / far).dot(ahead));
		double pace = goes ? speed * straight : 0.0;
		int swings = this.swinging(0) ? 0 : this.swinging(1) ? 1 : -1;
		if (swings >= 0) {
			// its weight goes forward while a foot's in the air, most of all halfway
			double push = 0.35 + 0.95 * Mth.sin((float) this.moved[swings] / STEP * Mth.PI);
			Vec3 on = this.position().add(ahead.scale(pace * push));
			double stood = (this.to[0].y + this.to[1].y) * 0.5;
			this.setPos(on.x, Mth.approach((float) this.getY(), (float) stood, 0.3F), on.z);
			this.stands = 0;
			return;
		}
		if (++this.stands < STANDS) {
			return;
		}
		double travels = pace * STEP * 0.95;
		Vec3 then = this.position().add(ahead.scale(travels));
		double worst = 0.0;
		for (int side = 0; side < 2; side++) {
			worst = Math.max(worst, this.home(side, then, this.getYRot(), 0.0).subtract(this.to[side].x, 0.0, this.to[side].z).horizontalDistance());
		}
		if (worst < (goes ? 2.0 : 6.0)) {
			return;
		}
		// one and then the other; the one that's further from where it belongs, standing still
		int side = this.next;
		this.next = 1 - side;
		Vec3 home = this.home(side, then, this.getYRot(), travels * 0.5);
		if (!level.hasChunk(Mth.floor(home.x) >> 4, Mth.floor(home.z) >> 4)) {
			return;
		}
		this.goes(side, new Vec3(home.x, earth(level, home.x, home.z, this.getY()), home.z), false);
	}

	/** Foot {@code side} sets off, and everybody's told. */
	private void goes(int side, Vec3 at, boolean stamp) {
		Vector3f there = at.toVector3f();
		this.entityData.set(SIDE, side);
		this.sets(side, there, stamp);
		this.entityData.set(side == 0 ? LEFT : RIGHT, new Vector3f(there));
	}

	/** The land itself at {@code x, z}: under any roof, tree or floor of somebody's, as far as that can be told. */
	static double earth(ServerLevel level, double x, double z, double near) {
		int bx = Mth.floor(x), bz = Mth.floor(z);
		if (!level.hasChunk(bx >> 4, bz >> 4)) {
			return near;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(bx, top - 1, bz);
		for (int down = 0; down < 40 && at.getY() > level.getMinY(); down++, at.move(0, -1, 0)) {
			if (land(level.getBlockState(at))) {
				return at.getY() + 1;
			}
		}
		return top;
	}

	/** What the land's made of, that a step leaves be (the dirt tag alone has no grass, podzol, moss or mud in it). */
	private static boolean land(BlockState state) {
		return state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND) || state.is(BlockTags.TERRACOTTA) || state.is(BlockTags.ICE) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.CLAY) || state.is(Blocks.SANDSTONE) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND) || !state.getFluidState().isEmpty();
	}

	/** A foot's down. */
	private void lands(ServerLevel level, int side) {
		Vec3 at = new Vec3(this.to[side]);
		boolean stamp = this.takes[side] != STEP;
		this.struck.clear();
		float blow = stamp ? UNDER_BLOW : STEP_BLOW;
		double wide = stamp ? UNDER : FOOT_WIDE + 1.5;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(stamp ? UNDER : FOOT_FRONT, 9.0, stamp ? UNDER : FOOT_FRONT), e -> e.isAlive() && this.strikes(e))) {
			if (stamp ? e.position().subtract(at).horizontalDistance() > wide : !this.under(at, e.position(), 1.5)) {
				continue;
			}
			this.struck.add(e.getId());
			e.hurtServer(level, this.blow(level), ReefKing.is(e) ? blow * 1.6F : blow);
			Vec3 out = e.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize();
			e.push(out.x * 0.9, 0.35, out.z * 0.9);
			e.needsSync = true;
			Tripped.knockDown(e, 40);
		}
		this.tramples(level, at);
		this.thuds(level, at, stamp ? 1.5F : 0.55F);
		if (stamp) {
			this.ring = at;
			this.ringAt = UNDER * 0.6;
			MagicFx.ring(level, at.add(0.0, 0.3, 0.0), null, (float) RING, ReefKing.BONE_WHITE, (int) (RING / RUNS));
			MagicFx.ring(level, at.add(0.0, 1.2, 0.0), null, (float) RING, ReefKing.BLACK, (int) (RING / RUNS) + 3);
			MagicFx.blast(level, at.add(0.0, 1.0, 0.0), (float) UNDER, ReefKing.BLACK);
			WebSymbiote.noise(level, at, 12.0);
		}
	}

	private void thuds(ServerLevel level, Vec3 at, float hard) {
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 3.0F + 3.0F * hard, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_STEP, SoundSource.HOSTILE, 6.0F, 0.5F);
		Shakes.around(level, at, 60.0 + 50.0 * hard, 0.35F + 0.7F * hard);
		BlockState ground = level.getBlockState(BlockPos.containing(at).below());
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.3, at.z, 60, 6.0, 0.3, 6.0, 0.2);
		}
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.5, at.z, 14, 6.0, 0.2, 6.0, 0.02);
	}

	/** The ring from a stamp runs out along the ground: whoever it meets is thrown down, unless they're over it. */
	private void ring(ServerLevel level) {
		Vec3 at = this.ring;
		if (at == null) {
			return;
		}
		double was = this.ringAt;
		this.ringAt += RUNS;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(this.ringAt, 8.0, this.ringAt), e -> e.isAlive() && !this.struck.contains(e.getId()) && this.strikes(e))) {
			double d = e.position().subtract(at).horizontalDistance();
			if (d > this.ringAt || d < was - 1.0) {
				continue;
			}
			this.struck.add(e.getId());
			if (!e.onGround() && e.getY() - earth(level, e.getX(), e.getZ(), e.getY()) > CLEARS) {
				continue;
			}
			e.hurtServer(level, this.blow(level), RING_BLOW);
			Vec3 out = e.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize();
			e.push(out.x * 0.8, 0.45, out.z * 0.8);
			e.needsSync = true;
			Tripped.knockDown(e, 46);
		}
		if (this.ringAt >= RING) {
			this.ring = null;
		}
	}

	// ---- what it breaks -----------------------------------------------------------------------------------------------

	/** Whether {@code at} is under the foot that stands at {@code foot}, or this near it. */
	private boolean under(Vec3 foot, Vec3 at, double more) {
		float a = this.getYRot() * Mth.DEG_TO_RAD, c = Mth.cos(a), s = Mth.sin(a);
		double dx = at.x - foot.x, dz = at.z - foot.z, x = c * dx + s * dz, z = -s * dx + c * dz;
		return Math.abs(x) <= FOOT_WIDE + more && z >= -FOOT_BACK - more && z <= FOOT_FRONT + more;
	}

	/** Everything that stands where a foot comes down goes under it: what grows there, and what somebody built. The land and what holds something stay. */
	int tramples(ServerLevel level, Vec3 foot) {
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return 0;
		}
		int broken = 0, trees = 0, low = Mth.floor(foot.y) - 2, high = Mth.floor(foot.y) + TRAMPLES_UP;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int reach = Mth.ceil(FOOT_FRONT);
		for (int x = Mth.floor(foot.x) - reach; x <= Mth.floor(foot.x) + reach; x++) {
			for (int z = Mth.floor(foot.z) - reach; z <= Mth.floor(foot.z) + reach; z++) {
				if (!this.under(foot, new Vec3(x + 0.5, 0.0, z + 0.5), 0.0) || !level.hasChunk(x >> 4, z >> 4)) {
					continue;
				}
				int top = Math.min(high, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
				for (int y = top; y >= low; y--) {
					BlockState state = level.getBlockState(at.set(x, y, z));
					if (state.isAir()) {
						continue;
					}
					if (land(state)) {
						break;
					}
					float hard = state.getDestroySpeed(level, at);
					if (state.hasBlockEntity() || hard < 0.0F || hard >= HARDEST) {
						continue;
					}
					if (trees < 3 && state.is(BlockTags.LOGS) && y - foot.y < 4.0) {
						trees++;
						GiantTrample.topple(level, at.immutable(), this);
						continue;
					}
					if (broken++ % 24 == 0) {
						level.levelEvent(2001, at, Block.getId(state));
					}
					level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
					if (broken >= BREAKS) {
						return broken;
					}
				}
			}
		}
		if (broken > 20) {
			level.playSound(null, foot.x, foot.y, foot.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 4.0F, 0.4F);
		}
		return broken;
	}

	// ---- its moves ----------------------------------------------------------------------------------------------------

	/** A foot goes up over {@code at}. False if that's out of its step. */
	boolean stamp(ServerLevel level, Vec3 at) {
		Vec3 way = at.subtract(this.position()).multiply(1.0, 0.0, 1.0);
		double far = way.length();
		if (far > 38.0 || this.state() != WALK) {
			return false;
		}
		float a = this.getYRot() * Mth.DEG_TO_RAD;
		double left = way.x * Mth.cos(a) + way.z * Mth.sin(a), ahead = -way.x * Mth.sin(a) + way.z * Mth.cos(a);
		if (ahead < -10.0) {
			return false;
		}
		int side = left >= 0.0 ? 0 : 1;
		Vec3 foot = new Vec3(at.x, earth(level, at.x, at.z, at.y), at.z);
		this.state(STAMP);
		this.goes(side, foot, true);
		MagicFx.sigil(level, foot.add(0.0, 0.1, 0.0), (float) UNDER, ReefKing.BONE_WHITE, LIFTS + FALLS);
		this.sound(SoundEvents.WARDEN_SONIC_CHARGE, 5.0F, 0.5F);
		return true;
	}

	/** A hand goes back for {@code at}. False if that's out of its reach. */
	boolean swat(ServerLevel level, Vec3 at) {
		Vec3 shoulders = this.position().add(0.0, PallBody.HEIGHT * 0.78, 0.0), way = at.subtract(shoulders);
		double flat = way.horizontalDistance();
		if (way.length() > REACH || flat < 6.0 || this.state() != WALK) {
			return false;
		}
		float a = this.getYRot() * Mth.DEG_TO_RAD;
		this.entityData.set(SIDE, way.x * Mth.cos(a) + way.z * Mth.sin(a) >= 0.0 ? 0 : 1);
		this.entityData.set(SWATS, at.toVector3f());
		this.struck.clear();
		this.state(SWAT);
		Vec3 middle = new Vec3(this.getX(), at.y, this.getZ()), ahead = new Vec3(way.x, 0.0, way.z).normalize();
		MagicFx.swing(level, middle, ahead, new Vec3(-ahead.z, 0.0, ahead.x), flat, 110.0, 2.5F, ReefKing.BONE_WHITE, DRAWN);
		this.sound(SoundEvents.WARDEN_ANGRY, 5.0F, 0.5F);
		return true;
	}

	private void swats(ServerLevel level) {
		if (this.stateTicks < DRAWN || this.stateTicks > DRAWN + THROUGH) {
			return;
		}
		Vec3 hand = new Vec3(this.hand(this.stateTicks)), was = new Vec3(this.hand(this.stateTicks - 1)), way = hand.subtract(was);
		if (this.stateTicks == DRAWN) {
			this.sound(SoundEvents.ENDER_DRAGON_FLAP, 6.0F, 0.4F);
		}
		MagicFx.stroke(level, was, hand, 5.0F, ReefKing.BLACK);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(was, hand).inflate(PALM), e -> e.isAlive() && !this.struck.contains(e.getId()) && this.strikes(e))) {
			if (e.getBoundingBox().getCenter().distanceTo(hand) > PALM + e.getBbWidth() * 0.5 && e.getBoundingBox().getCenter().distanceTo(was) > PALM + e.getBbWidth() * 0.5) {
				continue;
			}
			this.struck.add(e.getId());
			Entity mount = e.getVehicle();
			if (mount != null) {
				e.stopRiding();
			}
			if (e instanceof ServerPlayer player) {
				player.stopFallFlying();
				if (player.getAbilities().flying) {
					player.getAbilities().flying = false;
					player.onUpdateAbilities();
				}
			}
			e.hurtServer(level, this.blow(level), SWAT_BLOW);
			Vec3 off = way.normalize().scale(1.6);
			e.setDeltaMovement(off.x, -0.7, off.z);
			e.needsSync = true;
			Tripped.knockDown(e, 40);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.MACE_SMASH_AIR, SoundSource.HOSTILE, 3.0F, 0.5F);
			if (e instanceof ServerPlayer player) {
				Shakes.send(player, 1.5F, hand);
			}
		}
	}

	// ---- bringing it down ---------------------------------------------------------------------------------------------

	/** Whether {@code source} is light, lightning or a loud noise. */
	private static boolean sears(DamageSource source) {
		return source.is(DamageTypeTags.IS_LIGHTNING) || source.is(DamageTypes.SONIC_BOOM) || source.getEntity() instanceof ServerPlayer player && ReefKing.lit(player);
	}

	/** A blow on the joint {@code which}. False if it does nothing now. */
	boolean struck(ServerLevel level, int which, DamageSource source, float amount) {
		int state = this.state();
		if (amount <= 0.0F || which >= PallJoint.CHEST || state == KNEEL || state == RISE || state == COMES_APART || this.getFirstPassenger() instanceof Player) {
			return false;
		}
		if (source.getEntity() instanceof LivingEntity by && !(by instanceof Player) && ReefWorld.lives(by)) {
			return false;
		}
		int side = which % 2;
		if (this.leg[side] <= 0.0F) {
			return false;
		}
		float did = Math.min(MOST, amount * (which >= PallJoint.KNEES ? 1.0F : ANKLE) * (sears(source) ? TWICE : 1.0F));
		Vec3 at = this.joints[which] == null ? this.position() : this.joints[which].getBoundingBox().getCenter();
		level.sendParticles(MagicFx.spark(RED, 1.6F), at.x, at.y, at.z, 10, 2.5, 2.5, 2.5, 0.08);
		if (this.tickCount % 3 == 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.HOSTILE, 2.0F, 0.5F);
		}
		this.wears(level, side, did);
		return true;
	}

	/** That much off a leg, and what comes of it. */
	private void wears(ServerLevel level, int side, float did) {
		this.leg[side] -= did;
		if (this.leg[side] > 0.0F) {
			return;
		}
		this.leg[side] = 0.0F;
		int broken = this.entityData.get(BROKEN) | 1 << side;
		this.entityData.set(BROKEN, broken);
		Vec3 knee = this.joints[PallJoint.KNEES + side] == null ? this.position() : this.joints[PallJoint.KNEES + side].getBoundingBox().getCenter();
		MagicFx.blast(level, knee, 12.0F, RED);
		MagicFx.shardBurst(level, knee, 14, 10.0F, 1.8F, ReefKing.BLACK, 40);
		this.sound(SoundEvents.SHIELD_BREAK.value(), 6.0F, 0.4F);
		this.sound(SoundEvents.WARDEN_HURT, 6.0F, 0.4F);
		if (broken == 3) {
			this.state(KNEEL);
			this.ring = null;
			this.sound(SoundEvents.WARDEN_ROAR, 6.0F, 0.4F);
		}
	}

	/** (For an operator, and the tests.) Both its knees go at once. False if it isn't on its feet. */
	boolean brought() {
		if (!(this.level() instanceof ServerLevel level) || this.state() > SWAT || this.getFirstPassenger() instanceof Player) {
			return false;
		}
		this.wears(level, 0, LEG);
		this.wears(level, 1, LEG);
		return true;
	}

	/** A loud noise at {@code at}, heard {@code range} off: it goes through its knees, once in a while. */
	static void heard(ServerLevel level, Vec3 at, double range) {
		if (TYPE == null || level.players().isEmpty()) {
			return;
		}
		Pallbearer giant = on(level);
		if (giant == null || giant.noisy > 0 || giant.state() > SWAT || giant.getFirstPassenger() instanceof Player) {
			return;
		}
		for (PallJoint joint : giant.joints) {
			if (joint != null && joint.which < PallJoint.CHEST && joint.getBoundingBox().distanceToSqr(at) <= range * range && giant.ring == null) {
				giant.noisy = 60;
				for (int side = 0; side < 2 && giant.state() != KNEEL; side++) {
					if (giant.leg[side] > 0.0F) {
						giant.wears(level, side, NOISE * TWICE);
					}
				}
				MagicFx.ring(level, joint.getBoundingBox().getCenter(), 9.0F, 0xCFE4FF);
				return;
			}
		}
	}

	/** Its joints go where they are on it. */
	private void joints(ServerLevel level) {
		int state = this.state();
		if (state == COMES_APART) {
			return;
		}
		PallBody body = this.bones(this.position(), this.getYRot(), 0.0F);
		for (int i = 0; i < PallJoint.MANY; i++) {
			PallJoint joint = this.joints[i];
			boolean wanted = i < PallJoint.CHEST || state == KNEEL && this.stateTicks >= SINKS;
			if (!wanted) {
				if (joint != null) {
					joint.discard();
					this.joints[i] = null;
				}
				continue;
			}
			Vec3 at = i == PallJoint.CHEST ? this.chest() : world(body.at[(i < PallJoint.KNEES ? PallBody.FOOT : PallBody.SHIN) + i % 2], this.position(), this.getYRot()).subtract(0.0, PallJoint.HIGH * 0.5, 0.0);
			if (joint == null || joint.isRemoved()) {
				joint = JOINT.create(level, EntitySpawnReason.EVENT);
				if (joint == null) {
					continue;
				}
				joint.giant = this;
				joint.which = i;
				joint.setCustomName(Component.translatable("entity.jaymospowers.pallbearer." + (i < PallJoint.KNEES ? "ankle" : i < PallJoint.CHEST ? "knee" : "chest")));
				joint.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
				this.joints[i] = level.addFreshEntity(joint) ? joint : null;
				continue;
			}
			joint.setPos(at.x, at.y, at.z);
			joint.setHealth(i < PallJoint.CHEST ? Math.max(1.0F, this.leg[i % 2]) : LEG);
		}
	}

	/** Under its chest, on the ground, while it's down. */
	Vec3 chest() {
		Vec3 at = world(this.bones(this.position(), this.getYRot(), 0.0F).from(PallBody.CHEST, 0.0F, 26.0F, 14.0F), this.position(), this.getYRot());
		return new Vec3(at.x, this.level() instanceof ServerLevel level ? earth(level, at.x, at.z, this.getY()) : this.getY(), at.z);
	}

	private void bar(ServerLevel level) {
		if (this.bar == null) {
			this.bar = new ServerBossEvent(this.getUUID(), Component.translatable("entity.jaymospowers.pallbearer"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
		}
		Player rider = this.getFirstPassenger() instanceof Player player ? player : null;
		this.bar.setProgress(Mth.clamp(rider != null ? this.left / (float) WALKED : this.state() == KNEEL ? 1.0F - this.stateTicks / (float) DOWN : (this.leg[0] + this.leg[1]) / (2.0F * LEG), 0.0F, 1.0F));
		if (this.tickCount % 10 != 0) {
			return;
		}
		BossBars.prune(this.bar, level);
		for (ServerPlayer player : level.players()) {
			boolean near = player.distanceToSqr(this) <= 130.0 * 130.0;
			if (near) {
				this.bar.addPlayer(player);
			} else {
				this.bar.removePlayer(player);
			}
		}
	}

	// ---- climbing in --------------------------------------------------------------------------------------------------

	/** Whether {@code player} could work it: a Tinkerer, or somebody with nanites in them. */
	static boolean works(ServerPlayer player) {
		return NaniteBody.hosts(player) || Boolean.TRUE.equals(KingdomsCompat.call("player.skills.TinkerPerks", "tinkerer", new Class<?>[] {Player.class}, false, player));
	}

	/** {@code player} puts a hand on its chest. */
	boolean climbs(ServerPlayer player) {
		if (!(this.level() instanceof ServerLevel level) || this.state() != KNEEL || this.stateTicks < SINKS || !this.getPassengers().isEmpty() || Downed.isDowned(player)) {
			return false;
		}
		if (!works(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pallbearer.cannot").withStyle(ChatFormatting.GRAY));
			return true;
		}
		player.stopRiding();
		if (!player.startRiding(this, true, true)) {
			return false;
		}
		this.spent = true;
		this.left = WALKED;
		this.goal = null;
		if (this.king != null) {
			this.king.setAttached(ReefKing.BORNE, true);
		}
		this.getsUp(level);
		this.rests = 0;
		MagicFx.blast(level, this.chest().add(0.0, 2.0, 0.0), 8.0F, RED);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.pallbearer.in").withStyle(ChatFormatting.DARK_RED));
		return true;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty() && passenger instanceof Player;
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		if (!this.level().isClientSide()) {
			this.lowers(passenger);
		}
	}

	@Override
	protected void positionRider(Entity rider, MoveFunction move) {
		// (at its brow, looking out: what it sees, they see)
		Vec3 at = world(this.bones(this.position(), this.getYRot(), 0.0F).from(PallBody.HEAD, 0.0F, 9.0F, 9.0F), this.position(), this.getYRot());
		move.accept(rider, at.x, at.y - rider.getEyeHeight(), at.z);
	}

	@Override
	public boolean dismountsUnderwater() {
		return false;
	}

	// ---- nothing else touches it --------------------------------------------------------------------------------------

	@Override
	public void remove(RemovalReason reason) {
		for (PallJoint joint : this.joints) {
			if (joint != null) {
				joint.discard();
			}
		}
		if (this.bar != null) {
			this.bar.removeAllPlayers();
		}
		super.remove(reason);
	}

	private void sound(SoundEvent sound, float loud, float pitch) {
		this.level().playSound(null, this.getX(), this.getY() + 30.0, this.getZ(), sound, SoundSource.HOSTILE, loud, pitch);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return true;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity entity) {
		return false;
	}

	/** (Only with whoever was up in it when they left the game: it's gone by the time they're back, and they come down softly.) */
	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.stale = true;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
