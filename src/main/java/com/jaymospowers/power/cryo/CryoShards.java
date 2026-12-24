package com.jaymospowers.power.cryo;

import com.jaymospowers.compat.KitchenSnow;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.smoke.SmokeField;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.14.0) V, Ice Shards: a fan of {@link #COUNT} shards of ice thrown along your look. Each is a snowball wearing an ice
 * shard (as Smoke's bomb wears a firework star: no new entity), tracked here: whatever it meets is hit, slowed and
 * chilled, and it shatters. Smoke a shard flies through turns to freezing fog. Snow mode throws plain snowballs that
 * slow, pile snow on whoever they hit ({@link KitchenSnow}) and never hurt.
 */
public final class CryoShards {
	/** How many, the angle between two (degrees), how fast (blocks a tick) and how long one flies at most (ticks). */
	static final int COUNT = 5;
	/** Lying snow drawn into a volley (layers) at the most, and how many shards more all of it makes. */
	static final int DRAW = 6, SNOW_MORE = 2;
	static final float FAN = 8.0F;
	static final double SPEED = 1.7;
	static final int LIFE = 40;
	/** On a hit: damage, Slowness II this long, freezing added; snow mode: blinded this long. */
	static final float DAMAGE = 4.0F;
	static final int SLOW_TICKS = 60;
	static final int FREEZE = 70;
	static final int SNOW_BLIND_TICKS = 40;
	/** Passing this near (blocks) the eyes, snow lands in the face. */
	static final double EYES_WITHIN = 0.45;
	/** How near (blocks) a shard's path has to pass a creature to hit it. */
	static final double HIT_SLACK = 0.3;
	/** Smoke this near a flying shard freezes. */
	static final double FOG_RADIUS = 1.2;
	public static final int COOLDOWN = 80;
	public static final int COOLDOWN_MASTERED = 60;

	/** The shard the snowballs wear (only a look: it has no use of its own). */
	public static Item ICE_SHARD;

	private static final class Shard {
		final Snowball ball;
		final ServerPlayer owner;
		final boolean snow;
		final float strength;
		/** The snowman that threw it for them, or null. */
		final @Nullable LivingEntity from;
		Vec3 last;
		int age;

		Shard(Snowball ball, ServerPlayer owner, boolean snow, float strength) {
			this(ball, owner, snow, strength, null);
		}

		/** Whether it may hit {@code e}: nobody's own, and none of theirs when a snowman throws. */
		boolean mayHit(LivingEntity e) {
			return e != this.owner && e != this.from && !KitchenSnow.theirs(this.owner, e) && (this.from == null || !CryoGiant.spares(this.owner, e));
		}

		Shard(Snowball ball, ServerPlayer owner, boolean snow, float strength, @Nullable LivingEntity from) {
			this.from = from;
			this.ball = ball;
			this.owner = owner;
			this.snow = snow;
			this.strength = strength;
			this.last = ball.position();
		}
	}

	private static final List<Shard> SHARDS = new ArrayList<>();

	private CryoShards() {
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("cryo_ice_shard"));
		ICE_SHARD = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
		ServerTickEvents.END_SERVER_TICK.register(CryoShards::tick);
	}

	static void fire(ServerPlayer player) {
		ServerLevel level = player.level();
		boolean snow = CryoPower.snow(player);
		float strength = CryoPower.strength(player);
		Vec3 look = player.getViewVector(1.0F);
		float drawn = CryoReserve.draw(player, DRAW) / (float)DRAW;
		int count = COUNT + Math.round(SNOW_MORE * drawn);
		for (int i = 0; i < count; i++) {
			float turn = (i - (count - 1) / 2.0F) * FAN * net.minecraft.util.Mth.DEG_TO_RAD;
			Vec3 dir = look.yRot(turn).normalize();
			Snowball ball = new Snowball(level, player, new ItemStack(snow ? Items.SNOWBALL : ICE_SHARD));
			ball.setDeltaMovement(dir.scale(SPEED));
			ball.addTag(KitchenSnow.OWN_SNOW);
			level.addFreshEntity(ball);
			SHARDS.add(new Shard(ball, player, snow, strength));
			if (!snow) {
				Vec3 from = player.getEyePosition().add(dir.scale(0.6));
				com.jaymospowers.core.fx.MagicFx.shard(level, from, from.add(dir.scale(SPEED * 12.0)), 1.0F, CryoPower.COLOR, 12);
			}
		}
		CryoPower.cooldown(player, CryoState.SHARDS, CryoReserve.wait(CryoPower.mastered(player) ? COOLDOWN_MASTERED : COOLDOWN, drawn));
		CryoMoves.begin(player, CryoMoves.SHARDS);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.8F, 0.6F);
		if (!snow) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 0.8F, 1.5F);
		}
	}

	/** A snowman {@code from}, awake for {@code owner}, throws one shard at {@code target} for {@code share} of its harm. */
	static void throwFrom(ServerPlayer owner, LivingEntity from, LivingEntity target, float share) {
		ServerLevel level = (ServerLevel)from.level();
		Vec3 eye = from.getEyePosition();
		Vec3 dir = target.getBoundingBox().getCenter().subtract(eye).normalize();
		Vec3 start = eye.add(dir.scale(from.getBbWidth() * 0.5 + 0.3));
		Snowball ball = new Snowball(level, owner, new ItemStack(ICE_SHARD));
		ball.setPos(start.x, start.y, start.z);
		ball.setDeltaMovement(dir.scale(SPEED));
		ball.addTag(KitchenSnow.OWN_SNOW);
		level.addFreshEntity(ball);
		SHARDS.add(new Shard(ball, owner, false, CryoPower.strength(owner) * share, from));
		com.jaymospowers.core.fx.MagicFx.shard(level, start, start.add(dir.scale(SPEED * 12.0)), 1.0F, CryoPower.COLOR, 12);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 0.8F, 1.3F);
	}

	private static void tick(MinecraftServer server) {
		if (SHARDS.isEmpty()) {
			return;
		}
		SHARDS.removeIf(shard -> {
			if (!(shard.ball.level() instanceof ServerLevel level)) {
				return true;
			}
			if (shard.ball.isRemoved()) {
				// it met something on its own: whatever's right there takes the hit
				LivingEntity near = nearest(level, shard, new AABB(shard.last, shard.last).inflate(1.0));
				if (near != null) {
					hit(level, shard, near);
				}
				shatter(level, shard, shard.last);
				return true;
			}
			if (++shard.age > LIFE) {
				shatter(level, shard, shard.ball.position());
				shard.ball.discard();
				return true;
			}
			Vec3 pos = shard.ball.position();
			Vec3 next = pos.add(shard.ball.getDeltaMovement());
			shard.last = pos;
			if (!shard.snow) {
				SmokeField.freeze(level, pos, FOG_RADIUS);
			}
			// the path ahead: a creature on it is hit before the snowball would only bump it
			for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos, next).inflate(HIT_SLACK + 0.5),
				e -> shard.mayHit(e) && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand))) {
				AABB body = living.getBoundingBox().inflate(HIT_SLACK);
				if (body.contains(pos) || body.clip(pos, next).isPresent()) {
					hit(level, shard, living);
					shatter(level, shard, pos);
					shard.ball.discard();
					return true;
				}
			}
			return false;
		});
	}

	private static LivingEntity nearest(ServerLevel level, Shard shard, AABB box) {
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box,
			e -> shard.mayHit(e) && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand))) {
			double d = living.getBoundingBox().distanceToSqr(shard.last);
			if (d < bestDistance) {
				bestDistance = d;
				best = living;
			}
		}
		return best;
	}

	private static void hit(ServerLevel level, Shard shard, LivingEntity living) {
		boolean play = shard.snow && KitchenSnow.play(shard.owner, living);
		if (!play) {
			living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, Math.round(SLOW_TICKS * CryoPower.flourishScale(shard.owner)), 1), shard.owner);
		}
		com.jaymospowers.core.trials.PowerTrials.count(CryoFlashFreeze.jailed(living) ? shard.owner : null, "cryo.shatter", 1);
		com.jaymospowers.core.trials.PowerTrials.count(shard.owner, "cryo.shards", 1);
		com.jaymospowers.core.trials.PowerTrials.reach(shard.owner, "cryo.shards_far", (int)shard.owner.distanceTo(living));
		if (shard.snow) {
			// the coat piles up (Kitchen's), and at the eyes it splats over a player's screen; anything else is blinded
			Vec3 dir = shard.ball.getDeltaMovement();
			boolean face = atEyes(living, shard.last, dir.lengthSqr() < 1.0E-4 ? shard.owner.getViewVector(1.0F) : dir.normalize());
			if (!play && (face && !(living instanceof Player) || !KitchenSnow.present())) {
				living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, SNOW_BLIND_TICKS, 0), shard.owner);
			}
			KitchenSnow.hit(level, living, KitchenSnow.HAND_BALL, face, shard.owner);
			CryoFlashFreeze.pack(living);
			return;
		}
		living.hurtServer(level, level.damageSources().thrown(shard.ball, shard.owner), DAMAGE * shard.strength);
		CryoFrostbite.bite(living, shard.owner, 1);
		// a foe already shut in ice: the shard packs it thicker
		CryoFlashFreeze.pack(living);
		if (KitchenSnow.frozen(living)) {
			KitchenSnow.hit(level, living, KitchenSnow.HAND_BALL, false, shard.owner);
		}
		if (living.canFreeze()) {
			living.setTicksFrozen(Math.min(living.getTicksRequiredToFreeze() + FREEZE, living.getTicksFrozen() + Math.round(FREEZE * shard.strength)));
		}
	}

	/** Whether something flying from {@code from} along {@code dir} (length 1) meets {@code living} at its eyes. */
	static boolean atEyes(LivingEntity living, Vec3 from, Vec3 dir) {
		Vec3 to = living.getEyePosition().subtract(from);
		double along = Math.max(0.0, to.dot(dir));
		return to.subtract(dir.scale(along)).length() <= EYES_WITHIN;
	}

	private static void shatter(ServerLevel level, Shard shard, Vec3 at) {
		if (shard.snow) {
			level.sendParticles(ParticleTypes.ITEM_SNOWBALL, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.05);
			return;
		}
		com.jaymospowers.core.fx.MagicFx.shardBurst(level, at, 4, 1.4F, 0.7F, CryoPower.COLOR, 9);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), at.x, at.y, at.z, 8, 0.15, 0.15, 0.15, 0.08);
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 4, 0.2, 0.2, 0.2, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.6F, 1.6F);
	}

	static void clear() {
		SHARDS.clear();
	}
}
