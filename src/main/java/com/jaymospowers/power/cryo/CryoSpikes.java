package com.jaymospowers.power.cryo;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.fx.WaterInkFx;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ice / Amethyst spike moves ported from GlitchyTurtle's Avatar Addon (GPL-3.0):
 * <ul>
 * <li><b>Spike Line ({@code IceSpikeLine})</b>: a jagged line of spikes erupting forward along aim, damaging, slowing,
 * and lifting foes in its path.</li>
 * <li><b>Big Spike ({@code IceBigSpike})</b>: a tall erupting spike beneath an aimed foe that launches them skyward.</li>
 * <li><b>Ice Throw ({@code IceThrow})</b>: a heavy tumbling chunk of ice or amethyst hurled straight ahead that shatters
 * in 3D shards on impact.</li>
 * </ul>
 * Shared between Cryokinesis (packed ice) and Crystal Xeno {@code Prism} (amethyst).
 */
public final class CryoSpikes {
	static final int LINE_LENGTH = 11, LINE_STAND_TICKS = 50;
	static final float LINE_DAMAGE = 5.0F, BIG_SPIKE_DAMAGE = 6.5F, THROW_DAMAGE = 6.0F;
	static final double BIG_SPIKE_REACH = 16.0, BIG_SPIKE_LAUNCH = 1.05;
	static final double THROW_RANGE = 22.0, THROW_SPLASH = 2.6;
	static final int LINE_COOLDOWN = 140, THROW_COOLDOWN = 90;
	static final int SLOW_TICKS = 70, FREEZE_TICKS = 90;

	private static final class Line {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 dir;
		final BlockPos start;
		final boolean amethyst;
		final float strength;
		final List<BlockPos> placed = new ArrayList<>();
		final long removeAt;
		int step;
		int groundY;

		Line(ServerPlayer owner, Vec3 dir, BlockPos start, boolean amethyst, float strength, long removeAt) {
			this.owner = owner;
			this.level = owner.level();
			this.dir = dir;
			this.start = start;
			this.amethyst = amethyst;
			this.strength = strength;
			this.removeAt = removeAt;
			this.groundY = start.getY();
		}
	}

	private static final class TempBlock {
		final ServerLevel level;
		final BlockPos pos;
		final Block expected;
		final long removeAt;

		TempBlock(ServerLevel level, BlockPos pos, Block expected, long removeAt) {
			this.level = level;
			this.pos = pos;
			this.expected = expected;
			this.removeAt = removeAt;
		}
	}

	private static final List<Line> LINES = new ArrayList<>();
	private static final List<TempBlock> TEMP_BLOCKS = new ArrayList<>();

