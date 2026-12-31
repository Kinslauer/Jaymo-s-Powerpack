package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.BlightCures;
import com.jaymoskingdoms.night.undead.BlightSigns;
import com.jaymoskingdoms.night.undead.BlightSpread;
import com.jaymoskingdoms.night.undead.HollowBlight;
import com.jaymoskingdoms.night.undead.Hollows;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.mojang.serialization.Codec;
import org.jspecify.annotations.Nullable;

/**
 * The smith's keeping (Andy, 2026-11-16; lore "The old homes and the keeping"). ATi Structures' old home (a lone brick and
 * mud house of the plains and savanna, {@link #OLD_HOME}) has a cell under its floor with a bed, a cauldron and a red light
 * on the wall, and one villager in it: the smith who built the house. His household turned (the husks upstairs); he felt
 * the blight in his own hands, lit the keeping light and lay down under it.
 * <ul>
 * <li><b>Kept</b>: the first time that villager loads he is laid in the cell's bed, asleep, with the blight in him
 * ({@link HollowBlight#BLIGHT}, taken hold). While the light burns he sleeps on, and his blight goes no further. (Before
 * this, ATi placed him half in the floor of a cell too low to stand in, and he mostly suffocated.)</li>
 * <li><b>Found</b>: a player who comes near and can see him (the hatch open) begins the tale {@link #TALE}; using him while he
 * sleeps gets a murmur.</li>
 * <li><b>The light broken</b>: the keeping ends. He wakes coughing with a day left before he turns, opens the hatch and climbs out.</li>
 * <li><b>Cured</b>: the Hollow's Cure, or (his alone) weakness and then a golden apple. Cured awake, he knows who did it and the
 * tale goes on to his thanks. Cured asleep (Andy: "whenever he wakes he doesnt know it was you and wont believe you when you
 * say. so you get nothing"), he sleeps on until the light is broken, and wakes well with nobody to thank.</li>
 * <li><b>Turned</b>: nobody cured him in his day; he rises as one of the dead ({@link BlightSpread}) and the tale ends so.</li>
 * <li><b>His household</b> (Andy's 2026-11-17 pick): the husks upstairs were his family. Each one put down while he sleeps is
 * counted ({@link #LAID}); once at least one has been and none is left walking the house ({@link #REST_REACH}), whoever has
 * the tale carries {@link #RESTED}, and his thanks are different for it. Checked again as he wakes, so it has to be done
 * before the light goes.</li>
 * <li><b>Master smith</b> (Andy: "add it", the master smith trader of the tale's draft): he sells nothing while he's kept, sick or
 * unthanked (an old home's smith comes with a master weaponsmith's stall; it's taken off him). Once a player he knows cured him
 * has seen the tale through to his thanks ({@link #ended}), he's a master armourer and sells his own stall ({@link #wares}) to
 * anyone at the old home, stocked fresh each day. Cured in his sleep, he never is: nobody earned it.</li>
 * </ul>
 */
