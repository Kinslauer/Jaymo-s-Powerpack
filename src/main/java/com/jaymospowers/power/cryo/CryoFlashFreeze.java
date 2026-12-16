package com.jaymospowers.power.cryo;

import com.jaymospowers.core.Roads;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.smoke.SmokeField;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (0.14.0) B, Flash Freeze: the creature you look at (within {@link #RANGE} blocks, not through walls) is shut in a shell
 * of packed ice for {@link #HOLD_TICKS} (3 s; Encase: longer with each Mastery rank, up to 5 s, and bosses too), frozen through: held still, too numb to strike, the cold biting. Built like
 * Kingdoms' Frost-born ice prison ({@code FrostPrison}: shorter, and far more often than its once a day): the shell goes
 * only into air round it (nothing is broken to make it) and always melts away ({@link CryoIce}), early if the prisoner
 * dies. Smoke round it turns to freezing fog.
 *
 * <p>Two roads ({@link Roads}): the light road's Ice Cuffs hold {@link #CUFFS_TICKS} (5 s) and do no frost harm, and a
 * foe downed in them is bound alive; the dark road's Shatter bursts the shell after {@link #HOLD_TICKS} (3 s) and its
 * shards hit everyone within {@link #SHATTER_RADIUS} blocks, bystanders too, and a downed foe in it is shattered dead.
 */
public final class CryoFlashFreeze {
	static final double RANGE = 16.0;
	public static final int HOLD_TICKS = 60;
	/** (Encase) Each Mastery rank holds it this much longer (ticks), up to the most (3 to 5 s). */
	static final int HOLD_PER_RANK = 8, HOLD_MOST = 100;
	public static final int COOLDOWN = 240;
	public static final int COOLDOWN_MASTERED = 180;
	/** Ice Cuffs (light road): how long the shell holds (ticks). */
	static final int CUFFS_TICKS = 100;
	/** Shatter (dark road): how far the shards fly (blocks) and what each does. */
	static final double SHATTER_RADIUS = 3.0;
	static final float SHATTER_DAMAGE = 6.0F;
	/** How a shell was cast: the plain Flash Freeze, or one of the two roads. */
	static final int PLAIN = 0, LIGHT = 1, DARK = 2;
	/** The biggest thing that fits in the ice: width and height (blocks). */
	static final double MAX_WIDTH = 2.0, MAX_HEIGHT = 3.2;
	/** Smoke this near the prisoner freezes. */
	static final double FOG_RADIUS = 2.5;

	/** A shell standing: who's in it, its blocks, and when it melts (game time); where it holds the prisoner. */
	private record Shell(ServerLevel level, LivingEntity target, List<BlockPos> ice, long until, Vec3 at, ServerPlayer owner, int road) {
	}

	private static final List<Shell> SHELLS = new ArrayList<>();

	private CryoFlashFreeze() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(CryoFlashFreeze::tick);
		// (CryoIce melts the blocks themselves on a server stop)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SHELLS.clear());
	}

	static void cast(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		double range = RANGE * CryoPower.strength(player);
		HitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			range = wall.getLocation().distanceTo(eye);
		}
		EntityHitResult aimed = ProjectileUtil.getEntityHitResult(player, eye, eye.add(look.scale(range)),
			player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0),
			e -> e instanceof LivingEntity living && living.isAlive() && !(e instanceof ArmorStand) && e != player && !e.isSpectator(), range * range);
		if (aimed == null || !(aimed.getEntity() instanceof LivingEntity target) || jailed(target)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.cryo_freeze_nothing").withStyle(ChatFormatting.GRAY));
			return;
		}
		// (Encase) 3 s, longer with each Mastery rank, up to 5
		int hold = Math.round(Math.min(HOLD_MOST, HOLD_TICKS + HOLD_PER_RANK * com.jaymospowers.core.Mastery.rank(player)) * CryoPower.strength(player));
		int road = PLAIN;
		if (Roads.dark(player, "cryo")) {
			// Shatter: bursts when the hold (3 s, more with rank) runs out
			road = DARK;
		} else {
			// Ice Cuffs: 2 s longer than the plain hold (5 s at the start)
			road = LIGHT;
			hold += Math.round((CUFFS_TICKS - HOLD_TICKS) * CryoPower.strength(player));
		}
		encase(player, target, hold, road);
		CryoPower.cooldown(player, CryoState.FREEZE, CryoPower.mastered(player) ? COOLDOWN_MASTERED : COOLDOWN);
		CryoMoves.begin(player, CryoMoves.FREEZE);
	}

	/**
	 * Shuts {@code target} in ice for {@code hold} ticks (Flash Freeze, the Glacier Rampart). (Encase) Something too big for a
	 * shell (a boss) is still held: frozen through and pinned where it stands, the ice crusting it instead of walling it in.
	 */
	static void encase(ServerPlayer player, LivingEntity target, int hold) {
		encase(player, target, hold, PLAIN);
	}

	/** {@link #encase(ServerPlayer, LivingEntity, int)} cast down a road ({@link #PLAIN}, {@link #LIGHT} or {@link #DARK}). */
	static void encase(ServerPlayer player, LivingEntity target, int hold, int road) {
		ServerLevel level = player.level();
		if (jailed(target)) {
			return;
		}
		// (power parity 3) the Flourish meter holds it longer: a tenth more each tier
		hold = Math.round(hold * CryoPower.flourishScale(player));
		boolean big = target.getBbWidth() > MAX_WIDTH || target.getBbHeight() > MAX_HEIGHT;
		AABB box = target.getBoundingBox();
		BlockPos lo = BlockPos.containing(box.minX, box.minY, box.minZ);
		BlockPos hi = BlockPos.containing(box.maxX - 1.0E-4, box.maxY - 1.0E-4, box.maxZ - 1.0E-4);
		List<BlockPos> ice = new ArrayList<>();
		for (BlockPos pos : big ? List.<BlockPos>of() : BlockPos.betweenClosed(lo.offset(-1, -1, -1), hi.offset(1, 1, 1))) {
			boolean inside = pos.getX() >= lo.getX() && pos.getX() <= hi.getX() && pos.getY() >= lo.getY() && pos.getY() <= hi.getY()
				&& pos.getZ() >= lo.getZ() && pos.getZ() <= hi.getZ();
			if (!inside && level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), e -> !e.isSpectator()).isEmpty()
				&& CryoIce.place(level, pos.immutable(), Blocks.PACKED_ICE.defaultBlockState(), hold, CryoIce.Mode.AIR)) {
				ice.add(pos.immutable());
			}
		}
		SHELLS.add(new Shell(level, target, ice, level.getGameTime() + hold, target.position(), player, road));
		com.jaymospowers.core.trials.PowerTrials.count(player, "cryo.flash_freeze", 1);
		com.jaymospowers.core.trials.PowerTrials.reach(player, "cryo.freeze_big", (int)target.getMaxHealth());
		freeze(player, target, road);
		if (road != LIGHT) {
			CryoFrostbite.bite(target, player, 2);
		}
		target.setDeltaMovement(0.0, Math.min(0.0, target.getDeltaMovement().y), 0.0);
		target.syncVelocity = true;
		SmokeField.freeze(level, box.getCenter(), FOG_RADIUS);
		Vec3 c = box.getCenter();
		level.sendParticles(ParticleTypes.SNOWFLAKE, c.x, c.y, c.z, 30, box.getXsize() * 0.6, box.getYsize() * 0.5, box.getZsize() * 0.6, 0.05);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** Whether {@code entity} is shut in a Flash Freeze now. */
	public static boolean jailed(LivingEntity entity) {
		for (Shell shell : SHELLS) {
			if (shell.target == entity) {
				return true;
			}
		}
		return false;
	}

	/** The blocks of ice of {@code target}'s shell (empty if it isn't in one), so a burst can blow them apart. */
	public static List<BlockPos> iceOf(LivingEntity target) {
		for (Shell shell : SHELLS) {
			if (shell.target == target) {
				return List.copyOf(shell.ice);
			}
		}
		return List.of();
	}

	/**
	 * {@code target} bursts out of its shell now (an Emberborn's vent, {@code RunningHot}): the ice breaks away with its shards
	 * and glass, but it is no Shatter: nobody is hurt by it and the cuffs take no one. False if it isn't in one.
	 */
	public static boolean breakOut(LivingEntity target) {
		for (Shell shell : SHELLS) {
			if (shell.target == target) {
				SHELLS.remove(shell);
				burstFx(shell.level, shell, target.getBoundingBox().getCenter());
				return true;
			}
		}
		return false;
	}

	/** Held still, too numb to strike, frozen through. */
	private static void freeze(ServerPlayer by, LivingEntity target, int road) {
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 9, false, false), by);
		target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 20, 4, false, false), by);
		target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20, 4, false, false), by);
		if (road != LIGHT && target.canFreeze()) {
			target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze() + 20));
		}
	}

	private static void tick(MinecraftServer server) {
		if (SHELLS.isEmpty()) {
			return;
		}
		// walk a copy: a dark-road shatter hurts a foe in another shell, and Shatter's damage hook can then break that
		// shell (shatterBy takes it out of SHELLS) mid-walk
		for (Shell shell : new ArrayList<>(SHELLS)) {
			if (!SHELLS.contains(shell)) {
				continue;
			}
			if (!shell.target.isAlive() || shell.target.level() != shell.level) {
				// the ice falls away with nobody in it (Shatter still bursts where it stood)
				if (shell.road == DARK) {
					shatter(shell);
				}
				CryoIce.meltNow(shell.level, shell.ice, shell.until);
				SHELLS.remove(shell);
				continue;
			}
			if (shell.level.getGameTime() >= shell.until) {
				SHELLS.remove(shell);
				if (shell.road == DARK) {
					shatter(shell);
				} else if (shell.road == LIGHT) {
					// a foe downed in the cuffs is taken alive
					Roads.bindAlive(shell.level, shell.target);
				}
				continue;
			}
			// (Encase) a creature (not a player, whose own client moves them) is pinned where the ice caught it: bosses too
			if (!(shell.target instanceof net.minecraft.world.entity.player.Player)) {
				shell.target.setPos(shell.at);
				shell.target.setDeltaMovement(Vec3.ZERO);
				if (shell.ice.isEmpty() && shell.level.getGameTime() % 5 == 0) {
					AABB b = shell.target.getBoundingBox();
					shell.level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
						b.getCenter().x, b.getCenter().y, b.getCenter().z, 12, b.getXsize() * 0.4, b.getYsize() * 0.4, b.getZsize() * 0.4, 0.0);
				}
			}
			shell.target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 9, false, false));
			shell.target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 20, 4, false, false));
			shell.target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20, 4, false, false));
			if (shell.road != LIGHT && shell.target.canFreeze()) {
				shell.target.setTicksFrozen(Math.max(shell.target.getTicksFrozen(), shell.target.getTicksRequiredToFreeze() + 20));
			}
		}
	}

	/**
	 * Power parity 3 ({@link CryoShatter}): a combo finisher breaks the shell round {@code target} now. Its shards hit the
	 * prisoner and every foe within {@link #SHATTER_RADIUS} blocks for {@code damage} (a dark-road shell its bystanders too),
	 * and stagger them, bosses included. Ice Cuffs (the light road) only stagger: nobody is hurt or killed. False if
	 * {@code target} isn't shut in a shell.
	 */
	static boolean shatterBy(ServerPlayer by, LivingEntity target, float damage) {
		Shell shell = null;
		for (Shell s : SHELLS) {
			if (s.target == target) {
				shell = s;
				break;
			}
		}
		if (shell == null) {
			return false;
		}
		SHELLS.remove(shell);
		ServerLevel level = shell.level;
		Vec3 c = target.getBoundingBox().getCenter();
		burstFx(level, shell, c);
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(SHATTER_RADIUS),
			e -> e != by && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand))) {
			boolean mark = body == target || Roads.setOn(by, body) || shell.road == DARK && Roads.bystander(by, body);
			if (!mark || body.getBoundingBox().getCenter().distanceTo(c) > SHATTER_RADIUS + body.getBbWidth() * 0.5) {
				continue;
			}
			if (shell.road != LIGHT && !Downed.isDowned(body)) {
				body.setInvulnerableTime(0);
				body.hurtServer(level, level.damageSources().playerAttack(by), damage);
			} else if (shell.road == DARK) {
				Roads.finish(level, body, by);
				continue;
			}
			CryoShatter.stagger(level, body, by, c);
		}
		if (shell.road == LIGHT && target.isAlive()) {
			// (the cuffs broken early still take a downed foe alive)
			Roads.bindAlive(level, target);
		}
		return true;
	}

	/** The shell's burst: its ice gone, shards and a ring of frost, glass breaking. */
	private static void burstFx(ServerLevel level, Shell shell, Vec3 c) {
		CryoIce.meltNow(level, shell.ice, shell.until);
		com.jaymospowers.core.fx.MagicFx.shardBurst(level, c, 14, (float)SHATTER_RADIUS, 1.0F, CryoPower.COLOR, 12);
		com.jaymospowers.core.fx.MagicFx.ring(level, c, (float)SHATTER_RADIUS, CryoPower.COLOR);
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
			c.x, c.y, c.z, 30, 0.6, 0.6, 0.6, 0.15);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.4F, 0.7F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.2F);
	}

	/**
	 * (Shatter) The shell bursts: its shards hit the prisoner and everyone within {@link #SHATTER_RADIUS} blocks, set on
	 * the caster or a bystander alike. Anyone already downed is shattered dead.
	 */
	private static void shatter(Shell shell) {
		ServerLevel level = shell.level;
		Vec3 c = shell.target.isAlive() && shell.target.level() == level ? shell.target.getBoundingBox().getCenter() : shell.at.add(0.0, 1.0, 0.0);
		burstFx(level, shell, c);
		ServerPlayer owner = shell.owner;
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(SHATTER_RADIUS),
			e -> e != owner && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand))) {
			boolean mark = body == shell.target || Roads.setOn(owner, body) || Roads.bystander(owner, body);
			if (!mark || body.getBoundingBox().getCenter().distanceTo(c) > SHATTER_RADIUS + body.getBbWidth() * 0.5) {
				continue;
			}
			if (Downed.isDowned(body)) {
				Roads.finish(level, body, owner);
			} else {
				body.hurtServer(level, level.damageSources().playerAttack(owner), SHATTER_DAMAGE * CryoPower.strength(owner));
			}
		}
	}
}