	private CryoSpikes() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(CryoSpikes::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear());
	}

	static void clear() {
		for (TempBlock tb : TEMP_BLOCKS) {
			if (tb.level.getBlockState(tb.pos).is(tb.expected)) {
				tb.level.setBlock(tb.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		TEMP_BLOCKS.clear();
		LINES.clear();
	}

	/** Erupting line of ice or amethyst spikes along {@code player}'s horizontal look. */
	public static void spikeLine(ServerPlayer player, boolean amethyst) {
		Vec3 look = player.getViewVector(1.0F);
		Vec3 dir = new Vec3(look.x, 0.0, look.z);
		if (dir.lengthSqr() < 1.0E-4) {
			return;
		}
		dir = dir.normalize();
		ServerLevel level = player.level();
		float strength = amethyst ? 1.0F : CryoPower.strength(player);
		long removeAt = level.getGameTime() + LINE_LENGTH + LINE_STAND_TICKS;
		LINES.add(new Line(player, dir, player.blockPosition(), amethyst, strength, removeAt));
		if (!amethyst) {
			CryoPower.cooldown(player, CryoState.FREEZE, LINE_COOLDOWN);
			CryoMoves.begin(player, CryoMoves.WALL);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
			amethyst ? SoundEvents.AMETHYST_CLUSTER_PLACE : SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 1.2F, 0.65F);
	}

	/** Massive single launch spike beneath {@code target} (or 5 blocks ahead if null). */
	public static void bigSpike(ServerPlayer player, @Nullable LivingEntity target, boolean amethyst) {
		ServerLevel level = player.level();
		Vec3 center = target != null ? target.position() : player.position().add(player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0).normalize().scale(5.0));
		BlockPos base = BlockPos.containing(center);
		BlockState state = (amethyst ? Blocks.AMETHYST_BLOCK : Blocks.PACKED_ICE).defaultBlockState();
		long removeAt = level.getGameTime() + LINE_STAND_TICKS;
		int color = amethyst ? WaterInkFx.AMETHYST : WaterInkFx.ICE;
		float strength = amethyst ? 1.0F : CryoPower.strength(player);
		for (int dy = 0; dy < 3; dy++) {
			BlockPos pos = base.above(dy);
			if (open(level, pos) && level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
				placeTemp(level, pos, state, amethyst, removeAt);
			}
		}
		double radius = AbilityPower.size(player, 2.2);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius, 3.0, radius),
			e -> foe(player, e))) {
			foe.hurtServer(level, player.damageSources().playerAttack(player), BIG_SPIKE_DAMAGE * strength);
			foe.setDeltaMovement(foe.getDeltaMovement().x * 0.4, BIG_SPIKE_LAUNCH, foe.getDeltaMovement().z * 0.4);
			foe.syncVelocity = true;
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 1), player);
			if (!amethyst && foe.canFreeze()) {
				foe.setTicksFrozen(Math.min(foe.getTicksRequiredToFreeze() + FREEZE_TICKS, foe.getTicksFrozen() + FREEZE_TICKS));
			}
		}
		WaterInkFx.iceSpikeBurst(level, center, (float)radius, color);
		MagicFx.boulder(level, center, center.add(0.0, 2.8, 0.0), 0.85F, color, 12);
		level.playSound(null, center.x, center.y, center.z,
			amethyst ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.4F, 0.55F);
		if (!amethyst) {
			CryoPower.cooldown(player, CryoState.FREEZE, LINE_COOLDOWN);
			CryoMoves.begin(player, CryoMoves.WALL);
		}
	}

	/** Heavy tumbling ice or amethyst chunk thrown straight ahead, shattering in 3D shards on impact. */
	public static void iceThrow(ServerPlayer player, boolean amethyst) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(THROW_RANGE));
		BlockHitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 stop = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
		AABB box = player.getBoundingBox().expandTowards(look.scale(THROW_RANGE)).inflate(0.8);
		EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(level, player, eye, stop, box,
			e -> e instanceof LivingEntity l && foe(player, l), 0.5F);
		if (entityHit != null) {
			stop = entityHit.getLocation();
		}
		int color = amethyst ? WaterInkFx.AMETHYST : WaterInkFx.ICE;
		float strength = amethyst ? 1.0F : CryoPower.strength(player);
		int flightTicks = Math.max(4, Math.min(14, (int)(eye.distanceTo(stop) / 2.2)));
		Vec3 from = eye.add(look.scale(0.8));
		MagicFx.boulder(level, from, stop, 0.65F, color, flightTicks);
		MagicFx.shard(level, from, stop, 1.1F, color, flightTicks);
		double splash = AbilityPower.size(player, THROW_SPLASH);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(stop, stop).inflate(splash), e -> foe(player, e))) {
			foe.hurtServer(level, player.damageSources().playerAttack(player), THROW_DAMAGE * strength);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 1), player);
			if (!amethyst && foe.canFreeze()) {
				foe.setTicksFrozen(Math.min(foe.getTicksRequiredToFreeze() + FREEZE_TICKS, foe.getTicksFrozen() + FREEZE_TICKS));
			}
		}
		MagicFx.blast(level, stop, (float)splash * 0.85F, color, 10);
		WaterInkFx.iceSpikeBurst(level, stop, (float)splash, color);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.9F, 0.7F);
		level.playSound(null, stop.x, stop.y, stop.z,
			amethyst ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.3F, 0.75F);
		if (!amethyst) {
			CryoPower.cooldown(player, CryoState.SHARDS, THROW_COOLDOWN);
			CryoMoves.begin(player, CryoMoves.SHARDS);
		}
	}

	/** Finds an aimed living foe within {@code reach} for Big Spike. */
	public static @Nullable LivingEntity aimedFoe(ServerPlayer player, double reach) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(reach));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player.level(), player, eye, end,
			player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
			e -> e instanceof LivingEntity l && foe(player, l), 0.7F);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		for (Iterator<Line> it = LINES.iterator(); it.hasNext(); ) {
			Line line = it.next();
			if (line.step < LINE_LENGTH) {
				grow(line);
				continue;
			}
			it.remove();
		}
		for (Iterator<TempBlock> it = TEMP_BLOCKS.iterator(); it.hasNext(); ) {
			TempBlock tb = it.next();
			if (tb.level.getGameTime() >= tb.removeAt) {
				if (tb.level.getBlockState(tb.pos).is(tb.expected)) {
					tb.level.setBlock(tb.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					tb.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, tb.expected.defaultBlockState()),
						tb.pos.getX() + 0.5, tb.pos.getY() + 0.5, tb.pos.getZ() + 0.5, 4, 0.2, 0.2, 0.2, 0.05);
				}
				it.remove();
			}
		}
		if (now % 200 == 0 && LINES.isEmpty() && TEMP_BLOCKS.isEmpty()) {
			// idle
		}
	}

	private static void grow(Line line) {
		line.step++;
		ServerLevel level = line.level;
		Vec3 at = Vec3.atBottomCenterOf(line.start).add(line.dir.scale(line.step + 0.8));
		BlockPos column = BlockPos.containing(at.x, line.groundY, at.z);
		BlockPos ground = column;
		for (int dy = 3; dy >= -3; dy--) {
			BlockPos p = column.above(dy);
			if (open(level, p) && !open(level, p.below())) {
				ground = p;
				break;
			}
		}
		line.groundY = ground.getY();
		int height = line.step == LINE_LENGTH ? 3 : (line.step % 2 == 0 ? 2 : 1);
		BlockState state = (line.amethyst ? Blocks.AMETHYST_BLOCK : Blocks.PACKED_ICE).defaultBlockState();
		for (int up = 0; up < height; up++) {
			BlockPos pos = ground.above(up);
			if (open(level, pos) && level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
				placeTemp(level, pos, state, line.amethyst, line.removeAt);
				line.placed.add(pos.immutable());
			}
		}
		Vec3 spot = Vec3.atBottomCenterOf(ground);
		int color = line.amethyst ? WaterInkFx.AMETHYST : WaterInkFx.ICE;
		MagicFx.shard(level, spot, spot.add(0.0, height + 0.8, 0.0), 0.9F, color, 8);
		if (line.step % 2 == 0 || line.step == LINE_LENGTH) {
			MagicFx.ring(level, spot.add(0.0, 0.08, 0.0), 1.4F, color);
		}
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(1.4, height + 1.0, 1.4),
			e -> foe(line.owner, e))) {
			foe.hurtServer(level, line.owner.damageSources().playerAttack(line.owner), LINE_DAMAGE * line.strength);
			foe.setDeltaMovement(foe.getDeltaMovement().add(line.dir.x * 0.25, 0.45, line.dir.z * 0.25));
			foe.syncVelocity = true;
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 1), line.owner);
			if (!line.amethyst && foe.canFreeze()) {
				foe.setTicksFrozen(Math.min(foe.getTicksRequiredToFreeze() + FREEZE_TICKS, foe.getTicksFrozen() + FREEZE_TICKS));
			}
		}
		if (line.step % 2 == 0) {
			level.playSound(null, spot.x, spot.y, spot.z,
				line.amethyst ? SoundEvents.AMETHYST_CLUSTER_PLACE : SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 0.7F, 0.8F + line.step * 0.05F);
		}
	}

	private static void placeTemp(ServerLevel level, BlockPos pos, BlockState state, boolean amethyst, long removeAt) {
		if (!amethyst) {
			int ticks = Math.max(10, (int)(removeAt - level.getGameTime()));
			CryoIce.place(level, pos, state, ticks, CryoIce.Mode.OPEN);
		} else if (level.setBlock(pos, state, Block.UPDATE_ALL)) {
			TEMP_BLOCKS.add(new TempBlock(level, pos.immutable(), state.getBlock(), removeAt));
		}
	}

	private static boolean open(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isAir() || state.canBeReplaced() && !state.getFluidState().isSource();
	}

	private static boolean foe(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
			&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(owner))
			&& !(e instanceof Player other && (other.isCreative() || !owner.canHarmPlayer(other)));
	}
}