public final class KeepingCells {
	/** ATi Structures' old home. */
	static final Identifier OLD_HOME = Identifier.fromNamespaceAndPath("ati_structures", "old_home");
	/** The tale of the smith (data/jaymoskingdoms/tales/the_keeping.json). */
	static final String TALE = "the_keeping";
	/** The marks the tale's waiting steps go on by. */
	static final String WOKE = "keeping_woke", WOKE_CURED = "keeping_woke_cured", CURED = "keeping_cured", CURED_ASLEEP = "keeping_cured_asleep",
		TURNED = "keeping_turned";
	/** The mark of having laid his household to rest while he slept. */
	static final String RESTED = "keeping_rested";
	/** How far round his light his household is counted (blocks: across, below, above). */
	static final int REST_REACH = 14, REST_BELOW = 3, REST_ABOVE = 14;
	/** How near the house a player has to be for its dead to be counted as his household the first time (blocks). */
	static final double COUNT_NEAR = 24.0;
	/** How far from the house one of his household who wandered out is still looked for (blocks). */
	static final double STRAY_REACH = 64.0;
	/** How far round a villager the keeping light is looked for (blocks, across; up and down one). */
	static final int LIGHT_REACH = 2;
	/** How far round the light the cell's bed is looked for, and the way out (blocks). */
	static final int BED_REACH = 3, OUT_REACH = 3;
	/**
	 * A villager loaded at the edge of the loaded land is only looked at once every chunk the look reads is loaded (reading an
	 * unloaded one would make it on the server thread: the Deck's 2026-11-17 watchdog crash). He's tried again each tick, at
	 * most this many times, then left for the next time he loads.
	 */
	static final int LOOK_TRIES = 200;
	/** How far into his blight he is held (of a day's turning): taken hold, coughing now and then. */
	static final float HELD = 0.4F;
	/** A player this near him finds him (blocks). */
	static final double FIND = 4.0;
	/** Murmurs in his sleep ({@code keeping.jaymoskingdoms.murmur.<n>}); what he says waking ({@code ...woke.<n>}). */
	static final int MURMURS = 6, WOKE_LINES = 3;
	/** The keeping's colour when it breaks (a faint red, the light's). */
	static final int KEEPING_RED = 0xC04030;
	/** Set on a villager once he has been looked at, kept or not, so nobody is laid down twice. */
	static final String LOOKED_TAG = "jaymoskingdoms.keeping_looked";
	/** Set for good on an old home's smith once he has been laid under his keeping. */
	static final String SMITH_TAG = "jaymoskingdoms.keeping_smith";
	/**
	 * On the dead who are his household (those in his house when it's first read, and any the structure made to stay),
	 * and on a smith whose house has been read for them: a stray in the yard is nobody of his.
	 */
	static final String HOUSEHOLD_TAG = "jaymoskingdoms.keeping_household", COUNTED_TAG = "jaymoskingdoms.keeping_counted";

	/** The master smith's stall: uses of each piece a day (iron and the rest; diamond), his experience for a sale, the price rise. */
	static final int USES = 12, DIAMOND_USES = 3, XP = 10;
	static final float PRICE_MULT = 0.05F;
	/** What he sells, in emeralds: iron (helmet, chestplate, leggings, boots), chainmail, diamond, a shield. */
	static final int IRON_HELMET = 5, IRON_CHESTPLATE = 9, IRON_LEGGINGS = 7, IRON_BOOTS = 4;
	static final int CHAIN_HELMET = 1, CHAIN_CHESTPLATE = 4, CHAIN_LEGGINGS = 3, CHAIN_BOOTS = 1;
	static final int DIAMOND_HELMET = 13, DIAMOND_CHESTPLATE = 21, DIAMOND_LEGGINGS = 19, DIAMOND_BOOTS = 13, SHIELD = 5;
	/** What he buys for an emerald: coal, iron ingots, a bucket of lava, a diamond. */
	static final int BUYS_COAL = 15, BUYS_IRON = 4, BUYS_LAVA = 1, BUYS_DIAMOND = 1;

