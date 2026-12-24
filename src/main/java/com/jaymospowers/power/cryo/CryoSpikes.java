package com.jaymospowers.power.cryo;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.AirClash;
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
	/** How fast the Ice Throw flies (blocks a tick), how big it counts in a clash, and how often it's drawn on (ticks). */
	static final double THROW_SPEED = 2.2, THROW_SIZE = 1.4;
	static final int THROW_SHOWN = 4;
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
		LUMPS.clear();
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

	/** One Ice Throw in the air: a tumbling lump of ice (or Prism's amethyst) flying dead straight till it meets something. */
	private static final class Lump extends AirClash.Shot {
		final ServerPlayer owner;
		final ServerLevel level;
		final boolean amethyst;
		Vec3 pos, dir;
		double left = THROW_RANGE;
		int age;
		boolean over;

		Lump(ServerPlayer owner, Vec3 pos, Vec3 dir, boolean amethyst) {
			super(owner, THROW_SIZE);
			this.owner = owner;
			this.level = owner.level();
			this.pos = pos;
			this.dir = dir;
			this.amethyst = amethyst;
		}

		int color() {
			return this.amethyst ? WaterInkFx.AMETHYST : WaterInkFx.ICE;
		}

		/** Drawn from here on for {@code ticks}, {@code far} blocks along its way. */
		void show(double far, int ticks) {
			Vec3 to = this.pos.add(this.dir.scale(far));
			MagicFx.boulder(this.level, this.pos, to, 0.65F, this.color(), ticks);
			MagicFx.shard(this.level, this.pos, to, 1.1F, this.color(), ticks);
		}

		@Override
		protected Vec3 at() {
			return this.pos;
		}

		@Override
		protected void moveTo(Vec3 at) {
			this.pos = at;
		}

		@Override
		protected boolean gone() {
			return this.over;
		}

		@Override
		protected void breaks() {
			this.over = true;
			WaterInkFx.iceSpikeBurst(this.level, this.pos, 1.2F, this.color());
			this.level.playSound(null, this.pos.x, this.pos.y, this.pos.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.9F);
		}

		@Override
		protected void sent(Vec3 dir) {
			this.dir = dir;
			this.left = THROW_RANGE;
			this.age = 0;
		}
	}

	private static final List<Lump> LUMPS = new ArrayList<>();

	/** Heavy tumbling ice or amethyst chunk thrown straight ahead, shattering in 3D shards on impact. It can lock in the air ({@link AirClash}). */
	public static void iceThrow(ServerPlayer player, boolean amethyst) {
		Vec3 look = player.getViewVector(1.0F);
		Vec3 from = player.getEyePosition().add(look.scale(0.8));
		LUMPS.add(new Lump(player, from, look, amethyst));
		player.level().playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.9F, 0.7F);
		if (!amethyst) {
			CryoPower.cooldown(player, CryoState.SHARDS, THROW_COOLDOWN);
			CryoMoves.begin(player, CryoMoves.SHARDS);
		}
	}

	/** One tick of a lump's flight. False once it's spent. */
	private static boolean fly(Lump lump) {
		if (lump.over || !lump.owner.isAlive() || lump.owner.level() != lump.level) {
			lump.over = true;
			return false;
		}
		Vec3 from = lump.pos;
		double step = Math.min(THROW_SPEED, lump.left);
		Vec3 to = from.add(lump.dir.scale(step));
		if (lump.fly(lump.level, from, to)) {
			if (lump.over) {
				return false;
			}
			// grinding against whatever it met
			if (lump.age++ % THROW_SHOWN == 0) {
				lump.show(0.05, THROW_SHOWN + 1);
			}
			return true;
		}
		BlockHitResult blockHit = lump.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lump.owner));
		Vec3 stop = blockHit.getType() == HitResult.Type.MISS ? to : blockHit.getLocation();
		EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(lump.level, lump.owner, from, stop, new AABB(from, stop).inflate(0.8),
			e -> e instanceof LivingEntity l && foe(lump.owner, l), 0.5F);
		if (entityHit != null) {
			stop = entityHit.getLocation();
		}
		if (lump.age++ % THROW_SHOWN == 0) {
			// (as far as it'll get before it's drawn again, never through what's in its way)
			HitResult ahead = lump.level.clip(new ClipContext(from, from.add(lump.dir.scale(Math.min(lump.left, THROW_SPEED * THROW_SHOWN))),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lump.owner));
			double far = entityHit != null ? from.distanceTo(stop) : from.distanceTo(ahead.getLocation());
			lump.show(far, Math.max(1, (int)Math.ceil(far / THROW_SPEED)));
		}
		lump.pos = stop;
		lump.left -= step;
		if (entityHit == null && blockHit.getType() == HitResult.Type.MISS && lump.left > 1.0E-3) {
			return true;
		}
		lump.over = true;
		shatter(lump, stop);
		return false;
	}

	private static void shatter(Lump lump, Vec3 at) {
		ServerPlayer player = lump.owner;
		ServerLevel level = lump.level;
		boolean amethyst = lump.amethyst;
		int color = lump.color();
		float strength = amethyst ? 1.0F : CryoPower.strength(player);
		double splash = AbilityPower.size(player, THROW_SPLASH);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(splash), e -> foe(player, e))) {
			foe.hurtServer(level, player.damageSources().playerAttack(player), THROW_DAMAGE * strength);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 1), player);
			if (!amethyst && foe.canFreeze()) {
				foe.setTicksFrozen(Math.min(foe.getTicksRequiredToFreeze() + FREEZE_TICKS, foe.getTicksFrozen() + FREEZE_TICKS));
			}
		}
		MagicFx.blast(level, at, (float)splash * 0.85F, color, 10);
		WaterInkFx.iceSpikeBurst(level, at, (float)splash, color);
		level.playSound(null, at.x, at.y, at.z,
			amethyst ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.3F, 0.75F);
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
		LUMPS.removeIf(lump -> !fly(lump));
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
