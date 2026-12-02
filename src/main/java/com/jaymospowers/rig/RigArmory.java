package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.chrono.future.FutureAndroid;
import com.jaymospowers.power.chrono.future.FutureMech;
import com.jaymospowers.power.chrono.future.FutureOmen;
import com.jaymospowers.power.chrono.future.FutureWorky;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The heavy frame's armory (Black Panther pick A15), each a Rig menu pick fired from the frame ({@link RigHeavyFrame})
 * while piloting it, and every one of them eating what its pilot carries (Andy's rule: no free shots):
 * <ul>
 * <li>the forearm cannon: one cannon shot of any kind (Kingdoms' round, heavy, explosive, chain, grape, stone or fire shot)
 * and a pinch of gunpowder, its burst by the shot ({@link #CANNON_BURST});</li>
 * <li>the minigun: a burst of {@link #MINIGUN_ROUNDS}, one musket shot each (Kingdoms' gun shot: iron nuggets or bullets),
 * and a gunpowder for the burst;</li>
 * <li>the incendiary launcher: a fire shot (or a fire charge) and a gunpowder, lobbed, setting alight whatever is near where
 * it lands;</li>
 * <li>the mortar carpet: up to {@link #MORTAR_SHELLS} shells walked out along where the pilot looks, a cannon shot and a
 * gunpowder each;</li>
 * <li>the shoulder turret: switched on, it picks off the nearest hostile creature every {@link #TURRET_EVERY} ticks, a musket
 * shot a round, until it runs dry;</li>
 * <li>the EMP: {@link #EMP_REDSTONE} redstone burned in one pulse that stalls machines near (golems, the future's mechs and
 * androids, other frames) and drains other Rigs' charge.</li>
 * </ul>
 * Blasts break no blocks. Shots of the pilot's own don't hurt their own frame (RigHeavyFrame#hurtServer).
 */
public final class RigArmory {
	/** Kingdoms' cannon shot, by item id, and its burst (explosion power) out of the forearm cannon. */
	static final Map<String, Float> CANNON_BURST = Map.of(
		"jaymoskingdoms:round_shot", 2.0F, "jaymoskingdoms:heavy_shot", 2.6F, "jaymoskingdoms:explosive_shell", 3.2F,
		"jaymoskingdoms:chain_shot", 1.6F, "jaymoskingdoms:grape_shot", 1.6F, "jaymoskingdoms:stone_shot", 1.8F,
		"jaymoskingdoms:fire_shot", 2.0F);
	static final String FIRE_SHOT = "jaymoskingdoms:fire_shot";
	/** Kingdoms' musket shot (iron nuggets, WeaponMod's bullets). */
	static final TagKey<Item> MUSKET_SHOT = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymoskingdoms", "gun_shot"));
	/** The guns' reach (blocks) and how fast a shell flies (blocks a tick, for its time to land). */
	static final double RANGE = 64.0, SHELL_SPEED = 3.0;
	/** The cannon's cooldown (ticks). */
	static final int CANNON_COOLDOWN = 40;
	/** The minigun: rounds to a burst, ticks between them, their spread, hurt, and the cooldown after. */
	static final int MINIGUN_ROUNDS = 12, MINIGUN_GAP = 2, MINIGUN_COOLDOWN = 40;
	static final double MINIGUN_SPREAD = 0.05;
	static final float MINIGUN_DAMAGE = 4.0F;
	/** The incendiary: its reach (blocks), how wide it burns, how long those caught burn (seconds), and its cooldown. */
	static final double FIRE_RANGE = 32.0, FIRE_RADIUS = 3.0;
	static final float FIRE_SECONDS = 6.0F;
	static final int FIRE_COOLDOWN = 80;
	/** The mortar: shells, the nearest and furthest they fall (blocks), ticks between them, their burst, and the cooldown. */
	static final int MORTAR_SHELLS = 6, MORTAR_GAP = 6, MORTAR_COOLDOWN = 20 * 10;
	static final double MORTAR_NEAR = 10.0, MORTAR_FAR = 30.0;
	static final float MORTAR_BURST = 2.2F;
	/** The turret: how far it sees, how often it fires (ticks), and its hurt. */
	static final double TURRET_RANGE = 16.0;
	static final int TURRET_EVERY = 10;
	static final float TURRET_DAMAGE = 3.0F;
	/** The EMP: redstone it burns, its reach, how long machines stall (ticks), the charge it drains from other Rigs, and its cooldown. */
	static final int EMP_REDSTONE = 4, EMP_STALL = 100, EMP_DRAIN = 200, EMP_COOLDOWN = 20 * 20;
	static final double EMP_RADIUS = 10.0;
	static final int EMP_COLOR = 0x7FD8FF;

	/** On the player: their frame's shoulder turret is switched on (synced, for the Rig menu). */
	public static final AttachmentType<Boolean> TURRET = AttachmentRegistry.create(JaymosPowers.id("rig_heavy_turret"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** Each player's guns' next ready time (game time), by pick. */
	private static final Map<UUID, Map<Integer, Long>> READY = new HashMap<>();

	private RigArmory() {
	}

	public static boolean turretOn(Player player) {
		return Boolean.TRUE.equals(player.getAttached(TURRET));
	}

	private static void say(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_heavy." + key, args).withStyle(ChatFormatting.GRAY));
	}

	// ---- ammunition ------------------------------------------------------------------------------------------------------

	/** How many of what {@code which} matches {@code player} carries (all the creative player wants). */
	static int count(ServerPlayer player, Predicate<ItemStack> which) {
		if (player.isCreative()) {
			return Integer.MAX_VALUE;
		}
		int n = 0;
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && which.test(stack)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** Takes {@code amount} of what {@code which} matches from {@code player}'s pack; false, taking nothing, if they don't have that many. */
	static boolean take(ServerPlayer player, Predicate<ItemStack> which, int amount) {
		if (player.isCreative()) {
			return true;
		}
		if (count(player, which) < amount) {
			return false;
		}
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize() && amount > 0; i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && which.test(stack)) {
				int used = Math.min(amount, stack.getCount());
				stack.shrink(used);
				amount -= used;
			}
		}
		return true;
	}

	private static String id(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static boolean cannonShot(ItemStack stack) {
		return CANNON_BURST.containsKey(id(stack));
	}

	private static boolean musketShot(ItemStack stack) {
		return stack.is(MUSKET_SHOT);
	}

	/** The first cannon shot in {@code player}'s pack (its id), taken with a gunpowder; null, taking nothing, if either is missing. */
	private static @Nullable String loadShell(ServerPlayer player) {
		if (count(player, s -> s.is(Items.GUNPOWDER)) < 1) {
			return null;
		}
		String kind = player.isCreative() ? "jaymoskingdoms:round_shot" : null;
		if (kind == null) {
			Inventory inventory = player.getInventory();
			for (int i = 0; i < inventory.getContainerSize() && kind == null; i++) {
				ItemStack stack = inventory.getItem(i);
				if (!stack.isEmpty() && cannonShot(stack)) {
					kind = id(stack);
					stack.shrink(1);
				}
			}
		}
		if (kind != null) {
			take(player, s -> s.is(Items.GUNPOWDER), 1);
		}
		return kind;
	}

	private static boolean ready(ServerPlayer player, int gun) {
		return player.level().getGameTime() >= READY.computeIfAbsent(player.getUUID(), u -> new HashMap<>()).getOrDefault(gun, 0L);
	}

	private static void cool(ServerPlayer player, int gun, int ticks) {
		READY.computeIfAbsent(player.getUUID(), u -> new HashMap<>()).put(gun, player.level().getGameTime() + ticks);
	}

	// ---- aiming ------------------------------------------------------------------------------------------------------------

	/** A gun's muzzle on {@code frame}: its right forearm, or its shoulder ({@code shoulder}). */
	private static Vec3 muzzle(RigHeavyFrame frame, boolean shoulder) {
		Vec3 right = Vec3.directionFromRotation(0.0F, frame.getYRot() + 90.0F);
		return frame.position().add(0.0, frame.getBbHeight() * (shoulder ? 0.9 : 0.6), 0.0).add(right.scale(shoulder ? -1.0 : 1.2));
	}

	/** Where {@code pilot} is looking, out to {@code range}: the block or creature first in the way (never the frame or the pilot). */
	private static Vec3 aimed(ServerLevel level, RigHeavyFrame frame, ServerPlayer pilot, double range) {
		Vec3 eye = pilot.getEyePosition();
		Vec3 end = eye.add(pilot.getLookAngle().scale(range));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pilot));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, pilot, eye, end, new AABB(eye, end).inflate(1.0),
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != frame && e != pilot, 0.3F);
		return hit != null ? hit.getLocation() : end;
	}

	/** A round from {@code from} along {@code dir}: the first creature it meets is hurt; the tracer and the dust where it stops. */
	private static void round(ServerLevel level, RigHeavyFrame frame, ServerPlayer pilot, Vec3 from, Vec3 dir, double range, float damage) {
		Vec3 end = from.add(dir.scale(range));
		BlockHitResult block = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, frame));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, frame, from, end, new AABB(from, end).inflate(0.5),
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != frame && e != pilot, 0.3F);
		if (hit != null) {
			end = hit.getLocation();
			if (hit.getEntity() instanceof LivingEntity target) {
				DamageSource source = level.damageSources().playerAttack(pilot);
				target.hurtServer(level, source, damage);
			}
		}
		Vec3 step = end.subtract(from);
		double len = step.length();
		for (double t = 0.0; t < len; t += 2.0) {
			Vec3 p = from.add(step.scale(t / Math.max(len, 1.0E-4)));
			level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 3, 0.1, 0.1, 0.1, 0.1);
		level.sendParticles(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 4, 0.0, 0.0, 0.0, 0.0);
	}

	/** A shell's smoke trail from {@code from} to {@code to}, arcing up by {@code arc} of its length. */
	private static void trail(ServerLevel level, Vec3 from, Vec3 to, double arc) {
		Vec3 step = to.subtract(from);
		double len = step.length();
		for (double t = 0.0; t < len; t += 1.0) {
			Vec3 p = from.add(step.scale(t / Math.max(len, 1.0E-4))).add(0.0, Math.sin(Math.PI * t / Math.max(len, 1.0)) * len * arc, 0.0);
			level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	// ---- the guns --------------------------------------------------------------------------------------------------------

	/** A Rig menu pick for the armory (from {@link RigPicks#use}). */
	static void use(ServerPlayer pilot, int gun) {
		RigHeavyFrame frame = RigHeavy.piloting(pilot);
		if (frame == null) {
			say(pilot, "no_frame");
			return;
		}
		if (gun == RigPicks.TURRET) {
			boolean on = !turretOn(pilot);
			if (on) {
				pilot.setAttached(TURRET, true);
			} else {
				pilot.removeAttached(TURRET);
			}
			say(pilot, on ? "turret_on" : "turret_off");
			pilot.level().playSound(null, frame.getX(), frame.getY() + 4.0, frame.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.8F, on ? 0.8F : 0.6F);
			return;
		}
		if (!ready(pilot, gun)) {
			return;
		}
		switch (gun) {
			case RigPicks.FRAME_CANNON -> cannon(pilot, frame);
			case RigPicks.MINIGUN -> minigun(pilot, frame);
			case RigPicks.INCENDIARY -> incendiary(pilot, frame);
			case RigPicks.MORTAR -> mortar(pilot, frame);
			case RigPicks.EMP -> emp(pilot, frame);
			default -> {
			}
		}
	}

	private static void cannon(ServerPlayer pilot, RigHeavyFrame frame) {
		String kind = loadShell(pilot);
		if (kind == null) {
			say(pilot, "no_shell");
			return;
		}
		cool(pilot, RigPicks.FRAME_CANNON, CANNON_COOLDOWN);
		ServerLevel level = pilot.level();
		Vec3 from = muzzle(frame, false);
		Vec3 to = aimed(level, frame, pilot, RANGE);
		frame.fired("cannon");
		trail(level, from, to, 0.0);
		level.sendParticles(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 4, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.5F, 1.4F);
		float burst = CANNON_BURST.getOrDefault(kind, 2.0F);
		boolean fire = FIRE_SHOT.equals(kind);
		RigActives.later(pilot, (int) Math.max(1, from.distanceTo(to) / SHELL_SPEED), () -> {
			level.explode(pilot, null, null, to.x, to.y + 0.2, to.z, burst, fire, Level.ExplosionInteraction.NONE);
		});
	}

	private static void minigun(ServerPlayer pilot, RigHeavyFrame frame) {
		int rounds = Math.min(MINIGUN_ROUNDS, count(pilot, RigArmory::musketShot));
		if (rounds <= 0 || !take(pilot, s -> s.is(Items.GUNPOWDER), 1)) {
			say(pilot, "no_shot");
			return;
		}
		take(pilot, RigArmory::musketShot, rounds);
		cool(pilot, RigPicks.MINIGUN, MINIGUN_COOLDOWN + rounds * MINIGUN_GAP);
		ServerLevel level = pilot.level();
		for (int i = 0; i < rounds; i++) {
			RigActives.later(pilot, i * MINIGUN_GAP, () -> {
				if (!frame.isAlive() || RigHeavy.piloting(pilot) != frame) {
					return;
				}
				frame.fired("cannon");
				Vec3 from = muzzle(frame, false);
				Vec3 dir = aimed(level, frame, pilot, RANGE).subtract(from).normalize()
					.add(level.getRandom().nextGaussian() * MINIGUN_SPREAD, level.getRandom().nextGaussian() * MINIGUN_SPREAD, level.getRandom().nextGaussian() * MINIGUN_SPREAD)
					.normalize();
				round(level, frame, pilot, from, dir, RANGE, MINIGUN_DAMAGE);
				level.playSound(null, from.x, from.y, from.z, SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.8F, 1.6F);
			});
		}
	}

	private static void incendiary(ServerPlayer pilot, RigHeavyFrame frame) {
		boolean fireShot = count(pilot, s -> FIRE_SHOT.equals(id(s))) > 0;
		Predicate<ItemStack> round = fireShot ? s -> FIRE_SHOT.equals(id(s)) : s -> s.is(Items.FIRE_CHARGE);
		if (count(pilot, round) < 1 || count(pilot, s -> s.is(Items.GUNPOWDER)) < 1) {
			say(pilot, "no_fire");
			return;
		}
		take(pilot, round, 1);
		take(pilot, s -> s.is(Items.GUNPOWDER), 1);
		cool(pilot, RigPicks.INCENDIARY, FIRE_COOLDOWN);
		ServerLevel level = pilot.level();
		Vec3 from = muzzle(frame, true);
		Vec3 to = aimed(level, frame, pilot, FIRE_RANGE);
		frame.fired("shell");
		trail(level, from, to, 0.2);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.7F);
		RigActives.later(pilot, (int) Math.max(1, from.distanceTo(to) / SHELL_SPEED), () -> {
			level.sendParticles(ParticleTypes.FLAME, to.x, to.y + 0.5, to.z, 60, FIRE_RADIUS * 0.5, 0.5, FIRE_RADIUS * 0.5, 0.05);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2F, 0.6F);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(to, to).inflate(FIRE_RADIUS),
				e -> e.isAlive() && e != frame && e != pilot && e.position().distanceTo(to) <= FIRE_RADIUS)) {
				e.igniteForSeconds(FIRE_SECONDS);
				e.hurtServer(level, level.damageSources().inFire(), 2.0F);
			}
			// the ground round it catches where its pilot may light a fire
			BlockPos centre = BlockPos.containing(to);
			for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-2, -1, -2), centre.offset(2, 1, 2))) {
				if (level.getRandom().nextFloat() < 0.35F && level.getBlockState(pos).isAir() && BaseFireBlock.canBePlacedAt(level, pos, net.minecraft.core.Direction.UP)
					&& level.mayInteract(pilot, pos)) {
					level.setBlockAndUpdate(pos.immutable(), BaseFireBlock.getState(level, pos));
				}
			}
		});
	}

	private static void mortar(ServerPlayer pilot, RigHeavyFrame frame) {
		int shells = Math.min(MORTAR_SHELLS, Math.min(count(pilot, RigArmory::cannonShot), count(pilot, s -> s.is(Items.GUNPOWDER))));
		if (shells <= 0) {
			say(pilot, "no_shell");
			return;
		}
		cool(pilot, RigPicks.MORTAR, MORTAR_COOLDOWN);
		ServerLevel level = pilot.level();
		Vec3 look = pilot.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
		Vec3 base = frame.position();
		for (int i = 0; i < shells; i++) {
			if (loadShell(pilot) == null) {
				break;
			}
			double far = MORTAR_NEAR + (MORTAR_FAR - MORTAR_NEAR) * i / Math.max(1, MORTAR_SHELLS - 1);
			Vec3 spot = base.add(look.scale(far));
			BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(spot));
			Vec3 land = new Vec3(spot.x, ground.getY(), spot.z);
			int delay = i * MORTAR_GAP;
			RigActives.later(pilot, delay, () -> {
				if (!frame.isAlive()) {
					return;
				}
				frame.fired("shell");
				Vec3 from = muzzle(frame, true);
				MagicFx.spectacle("C4", level, from, "pierre01/missileboost", 0.06F, 0xFFAC6C, 14, MagicFx.BLAST, Vec3.ZERO, 0.8F); // C4
				level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.5F, 0.5F);
				trail(level, from, land, 0.3);
			});
			RigActives.later(pilot, delay + (int) (land.distanceTo(base) / SHELL_SPEED) + 10, () ->
				level.explode(pilot, land.x, land.y + 0.2, land.z, MORTAR_BURST, Level.ExplosionInteraction.NONE));
		}
	}

	private static boolean machine(LivingEntity e) {
		return e instanceof IronGolem || e instanceof FutureMech || e instanceof FutureAndroid || e instanceof FutureOmen || e instanceof FutureWorky
			|| e instanceof RigHeavyFrame;
	}

	private static void emp(ServerPlayer pilot, RigHeavyFrame frame) {
		if (!take(pilot, s -> s.is(Items.REDSTONE), EMP_REDSTONE)) {
			say(pilot, "no_redstone", EMP_REDSTONE);
			return;
		}
		cool(pilot, RigPicks.EMP, EMP_COOLDOWN);
		ServerLevel level = pilot.level();
		Vec3 at = frame.position().add(0.0, frame.getBbHeight() * 0.5, 0.0);
		frame.fired("shell");
		com.jaymospowers.core.fx.MagicFx.ring(level, frame.position().add(0.0, 0.5, 0.0), (float) EMP_RADIUS, EMP_COLOR);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 80, EMP_RADIUS * 0.4, 1.5, EMP_RADIUS * 0.4, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 2.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0F, 1.6F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, frame.getBoundingBox().inflate(EMP_RADIUS),
			e -> e.isAlive() && e != frame && e != pilot && e.distanceTo(frame) <= EMP_RADIUS)) {
			if (machine(e)) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, EMP_STALL, 5));
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, EMP_STALL, 2));
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 15, 0.4, 0.6, 0.4, 0.2);
			} else if (e instanceof ServerPlayer other && Rig.wearsAny(other)) {
				Rig.spend(other, Math.min(EMP_DRAIN, Rig.charge(other)));
			}
		}
	}

	// ---- the turret --------------------------------------------------------------------------------------------------------

	/** Every tick, for every player (from {@link RigPicks#init}'s tick). */
	static void tick(ServerPlayer player) {
		if (!turretOn(player) || player.tickCount % TURRET_EVERY != 0) {
			return;
		}
		RigHeavyFrame frame = RigHeavy.piloting(player);
		if (frame == null) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 from = muzzle(frame, true);
		LivingEntity target = null;
		double best = TURRET_RANGE * TURRET_RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, frame.getBoundingBox().inflate(TURRET_RANGE),
			e -> e instanceof Enemy && e.isAlive() && !e.isSpectator() && e != frame)) {
			double d = e.distanceToSqr(from);
			if (d < best && hasSight(level, frame, from, e)) {
				best = d;
				target = e;
			}
		}
		if (target == null) {
			return;
		}
		if (!take(player, RigArmory::musketShot, 1)) {
			player.removeAttached(TURRET);
			say(player, "turret_dry");
			return;
		}
		Vec3 dir = target.getBoundingBox().getCenter().subtract(from).normalize();
		round(level, frame, player, from, dir, TURRET_RANGE + 2.0, TURRET_DAMAGE);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.6F, 1.8F);
	}

	private static boolean hasSight(ServerLevel level, Entity frame, Vec3 from, LivingEntity e) {
		return level.clip(new ClipContext(from, e.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, frame)).getType() == HitResult.Type.MISS;
	}

	static void forget(ServerPlayer player) {
		READY.remove(player.getUUID());
	}
}