	/** On a kept smith: where his keeping light burns. Persistent. */
	static final AttachmentType<BlockPos> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("keeping"),
		builder -> builder.persistent(BlockPos.CODEC));
	/** On an old home's smith once he's a master smith: the day his stall was last stocked. Persistent. */
	static final AttachmentType<Long> MASTER = AttachmentRegistry.create(JaymosKingdoms.id("keeping_master"),
		builder -> builder.persistent(Codec.LONG));

	/** On a kept smith: how many of his household were put down while he slept. Persistent. */
	static final AttachmentType<Integer> LAID = AttachmentRegistry.create(JaymosKingdoms.id("keeping_laid"),
		builder -> builder.persistent(Codec.INT));

	/** Villagers just loaded, to look at on the next tick. */
	private static final Set<Villager> FRESH = new HashSet<>();
	/** Kept smiths in loaded chunks. Not kept: they're found again as they load. */
	private static final Set<Villager> KEEPING = new HashSet<>();
	/** Villagers waiting for the land round them to load before they're looked at, and how many ticks they've waited. */
	private static final Map<Villager, Integer> WAITED = new HashMap<>();

	private KeepingCells() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				if (v.entityTags().contains(SMITH_TAG) && !v.hasAttached(MASTER)) {
					// (an empty stall isn't saved, and the game would give him one again)
					v.setOffers(new MerchantOffers());
				}
				if (v.hasAttached(KEPT)) {
					KEEPING.add(v);
				} else if (!v.entityTags().contains(LOOKED_TAG)) {
					FRESH.add(v);
				}
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				FRESH.remove(v);
				KEEPING.remove(v);
				WAITED.remove(v);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(KeepingCells::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Zombie && entity.level() instanceof ServerLevel level) {
				laid(level, entity);
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)
				|| !(world instanceof ServerLevel level) || !(entity instanceof Villager v) || !v.entityTags().contains(SMITH_TAG)) {
				return InteractionResult.PASS;
			}
			if (!v.hasAttached(KEPT)) {
				// (awake: his stall, if he keeps one now, before his menu opens)
				stall(level, v);
				return InteractionResult.PASS;
			}
			return used(level, sp, v);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FRESH.clear();
			KEEPING.clear();
			WAITED.clear();
		});
	}

	/** One of the dead fell: if it was one of a sleeping smith's household, it's laid to rest. */
	private static void laid(ServerLevel level, LivingEntity dead) {
		for (Villager v : new ArrayList<>(KEEPING)) {
			BlockPos light = v.level() == level ? v.getAttached(KEPT) : null;
			// (one of his, wherever they fell: chased out of the door first, they're still his)
			if (light != null && dead.entityTags().contains(mark(v))) {
				v.setAttached(LAID, v.getAttachedOrElse(LAID, 0) + 1);
				rest(level, v, light, dead);
			}
		}
	}

	/**
	 * The dead in {@code v}'s house are marked as his household: everyone there the first time it's read with a player
	 * near enough for them to be loaded, after that only the structure's own (those made to stay).
	 */
	private static void household(ServerLevel level, Villager v, BlockPos light) {
		boolean counted = v.entityTags().contains(COUNTED_TAG);
		if (!counted && level.getEntitiesOfClass(ServerPlayer.class, house(light).inflate(COUNT_NEAR), p -> !p.isSpectator()).isEmpty()) {
			return;
		}
		for (Zombie z : level.getEntitiesOfClass(Zombie.class, house(light), z -> z.isAlive() && (!counted || z.isPersistenceRequired()))) {
			z.addTag(mark(v));
		}
		v.addTag(COUNTED_TAG);
	}

	/** The tag on {@code v}'s own household, so one smith's dead never count for another's. */
	private static String mark(Villager v) {
		return HOUSEHOLD_TAG + "." + v.getUUID();
	}

	private static AABB house(BlockPos light) {
		return new AABB(light).inflate(REST_REACH, 0, REST_REACH).expandTowards(0, REST_ABOVE, 0).expandTowards(0, -REST_BELOW, 0);
	}

	/**
	 * Whoever has the smith's tale carries {@link #RESTED} if his household has been put down and none of it still
	 * walks, in his house or out of it (not counting {@code but}, who is falling now), and doesn't if not.
	 */
	private static void rest(ServerLevel level, Villager v, BlockPos light, @Nullable LivingEntity but) {
		String mark = mark(v);
		boolean rested = v.getAttachedOrElse(LAID, 0) > 0
			&& level.getEntitiesOfClass(Zombie.class, house(light).inflate(STRAY_REACH), z -> z != but && z.isAlive() && z.entityTags().contains(mark)).isEmpty();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			Tales.remark(player, TALE, v, RESTED, rested);
		}
	}

	/** Whether {@code v} is a smith asleep under his keeping. */
	public static boolean kept(Villager v) {
		return v.hasAttached(KEPT);
	}

	// ---- laying him down -----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!FRESH.isEmpty()) {
			for (Villager v : new ArrayList<>(FRESH)) {
				FRESH.remove(v);
				if (!v.isRemoved() && v.isAlive() && v.level() instanceof ServerLevel level) {
					if (!loaded(level, v.blockPosition(), LIGHT_REACH + BED_REACH) || !look(level, v)) {
						if (WAITED.merge(v, 1, Integer::sum) < LOOK_TRIES) {
							FRESH.add(v);
						} else {
							WAITED.remove(v);
						}
						continue;
					}
					WAITED.remove(v);
				}
			}
		}
		if (server.getTickCount() % 20 == 3) {
			for (Villager v : new ArrayList<>(KEEPING)) {
				if (v.isRemoved() || !v.isAlive() || !v.hasAttached(KEPT)) {
					KEEPING.remove(v);
					continue;
				}
				hold((ServerLevel) v.level(), v);
			}
		}
	}

	/**
	 * A villager loaded for the first time: if he's the smith in an old home's cell, he's laid down under his keeping. False
	 * when the old home's start chunk isn't loaded yet, so he's looked at again on a later tick (reading the structure from
	 * an unloaded start chunk would load or make it on the server thread, past the Deck's 60 s watchdog); true otherwise.
	 */
	private static boolean look(ServerLevel level, Villager v) {
		BlockPos at = v.blockPosition();
		BlockPos light = null;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-LIGHT_REACH, -1, -LIGHT_REACH), at.offset(LIGHT_REACH, 1, LIGHT_REACH))) {
			if (isLight(level.getBlockState(p))) {
				light = p.immutable();
				break;
			}
		}
		if (light == null) {
			return true;
		}
		if (!Loaded.structureWithPieceAt(level, light, KeepingCells::isOldHome).isValid()) {
			return !homeStartWaiting(level, light);
		}
		v.addTag(LOOKED_TAG);
		BlockPos bed = bed(level, light);
		if (bed == null) {
			return true;
		}
		BlightSpread.catchIt(v, new Hollows.Turn(HeritageVariants.Variant.ZOMBIE, 1.0F, "zombie"), null);
		HollowBlight.Blight blight = v.getAttached(HollowBlight.BLIGHT);
		if (blight == null) {
			// (proof against it: there's nothing to keep)
			return true;
		}
		long since = level.getGameTime() - (long) (BlightSpread.VILLAGER_TURN * HELD);
		v.setAttached(HollowBlight.BLIGHT, new HollowBlight.Blight(blight.look(), blight.line(), since, blight.told(), false, 0L, 0L));
		v.setAttached(KEPT, light);
		v.addTag(SMITH_TAG);
		v.setOffers(new MerchantOffers());
		v.setPersistenceRequired();
		v.setNoAi(true);
		v.startSleeping(bed);
		KEEPING.add(v);
		JaymosKingdoms.LOGGER.info("An old home's smith ({}) sleeps under his keeping at {}", v.getName().getString(), light.toShortString());
		return true;
	}

	private static boolean isOldHome(Holder<Structure> holder) {
		return holder.unwrapKey().map(k -> k.identifier().equals(OLD_HOME)).orElse(false);
	}

	/** Whether an old home reaches {@code light}'s chunk from a start chunk that isn't loaded yet (so it can't be read now). */
	private static boolean homeStartWaiting(ServerLevel level, BlockPos light) {
		LevelChunk here = level.getChunkSource().getChunkNow(light.getX() >> 4, light.getZ() >> 4);
		if (here == null) {
			return true;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (Map.Entry<Structure, LongSet> e : here.getAllReferences().entrySet()) {
			if (!isOldHome(registry.wrapAsHolder(e.getKey()))) {
				continue;
			}
			for (long ref : e.getValue()) {
				ChunkPos from = ChunkPos.unpack(ref);
				if (level.getChunkSource().getChunkNow(from.x(), from.z()) == null) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether every chunk within {@code reach} blocks (across) of {@code at} is loaded, so reading them never makes one. */
	private static boolean loaded(ServerLevel level, BlockPos at, int reach) {
		return Loaded.made(level, at.offset(-reach, 0, -reach), at.offset(reach, 0, reach));
	}

	private static boolean isLight(BlockState state) {
		return state.is(Blocks.REDSTONE_WALL_TORCH) || state.is(Blocks.REDSTONE_TORCH);
	}

	/** The cell's bed near {@code light} (its head, where a sleeper lies), or null. */
	private static @Nullable BlockPos bed(ServerLevel level, BlockPos light) {
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(light.offset(-BED_REACH, -2, -BED_REACH), light.offset(BED_REACH, 1, BED_REACH))) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof BedBlock && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD
				&& (best == null || p.distSqr(light) < best.distSqr(light))) {
				best = p.immutable();
			}
		}
		return best;
	}

	// ---- while he sleeps -----------------------------------------------------------------------------------------------

	/** Once a second: the light still burns (he sleeps on, his blight held), or it's gone (he wakes). Players near find him. */
	private static void hold(ServerLevel level, Villager v) {
		BlockPos light = v.getAttached(KEPT);
		if (light == null) {
			return;
		}
		if (!loaded(level, light, BED_REACH + OUT_REACH)) {
			// (the cell's edge isn't loaded: the bed, the hatch and the way out are read next second instead)
			return;
		}
		household(level, v, light);
		if (!isLight(level.getBlockState(light))) {
			wake(level, v, light);
			return;
		}
		HollowBlight.Blight blight = v.getAttached(HollowBlight.BLIGHT);
		if (blight != null) {
			// (the keeping holds it where it was: its clock doesn't run)
			v.setAttached(HollowBlight.BLIGHT, new HollowBlight.Blight(blight.look(), blight.line(), blight.since() + 20L, blight.told(), false, 0L, 0L));
		}
		if (!v.isSleeping()) {
			BlockPos bed = bed(level, light);
			if (bed != null) {
				v.startSleeping(bed);
			}
		}
		// (found once the hatch is open and he can be seen, not through the floor)
		boolean found = false;
		for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, v.getBoundingBox().inflate(FIND), p -> !p.isSpectator() && v.hasLineOfSight(p))) {
			Tales.found(level, player, TALE, v);
			found = true;
		}
		if (found && v.getAttachedOrElse(LAID, 0) > 0) {
			// (someone who put his household down before they found him)
			rest(level, v, light, null);
		}
	}

	/** {@code player} used the sleeping smith: a cure is given (weakness and a golden apple are his own), else he murmurs. */
	private static InteractionResult used(ServerLevel level, ServerPlayer player, Villager v) {
		ItemStack held = player.getMainHandItem();
		if (held.is(BlightCures.CURE)) {
			// (BlightCures gives it; cured() hears of it)
			return InteractionResult.PASS;
		}
		Tales.found(level, player, TALE, v);
		if ((held.is(Items.GOLDEN_APPLE) || held.is(Items.ENCHANTED_GOLDEN_APPLE)) && v.hasEffect(MobEffects.WEAKNESS) && HollowBlight.blighted(v)) {
			if (HollowBlight.cure(v)) {
				if (!player.hasInfiniteMaterials()) {
					held.shrink(1);
				}
				v.removeEffect(MobEffects.WEAKNESS);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8F, 0.9F);
				Fx.burst(level, v.getX(), v.getY() + 0.6, v.getZ(), 0xE8C860, 0.5F, 8, 0.3, 0.2, 0.3);
				BlightSpread.cured(level, v, player);
			}
			return InteractionResult.SUCCESS;
		}
		if (v.isSleeping()) {
			Speech.tell(level, v, player, Component.translatable("keeping.jaymoskingdoms.murmur." + v.getRandom().nextInt(MURMURS)), Speech.WHITE);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	// ---- waking --------------------------------------------------------------------------------------------------------

	/** The keeping light is gone: he wakes, cured already or with a day left to him, and climbs out through the hatch. */
	private static void wake(ServerLevel level, Villager v, BlockPos light) {
		boolean sick = HollowBlight.blighted(v);
		if (sick) {
			// (the keeping is off: his day runs from now)
			HollowBlight.Blight blight = v.getAttached(HollowBlight.BLIGHT);
			v.setAttached(HollowBlight.BLIGHT, new HollowBlight.Blight(blight.look(), blight.line(), level.getGameTime(), blight.told(), false, 0L, 0L));
		}
		Fx.ring(level, Vec3.atCenterOf(light), 1.2F, KEEPING_RED);
		level.playSound(null, light, SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.BLOCKS, 0.8F, 0.6F);
		release(level, v);
		if (sick) {
			BlightSigns.cough(level, v);
		}
		for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, v.getBoundingBox().inflate(FIND * 4), p -> !p.isSpectator())) {
			Tales.found(level, player, TALE, v);
			if (sick) {
				Speech.tell(level, v, player, Component.translatable("keeping.jaymoskingdoms.woke." + v.getRandom().nextInt(WOKE_LINES)), Speech.WHITE);
			}
		}
		// (what was done for his household had to be done by now)
		rest(level, v, light, null);
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			Tales.advance(player, TALE, v, sick ? WOKE : WOKE_CURED, v);
		}
	}

	/** He's no longer kept: awake, on his feet, the hatch over the bed open and him up through it. */
	private static void release(ServerLevel level, Villager v) {
		BlockPos light = v.getAttached(KEPT);
		v.removeAttached(KEPT);
		KEEPING.remove(v);
		BlockPos bed = v.getSleepingPos().orElse(light == null ? v.blockPosition() : bed(level, light));
		v.stopSleeping();
		v.setNoAi(false);
		if (bed == null) {
			return;
		}
		// (the hatch: the trapdoors in the ceiling over the bed)
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-2, 1, -2), bed.offset(2, 3, 2))) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof TrapDoorBlock && !state.getValue(TrapDoorBlock.OPEN)) {
				level.setBlock(p.immutable(), state.setValue(TrapDoorBlock.OPEN, true), net.minecraft.world.level.block.Block.UPDATE_ALL);
			}
		}
		level.playSound(null, bed, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
		Vec3 out = wayOut(level, v, bed);
		v.snapTo(out.x, out.y, out.z, v.getYRot(), 0.0F);
	}

	/** Where he can stand in the house over the cell (the cell is too low to stand in), else on the bed. */
	private static Vec3 wayOut(ServerLevel level, Villager v, BlockPos bed) {
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-OUT_REACH, 2, -OUT_REACH), bed.offset(OUT_REACH, 4, OUT_REACH))) {
			spots.add(p.immutable());
		}
		spots.sort(Comparator.comparingDouble(p -> p.distSqr(bed)));
		for (BlockPos p : spots) {
			Vec3 at = standAt(level, v, p);
			if (at != null) {
				return at;
			}
		}
		return new Vec3(bed.getX() + 0.5, bed.getY() + 0.5625, bed.getZ() + 0.5);
	}

	private static @Nullable Vec3 standAt(ServerLevel level, Villager v, BlockPos p) {
		VoxelShape here = level.getBlockState(p).getCollisionShape(level, p);
		double top;
		if (here.isEmpty()) {
			if (level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) {
				return null;
			}
			top = p.getY();
		} else {
			double rise = here.max(Direction.Axis.Y);
			if (rise > 0.5) {
				return null;
			}
			top = p.getY() + rise;
		}
		Vec3 at = new Vec3(p.getX() + 0.5, top, p.getZ() + 0.5);
		return level.noCollision(v, v.getDimensions(Pose.STANDING).makeBoundingBox(at)) ? at : null;
	}

	// ---- the master smith ----------------------------------------------------------------------------------------------

	/**
	 * (Tales) {@code player}'s run of a tale about {@code v} ended with {@code ending}. The Keeping seen through to his thanks
	 * (any ending but the unbelieving one) makes him a master smith.
	 */
	static void ended(ServerLevel level, Villager v, String taleId, String ending) {
		if (!taleId.equals(TALE) || ending.equals("unbelieved") || !v.entityTags().contains(SMITH_TAG) || v.hasAttached(MASTER)
			|| v.hasAttached(KEPT) || HollowBlight.blighted(v)) {
			return;
		}
		v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.ARMORER))
			.withLevel(net.minecraft.world.entity.npc.villager.VillagerData.MAX_VILLAGER_LEVEL));
		// (experience, so the game never takes his trade off him for want of a job site)
		v.setVillagerXp(Math.max(v.getVillagerXp(), net.minecraft.world.entity.npc.villager.VillagerData.getMinXpPerLevel(
			net.minecraft.world.entity.npc.villager.VillagerData.MAX_VILLAGER_LEVEL)));
		v.setAttached(MASTER, -1L);
		stall(level, v);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.6F, 1.1F);
		JaymosKingdoms.LOGGER.info("An old home's smith ({}) keeps a master's stall again", v.getName().getString());
	}

	/** An awake smith's stall: none until he's a master; a master's stocked fresh each day. */
	private static void stall(ServerLevel level, Villager v) {
		Long stocked = v.getAttached(MASTER);
		if (stocked == null) {
			if (!v.getOffers().isEmpty()) {
				v.setOffers(new MerchantOffers());
			}
			return;
		}
		long day = level.getGameTime() / 24000L;
		if (stocked != day || v.getOffers().isEmpty()) {
			v.setAttached(MASTER, day);
			v.setOffers(wares());
		}
	}

	/** The master smith's stall, in emeralds: armour in iron, chain and diamond, a shield, and what a forge burns and works. */
	static MerchantOffers wares() {
		MerchantOffers offers = new MerchantOffers();
		buy(offers, Items.COAL, BUYS_COAL);
		buy(offers, Items.IRON_INGOT, BUYS_IRON);
		buy(offers, Items.LAVA_BUCKET, BUYS_LAVA);
		buy(offers, Items.DIAMOND, BUYS_DIAMOND);
		sell(offers, IRON_HELMET, Items.IRON_HELMET, USES);
		sell(offers, IRON_CHESTPLATE, Items.IRON_CHESTPLATE, USES);
		sell(offers, IRON_LEGGINGS, Items.IRON_LEGGINGS, USES);
		sell(offers, IRON_BOOTS, Items.IRON_BOOTS, USES);
		sell(offers, CHAIN_HELMET, Items.CHAINMAIL_HELMET, USES);
		sell(offers, CHAIN_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, USES);
		sell(offers, CHAIN_LEGGINGS, Items.CHAINMAIL_LEGGINGS, USES);
		sell(offers, CHAIN_BOOTS, Items.CHAINMAIL_BOOTS, USES);
		sell(offers, SHIELD, Items.SHIELD, USES);
		sell(offers, DIAMOND_HELMET, Items.DIAMOND_HELMET, DIAMOND_USES);
		sell(offers, DIAMOND_CHESTPLATE, Items.DIAMOND_CHESTPLATE, DIAMOND_USES);
		sell(offers, DIAMOND_LEGGINGS, Items.DIAMOND_LEGGINGS, DIAMOND_USES);
		sell(offers, DIAMOND_BOOTS, Items.DIAMOND_BOOTS, DIAMOND_USES);
		return offers;
	}

	private static void sell(MerchantOffers offers, int emeralds, Item item, int uses) {
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), new ItemStack(item), uses, XP, PRICE_MULT));
	}

	private static void buy(MerchantOffers offers, Item item, int count) {
		offers.add(new MerchantOffer(new ItemCost(item, count), new ItemStack(Items.EMERALD), USES, XP, PRICE_MULT));
	}

	// ---- what the blight's code tells us -------------------------------------------------------------------------------

	/**
	 * (BlightSpread) {@code v} was cured by {@code player}. Asleep, he never knows who; awake, the tale goes on to his thanks.
	 * True if he was asleep under his keeping (so he remembers nobody for it).
	 */
	public static boolean cured(ServerLevel level, Villager v, ServerPlayer player) {
		if (!v.entityTags().contains(SMITH_TAG)) {
			return false;
		}
		Tales.found(level, player, TALE, v);
		boolean asleep = v.hasAttached(KEPT);
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Tales.advance(p, TALE, v, asleep ? CURED_ASLEEP : CURED, v);
		}
		return asleep;
	}

	/** (BlightSpread) {@code v} rose as one of the dead. */
	public static void turned(Villager v) {
		if (v.entityTags().contains(SMITH_TAG) && v.level() instanceof ServerLevel level) {
			for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
				Tales.advance(p, TALE, v, TURNED, null);
			}
		}
	}
}
