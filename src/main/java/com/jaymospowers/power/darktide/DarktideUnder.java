package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.Names;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Undertow held (Andy's picks for the Hind's Men film): a tap of V is the quick step it always was ({@link DarktideMoves#undertow});
 * V kept down past {@link #HOLD_TICKS} sinks you where you stand.
 * <ul>
 * <li><b>Sinking</b> ({@link #SINK_TICKS}): a blow or a shot that lands now does nothing, and whoever it came from is dragged
 * under with you. What's too big to drag, or a boss, is struck and left reeling.</li>
 * <li><b>Under</b>, for as long as V is down: you're a pool, {@link #HEIGHT} of a block high, running along the ground and up
 * steps. Blows and shots pass over you (fire, magic and blasts don't). Whatever was after you loses you unless it's within
 * {@link #CLOSE} blocks, where it can follow the dark patch. It drains a full bar of Flow in about five seconds, and nothing
 * in water or rain.</li>
 * <li><b>Let go</b> (or out of Flow) and you rise into a cut ({@link #rise}), and the dragged are thrown up out of the water in front.</li>
 * </ul>
 * Andy: "you can also be contained in a bucket of water, so you can travel with other players as a bucket of (player)". A player
 * with an empty bucket scoops up a pool ({@link #scoop}, {@link PlayerBucketItem}) and pours it out wherever they like; V climbs
 * out on your own, and so does losing the bucket. In the bucket it costs nothing and nothing reaches you.
 */
public final class DarktideUnder {
	// ================================================================================================================
	// Tuning
	/** V down longer than this is a hold; how long going under and coming up take (ticks). */
	public static final int HOLD_TICKS = 5, SINK_TICKS = 12, RISE_TICKS = 12;
	/** The Flow it takes to go under, and what each tick under drains on dry land. */
	static final float FLOW = 10.0F, DRAIN = 1.0F;
	/** The pool's box and eye (blocks), and that of someone in a bucket. */
	public static final float WIDTH = 0.6F, HEIGHT = 0.3F, EYE = 0.24F, BUCKET_SIZE = 0.25F;
	/** The pool on the ground: how much faster than walking, and the step it runs up (added to your own). */
	static final double SPEED = 0.35, STEP = 0.5;
	/** Who was after you goes on following the patch from this near; how far off the rest lose you (blocks). */
	public static final double CLOSE = 4.0, LOSE_RANGE = 48.0;
	/** A shot's owner is dragged under from as far as this; anyone taller or wider is too big to drag. */
	static final double DRAG_RANGE = 24.0;
	static final float DRAG_HEIGHT = 2.6F, DRAG_WIDTH = 1.5F;
	/** What the one too big to drag takes, and how long it reels. */
	static final float COUNTER_DAMAGE = 8.0F;
	static final int COUNTER_STUN = 30;
	/** The dragged choke: this much every so many ticks. */
	static final float CHOKE_DAMAGE = 2.0F;
	static final int CHOKE_EVERY = 20;
	/** The rising cut: its reach and arc, what it adds to the weapon, and how hard it lifts. */
	static final double CUT_REACH = 3.0, CUT_REACH_MASTERED = 3.5, CUT_ARC = 200.0, CUT_LIFT = 0.5;
	static final float CUT_BONUS = 8.0F, THROWN_BONUS = 12.0F;
	static final double THROWN_LIFT = 0.85;
	// ================================================================================================================

	/** Who has an entity with them, out of the world: under the water, or in a bucket. {@code by}: their entity id. */
	public record Held(int by, boolean bucket) {
		public static final StreamCodec<ByteBuf, Held> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Held::by, ByteBufCodecs.BOOL, Held::bucket, Held::new);
	}

	/** Going under or gone: since when it runs, and who came along. */
	static final class Under {
		final long start;
		/** V is still down. */
		boolean down = true;
		final List<LivingEntity> dragged = new ArrayList<>();

		Under(long start) {
			this.start = start;
		}
	}

	/** In {@code holder}'s bucket. */
	record Bucket(UUID holder) {
	}

	public static final EntityDimensions POOL = EntityDimensions.fixed(WIDTH, HEIGHT).withEyeHeight(EYE),
		IN_BUCKET = EntityDimensions.fixed(BUCKET_SIZE, BUCKET_SIZE).withEyeHeight(BUCKET_SIZE * 0.8F);

	/** Who is in the bucket. */
	public static DataComponentType<UUID> WHO;
	public static Item BUCKET;

	private static final Identifier SPEED_ID = JaymosPowers.id("darktide_under_speed"), STEP_ID = JaymosPowers.id("darktide_under_step"),
		JUMP_ID = JaymosPowers.id("darktide_under_jump");

	private DarktideUnder() {
	}

	static void init() {
		WHO = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("bucket_of_player"),
			DataComponentType.<UUID>builder().persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("bucket_of_player"));
		BUCKET = Registry.register(BuiltInRegistries.ITEM, key, new PlayerBucketItem(new Item.Properties().setId(key).stacksTo(1)));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(DarktideUnder::allowDamage);
		// (before the plain refusals below: an empty bucket on a pool takes it up)
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (away(player)) {
				return InteractionResult.FAIL;
			}
			if (!(entity instanceof Player pool) || !formed(pool) || !player.getItemInHand(hand).is(Items.BUCKET) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer holder && pool instanceof ServerPlayer under) {
				scoop(holder, under, hand);
			}
			return InteractionResult.SUCCESS;
		});
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	// ---- who is where (both sides) ------------------------------------------------------------------------------------

	/** When {@code entity} began to go under, or -1. */
	public static long since(Entity entity) {
		Long since = entity.getAttached(DarktideState.UNDER);
		return since == null ? -1L : since;
	}

	/** All the way under: a pool on the ground. */
	public static boolean formed(Entity entity) {
		long since = since(entity);
		return since >= 0L && entity.level().getGameTime() - since >= SINK_TICKS;
	}

	public static @Nullable Held heldBy(Entity entity) {
		return entity.getAttached(DarktideState.HELD);
	}

	public static boolean held(Entity entity) {
		return entity.hasAttached(DarktideState.HELD);
	}

	public static boolean bucketed(Entity entity) {
		Held held = heldBy(entity);
		return held != null && held.bucket;
	}

	/** Under, going under or in a bucket: nothing in the hands answers. */
	public static boolean away(Entity entity) {
		return entity.hasAttached(DarktideState.UNDER) || held(entity);
	}

	/** Out of sight: a pool, or held in one or in a bucket. */
	public static boolean hidden(Entity entity) {
		return held(entity) || formed(entity);
	}

	/** One has the other with them: they don't shove each other. */
	public static boolean linked(Entity a, Entity b) {
		Held byB = heldBy(a), byA = heldBy(b);
		return byB != null && byB.by == b.getId() || byA != null && byA.by == a.getId();
	}

	/** The box {@code player} has out of sight, or null for their own. */
	public static @Nullable EntityDimensions dimensions(Player player) {
		return bucketed(player) ? IN_BUCKET : hidden(player) ? POOL : null;
	}

	/** How near something must be to notice {@code player} out of sight, or -1. */
	static double noticed(Player player) {
		return bucketed(player) ? 0.0 : formed(player) ? CLOSE : -1.0;
	}

	/** Where the one {@code held} by {@code holder} is, {@code holder}'s feet at {@code feet}: the pool, or the bucket in front of the hips. */
	public static Vec3 spot(Entity holder, Vec3 feet, Held held) {
		return held.bucket ? feet.add(0.0, holder.getBbHeight() * 0.52, 0.0).add(Vec3.directionFromRotation(0.0F, holder.getYRot()).scale(0.3)) : feet;
	}

	// ---- V ------------------------------------------------------------------------------------------------------------

	static void key(ServerPlayer player, boolean down) {
		DarktideLive live = DarktidePower.live(player);
		if (live.bucket != null) {
			if (down) {
				leaveBucket(player, live, player.position());
			}
			return;
		}
		if (live.under != null) {
			live.under.down = down;
			return;
		}
		if (down) {
			if (live.undertow == null && DarktidePower.ready(player, DarktideState.UNDERTOW) && !held(player)) {
				live.undertowDown = player.level().getGameTime();
			}
		} else if (live.undertowDown >= 0L) {
			live.undertowDown = -1L;
			DarktideMoves.undertow(player);
		}
	}

	/** Held long enough: down you go, or the quick step if there's no Flow to stay under. */
	static void sink(ServerPlayer player, DarktideLive live) {
		live.undertowDown = -1L;
		if (player.isPassenger() || DarktideStatus.stunned(player) || live.gedan != null || live.maelstrom != null
			|| !DarktideFlow.wet(player) && !DarktidePower.spend(player, FLOW)) {
			return;
		}
		ServerLevel level = player.level();
		live.under = new Under(level.getGameTime());
		DarktideGuard.drop(player);
		player.setSprinting(false);
		player.stopUsingItem();
		player.setAttached(DarktideState.UNDER, level.getGameTime());
		DarktideMove.play(player, DarktideMove.GO_UNDER, SINK_TICKS, 0);
		DarktideLooks.ink(level, player.position().add(0.0, 0.2, 0.0), 8, 0.35);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8F, 0.55F);
	}

	static void tick(ServerPlayer player, DarktideLive live) {
		if (live.bucket != null) {
			tickBucket(player, live);
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (live.undertowDown >= 0L && now - live.undertowDown >= HOLD_TICKS) {
			sink(player, live);
		}
		Under under = live.under;
		if (under == null) {
			return;
		}
		long age = now - under.start;
		under.dragged.removeIf(body -> {
			if (body.isAlive() && !body.isRemoved() && body.level() == level) {
				return false;
			}
			body.removeAttached(DarktideState.HELD);
			return true;
		});
		if (age < SINK_TICKS) {
			for (LivingEntity body : under.dragged) {
				DarktideStatus.stun(body, 4);
			}
			return;
		}
		if (age == SINK_TICKS) {
			form(player, under);
		}
		boolean wet = DarktideFlow.wet(player);
		if (!wet) {
			live.flow = Math.max(0.0F, live.flow - DRAIN);
		}
		player.setSprinting(false);
		player.resetFallDistance();
		player.clearFire();
		for (LivingEntity body : under.dragged) {
			hold(player, body, now, (age - SINK_TICKS) % CHOKE_EVERY == CHOKE_EVERY - 1);
		}
		under.dragged.removeIf(body -> !body.isAlive());
		if (age % 5 == 0) {
			lose(player, CLOSE);
		}
		if (age % 9 == 0 && player.getKnownMovement().horizontalDistanceSqr() > 1.0E-3) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_SWIM, SoundSource.PLAYERS, 0.25F, 0.6F);
		}
		if (!under.down || live.flow <= 0.0F && !wet) {
			rise(player, live);
		}
	}

	/** Gone: flat on the ground, quick, and out of everyone's sight. */
	private static void form(ServerPlayer player, Under under) {
		modify(player, Attributes.MOVEMENT_SPEED, SPEED_ID, SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		modify(player, Attributes.STEP_HEIGHT, STEP_ID, STEP, AttributeModifier.Operation.ADD_VALUE);
		modify(player, Attributes.JUMP_STRENGTH, JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		player.refreshDimensions();
		for (LivingEntity body : under.dragged) {
			body.stopRiding();
			body.setAttached(DarktideState.HELD, new Held(player.getId(), false));
			body.refreshDimensions();
			com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.undertow", 1);
		}
		lose(player, under.dragged.isEmpty() ? CLOSE : 0.0);
	}

	/** One held under: where the pool is, still and choking. */
	private static void hold(ServerPlayer player, LivingEntity body, long now, boolean choke) {
		DarktideStatus.stun(body, 4);
		Vec3 at = player.position();
		if (!(body instanceof Player)) {
			// (a player's own game moves them: DarktideUnderClient)
			body.setPos(at.x, at.y, at.z);
			body.setDeltaMovement(Vec3.ZERO);
			if (body instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
		body.resetFallDistance();
		if (choke) {
			DarktideMoves.hit(player, body, CHOKE_DAMAGE);
		}
	}

	/** Every mob after {@code player} from further than {@code close} loses them. */
	static void lose(ServerPlayer player, double close) {
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LOSE_RANGE), mob -> mob.distanceToSqr(player) > close * close)) {
			forget(mob, player);
		}
	}

	/** {@code mob}, if it's after {@code player}, isn't any more. */
	static void forget(Mob mob, ServerPlayer player) {
		if (mob.getTargetUnchecked() == player) {
			mob.setTarget(null);
			mob.getNavigation().stop();
		}
		var brain = mob.getBrain().getMemoryInternal(MemoryModuleType.ATTACK_TARGET);
		if (brain != null && brain.orElse(null) == player) {
			mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
		if (mob.getLastHurtByMob() == player) {
			mob.setLastHurtByMob(null);
		}
	}

	// ---- the counter --------------------------------------------------------------------------------------------------

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		if (bucketed(entity)) {
			return false;
		}
		if (!(entity instanceof ServerPlayer player) || !player.hasAttached(DarktideState.UNDER)) {
			return true;
		}
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live == null || live.under == null) {
			return true;
		}
		if (formed(player)) {
			return !overhead(source);
		}
		if (!(source.getEntity() instanceof LivingEntity owner) || owner.level() != player.level() || DarktideMoves.friendly(player, owner)
			|| source.getDirectEntity() != owner && !source.is(DamageTypeTags.IS_PROJECTILE)) {
			return true;
		}
		counter(player, live.under, owner);
		return false;
	}

	/** Blows meant for a body standing up: melee and anything shot or thrown. */
	private static boolean overhead(DamageSource source) {
		return source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
			|| source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.STING) || source.is(DamageTypes.MACE_SMASH) || source.is(DamageTypes.SPEAR);
	}

	/** {@code owner} struck someone going under: the water opens beneath them too. */
	static void counter(ServerPlayer player, Under under, LivingEntity owner) {
		if (under.dragged.contains(owner)) {
			return;
		}
		ServerLevel level = player.level();
		DarktideNet.fx(player, player, new DarktideNet.Fx(DarktideNet.Fx.PARRY, player.getId(), owner.getId()));
		level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.9F, 0.55F);
		DarktidePower.countParry(player);
		if (Mortality.boss(owner) || owner.getBbHeight() > DRAG_HEIGHT || owner.getBbWidth() > DRAG_WIDTH || away(owner)
			|| owner.distanceToSqr(player) > DRAG_RANGE * DRAG_RANGE) {
			DarktideStatus.stun(owner, COUNTER_STUN);
			DarktideMoves.hit(player, owner, COUNTER_DAMAGE);
			DarktideLooks.ink(level, owner.position().add(0.0, 0.3, 0.0), 10, 0.5);
			return;
		}
		int left = (int) Math.max(4L, under.start + SINK_TICKS - level.getGameTime());
		under.dragged.add(owner);
		DarktideStatus.stun(owner, left + 4);
		DarktideMove.play(owner, DarktideMove.GO_UNDER, left, 0);
		DarktideLooks.pool(level, owner.position(), DarktideLooks.BODY_POOL, left + 12);
		MagicFx.stroke(level, player.position().add(0.0, 0.08, 0.0), owner.position().add(0.0, 0.08, 0.0), null, DarktideLooks.BLADE_STROKE,
			DarktideLooks.INK, left + 6);
		DarktideLooks.ink(level, owner.position().add(0.0, 0.3, 0.0), 8, 0.3);
	}

	// ---- up again -----------------------------------------------------------------------------------------------------

	/** Out of the water blade first: a cut from the ground up through whoever is in front, and the dragged thrown up before you. */
	static void rise(ServerPlayer player, DarktideLive live) {
		Under under = live.under;
		if (under == null) {
			return;
		}
		ServerLevel level = player.level();
		List<LivingEntity> dragged = new ArrayList<>(under.dragged);
		surface(player, live);
		Vec3 at = player.position();
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		double reach = DarktideFlow.ebbReach(player, AbilityPower.size(player, DarktidePower.mastered(player) ? CUT_REACH_MASTERED : CUT_REACH));
		float damage = DarktideMoves.weapon(player) + CUT_BONUS;
		DarktideMove.play(player, DarktideMove.RISE_CUT, RISE_TICKS, 0);
		DarktideLooks.spray(level, at, (float) reach);
		DarktideLooks.ink(level, at.add(0.0, 0.6, 0.0), 12, 0.4);
		Vec3 chest = at.add(0.0, 1.1, 0.0);
		Vec3 right = new Vec3(-look.z, 0.0, look.x);
		MagicFx.stroke(level, at.add(look.scale(0.9)).add(right.scale(-0.9)).add(0.0, 0.1, 0.0), chest.add(look.scale(1.5)).add(right.scale(0.8)).add(0.0, 1.5, 0.0),
			look.scale(0.7), DarktideLooks.HEAVY_STROKE, DarktideLooks.INK, DarktideLooks.CUT_TICKS + 2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.9F, 0.8F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		Set<LivingEntity> struck = new HashSet<>(dragged);
		int n = 0;
		for (LivingEntity body : dragged) {
			// side by side across the front, clear of the wall if there is one
			double side = (n++ - (dragged.size() - 1) * 0.5) * 1.0;
			Vec3 out = at.add(look.scale(1.4)).add(right.scale(side));
			AABB box = body.getBoundingBox().move(out.subtract(body.position()));
			if (!level.noCollision(body, box)) {
				out = at;
			}
			body.teleportTo(level, out.x, out.y, out.z, Set.of(), body.getYRot(), body.getXRot(), false);
			if (DarktideMoves.hit(player, body, DarktideMoves.weapon(player) + THROWN_BONUS)) {
				throwUp(body, look, THROWN_LIFT);
			}
		}
		double cos = Math.cos(Math.toRadians(CUT_ARC / 2.0));
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach, 2.0, reach),
			e -> e.isAlive() && !e.isSpectator() && !struck.contains(e) && !DarktideMoves.friendly(player, e))) {
			Vec3 to = near.position().subtract(at).multiply(1.0, 0.0, 1.0);
			if (to.length() > reach + near.getBbWidth() * 0.5 || to.lengthSqr() > 0.25 && to.normalize().dot(look) < cos) {
				continue;
			}
			if (DarktideMoves.hit(player, near, damage)) {
				throwUp(near, to.lengthSqr() < 1.0E-4 ? look : to.normalize(), CUT_LIFT);
			}
		}
		DarktidePower.cooldown(player, DarktideState.UNDERTOW, DarktideMoves.UNDERTOW_COOLDOWN);
	}

	private static void throwUp(LivingEntity body, Vec3 way, double lift) {
		body.setDeltaMovement(way.x * 0.3, lift, way.z * 0.3);
		body.syncVelocity = true;
	}

	/** Back to your own shape where you are, and let go of whoever you had. */
	private static void surface(ServerPlayer player, DarktideLive live) {
		Under under = live.under;
		live.under = null;
		live.undertowDown = -1L;
		player.removeAttached(DarktideState.UNDER);
		unmodify(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
		unmodify(player, Attributes.STEP_HEIGHT, STEP_ID);
		unmodify(player, Attributes.JUMP_STRENGTH, JUMP_ID);
		player.refreshDimensions();
		if (under != null) {
			for (LivingEntity body : under.dragged) {
				body.removeAttached(DarktideState.HELD);
				body.refreshDimensions();
			}
		}
	}

	/** Everything stops: down, dead, gone, or the power lost. No cut. */
	static void cancel(ServerPlayer player, DarktideLive live) {
		live.undertowDown = -1L;
		if (live.under != null) {
			surface(player, live);
		}
		if (live.bucket != null) {
			leaveBucket(player, live, player.position());
		}
	}

	// ---- the bucket ---------------------------------------------------------------------------------------------------

	/** {@code holder} dips an empty bucket into the pool {@code player} is. */
	static void scoop(ServerPlayer holder, ServerPlayer player, InteractionHand hand) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live == null || live.under == null || holder == player || away(holder)) {
			return;
		}
		ServerLevel level = player.level();
		surface(player, live);
		live.bucket = new Bucket(holder.getUUID());
		player.setAttached(DarktideState.HELD, new Held(holder.getId(), true));
		player.refreshDimensions();
		ItemStack full = new ItemStack(BUCKET);
		full.set(WHO, player.getUUID());
		full.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.bucket_of_player.of", Names.of(player)));
		holder.setItemInHand(hand, ItemUtils.createFilledResult(holder.getItemInHand(hand), holder, full));
		level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1.0F, 0.8F);
		DarktideLooks.ink(level, player.position().add(0.0, 0.2, 0.0), 5, 0.2);
		lose(player, 0.0);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.in_bucket", Names.of(holder)));
	}

	/** Whether {@code who} really is in {@code holder}'s bucket (an old one, left in a chest, is only a bucket). */
	static boolean holds(ServerPlayer holder, UUID who) {
		ServerPlayer player = holder.level().getServer().getPlayerList().getPlayer(who);
		DarktideLive live = player == null ? null : DarktidePower.liveIfAny(player);
		return live != null && live.bucket != null && live.bucket.holder.equals(holder.getUUID());
	}

	/** Poured out at {@code at}. */
	static void pour(ServerPlayer holder, UUID who, Vec3 at) {
		ServerPlayer player = holder.level().getServer().getPlayerList().getPlayer(who);
		DarktideLive live = player == null ? null : DarktidePower.liveIfAny(player);
		if (live != null && live.bucket != null && live.bucket.holder.equals(holder.getUUID())) {
			leaveBucket(player, live, at);
		}
	}

	private static void tickBucket(ServerPlayer player, DarktideLive live) {
		ServerPlayer holder = player.level().getServer().getPlayerList().getPlayer(live.bucket.holder);
		if (holder == null || !holder.isAlive() || holder.isSpectator() || !carries(holder, player.getUUID())) {
			// dropped, put away, or the one who carried it is gone
			leaveBucket(player, live, holder != null && holder.level() == player.level() ? holder.position() : player.position());
			return;
		}
		Held held = new Held(holder.getId(), true);
		if (!held.equals(heldBy(player))) {
			player.setAttached(DarktideState.HELD, held);
		}
		player.resetFallDistance();
		player.clearFire();
		Vec3 at = spot(holder, holder.position(), held);
		if (holder.level() != player.level() || player.position().distanceToSqr(at) > 64.0) {
			// through a door between worlds, or a long step: the bucket comes too
			player.teleportTo(holder.level(), at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), false);
		}
	}

	/** Whether {@code holder} has the bucket {@code who} is in, in the hands, the pack or on the cursor. */
	private static boolean carries(ServerPlayer holder, UUID who) {
		if (who.equals(holder.containerMenu.getCarried().get(WHO))) {
			return true;
		}
		for (ItemStack stack : holder.getInventory()) {
			if (who.equals(stack.get(WHO))) {
				return true;
			}
		}
		return false;
	}

	/** Out of the bucket at {@code at}, on your feet. The bucket empties itself ({@link PlayerBucketItem}). */
	private static void leaveBucket(ServerPlayer player, DarktideLive live, Vec3 at) {
		live.bucket = null;
		player.removeAttached(DarktideState.HELD);
		player.refreshDimensions();
		ServerLevel level = player.level();
		if (!player.isAlive()) {
			return;
		}
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), false);
		player.resetFallDistance();
		DarktideMove.play(player, DarktideMove.RISE_CUT, RISE_TICKS, 1);
		DarktideLooks.spray(level, at, 1.4F);
		DarktideLooks.ink(level, at.add(0.0, 0.4, 0.0), 6, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1.0F, 0.8F);
		DarktidePower.cooldown(player, DarktideState.UNDERTOW, DarktideMoves.UNDERTOW_COOLDOWN);
	}

	// ---- small --------------------------------------------------------------------------------------------------------

	private static void modify(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation how) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance != null) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, how));
		}
	}

	private static void unmodify(ServerPlayer player, Holder<Attribute> attribute, Identifier id) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance != null) {
			instance.removeModifier(id);
		}
	}
}
