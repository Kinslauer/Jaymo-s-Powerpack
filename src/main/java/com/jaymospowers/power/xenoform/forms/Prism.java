package com.jaymospowers.power.xenoform.forms;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.power.xenoform.XenoForm;
import com.jaymospowers.power.xenoform.XenoUltimate;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.xenoform.forms.ultimate.Geode;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Prism, the crystal golem (scanned from a shulker): a little bigger than you, 30 health, hard to shift.
 * <ul>
 * <li>R, Crystal Shards: three shards fan out where you look, each cutting the first thing in its way.</li>
 * <li>G, Crystal Wall: a wall of amethyst rises ahead of you for {@link #WALL_TICKS}.</li>
 * <li>V (hold), Reflect: you root yourself in crystal; arrows that hit you fly back at whoever shot them, and other
 * projectiles shatter.</li>
 * <li>B, Spike Field: crystal spikes burst from the ground round you, cutting and slowing everything within
 * {@link #SPIKE_RADIUS}.</li>
 * <li>C (ascended), Geode: (0.20.21) its Ultimate is its own evolved form, {@link com.jaymospowers.power.xenoform.forms.ultimate.Geode}.</li>
 * </ul>
 */
public final class Prism extends XenoForm {
	// ---- tuning ----
	public static final int SHARD_COOLDOWN = 30, SHARDS = 3;
	public static final double SHARD_RANGE = 16.0, SHARD_SPREAD_DEGREES = 12.0;
	public static final float SHARD_DAMAGE = 4.0F;
	public static final int WALL_COOLDOWN = 240, WALL_TICKS = 200, WALL_AHEAD = 3, WALL_HALF_WIDTH = 2, WALL_HEIGHT = 3;
	/** A reflected arrow flies back this fast. */
	public static final float REFLECT_SPEED = 2.6F;
	public static final int SPIKE_COOLDOWN = 200, SPIKE_SLOW_TICKS = 80;
	public static final double SPIKE_RADIUS = 4.5;
	public static final float SPIKE_DAMAGE = 5.0F;
	private static final BlockState CRYSTAL = Blocks.AMETHYST_BLOCK.defaultBlockState();
	private static final BlockParticleOption CRYSTAL_DUST = new BlockParticleOption(ParticleTypes.BLOCK, CRYSTAL);
	/** The dimension each player's wall stands in, so it comes down there after a portal. */
	private static final Map<UUID, ResourceKey<Level>> WALL_IN = new HashMap<>();

	private final XenoUltimate geode = new Geode(this);

	public Prism() {
		super("prism", 1.1F, 30.0F, 5.0, -0.05, 0.4, 0.0, Items.AMETHYST_SHARD, 0xC48BF0);
	}

	@Override
	public boolean scans(Entity creature) {
		return creature instanceof Shulker;
	}

	@Override
	public void onExit(ServerPlayer player, XenoformPower.Live live) {
		live.reflecting = false;
		clearWall(player, live);
	}

	@Override
	public void onKey(ServerPlayer player, XenoformPower.Live live, PowerKey key, boolean down) {
		if (key == PowerKey.ABILITY_3) {
			if (down != live.reflecting) {
				live.reflecting = down;
				if (down) {
					sound(player, SoundEvents.AMETHYST_BLOCK_PLACE, 1.0F, 0.8F);
					cooldown(player, live, V, 1);
				}
			}
			return;
		}
		if (!down) {
			return;
		}
		switch (key) {
			case ABILITY_1 -> {
				if (ready(player, live, R)) {
					if (player.isShiftKeyDown()) {
						com.jaymospowers.power.cryo.CryoSpikes.iceThrow(player, true);
					} else {
						shards(player);
					}
					cooldown(player, live, R, SHARD_COOLDOWN);
				}
			}
			case ABILITY_2 -> {
				if (ready(player, live, G) && wall(player, live)) {
					cooldown(player, live, G, WALL_COOLDOWN);
				}
			}
			case ABILITY_4 -> {
				if (ready(player, live, B)) {
					if (player.isShiftKeyDown()) {
						var aimed = com.jaymospowers.power.cryo.CryoSpikes.aimedFoe(player, 16.0);
						if (aimed != null) {
							com.jaymospowers.power.cryo.CryoSpikes.bigSpike(player, aimed, true);
						} else {
							com.jaymospowers.power.cryo.CryoSpikes.spikeLine(player, true);
						}
					} else {
						spikes(player);
					}
					cooldown(player, live, B, SPIKE_COOLDOWN);
				}
			}
			default -> {
			}
		}
	}

	@Override
	public void tick(ServerPlayer player, XenoformPower.Live live) {
		ServerLevel level = player.level();
		if (live.reflecting) {
			// rooted: no walking while the stance holds
			Vec3 motion = player.getDeltaMovement();
			if (motion.horizontalDistanceSqr() > 1.0E-4) {
				player.setDeltaMovement(0.0, motion.y, 0.0);
				player.syncVelocity = true;
			}
			if (player.tickCount % 4 == 0) {
				level.sendParticles(CRYSTAL_DUST, player.getX(), player.getY() + 1.0, player.getZ(), 2, 0.5, 0.6, 0.5, 0.0);
			}
		}
		if (!live.wall.isEmpty() && level.getGameTime() >= live.wallUntil) {
			clearWall(player, live);
		}
	}

	/** In the stance, arrows go back where they came from and everything else shatters on the crystal. */
	@Override
	public boolean allowDamage(ServerPlayer player, XenoformPower.Live live, DamageSource source, float amount) {
		if (!live.reflecting || !source.is(DamageTypeTags.IS_PROJECTILE)) {
			return true;
		}
		ServerLevel level = player.level();
		Entity incoming = source.getDirectEntity();
		Vec3 at = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
		if (incoming instanceof AbstractArrow old) {
			Vec3 back = old.getDeltaMovement().scale(-1.0);
			if (source.getEntity() != null && source.getEntity() != player) {
				back = source.getEntity().getEyePosition().subtract(at);
			}
			if (back.lengthSqr() < 1.0E-4) {
				back = player.getLookAngle();
			}
			Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
			arrow.setPos(at.x, at.y, at.z);
			arrow.setBaseDamage(2.5);
			arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
			arrow.shoot(back.x, back.y, back.z, REFLECT_SPEED, 0.5F);
			level.addFreshEntity(arrow);
			old.discard();
			sound(player, SoundEvents.AMETHYST_CLUSTER_HIT, 1.0F, 1.6F);
		} else {
			if (incoming != null) {
				incoming.discard();
			}
			sound(player, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.0F, 1.2F);
		}
		level.sendParticles(CRYSTAL_DUST, at.x, at.y, at.z, 10, 0.3, 0.3, 0.3, 0.0);
		return false;
	}

	@Override
	public boolean skipsMovementCheck(ServerPlayer player, XenoformPower.Live live) {
		return false;
	}

	// ---- Geode ----

	/** (0.20.21) Geode is its own evolved form now: the Ultimate move, health bar, model and kit are in {@code Geode}. */
	@Override
	public XenoUltimate evolved() {
		return geode;
	}

	private static void shards(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		for (int i = 0; i < SHARDS; i++) {
			double spread = Math.toRadians((i - (SHARDS - 1) / 2.0) * SHARD_SPREAD_DEGREES);
			Vec3 dir = look.yRot((float)spread).normalize();
			Vec3 end = eye.add(dir.scale(SHARD_RANGE));
			AABB box = player.getBoundingBox().expandTowards(dir.scale(SHARD_RANGE)).inflate(1.0);
			EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, player, eye, end, box,
				e -> e instanceof LivingEntity living && living.isAlive() && e != player && !e.isSpectator() && !(e instanceof ArmorStand), 0.4F);
			Vec3 stop = hit != null ? hit.getLocation() : end;
			int travelTicks = Math.max(4, Math.min(12, (int)(eye.distanceTo(stop) / 2.2)));
			com.jaymospowers.core.fx.MagicFx.shard(level, eye.add(dir.scale(0.6)), stop, 1.0F, 0xC48BF0, travelTicks);
			double length = stop.distanceTo(eye);
			for (double d = 1.0; d < length; d += 1.0) {
				Vec3 p = eye.add(dir.scale(d));
				level.sendParticles(CRYSTAL_DUST, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
			}
			if (hit != null && hit.getEntity() instanceof LivingEntity target) {
				target.hurtServer(level, player.damageSources().playerAttack(player), SHARD_DAMAGE);
				target.hurtTime = 0;
				com.jaymospowers.core.fx.MagicFx.shardBurst(level, stop, 4, 1.4F, 0.75F, 0xC48BF0, 9);
				level.sendParticles(CRYSTAL_DUST, stop.x, stop.y, stop.z, 8, 0.2, 0.2, 0.2, 0.0);
			}
		}
		sound(player, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.0F, 1.5F);
		sound(player, SoundEvents.SHULKER_SHOOT, 0.6F, 1.4F);
	}

	/** A wall of amethyst {@link #WALL_AHEAD} blocks in front, across your facing; only air and grass make way for it. */
	private static boolean wall(ServerPlayer player, XenoformPower.Live live) {
		clearWall(player, live);
		ServerLevel level = player.level();
		Direction facing = player.getDirection();
		Direction across = facing.getClockWise();
		BlockPos base = player.blockPosition().relative(facing, WALL_AHEAD);
		for (int w = -WALL_HALF_WIDTH; w <= WALL_HALF_WIDTH; w++) {
			for (int h = 0; h < WALL_HEIGHT; h++) {
				BlockPos pos = base.relative(across, w).above(h);
				BlockState state = level.getBlockState(pos);
				if ((state.isAir() || state.canBeReplaced()) && level.getEntities(player, new AABB(pos)).isEmpty()) {
					level.setBlock(pos, CRYSTAL, Block.UPDATE_ALL);
					live.wall.add(pos);
				}
			}
		}
		if (live.wall.isEmpty()) {
			return false;
		}
		WALL_IN.put(player.getUUID(), level.dimension());
		live.wallUntil = level.getGameTime() + WALL_TICKS;
		player.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, base, SoundEvents.AMETHYST_CLUSTER_PLACE, net.minecraft.sounds.SoundSource.PLAYERS, 1.2F, 0.7F);
		level.playSound(null, base, SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	/** Takes the wall down in the dimension it was raised in (the player may have gone through a portal since). */
	private static void clearWall(ServerPlayer player, XenoformPower.Live live) {
		ResourceKey<Level> in = WALL_IN.remove(player.getUUID());
		ServerLevel level = in == null ? null : player.level().getServer().getLevel(in);
		if (level == null) {
			level = player.level();
		}
		for (BlockPos pos : live.wall) {
			if (level.getBlockState(pos).is(Blocks.AMETHYST_BLOCK)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				level.sendParticles(CRYSTAL_DUST, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.0);
			}
		}
		if (!live.wall.isEmpty()) {
			level.playSound(null, live.wall.get(0), SoundEvents.AMETHYST_CLUSTER_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 0.9F);
		}
		live.wall.clear();
	}

	private static void spikes(ServerPlayer player) {
		ServerLevel level = player.level();
		for (LivingEntity living : around(player, AbilityPower.size(player, SPIKE_RADIUS))) {
			living.hurtServer(level, player.damageSources().playerAttack(player), SPIKE_DAMAGE);
			living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SPIKE_SLOW_TICKS, 1));
			shove(living, player.position(), 0.2, 0.35);
		}
		Vec3 feet = player.position();
		com.jaymospowers.core.fx.WaterInkFx.iceSpikeBurst(level, feet, (float)AbilityPower.size(player, SPIKE_RADIUS), 0xC48BF0);
		ring(level, CRYSTAL_DUST, feet, AbilityPower.size(player, SPIKE_RADIUS) * 0.5, 12);
		ring(level, CRYSTAL_DUST, feet, AbilityPower.size(player, SPIKE_RADIUS), 24);
		for (int i = 0; i < 16; i++) {
			double a = i / 16.0 * Math.PI * 2.0;
			double r = 1.0 + player.getRandom().nextDouble() * (AbilityPower.size(player, SPIKE_RADIUS) - 1.0);
			level.sendParticles(CRYSTAL_DUST, feet.x + Math.cos(a) * r, feet.y + 0.5, feet.z + Math.sin(a) * r, 4, 0.1, 0.5, 0.1, 0.0);
		}
		sound(player, SoundEvents.AMETHYST_CLUSTER_PLACE, 1.2F, 0.6F);
		sound(player, SoundEvents.GLASS_BREAK, 0.8F, 0.7F);
		com.jaymospowers.core.Shakes.heavy(player, feet, AbilityPower.size(player, SPIKE_RADIUS) * 2.0, 0.8F);
	}
}
