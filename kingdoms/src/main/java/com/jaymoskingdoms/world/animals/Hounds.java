package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.night.changelings.BorrowedFaces;
import com.jaymoskingdoms.night.changelings.Doubles;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.player.gear.Heirlooms;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KarmaMarks;
import com.jaymoskingdoms.player.gear.NamedGear;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The dog (Andy's pick A15, after Fable's dog). Any dog or wolf you own:
 * <ul>
 * <li><b>Sniffs things out</b> within {@link #SNIFF_RANGE} blocks while it follows you: buried treasure (a chest or barrel
 * under a few blocks of earth or sand), keepsakes (gear with a name on it, {@link NamedGear}, or an heirloom,
 * {@link Heirlooms}, lying about), and bodies (a corpse, or a stolen life buried alive, {@link Doubles}). It runs over,
 * sniffs, barks, and digs: the earth, sand and gravel over it come away. A find is never found twice.</li>
 * <li><b>Growls at a disguised shapeshifter</b> within {@link #GROWL_RANGE}: a stolen life's copy, a changeling wearing a
 * borrowed face, a dragon passing for a villager.</li>
 * <li><b>Takes after you</b> ({@link KarmaMarks}): scarred and snappish from the second stage of blood (it growls at
 * strangers who come close), bright-eyed and friendly from the second stage of light (its head tilts at folk passing).
 * The look stays with the dog ({@link #LOOK}).</li>
 * </ul>
 * Its tricks are {@link DogTricks}.
 */
public final class Hounds {
	static final double SNIFF_RANGE = 24.0, GROWL_RANGE = 8.0, NEAR_OWNER = 20.0, STRANGER = 3.5, LOOK_OWNER = 64.0;
	/** How deep under the surface buried treasure can lie and still be smelled (blocks); how deep a dog digs. */
	static final int BURIED_DEEPEST = 8, DIG_MOST = 6;
	/** How often a dog sniffs about (ticks), how long it gives a find (ticks to get there), sniffs, digs. */
	static final int SNIFF_EVERY = 20 * 45, REACH_TICKS = 20 * 30, SNIFF_TICKS = 40, DIG_TICKS = 60;
	static final long GROWL_EVERY = 60L, MOOD_EVERY = 200L;
	static final int FOUND_KEPT = 64;
	/** The looks' bits: scarred, bright-eyed. */
	public static final int SCARRED = 1, BRIGHT = 2;

	/** A dog's look, from its owner's karma: kept and seen by everyone. */
	public static final AttachmentType<Integer> LOOK = AttachmentRegistry.create(JaymosKingdoms.id("dog_look"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** What a dog has found already (block positions, and entities by their UUID's bits). Kept. */
	static final AttachmentType<List<Long>> FOUND = AttachmentRegistry.create(JaymosKingdoms.id("dog_found"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** A dog's next sniff about, and its next growl or mood. Not kept. */
	private static final Map<UUID, Long> NEXT_SNIFF = new HashMap<>(), NEXT_GROWL = new HashMap<>();
	private static final Map<Wolf, Boolean> GIVEN = new WeakHashMap<>();

	private Hounds() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Wolf wolf && !GIVEN.containsKey(wolf)) {
				GIVEN.put(wolf, true);
				((com.jaymoskingdoms.mixin.MobAccessor)wolf).jaymoskingdoms$goals().addGoal(5, new Sniff(wolf));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Hounds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NEXT_SNIFF.clear();
			NEXT_GROWL.clear();
		});
	}

	/** {@code wolf}'s owner, if a player who is online. */
	static @Nullable ServerPlayer owner(Wolf wolf) {
		return wolf.isTame() && wolf.getOwner() instanceof ServerPlayer p ? p : null;
	}

	/** Whether {@code e} wears a face that isn't theirs. */
	public static boolean disguised(Entity e) {
		return Doubles.isCopy(e) || e.hasAttached(BorrowedFaces.FACE_OF) || e.hasAttached(com.jaymoskingdoms.dragons.Disguises.DISGUISE);
	}

	// ---- growls, looks and moods, every second ----------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			long now = level.getGameTime();
			int look = (KarmaMarks.stage(player, KarmaMarks.BLOOD) >= 2 ? SCARRED : 0) | (KarmaMarks.stage(player, KarmaMarks.LIGHT) >= 2 ? BRIGHT : 0);
			for (Wolf wolf : level.getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(LOOK_OWNER), w -> w.isAlive() && w.isOwnedBy(player))) {
				if (wolf.getAttachedOrElse(LOOK, 0) != look) {
					wolf.setAttached(LOOK, look);
				}
				if (wolf.isBaby() || Downed.isDowned(wolf) || DogTricks.busy(wolf)) {
					continue;
				}
				if (now < NEXT_GROWL.getOrDefault(wolf.getUUID(), 0L)) {
					continue;
				}
				LivingEntity shifter = null;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, wolf.getBoundingBox().inflate(GROWL_RANGE),
					e -> e != player && e.isAlive() && disguised(e) && e.distanceToSqr(wolf) <= GROWL_RANGE * GROWL_RANGE)) {
					shifter = e;
					break;
				}
				if (shifter != null) {
					// hackles up: it knows what that is
					wolf.getLookControl().setLookAt(shifter, 30.0F, 30.0F);
					wolf.setIsInterested(false);
					growl(level, wolf, 0.8F);
					NEXT_GROWL.put(wolf.getUUID(), now + GROWL_EVERY);
					continue;
				}
				mood(level, wolf, player, look, now);
			}
		}
	}

	/** Snappish at strangers close by, or friendly with them. */
	private static void mood(ServerLevel level, Wolf wolf, ServerPlayer owner, int look, long now) {
		if (look == 0) {
			return;
		}
		LivingEntity near = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, wolf.getBoundingBox().inflate(STRANGER),
			e -> e != owner && e.isAlive() && (e instanceof Villager || e instanceof Folk || e instanceof Player) && !e.isSpectator())) {
			near = e;
			break;
		}
		if (near == null) {
			return;
		}
		NEXT_GROWL.put(wolf.getUUID(), now + MOOD_EVERY + wolf.getRandom().nextInt(100));
		wolf.getLookControl().setLookAt(near, 30.0F, 30.0F);
		if ((look & SCARRED) != 0) {
			// a snap at the air in front of them
			growl(level, wolf, 1.0F);
			Vec3 to = near.position().subtract(wolf.position()).normalize().scale(0.25);
			if (wolf.onGround()) {
				wolf.setDeltaMovement(wolf.getDeltaMovement().add(to.x, 0.18, to.z));
				wolf.needsSync = true;
			}
		} else {
			wolf.setIsInterested(true);
			level.playSound(null, wolf.blockPosition(), SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().pantSound().value(),
				SoundSource.NEUTRAL, 0.8F, 1.1F + wolf.getRandom().nextFloat() * 0.2F);
		}
	}

	static void growl(ServerLevel level, Wolf wolf, float volume) {
		level.playSound(null, wolf.blockPosition(), SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().growlSound().value(),
			SoundSource.NEUTRAL, volume, 0.9F + wolf.getRandom().nextFloat() * 0.2F);
	}

	static void bark(ServerLevel level, Wolf wolf) {
		level.playSound(null, wolf.blockPosition(), SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value(),
			SoundSource.NEUTRAL, 1.0F, 1.0F + wolf.getRandom().nextFloat() * 0.2F);
	}

	// ---- sniffing things out -------------------------------------------------------------------------------------------

	/** Something a dog smells: where it is, and its key in {@link #FOUND}. */
	private record Find(BlockPos at, long key, boolean buried) {
	}

	private static boolean found(Wolf wolf, long key) {
		return wolf.getAttachedOrElse(FOUND, List.of()).contains(key);
	}

	private static void remember(Wolf wolf, long key) {
		List<Long> found = new ArrayList<>(wolf.getAttachedOrElse(FOUND, List.of()));
		found.add(key);
		while (found.size() > FOUND_KEPT) {
			found.removeFirst();
		}
		wolf.setAttached(FOUND, List.copyOf(found));
	}

	/** Earth, sand, gravel and the like: what a dog can dig through. */
	static boolean diggable(BlockState state) {
		return !state.isAir() && state.is(BlockTags.MINEABLE_WITH_SHOVEL) && state.getDestroySpeed(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) >= 0;
	}

	/** Whether a gear stack is a keepsake: a name on it, or an heirloom. */
	static boolean keepsake(ItemStack stack) {
		return !stack.isEmpty() && (NamedGear.owner(stack) != null || Heirlooms.FOREBEARS != null && stack.has(Heirlooms.FOREBEARS));
	}

	/** The nearest thing {@code wolf} smells that it hasn't found yet. */
	private static @Nullable Find smell(ServerLevel level, Wolf wolf) {
		Find best = null;
		double bestD = Double.MAX_VALUE;
		Vec3 from = wolf.position();
		// bodies: a corpse, a stolen life buried alive
		for (Entity e : level.getEntities(wolf, wolf.getBoundingBox().inflate(SNIFF_RANGE), e -> e.isAlive() || isCorpse(e))) {
			boolean body = isCorpse(e) || e instanceof Villager v && Boolean.TRUE.equals(v.getAttached(Doubles.STOLEN)) && buriedAt(level, v.blockPosition());
			boolean keep = e instanceof ItemEntity item && keepsake(item.getItem());
			if (!body && !keep) {
				continue;
			}
			long key = e.getUUID().getMostSignificantBits() ^ e.getUUID().getLeastSignificantBits();
			double d = e.distanceToSqr(from);
			if (d < bestD && !found(wolf, key)) {
				best = new Find(e.blockPosition(), key, buriedAt(level, e.blockPosition()));
				bestD = d;
			}
		}
		// buried treasure: a chest or barrel under the earth
		int r = (int)SNIFF_RANGE;
		BlockPos c = wolf.blockPosition();
		for (int cx = SectionPos.blockToSectionCoord(c.getX() - r); cx <= SectionPos.blockToSectionCoord(c.getX() + r); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(c.getZ() - r); cz <= SectionPos.blockToSectionCoord(c.getZ() + r); cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					BlockPos p = be.getBlockPos();
					if (!(be instanceof Container) || p.distSqr(c) > SNIFF_RANGE * SNIFF_RANGE || !buriedAt(level, p)) {
						continue;
					}
					long key = p.asLong();
					double d = Vec3.atCenterOf(p).distanceToSqr(from);
					if (d < bestD && !found(wolf, key)) {
						best = new Find(p, key, true);
						bestD = d;
					}
				}
			}
		}
		return best;
	}

	static boolean isCorpse(Entity e) {
		var id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return id.getNamespace().equals("jaymoskitchen") && id.getPath().equals("corpse");
	}

	/** Under earth, sand or gravel, not far below the surface. */
	static boolean buriedAt(ServerLevel level, BlockPos p) {
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ());
		int depth = top - p.getY();
		return depth >= 1 && depth <= BURIED_DEEPEST && diggable(level.getBlockState(p.above()));
	}

	/** The dog's search: off it goes, sniffs, barks, and digs. */
	static final class Sniff extends Goal {
		private final Wolf wolf;
		private @Nullable Find find;
		private int ticks, phase;

		Sniff(Wolf wolf) {
			this.wolf = wolf;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		private boolean free() {
			ServerPlayer owner = owner(wolf);
			return owner != null && !wolf.isBaby() && !wolf.isOrderedToSit() && !wolf.isInSittingPose() && wolf.getTarget() == null && !Downed.isDowned(wolf)
				&& !DogTricks.busy(wolf) && !wolf.isLeashed() && !wolf.isPassenger() && wolf.distanceToSqr(owner) <= NEAR_OWNER * NEAR_OWNER;
		}

		@Override
		public boolean canUse() {
			if (!(wolf.level() instanceof ServerLevel level) || !free()) {
				return false;
			}
			long now = level.getGameTime();
			if (now < NEXT_SNIFF.getOrDefault(wolf.getUUID(), 0L)) {
				return false;
			}
			NEXT_SNIFF.put(wolf.getUUID(), now + SNIFF_EVERY + wolf.getRandom().nextInt(SNIFF_EVERY));
			find = smell(level, wolf);
			return find != null;
		}

		@Override
		public boolean canContinueToUse() {
			return find != null && free() && ticks < REACH_TICKS + SNIFF_TICKS + DIG_TICKS;
		}

		@Override
		public void start() {
			ticks = 0;
			phase = 0;
		}

		@Override
		public void stop() {
			find = null;
			wolf.getNavigation().stop();
			wolf.setIsInterested(false);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (find == null || !(wolf.level() instanceof ServerLevel level)) {
				return;
			}
			ticks++;
			Vec3 at = Vec3.atCenterOf(find.at);
			wolf.getLookControl().setLookAt(at.x, at.y, at.z);
			double flat = Math.hypot(wolf.getX() - at.x, wolf.getZ() - at.z);
			if (phase == 0) {
				if (flat <= 1.6) {
					phase = 1;
					ticks = REACH_TICKS;
					wolf.getNavigation().stop();
					wolf.setIsInterested(true);
				} else if (ticks % 20 == 1) {
					BlockPos stand = find.buried ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, find.at) : find.at;
					wolf.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.2);
				}
				if (ticks >= REACH_TICKS) {
					find = null;
				}
				return;
			}
			if (phase == 1) {
				if (ticks % 10 == 0) {
					level.playSound(null, wolf.blockPosition(), SoundEvents.SNIFFER_SNIFFING, SoundSource.NEUTRAL, 0.5F, 1.8F);
				}
				if (ticks >= REACH_TICKS + SNIFF_TICKS) {
					bark(level, wolf);
					phase = 2;
				}
				return;
			}
			// digging: earth thrown up behind it, then the spot laid open
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, find.at).below();
			BlockState soil = level.getBlockState(top);
			if (ticks % 4 == 0 && find.buried && !soil.isAir()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, soil), wolf.getX(), wolf.getY() + 0.2, wolf.getZ(), 6, 0.25, 0.1, 0.25, 0.1);
				level.playSound(null, top, soil.getSoundType().getHitSound(), SoundSource.NEUTRAL, 0.6F, 1.0F);
			}
			if (ticks >= REACH_TICKS + SNIFF_TICKS + DIG_TICKS) {
				if (find.buried) {
					dig(level, find.at);
				}
				bark(level, wolf);
				remember(wolf, find.key);
				find = null;
			}
		}
	}

	/** Takes the earth off what lies at {@code at}: the diggable blocks above it, from the surface down. */
	static void dig(ServerLevel level, BlockPos at) {
		int dug = 0;
		for (BlockPos p = at.above(); p.getY() < level.getMaxY() && dug < DIG_MOST; p = p.above()) {
			BlockState s = level.getBlockState(p);
			if (s.isAir()) {
				break;
			}
			if (!diggable(s)) {
				return;
			}
			dug++;
		}
		for (int i = dug; i >= 1; i--) {
			level.destroyBlock(at.above(i), true);
		}
	}
}
