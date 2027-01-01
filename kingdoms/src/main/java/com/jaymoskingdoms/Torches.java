package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.FieldWeather;
import com.jaymoskingdoms.fight.stealth.LightsOut;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.17) Torches burn down, the idea of Realistic Torches (remade here; none of its code or art). Every torch, floor
 * or wall, placed by a player, a settlement or world generation, burns {@link #BURN_TICKS} (forty minutes of play, Andy,
 * from Hardcore Torches: "torch burnout should be 40m"), then goes out on its next random tick (mixin.TorchBlockMixin) and
 * is left a {@link #BURNT_TORCH}; rain on a torch open to the sky puts it out much sooner. Each torch keeps its own time
 * ({@link #BURNS_TILL}): one set down by hand or lit again burns the whole forty minutes, while one a settlement or world
 * generation set, first met, has somewhere between {@link #FIRST_SEEN_LEAST} of that and all of it left, so a village's
 * torches go out one by one and its folk relight them as they do, never the whole place dark at once. A burnt torch gives no light and drops a stick. Flint and steel, a fire charge or
 * a lit torch in hand lights it again, and villagers (MCA's too) walk over to burnt torches near them and relight them,
 * so a village stays lit as long as its folk are up and about (Andy, 2026-10-14). Folk also light the burnt torches they
 * walk past, and somewhere people live or travel a burnt torch nobody is near to see is lit again ({@link Lamplight}).
 * <p>(Andy's stealth pick s3) Sneak and use a lit torch bare-handed to snuff it: that one is left off the lamplighters'
 * rounds, and only a guard who sees it go out comes to light it again ({@link LightsOut}).
 */
public final class Torches {
	/** How long a torch burns (ticks): forty minutes of play. */
	static final long BURN_TICKS = 48000L;
	/** A torch nobody lit by hand (world generation, a settlement), first met, has at least this share of {@link #BURN_TICKS} left. */
	static final float FIRST_SEEN_LEAST = 0.25F;
	/** A torch the Lanternkeeper keeps ({@link HeritagePaths#keeps}) when it would have burnt out burns this much longer (ticks). */
	static final long KEPT_MORE = BURN_TICKS / 4;
	/** A torch in the rain under open sky goes out with 1 chance in this many at each random tick (about 2 minutes). */
	static final int RAIN_DOUSE_CHANCE = 2;
	/** How often (ticks) villagers look for burnt torches to relight. */
	static final int LIGHTER_EVERY = 40;
	/** Chunks this far round a player are looked through for burnt torches. */
	static final int CHUNK_RADIUS = 6;
	/** A villager this close (blocks) to a burnt torch walks over to relight it; within {@link #LIGHTER_REACH} it does. */
	static final double LIGHTER_RANGE = 24.0, LIGHTER_REACH = 2.5;
	/** A lighter sent to a torch who got no nearer than this (blocks, flat) by the next look leaves it alone this long (ticks). */
	static final double LIGHTER_GAIN = 1.0;
	static final long LIGHTER_GIVE_UP = 1200L;
	/** How many looks in a row a lighter may get no nearer (a detour round a house) before the torch is left alone. */
	static final int LIGHTER_MISSES = 4;

	/** A burnt torch someone was sent to: who, how far off (flat) they were, when; or, with no one, left alone until {@code until}. */
	private record Sent(@Nullable UUID lighter, double flat, long when, long until, int misses) {
	}

	private record Spot(ResourceKey<Level> dimension, long pos) {
	}

	/** The burnt torches lighters were sent to lately, so one nobody can get to isn't walked at (a dear failed search) every look. */
	private static final Map<Spot, Sent> SENT = new HashMap<>();

	public static Block BURNT_TORCH, BURNT_WALL_TORCH;

	/** Per chunk: packed positions of its burnt torches, for the lamplighters. Saved. */
	static final AttachmentType<List<Long>> BURNT = AttachmentRegistry.create(JaymosKingdoms.id("burnt_torches"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	/** Per chunk: packed torch position (as text) to the game time it burns out. Saved. */
	static final AttachmentType<Map<String, Long>> BURNS_TILL = AttachmentRegistry.create(JaymosKingdoms.id("torch_burns_till"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private Torches() {
	}

	/** A burnt-out torch: smoulders now and then, no light. */
	static final class BurntTorch extends TorchBlock {
		BurntTorch(BlockBehaviour.Properties properties) {
			super(ParticleTypes.SMOKE, properties);
		}

		@Override
		protected boolean isRandomlyTicking(BlockState state) {
			return true;
		}

		@Override
		protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			Lamplight.burntTick(state, level, pos, random);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (random.nextInt(6) == 0) {
				level.addParticle(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 0.0, 0.01, 0.0);
			}
		}
	}

	/** The same, on a wall. */
	static final class BurntWallTorch extends WallTorchBlock {
		BurntWallTorch(BlockBehaviour.Properties properties) {
			super(ParticleTypes.SMOKE, properties);
		}

		@Override
		protected boolean isRandomlyTicking(BlockState state) {
			return true;
		}

		@Override
		protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			Lamplight.burntTick(state, level, pos, random);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (random.nextInt(6) == 0) {
				Direction away = state.getValue(FACING).getOpposite();
				level.addParticle(ParticleTypes.SMOKE, pos.getX() + 0.5 + 0.27 * away.getStepX(), pos.getY() + 0.92,
					pos.getZ() + 0.5 + 0.27 * away.getStepZ(), 0.0, 0.01, 0.0);
			}
		}
	}

	public static void register() {
		BURNT_TORCH = block("burnt_torch", BurntTorch::new, BlockBehaviour.Properties.of());
		BURNT_WALL_TORCH = block("burnt_wall_torch", BurntWallTorch::new, BlockBehaviour.Properties.of().overrideLootTable(BURNT_TORCH.getLootTable())
			.overrideDescription(BURNT_TORCH.getDescriptionId()));
		ServerTickEvents.END_SERVER_TICK.register(Torches::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SENT.clear());
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockState state = level.getBlockState(hit.getBlockPos());
			if (burns(state) && hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && !player.isSpectator()) {
				// (Andy's stealth pick s3) sneak and use a lit torch bare-handed: it's snuffed
				if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
					LightsOut.snuffTorch(server, hit.getBlockPos(), state, sp);
				}
				return InteractionResult.SUCCESS;
			}
			if (!state.is(BURNT_TORCH) && !state.is(BURNT_WALL_TORCH)) {
				return InteractionResult.PASS;
			}
			ItemStack held = player.getItemInHand(hand);
			if (!held.is(Items.FLINT_AND_STEEL) && !held.is(Items.FIRE_CHARGE) && !held.is(Items.TORCH)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				BlockPos pos = hit.getBlockPos();
				BlockState lit = state.is(BURNT_WALL_TORCH)
					? Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, state.getValue(WallTorchBlock.FACING))
					: Blocks.TORCH.defaultBlockState();
				relight(server, pos, state);
				if (held.is(Items.FLINT_AND_STEEL)) {
					held.hurtAndBreak(1, sp, hand);
					server.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
				} else if (held.is(Items.FIRE_CHARGE)) {
					held.consume(1, sp);
					server.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
				} else {
					server.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.8F, 1.2F);
				}
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** Floor and wall torches burn down (not soul or copper torches, nor our burnt ones). */
	public static boolean burns(BlockState state) {
		return state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH);
	}

	/** A torch's random tick (mixin.TorchBlockMixin): out once its time is up, sooner in the rain or a gale. */
	public static void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		long now = level.getGameTime();
		boolean spent = now >= burnsTill(level, pos, random);
		boolean out = level.isRainingAt(pos) ? random.nextInt(RAIN_DOUSE_CHANCE) == 0
			: FieldWeather.blowsOut(level, pos, random) || spent;
		if (!out) {
			return;
		}
		if (!HeritagePaths.keeps(level, pos, random)) {
			goOut(level, pos, state);
		} else if (spent) {
			setTill(level, pos, now + KEPT_MORE);
		}
	}

	/**
	 * (mixin.TorchBlockMixin) A torch was set at {@code pos}: by hand ({@code full}) it burns the whole {@link #BURN_TICKS};
	 * set any other way (a settlement building) it may have burnt a while already, as if lit some time back.
	 */
	public static void lit(ServerLevel level, BlockPos pos, boolean full) {
		long left = full ? BURN_TICKS : firstSeen(level.getRandom());
		setTill(level, pos, level.getGameTime() + left);
	}

	/** When the torch at {@code pos} burns out; one never timed (world generation, or burning since before torches kept time) is given a while from now. */
	private static long burnsTill(ServerLevel level, BlockPos pos, RandomSource random) {
		Long till = level.getChunkAt(pos).getAttachedOrElse(BURNS_TILL, Map.of()).get(String.valueOf(pos.asLong()));
		if (till == null) {
			till = level.getGameTime() + firstSeen(random);
			setTill(level, pos, till);
		}
		return till;
	}

	private static long firstSeen(RandomSource random) {
		return (long) (BURN_TICKS * (FIRST_SEEN_LEAST + (1.0F - FIRST_SEEN_LEAST) * random.nextFloat()));
	}

	/** Sets the torch at {@code pos} to burn till {@code till} (or forgets it, below 0), dropping entries whose torch is gone. */
	private static void setTill(ServerLevel level, BlockPos pos, long till) {
		LevelChunk chunk = level.getChunkAt(pos);
		Map<String, Long> times = new HashMap<>(chunk.getAttachedOrElse(BURNS_TILL, Map.of()));
		String here = String.valueOf(pos.asLong());
		times.keySet().removeIf(k -> !k.equals(here) && !burns(level.getBlockState(BlockPos.of(Long.parseLong(k)))));
		if (till >= 0) {
			times.put(here, till);
		} else {
			times.remove(here);
		}
		if (times.isEmpty()) {
			chunk.removeAttached(BURNS_TILL);
		} else {
			chunk.setAttached(BURNS_TILL, times);
		}
	}

	private static void goOut(ServerLevel level, BlockPos pos, BlockState state) {
		BlockState burnt = state.is(Blocks.WALL_TORCH)
			? BURNT_WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, state.getValue(WallTorchBlock.FACING))
			: BURNT_TORCH.defaultBlockState();
		level.setBlockAndUpdate(pos, burnt);
		setTill(level, pos, -1);
		HeritagePaths.forgetLight(level, pos);
		level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.6F);
		level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 6, 0.05, 0.05, 0.05, 0.01);
		remember(level, pos);
	}

	/**
	 * (Andy's stealth pick s3) The lit torch {@code state} at {@code pos} is snuffed by hand: burnt, but not on the lamplighters'
	 * list (only a guard who saw it go out comes to light it again, {@link LightsOut}).
	 */
	public static void snuff(ServerLevel level, BlockPos pos, BlockState state) {
		BlockState burnt = state.is(Blocks.WALL_TORCH)
			? BURNT_WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, state.getValue(WallTorchBlock.FACING))
			: BURNT_TORCH.defaultBlockState();
		level.setBlockAndUpdate(pos, burnt);
		setTill(level, pos, -1);
		HeritagePaths.forgetLight(level, pos);
	}

	/** The burnt torch (or, 0.7.541, burnt lantern) at {@code pos} goes on the lamplighters' list. */
	static void remember(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkAt(pos);
		List<Long> burntHere = new ArrayList<>(chunk.getAttachedOrElse(BURNT, List.of()));
		if (!burntHere.contains(pos.asLong())) {
			burntHere.add(pos.asLong());
			chunk.setAttached(BURNT, burntHere);
		}
	}

	/** The burnt torch {@code state} at {@code pos} burns again. */
	public static void relight(ServerLevel level, BlockPos pos, BlockState state) {
		BlockState lit = state.is(BURNT_WALL_TORCH)
			? Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, state.getValue(WallTorchBlock.FACING))
			: Blocks.TORCH.defaultBlockState();
		level.setBlockAndUpdate(pos, lit);
		lit(level, pos, true);
		forget(level, pos);
	}

	static void forget(ServerLevel level, BlockPos pos) {
		SENT.remove(new Spot(level.dimension(), pos.asLong()));
		LevelChunk chunk = level.getChunkAt(pos);
		List<Long> burntHere = chunk.getAttached(BURNT);
		if (burntHere != null && burntHere.contains(pos.asLong())) {
			List<Long> left = new ArrayList<>(burntHere);
			left.remove(pos.asLong());
			if (left.isEmpty()) {
				chunk.removeAttached(BURNT);
			} else {
				chunk.setAttached(BURNT, left);
			}
		}
	}

	/** Villagers near players walk to the burnt torches round them and light them again. */
	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		if (now % LIGHTER_EVERY != 0) {
			return;
		}
		// (a torch nobody was sent to lately, and no longer left alone, is dropped)
		SENT.values().removeIf(sent -> now >= sent.until() && now - sent.when() > 2 * LIGHTER_EVERY);
		for (ServerLevel level : server.getAllLevels()) {
			Set<ChunkPos> seen = new HashSet<>();
			Set<Villager> busy = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				ChunkPos at = player.chunkPosition();
				for (int x = -CHUNK_RADIUS; x <= CHUNK_RADIUS; x++) {
					for (int z = -CHUNK_RADIUS; z <= CHUNK_RADIUS; z++) {
						ChunkPos pos = new ChunkPos(at.x() + x, at.z() + z);
						if (seen.add(pos)) {
							LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
							if (chunk != null && chunk.hasAttached(BURNT)) {
								for (long packed : List.copyOf(chunk.getAttachedOrElse(BURNT, List.of()))) {
									tend(level, BlockPos.of(packed), busy, now);
								}
							}
						}
					}
				}
			}
		}
	}

	/**
	 * The nearest free, awake grown villager goes to the burnt torch at {@code pos}, and relights it once there. One sent
	 * there last look who got no nearer (it's up high or shut in) leaves it alone a while.
	 */
	private static void tend(ServerLevel level, BlockPos pos, Set<Villager> busy, long now) {
		BlockState state = level.getBlockState(pos);
		if (!burnt(state)) {
			forget(level, pos);
			return;
		}
		if (NightPlay.keeps(level, pos)) {
			// (the lantern a tale's night is kept by: nobody comes to light it till the night's over)
			return;
		}
		Spot spot = new Spot(level.dimension(), pos.asLong());
		Sent last = SENT.get(spot);
		if (last != null && now < last.until()) {
			return;
		}
		Vec3 at = Vec3.atCenterOf(pos);
		Villager lighter = null;
		double best = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(LIGHTER_RANGE),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !busy.contains(v))) {
			double d = v.distanceToSqr(at);
			if (d < best) {
				best = d;
				lighter = v;
			}
		}
		if (lighter == null) {
			return;
		}
		busy.add(lighter);
		// (measured flat, with room to reach up: a road lantern sits on a post above the lighter's head)
		if (Lamplight.reaches(lighter, pos, LIGHTER_REACH)) {
			lighter.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			lighter.getLookControl().setLookAt(at);
			kindle(level, pos, state);
			SENT.remove(spot);
		} else {
			double dx = at.x - lighter.getX(), dz = at.z - lighter.getZ();
			double flat = Math.sqrt(dx * dx + dz * dz);
			boolean stalled = last != null && lighter.getUUID().equals(last.lighter()) && now - last.when() <= LIGHTER_EVERY
				&& flat > last.flat() - LIGHTER_GAIN;
			int misses = stalled ? last.misses() + 1 : 0;
			// (given up at once when the game found no way there; else after a few looks without getting nearer)
			boolean noWay = walkingTo(lighter, pos) && lighter.getBrain().hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
			if (noWay || misses >= LIGHTER_MISSES) {
				SENT.put(spot, new Sent(null, flat, now, now + LIGHTER_GIVE_UP, 0));
				if (walkingTo(lighter, pos)) {
					lighter.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				}
				busy.remove(lighter);
				return;
			}
			SENT.put(spot, new Sent(lighter.getUUID(), stalled ? last.flat() : flat, now, now, misses));
			if (!walkingTo(lighter, pos)) {
				lighter.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(pos, 0.5F, 1));
			}
		}
	}

	private static boolean walkingTo(Villager v, BlockPos pos) {
		return v.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)
			&& v.getBrain().getMemory(MemoryModuleType.WALK_TARGET).get().getTarget().currentBlockPosition().equals(pos);
	}

	/** The burnt torch or lantern {@code state} at {@code pos} is lit again, by a villager or someone passing. */
	static void kindle(ServerLevel level, BlockPos pos, BlockState state) {
		// (0.7.206) a town with whale oil in store puts up an oil lamp in its place
		if (state.is(Lanterns.BURNT_LANTERN)) {
			Lanterns.relight(level, pos, state);
		} else if (state.is(BURNT_TORCH) && com.jaymoskingdoms.whaling.Lamplighters.upgrade(level, pos)) {
			forget(level, pos);
		} else {
			relight(level, pos, state);
		}
		level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	/** Whether {@code state} is a burnt torch or lantern someone could light again (not one a player snuffed). */
	static boolean burnt(BlockState state) {
		return state.is(BURNT_TORCH) || state.is(BURNT_WALL_TORCH) || state.is(Lanterns.BURNT_LANTERN) && !Lanterns.snuffed(state);
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key).noCollision().instabreak()
			.sound(SoundType.WOOD).pushReaction(PushReaction.POPPED)));
	}
}
