package com.jaymospowers.core.topple;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Things round about brought down on people (Andy's picks, 2027-01-01). A web slinger's Yank at barrels, crates, logs, hay or
 * sand piled over someone pulls the lot down on them; at a lantern, a bell or something hung on a chain, drops it on whoever's
 * under it; at a lit brazier or campfire, throws it over them; at TNT, sends it into them, lit. Anyone's arrow or thrown blade
 * cuts down what hangs. Never on a kingdom's or a settlement's land ({@link #free}), nor where the player may not break blocks.
 * Costs nothing until something is falling.
 */
public final class Topple {
	/** What comes down off a pile; what a chain holds up besides lanterns and bells; fire that can be tipped over, while it's lit. */
	public static final TagKey<Block> PILED = tag("toppled"), HUNG = tag("hung"), FIRE = tag("tipped_fire");
	/** The most blocks one pull brings down. More than this joined together isn't a pile: it's somebody's house. */
	static final int MOST = 12;
	/** Who a pile or something hung comes down on: this far to the side of it (blocks), and at least this far under it. */
	static final double ASIDE = 3.5, UNDER = 1.0, HUNG_ASIDE = 2.2;
	/** How far from a brazier or TNT someone may be, how far the fire spills, and how long they burn (seconds). */
	static final double FIRE_ASIDE = 4.0, SPILL = 2.4, KEG_ASIDE = 7.0;
	static final float BURN = 6.0F;
	/** The longest chain something's followed down, and the deepest drop anyone is looked for under it. */
	static final int CHAIN = 16, DROP = 20;
	/** What each strikes for, once: hay, a lantern, a barrel or a log, a bell or an anvil. Nobody takes more than {@link #BLOWS} of one pile. */
	static final float HAY_BLOW = 3.0F, LANTERN_BLOW = 5.0F, BLOW = 6.0F, HEAVY_BLOW = 18.0F;
	static final int BLOWS = 3;
	/** How long one knocked down by it stays there (ticks), and how long a thing is watched on its way down. */
	static final int DOWN = 70, WATCHED = 120;

	/** A pile on a shelf is dragged off it: how fast (blocks a tick), how long it's dragged for, and how far off the edge may be (blocks). */
	static final double DRAG = 0.24, STEER = 0.5;
	static final int DRAGGED = 30, EDGE = 4;

	/**
	 * One pull's worth of things on their way down, who sent them, who they've struck how often, and which way a pile is
	 * dragged off what it stands on (null: it isn't a pile).
	 */
	private record Fall(ServerLevel level, ServerPlayer by, List<Entity> things, java.util.Map<LivingEntity, Integer> struck, @Nullable LivingEntity at, int[] age,
		@Nullable Vec3 way) {
		Fall(ServerLevel level, ServerPlayer by, List<Entity> things, java.util.Map<LivingEntity, Integer> struck, @Nullable LivingEntity at, int[] age) {
			this(level, by, things, struck, at, age, null);
		}

	}

	private static final List<Fall> FALLS = new ArrayList<>();

	private Topple() {
	}

	private static TagKey<Block> tag(String name) {
		return TagKey.create(Registries.BLOCK, JaymosPowers.id(name));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!FALLS.isEmpty()) {
				FALLS.removeIf(Topple::tick);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> FALLS.clear());
	}

	// ---- what's to be pulled -----------------------------------------------------------------------------------------------

	/** {@code player}'s line on the block at {@code pos}, yanked: true if it brought something down on someone. */
	public static boolean yank(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof TntBlock) {
			return keg(level, player, pos);
		}
		if (state.is(FIRE) && state.getValueOrElse(BlockStateProperties.LIT, false)) {
			return brazier(level, player, pos, state);
		}
		BlockPos hung = hung(level, pos);
		if (hung != null) {
			LivingEntity under = under(level, player, hung, HUNG_ASIDE);
			return under != null && drop(level, player, pos, hung, under);
		}
		return state.is(PILED) && pile(level, player, pos);
	}

	/** An arrow or a thrown blade of somebody's has struck {@code pos}: what hangs there, or on the chain there, comes down. */
	public static void shot(ServerLevel level, BlockPos pos, AbstractArrow arrow) {
		if (arrow.getOwner() instanceof ServerPlayer player) {
			BlockPos hung = hung(level, pos);
			if (hung != null) {
				drop(level, player, pos, hung, null);
			}
		}
	}

	/** Whether {@code player} may bring down what's at {@code pos}: nobody's land, and nothing that forbids breaking it there. */
	static boolean free(ServerLevel level, ServerPlayer player, BlockPos pos) {
		return !KingdomsCompat.claimed(level, pos) && !level.isVillage(pos) && player.mayInteract(level, pos)
			&& !player.blockActionRestricted(level, pos, player.gameMode());
	}

	/** Takes the block at {@code pos} away as {@code player} breaking it would be asked; false if something forbids it. */
	private static boolean mayTake(ServerLevel level, ServerPlayer player, BlockPos pos) {
		return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, level.getBlockState(pos), level.getBlockEntity(pos));
	}

	/** What hangs at {@code pos}, or on the end of the chain there, or null. */
	static @Nullable BlockPos hung(ServerLevel level, BlockPos pos) {
		BlockPos at = pos;
		for (int i = 0; i < CHAIN && chain(level.getBlockState(at)); i++) {
			at = at.below();
		}
		BlockState state = level.getBlockState(at);
		if (chain(state) || !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) {
			return null;
		}
		boolean hangs = state.is(BlockTags.LANTERNS) && state.getValueOrElse(BlockStateProperties.HANGING, false)
			|| state.getBlock() instanceof BellBlock && state.getValue(BellBlock.ATTACHMENT) == BellAttachType.CEILING
			|| chain(level.getBlockState(at.above())) && (state.is(HUNG) || state.is(PILED) || state.is(BlockTags.ANVIL));
		return hangs ? at.immutable() : null;
	}

	private static boolean chain(BlockState state) {
		return state.is(BlockTags.CHAINS) && state.getValueOrElse(BlockStateProperties.AXIS, Direction.Axis.Y) == Direction.Axis.Y;
	}

	/** Someone to bring things down on: anyone alive but {@code player}, their own animals and whoever they may not hurt. */
	private static boolean victim(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && !e.isSpectator() && !(e instanceof TamableAnimal tame && tame.isTame()) && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand)
			&& !(e instanceof Player other && (other.isCreative() || !player.canHarmPlayer(other)));
	}

	/** The nearest to right under {@code pos}, no more than {@code aside} out from it, with nothing between. */
	private static @Nullable LivingEntity under(ServerLevel level, ServerPlayer player, BlockPos pos, double aside) {
		Vec3 at = Vec3.atBottomCenterOf(pos);
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at.x - aside, at.y - DROP, at.z - aside, at.x + aside, at.y, at.z + aside),
				e -> victim(player, e) && e.getBoundingBox().maxY <= at.y + UNDER && e.getY() <= at.y - UNDER && off(e, at) <= aside && open(level, at.add(0.0, -0.1, 0.0), e))
			.stream().min(Comparator.comparingDouble(e -> off(e, at))).orElse(null);
	}

	private static double off(Entity e, Vec3 at) {
		return Math.hypot(e.getX() - at.x, e.getZ() - at.z);
	}

	private static boolean open(ServerLevel level, Vec3 from, LivingEntity to) {
		return level.clip(new net.minecraft.world.level.ClipContext(from, to.getBoundingBox().getCenter(), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, to)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	// ---- bringing it down --------------------------------------------------------------------------------------------------

	/** A pile over someone: everything joined to {@code pos} that's over their head, the whole lot, or none of it. */
	private static boolean pile(ServerLevel level, ServerPlayer player, BlockPos pos) {
		Vec3 face = Vec3.atBottomCenterOf(pos);
		LivingEntity at = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(ASIDE + 1.0, 0.0, ASIDE + 1.0).expandTowards(0.0, -DROP, 0.0),
				e -> victim(player, e) && e.getY() <= face.y - UNDER && off(e, face) <= ASIDE + 0.5).stream()
			.min(Comparator.comparingDouble(e -> off(e, face))).orElse(null);
		if (at == null) {
			return false;
		}
		Set<BlockPos> pile = new LinkedHashSet<>(Set.of(pos));
		ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(pos));
		while (!next.isEmpty()) {
			for (BlockPos near : around(next.poll())) {
				BlockState state = level.getBlockState(near);
				if (state.is(BlockTags.LEAVES)) {
					// (a tree, standing)
					return false;
				}
				if (near.getY() >= at.getY() + UNDER && state.is(PILED) && pile.add(near)) {
					if (pile.size() > MOST) {
						return false;
					}
					next.add(near);
				}
			}
		}
		Vec3 way = way(level, player, pos, pile, at);
		if (way == null || pile.stream().anyMatch(p -> !free(level, player, p))) {
			return false;
		}
		// (the lowest first, each thrown to land on them or close round them)
		List<BlockPos> order = pile.stream().sorted(Comparator.comparingInt(BlockPos::getY)).toList();
		Fall fall = new Fall(level, player, new ArrayList<>(), new java.util.HashMap<>(), at, new int[1], way);
		for (BlockPos p : order) {
			if (!mayTake(level, player, p)) {
				continue;
			}
			double wide = fall.things().isEmpty() ? 0.0 : 0.9;
			Vec3 to = at.position().add((level.getRandom().nextDouble() - 0.5) * 2.0 * wide, 0.0, (level.getRandom().nextDouble() - 0.5) * 2.0 * wide);
			fall.things().add(fling(level, p, level.getBlockState(p), to));
		}
		if (!fall.things().isEmpty()) {
			FALLS.add(fall);
			level.playSound(null, pos, SoundEvents.ARMOR_STAND_BREAK, SoundSource.BLOCKS, 1.2F, 0.6F);
		}
		return !fall.things().isEmpty();
	}

	/** Which way a pile goes to come down on {@code at}: toward them, else toward you, off the edge of what it stands on; null if nothing's open there. */
	private static @Nullable Vec3 way(ServerLevel level, ServerPlayer player, BlockPos pos, Set<BlockPos> pile, LivingEntity at) {
		Vec3 from = Vec3.atBottomCenterOf(pos);
		for (Vec3 to : List.of(at.position(), player.position())) {
			Vec3 flat = new Vec3(to.x - from.x, 0.0, to.z - from.z);
			Vec3 way = flat.lengthSqr() < 0.01 ? Vec3.ZERO : flat.normalize();
			for (int step = 0; step <= EDGE; step++) {
				Vec3 edge = from.add(way.scale(step));
				BlockPos cell = BlockPos.containing(edge);
				if (!pile.contains(cell) && !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) {
					break;
				}
				if (level.getBlockState(cell.below()).getCollisionShape(level, cell.below()).isEmpty() && open(level, edge.add(0.0, -0.1, 0.0), at)) {
					return way;
				}
			}
		}
		return null;
	}

	/** One of a pile, a tick: dragged off what it stands on, then falling for whoever it's meant for. */
	private static void steer(Fall fall, FallingBlockEntity block) {
		LivingEntity at = fall.at();
		if (fall.way() == null || at == null || block.isRemoved() || block.getY() < at.getY() + UNDER) {
			return;
		}
		double down = block.getDeltaMovement().y;
		if (fall.level().getBlockCollisions(block, block.getBoundingBox().move(0.0, -0.3, 0.0)).iterator().hasNext()) {
			if (fall.age()[0] < DRAGGED) {
				block.setDeltaMovement(fall.way().x * DRAG, Math.max(down, 0.05), fall.way().z * DRAG);
			}
			return;
		}
		// (the first right on them, the rest close round)
		boolean first = fall.things().getFirst() == block;
		double x = at.getX() - block.getX() + (first ? 0.0 : Mth.sin(block.getId() * 2.4F) * 0.8), z = at.getZ() - block.getZ() + (first ? 0.0 : Mth.cos(block.getId() * 2.4F) * 0.8);
		double ticks = Math.max(1.0, (down + Math.sqrt(down * down + 0.08 * (block.getY() - at.getY()))) / 0.04);
		block.setDeltaMovement(Mth.clamp(x / ticks, -STEER, STEER), down, Mth.clamp(z / ticks, -STEER, STEER));
	}

	private static List<BlockPos> around(BlockPos pos) {
		List<BlockPos> out = new ArrayList<>(6);
		for (Direction side : Direction.values()) {
			out.add(pos.relative(side));
		}
		return out;
	}

	/** What hangs at {@code hung} let go, its chain cut at {@code cut}: on {@code to}, or straight down. */
	private static boolean drop(ServerLevel level, ServerPlayer player, BlockPos cut, BlockPos hung, @Nullable LivingEntity to) {
		if (!free(level, player, hung) || !free(level, player, cut) || !mayTake(level, player, hung)) {
			return false;
		}
		BlockState state = level.getBlockState(hung);
		if (state.getBlock() instanceof BellBlock) {
			level.playSound(null, hung, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 0.8F);
		}
		Vec3 at = Vec3.atBottomCenterOf(hung);
		FallingBlockEntity thing = fling(level, hung, state, to == null || off(to, at) < 0.4 ? null : to.position());
		// (only now: with its chain gone first, a lantern would drop off as an item)
		for (BlockPos link = cut; link.getY() > hung.getY(); link = link.below()) {
			level.destroyBlock(link, !player.isCreative(), player);
		}
		FALLS.add(new Fall(level, player, new ArrayList<>(List.of(thing)), new java.util.HashMap<>(), to, new int[1]));
		level.playSound(null, hung, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.0F, 0.9F);
		return true;
	}

	/** A lit brazier or campfire thrown over at whoever's nearest it. */
	private static boolean brazier(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
		LivingEntity at = beside(level, player, pos, FIRE_ASIDE);
		if (at == null || !free(level, player, pos) || !mayTake(level, player, pos)) {
			return false;
		}
		FallingBlockEntity thing = fling(level, pos, state, at.position());
		FALLS.add(new Fall(level, player, new ArrayList<>(List.of(thing)), new java.util.HashMap<>(), at, new int[1]));
		level.playSound(null, pos, SoundEvents.ANVIL_HIT, SoundSource.BLOCKS, 0.6F, 0.8F);
		level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.8F, 0.8F);
		return true;
	}

	/** TNT pulled into whoever's nearest it: lit as it goes, and off as it gets there. */
	private static boolean keg(ServerLevel level, ServerPlayer player, BlockPos pos) {
		LivingEntity at = beside(level, player, pos, KEG_ASIDE);
		if (at == null || !free(level, player, pos) || !free(level, player, at.blockPosition()) || !mayTake(level, player, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		level.removeBlock(pos, false);
		PrimedTnt tnt = new PrimedTnt(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player);
		tnt.setBlockState(state);
		tnt.setDeltaMovement(toss(tnt.position(), at.position()));
		level.addFreshEntity(tnt);
		level.playSound(null, pos, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.0F);
		FALLS.add(new Fall(level, player, new ArrayList<>(List.of(tnt)), new java.util.HashMap<>(), at, new int[1]));
		return true;
	}

	private static @Nullable LivingEntity beside(ServerLevel level, ServerPlayer player, BlockPos pos, double aside) {
		Vec3 at = Vec3.atCenterOf(pos);
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(aside), e -> victim(player, e) && e.position().distanceTo(at) <= aside
				&& (e instanceof net.minecraft.world.entity.monster.Enemy || e instanceof Mob mob && mob.getTarget() == player || e instanceof Player))
			.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
	}

	/** The block at {@code pos} falling as {@code state}, thrown to land at {@code to} (null: straight down). What was in it spills. */
	private static FallingBlockEntity fling(ServerLevel level, BlockPos pos, BlockState state, @Nullable Vec3 to) {
		FallingBlockEntity thing = FallingBlockEntity.fall(level, pos, state);
		if (to != null) {
			thing.setDeltaMovement(toss(thing.position(), to));
		}
		return thing;
	}

	/** What to throw something at from {@code from} for it to come down on {@code to}, as falling blocks fall. */
	static Vec3 toss(Vec3 from, Vec3 to) {
		double down = Math.max(0.0, from.y - to.y), up = 0.12;
		// (a hop, and then the drop: 0.04 a tick, a little lost to the air)
		double ticks = Mth.clamp(up / 0.04 + Math.sqrt(2.0 * (down + up * up / 0.08) / 0.04), 7.0, 50.0), drag = ticks / ((1.0 - Math.pow(0.98, ticks)) / 0.02);
		return new Vec3((to.x - from.x) / ticks * drag, up, (to.z - from.z) / ticks * drag);
	}

	// ---- on its way down ---------------------------------------------------------------------------------------------------

	/** One tick of a fall: whoever it meets, and what becomes of each thing. True once it's all down. */
	private static boolean tick(Fall fall) {
		boolean late = fall.age()[0]++ > WATCHED;
		fall.things().removeIf(thing -> {
			if (thing instanceof PrimedTnt tnt) {
				if (tnt.isRemoved()) {
					return true;
				}
				if (fall.at() != null && tnt.distanceTo(fall.at()) < 1.6 || fall.age()[0] > 4 && tnt.onGround()) {
					tnt.setFuse(1);
					return true;
				}
				return late;
			}
			FallingBlockEntity block = (FallingBlockEntity) thing;
			steer(fall, block);
			boolean struck = strike(fall, block);
			if (!block.isRemoved() && !(struck && shatters(block.getBlockState()))) {
				return late;
			}
			down(fall, block);
			return true;
		});
		return fall.things().isEmpty();
	}

	private static boolean shatters(BlockState state) {
		return state.is(BlockTags.LANTERNS);
	}

	/** Whoever {@code block} comes down on: a blow, and off their feet. True if it struck anyone new. */
	private static boolean strike(Fall fall, FallingBlockEntity block) {
		boolean any = false;
		for (LivingEntity e : fall.level().getEntitiesOfClass(LivingEntity.class, block.getBoundingBox().inflate(0.15, 0.2, 0.15), e -> victim(fall.by(), e))) {
			if (block.entityTags().contains(struckTag(e)) || fall.struck().merge(e, 1, Integer::sum) > BLOWS) {
				continue;
			}
			block.addTag(struckTag(e));
			any = true;
			BlockState state = block.getBlockState();
			boolean heavy = state.is(BlockTags.ANVIL) || state.getBlock() instanceof BellBlock;
			float blow = heavy ? HEAVY_BLOW : shatters(state) ? LANTERN_BLOW : state.is(net.minecraft.world.level.block.Blocks.HAY_BLOCK) ? HAY_BLOW : BLOW;
			e.damageCooldownTime = 0;
			e.hurtServer(fall.level(), source(fall, block), blow);
			fall.level().playSound(null, e.getX(), e.getY() + 1.0, e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, heavy ? 0.6F : 0.8F);
			if (state.is(FIRE)) {
				e.igniteForSeconds(BURN);
			}
			knockDown(e, block.position());
		}
		return any;
	}

	private static String struckTag(LivingEntity e) {
		return "jaymospowers.struck." + e.getId();
	}

	private static DamageSource source(Fall fall, Entity thing) {
		return new DamageSource(fall.level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.FALLING_BLOCK), thing, fall.by());
	}

	private static void knockDown(LivingEntity e, Vec3 from) {
		if (!e.isAlive() || Downed.isDowned(e) || Mortality.boss(e)) {
			return;
		}
		if (!(e instanceof Mob mob && KitchenCompat.floorMob(mob, from))) {
			Tripped.lay(e, DOWN);
		}
	}

	/** One thing down: glass broken, or coals out all round it and the fire gone from what held them. */
	private static void down(Fall fall, FallingBlockEntity block) {
		ServerLevel level = fall.level();
		BlockState state = block.getBlockState();
		Vec3 at = block.position();
		if (shatters(state)) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.0F, 1.1F);
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y + 0.3, at.z, 16, 0.2, 0.2, 0.2, 0.1);
			if (!block.isRemoved()) {
				block.spawnAtLocation(level, state.getBlock());
				block.discard();
			}
		}
		if (!state.is(FIRE)) {
			return;
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 0.9F);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.2, at.z, 30, SPILL * 0.35, 0.1, SPILL * 0.35, 0.05);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.2, at.z, 8, 0.4, 0.1, 0.4, 0.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, SPILL * 2.0, 2.0, SPILL * 2.0), e -> victim(fall.by(), e))) {
			if (off(e, at) <= SPILL && !e.fireImmune()) {
				e.igniteForSeconds(BURN);
				e.hurtServer(level, source(fall, block), 1.0F);
			}
		}
		for (BlockPos pos : new HashSet<>(List.of(block.blockPosition(), BlockPos.containing(at), BlockPos.containing(at.add(0.0, 0.3, 0.0))))) {
			BlockState now = level.getBlockState(pos);
			if (now.is(state.getBlock()) && now.getValueOrElse(BlockStateProperties.LIT, false)) {
				level.setBlock(pos, now.setValue(BlockStateProperties.LIT, false), Block.UPDATE_ALL);
			}
		}
	}
}
