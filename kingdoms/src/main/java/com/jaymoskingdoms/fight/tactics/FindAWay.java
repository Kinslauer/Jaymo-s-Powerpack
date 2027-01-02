package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.InBalming;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.NamedFollowers;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.night.undead.HordeKinds;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Find a way (Lazy's Smart Creatures, the idea only: Andy picked it, 2026-12-08; docs/FindAWay-Plan.md). A mob with a
 * living target and no way to it, or one that makes no headway along its path, tries the moves its kind has ({@link Move}),
 * one action at a time: build (lay blocks under and ahead of itself, {@link Building}), dig (crack the blocks between it and
 * its target a passage one wide and two high, slower than a player with a stone pick, nothing harder than cobblestone),
 * smash (after a wind-up, a patch two wide and three high of the wall in front of it). Leap, climb, burrow and squeeze are
 * declared with no-op hooks ({@link #handler}) for the mobs that fill them in. What it breaks or builds stays in the world.
 * All of it only with mob griefing on.
 *
 * <p>Kinds are entity type tags ({@code data/jaymoskingdoms/tags/entity_type/finds_a_way/<move>.json}); and every hostile
 * humanoid builds ({@link #builds}): a zombie, illager, hostile piglin, skeleton kind or camp raider after a player or
 * someone it's fighting, from {@link #HUMANOID_BLOCKS} blocks it carries unseen ({@link #CARRY}, so a shield stays in
 * hand), what's left dropping with it. Horde builders keep to their own off-hand blocks ({@link HordeKinds}).
 *
 * <p>Cheap: a look every {@link #STEP} ticks (a player's mobs within {@link #RANGE} blocks, staggered by player), only at
 * mobs with a target.
 */
public final class FindAWay {
	/** The ways a mob finds, in the order it tries them. */
	public enum Move {
		LEAP("leap"), CLIMB("climb"), SQUEEZE("squeeze"), BURROW("burrow"), BUILD("build"), DIG("dig"), SMASH("smash");

		/** The mobs of this kind (data/jaymoskingdoms/tags/entity_type/finds_a_way/&lt;name&gt;.json). */
		public final TagKey<EntityType<?>> kind;

		Move(String name) {
			this.kind = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("finds_a_way/" + name));
		}
	}

	/** One move, tried by a mob of its kind that has no way to its target: true when it did something (so the rest aren't tried). */
	@FunctionalInterface
	public interface Handler {
		boolean act(ServerLevel level, Mob mob, LivingEntity target, long now);
	}

	/** What plays before a smash lands: the wall's patch about to break, {@code ticks} from now. */
	@FunctionalInterface
	public interface SmashTell {
		void windup(ServerLevel level, Mob mob, List<BlockPos> patch, int ticks);
	}

	/** How often (ticks) a mob is looked at, how far from a player (blocks) mobs are looked at. */
	static final int STEP = 5, RANGE = 64;
	/** No way (or no headway) for this long (ticks) before it tries a move: a path asked for again isn't a lost one. */
	static final int ACT_AFTER = 20;
	/** From one block done to the next begun (ticks, with the walk between): still the same work. */
	static final int WORK_GRACE = 40;
	/** A path in progress that moves it less than this far across for {@link #STUCK_TICKS} is no headway. */
	static final double HEADWAY = 0.6;
	static final int STUCK_TICKS = 40;
	/** Closer than this to its target (blocks) it can fight, and needs no way. */
	static final double NEAR = 2.0;

	/**
	 * How many blocks a hostile humanoid carries (cobblestone, dirt or planks, rolled the first time it needs to build).
	 * Change this to change them all; a kind with its own count has it set by {@link #carries}.
	 */
	public static final int HUMANOID_BLOCKS = 8;

	/** Digging: nothing harder than this (cobblestone is 2.0), ticks per point of hardness, and the least a block takes (a player with a stone pick: about 8 per point). */
	static final float DIG_HARDNESS = 2.0F;
	static final int DIG_PER_HARDNESS = 40, DIG_MIN = 12;
	/** Smashing: the wind-up (ticks), and the patch (wide, high). */
	public static final int SMASH_WINDUP = 20;
	static final int SMASH_WIDE = 2, SMASH_HIGH = 3;

	/** What a mob carries unseen: the block and how many are left. Kept with it. */
	public record Carry(Block block, int count) {
		static final Codec<Carry> CODEC = RecordCodecBuilder.create(i -> i.group(
			BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Carry::block),
			Codec.INT.fieldOf("count").forGetter(Carry::count)).apply(i, Carry::new));
	}

	public static final AttachmentType<Carry> CARRY = AttachmentRegistry.create(JaymosKingdoms.id("find_a_way_carry"), builder -> builder.persistent(Carry.CODEC));

	/** One mob's watch: where it was, how long it has had no way or no headway, and the dig or smash it's at. */
	private static final class State {
		long last = Long.MIN_VALUE / 2;
		@Nullable Vec3 from;
		int still;
		int blocked;
		@Nullable BlockPos digAt;
		int digWork;
		long smashAt = -1L;
		List<BlockPos> smashPatch = List.of();
		/** When it last did something to make itself a way (game time). */
		long workedAt = Long.MIN_VALUE / 2;

		void idle(ServerLevel level, Mob mob) {
			this.from = null;
			this.still = 0;
			this.blocked = 0;
			this.work(level, mob);
		}

		/** The dig and the smash it was at are given up. */
		void work(ServerLevel level, Mob mob) {
			if (this.digAt != null) {
				level.destroyBlockProgress(mob.getId(), this.digAt, -1);
				this.digAt = null;
			}
			this.digWork = 0;
			this.smashAt = -1L;
			this.smashPatch = List.of();
		}
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();
	private static final Map<Move, Handler> HANDLERS = new EnumMap<>(Move.class);
	/** How many blocks a kind carries, where it isn't {@link #HUMANOID_BLOCKS}. */
	private static final Map<EntityType<?>, Integer> BLOCKS = new HashMap<>();
	/** What a kind rolls for itself, mob by mob (a kind with a hauler and a kit among it), ahead of {@link #BLOCKS}. */
	private static final Map<EntityType<?>, Function<Mob, Carry>> ROLLS = new HashMap<>();
	private static SmashTell smashTell = (level, mob, patch, ticks) -> PowersCompat.tellGlint(level, mob.getEyePosition(), false, ticks, mob);

	private FindAWay() {
	}

	public static void register() {
		HANDLERS.put(Move.BUILD, FindAWay::build);
		HANDLERS.put(Move.DIG, FindAWay::dig);
		HANDLERS.put(Move.SMASH, FindAWay::smash);
		// (leap, climb, burrow and squeeze: nothing until a kind's patch fills them in with handler())
		for (Move move : Move.values()) {
			HANDLERS.putIfAbsent(move, (level, mob, target, now) -> false);
		}
		ServerTickEvents.END_SERVER_TICK.register(FindAWay::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob mob && mob.level() instanceof ServerLevel level) {
				Carry carry = mob.getAttached(CARRY);
				if (carry != null && carry.count() > 0) {
					mob.removeAttached(CARRY);
					mob.spawnAtLocation(level, new ItemStack(carry.block().asItem(), carry.count()));
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STATES.clear();
			Building.clear();
		});
	}

	// ---- for the kinds' patches ----------------------------------------------------------------------------------------------

	/** Sets how {@code move} is done: {@code handler} is tried for every mob of that move's kind with no way to its target. */
	public static void handler(Move move, Handler handler) {
		HANDLERS.put(move, handler);
	}

	/** Sets what plays before a smash lands (the troll's yellow tell). */
	public static void smashTell(SmashTell tell) {
		smashTell = tell;
	}

	/** Mobs of {@code type} that build carry this many blocks, not {@link #HUMANOID_BLOCKS}. */
	public static void carries(EntityType<?> type, int blocks) {
		BLOCKS.put(type, blocks);
	}

	/** Mobs of {@code type} roll what they carry with {@code roll} (the block and how many; a count of 0 builds nothing) when they first need it. */
	public static void carries(EntityType<?> type, Function<Mob, Carry> roll) {
		ROLLS.put(type, roll);
	}

	/** {@code mob} is digging, smashing or building its way to its target, or was a moment ago ({@link #WORK_GRACE}): it knows where it's going. */
	public static boolean working(Mob mob) {
		State s = STATES.get(mob);
		return s != null && mob.level().getGameTime() - s.workedAt <= WORK_GRACE;
	}

	/** {@code mob} has the move {@code move}: its type is in the kind's tag, or (build) it's a hostile humanoid. */
	public static boolean has(Mob mob, Move move) {
		if ((move == Move.DIG || move == Move.SMASH || move == Move.BUILD) && kept(mob)) {
			return false;
		}
		return mob.getType().builtInRegistryHolder().is(move.kind) || move == Move.BUILD && builds(mob);
	}

	/** Someone's own or kept (a tamed one, a troll that follows a player, an in-balmed brute, a named follower): it never breaks or builds its way anywhere. */
	static boolean kept(Mob mob) {
		return mob instanceof OwnableEntity owned && owned.getOwnerReference() != null || NamedFollowers.named(mob) || InBalming.is(mob)
			|| mob instanceof com.jaymoskingdoms.creatures.Troll troll && troll.owned();
	}

	/** The blocks {@code mob} lays from: carried unseen, rolled the first time (stone underground, dirt or planks above). */
	public static Building.Supply carry(Mob mob) {
		return new Building.Supply() {
			@Override
			public @Nullable BlockState peek() {
				Carry carry = mob.getAttached(CARRY);
				if (carry == null) {
					Function<Mob, Carry> roll = ROLLS.get(mob.getType());
					carry = roll != null ? roll.apply(mob) : new Carry(kindOf(mob), BLOCKS.getOrDefault(mob.getType(), HUMANOID_BLOCKS));
					mob.setAttached(CARRY, carry);
				}
				return carry.count() > 0 ? carry.block().defaultBlockState() : null;
			}

			@Override
			public void take() {
				Carry carry = mob.getAttached(CARRY);
				if (carry != null) {
					mob.setAttached(CARRY, new Carry(carry.block(), carry.count() - 1));
				}
			}

			@Override
			public InteractionHand hand() {
				return InteractionHand.MAIN_HAND;
			}
		};
	}

	private static Block kindOf(Mob mob) {
		if (!mob.level().canSeeSky(mob.blockPosition()) && mob.getY() < mob.level().getSeaLevel()) {
			return Blocks.COBBLESTONE;
		}
		return mob.getRandom().nextBoolean() ? Blocks.OAK_PLANKS : Blocks.DIRT;
	}

	/**
	 * A hostile humanoid that builds: a zombie, illager, hostile piglin, skeleton kind or camp raider (not a horde's builder,
	 * who has its own, nor a guard, a tamed or hired or following one, nor a villager who isn't a raider).
	 */
	public static boolean builds(Mob mob) {
		if (!(Temperaments.humanoid(mob) || MobCombat.humanoid(mob)) || mob.entityTags().contains(HordeKinds.BUILDER_TAG)) {
			return false;
		}
		if (mob instanceof OwnableEntity owned && owned.getOwnerReference() != null || NamedFollowers.named(mob)) {
			return false;
		}
		return mob instanceof Enemy || mob instanceof Folk folk && Barbarians.isBarbarian(folk) || Barbarians.isCampVillager(mob) || Raids.isRaider(mob);
	}

	// ---- the look ----------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		for (ServerLevel level : server.getAllLevels()) {
			Building.finishPillars(level);
			if (level.players().isEmpty() || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
				continue;
			}
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator() || (now + player.getId()) % STEP != 0) {
					continue;
				}
				for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE), m -> m.isAlive() && m.getTarget() != null)) {
					look(level, mob, level.getGameTime());
				}
			}
		}
	}

	/** One mob with a target: is it lost or stuck, and what does it try. */
	private static void look(ServerLevel level, Mob mob, long now) {
		State s = STATES.computeIfAbsent(mob, m -> new State());
		// a mob near two players is in both their looks: it is looked at once a STEP, so its timers don't run double
		if (now - s.last < STEP) {
			return;
		}
		s.last = now;
		LivingEntity target = mob.getTarget();
		if (target == null || !target.isAlive() || mob.isPassenger() || mob.isNoAi() || target.level() != level || mob.distanceTo(target) <= NEAR
			|| mob.isInWater() || ranged(mob) && mob.getSensing().hasLineOfSight(target)) {
			s.idle(level, mob);
			return;
		}
		Path path = mob.getNavigation().getPath();
		boolean lost = path == null || path.isDone() || !path.canReach();
		if (path != null && !path.isDone()) {
			Vec3 here = mob.position();
			if (s.from == null || Math.hypot(here.x - s.from.x, here.z - s.from.z) > HEADWAY) {
				s.from = here;
				s.still = 0;
			} else {
				s.still += STEP;
			}
		} else {
			s.from = null;
			s.still = 0;
		}
		if (!lost && s.still < STUCK_TICKS) {
			s.idle(level, mob);
			return;
		}
		s.blocked += STEP;
		if (s.blocked < ACT_AFTER) {
			return;
		}
		for (Move move : Move.values()) {
			if (has(mob, move) && HANDLERS.get(move).act(level, mob, target, now)) {
				s.workedAt = now;
				return;
			}
		}
		s.work(level, mob);
	}

	/** It shoots: a bow, a crossbow or a trident in hand. Such a mob that can see its target has no need of a way. */
	private static boolean ranged(Mob mob) {
		ItemStack hand = mob.getMainHandItem();
		return hand.is(Items.BOW) || hand.is(Items.CROSSBOW) || hand.is(Items.TRIDENT);
	}

	// ---- build -------------------------------------------------------------------------------------------------------------------

	private static boolean build(ServerLevel level, Mob mob, LivingEntity target, long now) {
		return Building.build(level, mob, target.position(), carry(mob), now, true);
	}

	// ---- dig ---------------------------------------------------------------------------------------------------------------------

	/** The cells between {@code mob} and its target that must be open for it to go on, nearest first (a passage one wide, two high). */
	private static List<BlockPos> passage(Mob mob, LivingEntity target) {
		Vec3 here = mob.position(), to = target.position();
		double rise = to.y - here.y, flat = Math.hypot(to.x - here.x, to.z - here.z);
		Direction dir = Direction.getApproximateNearest(to.x - here.x, 0.0, to.z - here.z);
		BlockPos feet = mob.blockPosition(), ahead = feet.relative(dir);
		List<BlockPos> cells = new ArrayList<>();
		if (rise <= -Building.BUILD_RISE && flat < Building.PILLAR_NEAR) {
			// straight down: the floor under it
			cells.add(feet.below());
		} else if (rise <= -Building.BUILD_RISE) {
			// a step down: the way ahead, and the floor of it
			cells.add(ahead.above());
			cells.add(ahead);
			cells.add(ahead.below());
		} else if (rise >= Building.BUILD_RISE) {
			// a step up: room over its own head to jump, and the two cells of the step
			cells.add(feet.above(2));
			cells.add(ahead.above());
			cells.add(ahead.above(2));
		} else {
			cells.add(ahead);
			cells.add(ahead.above());
		}
		return cells;
	}

	/** Nothing a mob of this kind may not dig: a block it can break, no fluid in it or held behind it, nothing with a block entity. */
	private static boolean diggable(ServerLevel level, BlockPos pos, BlockState state) {
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0.0F || hardness > DIG_HARDNESS || !state.getFluidState().isEmpty() || state.hasBlockEntity() || level.getBlockEntity(pos) != null) {
			return false;
		}
		for (Direction side : Direction.values()) {
			if (!level.getFluidState(pos.relative(side)).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** It cracks the first block in its way, slowly ({@link #DIG_PER_HARDNESS} ticks a point of hardness), and breaks it. */
	private static boolean dig(ServerLevel level, Mob mob, LivingEntity target, long now) {
		State s = STATES.computeIfAbsent(mob, m -> new State());
		BlockPos at = null;
		for (BlockPos cell : passage(mob, target)) {
			if (!Building.open(level, cell)) {
				at = cell;
				break;
			}
		}
		if (at == null) {
			return false;
		}
		BlockState state = level.getBlockState(at);
		if (!diggable(level, at, state)) {
			return false;
		}
		if (!at.equals(s.digAt)) {
			s.work(level, mob);
			s.digAt = at.immutable();
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, at, state.getSoundType().getHitSound(), SoundSource.HOSTILE, 0.8F, 0.8F);
		s.digWork += STEP;
		int need = Math.max(DIG_MIN, Math.round(state.getDestroySpeed(level, at) * DIG_PER_HARDNESS));
		if (s.digWork < need) {
			level.destroyBlockProgress(mob.getId(), at, Math.min(9, s.digWork * 10 / need));
			return true;
		}
		level.destroyBlockProgress(mob.getId(), at, -1);
		s.digAt = null;
		s.digWork = 0;
		level.destroyBlock(at, true, mob);
		return true;
	}

	// ---- smash -------------------------------------------------------------------------------------------------------------------

	/** The wall's blocks it breaks: not obsidian, crying obsidian, bedrock, reinforced deepslate, an end portal frame, anything unbreakable, nor a chest or other container. */
	static boolean smashable(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F || state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN)
			|| state.is(Blocks.BEDROCK) || state.is(Blocks.REINFORCED_DEEPSLATE) || state.is(Blocks.END_PORTAL_FRAME)) {
			return false;
		}
		return !(level.getBlockEntity(pos) instanceof Container);
	}

	/** The patch of wall in front of it: {@link #SMASH_WIDE} wide (toward the side its target is on), {@link #SMASH_HIGH} high, the first of the two blocks ahead that has any wall. */
	private static List<BlockPos> patch(ServerLevel level, Mob mob, LivingEntity target) {
		Vec3 here = mob.position(), to = target.position();
		Direction dir = Direction.getApproximateNearest(to.x - here.x, 0.0, to.z - here.z);
		Direction side = dir.getClockWise();
		double along = (to.x - here.x) * side.getStepX() + (to.z - here.z) * side.getStepZ();
		if (along < 0.0) {
			side = side.getOpposite();
		}
		for (int d = 1; d <= 2; d++) {
			List<BlockPos> cells = new ArrayList<>();
			boolean wall = false;
			for (int w = 0; w < SMASH_WIDE; w++) {
				for (int h = 0; h < SMASH_HIGH; h++) {
					BlockPos pos = mob.blockPosition().relative(dir, d).relative(side, w).above(h);
					cells.add(pos);
					wall |= !Building.open(level, pos) && smashable(level, pos, level.getBlockState(pos));
				}
			}
			if (wall) {
				return cells;
			}
		}
		return List.of();
	}

	/** After {@link #SMASH_WINDUP} ticks of the tell, the patch of wall in front of it goes (what can't be broken stays). */
	public static boolean smash(ServerLevel level, Mob mob, LivingEntity target, long now) {
		State s = STATES.computeIfAbsent(mob, m -> new State());
		if (s.smashAt < 0L) {
			List<BlockPos> patch = patch(level, mob, target);
			if (patch.isEmpty()) {
				// (no wall within reach yet: it must go on walking up to it)
				return false;
			}
			s.smashAt = now;
			s.smashPatch = patch;
			mob.getLookControl().setLookAt(patch.get(1).getX() + 0.5, patch.get(1).getY() + 0.5, patch.get(1).getZ() + 0.5);
			smashTell.windup(level, mob, patch, SMASH_WINDUP);
			mob.getNavigation().stop();
			return true;
		}
		mob.getNavigation().stop();
		if (now - s.smashAt < SMASH_WINDUP) {
			return true;
		}
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 2.0F, 0.5F);
		for (BlockPos pos : s.smashPatch) {
			BlockState state = level.getBlockState(pos);
			if (smashable(level, pos, state)) {
				level.destroyBlock(pos, true, mob);
			}
		}
		s.smashAt = -1L;
		s.smashPatch = List.of();
		return true;
	}
}
