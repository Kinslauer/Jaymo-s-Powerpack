package com.jaymoskingdoms.mineshafts;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Professions;
import com.jaymoskingdoms.Spoils;
import com.jaymoskingdoms.Tales;
import com.jaymoskingdoms.oldage.RuinFolk;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's picks m4, m5, 2026-12-16) The people Mineshafts Reimagined 1.2 puts down its shafts, made ours:
 * <ul>
 * <li><b>Its villagers</b> (every level of a shaft has a few, with their children): in a shaft the diggers hold
 * ({@link Mineshafts#held}) they are captives, held in chains as taken from the nearest settlement far enough off
 * ({@link Captives#chainHere}), to be freed and brought home; in any other shaft they are its miners
 * ({@link Professions#MINER}, a pick in hand), who keep to their spot and trade ore and tools, stocked each day
 * ({@link #wares}). A miner talks of the old streets they broke into if a deep town lies near
 * ({@code deeptowns/DeepTownDwellers}). Each villager is looked at once, the first time it loads, when the shaft's start
 * is loaded to tell; one taken in from the shaft's settlement ({@link ShaftMiners}), a captive, a keeper or one of a tale's people is left alone.</li>
 * <li><b>Its prisons</b> (the dark oak shafts' cells, the deep dark shafts' warden prison): the first time a player comes
 * near one, now and then ({@link #PRISONER}) someone is locked in a cell there. Whoever comes within {@link #FIND} of
 * them begins their tale ({@link #TALE}): freeing them is up to you, by the lever at the cell door.</li>
 * </ul>
 */
public final class ShaftFolk {
	// ---- tuning ----
	/** How often loaded shafts' new villagers and the prisons round the players are looked at (ticks). */
	static final int EVERY = 40, PRISON_EVERY = 200;
	/** A prison is looked at when a player comes this near its piece (blocks); the chance someone is locked in it. */
	static final double PRISON_NEAR = 40.0;
	static final float PRISONER = 0.45F;
	/** How near a prisoner a player must be to find them (blocks), and how often that's checked (ticks). */
	static final double FIND = 5.0;
	static final int FIND_EVERY = 20;
	/** A villager whose shaft's start isn't loaded yet is tried again this many times before it's left as it is. */
	static final int TRIES = 30;
	/** How far a shaft's miner keeps from their spot (blocks). */
	static final int HOME = 10;
	/** The tale a prisoner's finding begins (data/jaymoskingdoms/tales/the_lock_up.json). */
	public static final String TALE = "the_lock_up";
	/** Their stall (emeralds, priced in the local coin when opened, {@code Currencies#localize}); its uses and price rise. */
	static final int USES = 8, XP = 2;
	static final float PRICE_MULT = 0.05F;

	/** On a villager once it has been looked at: "miner", "captive", "prisoner", or "" (left as it was). Saved. */
	static final AttachmentType<String> FOLK = AttachmentRegistry.create(JaymosKingdoms.id("shaft_folk"), b -> b.persistent(Codec.STRING));
	/** On a shaft's miner: the day their stall was last stocked. Saved. */
	static final AttachmentType<Long> STOCKED = AttachmentRegistry.create(JaymosKingdoms.id("shaft_folk_stocked"), b -> b.persistent(Codec.LONG));
	/** On a level: the prisons already looked at (each piece's lowest corner). Saved. */
	static final AttachmentType<List<Long>> PRISONS = AttachmentRegistry.create(JaymosKingdoms.id("shaft_prisons"), b -> b.persistent(Codec.LONG.listOf()));
	/** On a prisoner: the players who have found them (by UUID). Saved. */
	static final AttachmentType<List<String>> FOUND = AttachmentRegistry.create(JaymosKingdoms.id("shaft_prisoner_found"),
		b -> b.persistent(Codec.STRING.listOf()));

	/** Villagers loaded and not looked at yet, with how many times each has been tried. */
	private static final Map<UUID, Villager> WAITING = new HashMap<>();
	private static final Map<UUID, Integer> TRIED = new HashMap<>();
	/** The prisoners about now. */
	private static final Map<UUID, Villager> PRISONERS = new HashMap<>();

	private ShaftFolk() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof Villager v)) {
				return;
			}
			String folk = v.getAttached(FOLK);
			if (folk == null) {
				WAITING.put(v.getUUID(), v);
			} else if (folk.equals("prisoner")) {
				PRISONERS.put(v.getUUID(), v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			WAITING.remove(entity.getUUID());
			TRIED.remove(entity.getUUID());
			PRISONERS.remove(entity.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WAITING.clear();
			TRIED.clear();
			PRISONERS.clear();
		});
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			long now = level.getGameTime();
			if (now % EVERY == 0L && !WAITING.isEmpty()) {
				look(level);
			}
			if (now % PRISON_EVERY == 0L && !level.players().isEmpty()) {
				prisons(level);
				stock(level, now / 24000L);
			}
			if (now % FIND_EVERY == 0L && !PRISONERS.isEmpty()) {
				found(level);
			}
		});
	}

	// ---- its villagers -------------------------------------------------------------------------------------------------

	private static void look(ServerLevel level) {
		for (Villager v : List.copyOf(WAITING.values())) {
			if (v.level() != level) {
				continue;
			}
			if (v.isRemoved() || !v.isAlive()) {
				WAITING.remove(v.getUUID());
				continue;
			}
			Boolean decided = decide(level, v);
			if (decided == null) {
				int tried = TRIED.merge(v.getUUID(), 1, Integer::sum);
				if (tried < TRIES) {
					continue;
				}
			}
			WAITING.remove(v.getUUID());
			TRIED.remove(v.getUUID());
		}
	}

	/** Makes {@code v} a shaft's miner or captive if it's one of the shaft's own: null while its shaft can't be told yet. */
	private static @Nullable Boolean decide(ServerLevel level, Villager v) {
		if (v.hasAttached(ShaftMiners.POST) || Captives.bound(v) || RuinFolk.is(v) || Tales.inCast(v)) {
			v.setAttached(FOLK, "");
			return true;
		}
		BlockPos pos = v.blockPosition();
		if (!shaftNear(level, pos)) {
			// (no shaft reaches here: not one of theirs)
			v.setAttached(FOLK, "");
			return true;
		}
		StructureStart start = Mineshafts.at(level, pos);
		if (!start.isValid()) {
			// (a shaft reaches this chunk, but its start isn't loaded to say whether this is in it)
			return null;
		}
		Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
		if (id == null || !Mineshafts.MOD.equals(id.getNamespace())) {
			v.setAttached(FOLK, "");
			return true;
		}
		if (Mineshafts.held(level, start) && Captives.chainHere(level, v)) {
			v.setAttached(FOLK, "captive");
			return true;
		}
		if (!v.isBaby()) {
			miner(level, v);
		} else {
			v.setAttached(FOLK, "");
		}
		return true;
	}

	/** Whether any shaft reaches {@code pos}'s chunk (its references, read only if the chunk is loaded). */
	private static boolean shaftNear(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			return false;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
			if (!e.getValue().isEmpty() && registry.wrapAsHolder(e.getKey()).is(Mineshafts.SHAFTS)) {
				return true;
			}
		}
		return false;
	}

	private static void miner(ServerLevel level, Villager v) {
		v.setAttached(FOLK, "miner");
		v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(Professions.MINER)));
		// (a little experience, so the game doesn't take the stall off them for want of a job site)
		v.setVillagerXp(Math.max(1, v.getVillagerXp()));
		v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.getRandom().nextBoolean() ? Items.IRON_PICKAXE : Items.STONE_PICKAXE));
		v.setPersistenceRequired();
		v.setHomeTo(v.blockPosition(), HOME);
		v.setAttached(STOCKED, level.getGameTime() / 24000L);
		v.setOffers(wares(level.getRandom()));
	}

	/** Restocks the stalls of the miners round the players once a day. */
	private static void stock(ServerLevel level, long day) {
		for (ServerPlayer p : level.players()) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(p.blockPosition()).inflate(PRISON_NEAR),
				m -> "miner".equals(m.getAttached(FOLK)) && m.getAttachedOrElse(STOCKED, -1L) != day)) {
				v.setAttached(STOCKED, day);
				v.setOffers(wares(level.getRandom()));
			}
		}
	}

	/** A shaft miner's stall: the ore they dig, a pick or two, light for the dark; and the food they can't get down there. */
	static MerchantOffers wares(RandomSource random) {
		MerchantOffers offers = new MerchantOffers();
		sell(offers, 1, new ItemStack(Items.COAL, 10));
		sell(offers, 2, new ItemStack(Items.RAW_COPPER, 6));
		sell(offers, 3, new ItemStack(Items.RAW_IRON, 3));
		ItemStack crushed = Spoils.powers(ShaftLoot.ORES.get(random.nextInt(ShaftLoot.ORES.size())));
		if (!crushed.isEmpty()) {
			crushed.setCount(4);
			sell(offers, 2, crushed);
		}
		if (random.nextInt(3) == 0) {
			sell(offers, 4, new ItemStack(Items.RAW_GOLD, 2));
		}
		sell(offers, 2, com.jaymoskingdoms.player.gear.Crude.stack(Items.STONE_PICKAXE));
		sell(offers, 7, new ItemStack(Items.IRON_PICKAXE));
		sell(offers, 5, new ItemStack(Items.IRON_SHOVEL));
		ItemStack tool = Spoils.powers(ShaftLoot.TOOLS_IDS.get(random.nextInt(ShaftLoot.TOOLS_IDS.size())));
		if (!tool.isEmpty()) {
			sell(offers, 8, tool);
		}
		sell(offers, 1, new ItemStack(Items.TORCH, 12));
		sell(offers, 2, new ItemStack(Items.LANTERN));
		buy(offers, Items.BREAD, 6);
		buy(offers, Items.COOKED_BEEF, 4);
		return offers;
	}

	private static void sell(MerchantOffers offers, int emeralds, ItemStack stack) {
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), stack, USES, XP, PRICE_MULT));
	}

	private static void buy(MerchantOffers offers, Item item, int count) {
		offers.add(new MerchantOffer(new ItemCost(item, count), new ItemStack(Items.EMERALD), USES, XP, PRICE_MULT));
	}

	// ---- its prisons ---------------------------------------------------------------------------------------------------

	/** The prisons near the players in a shaft, looked at the first time: now and then someone is locked in one. */
	private static void prisons(ServerLevel level) {
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) {
				continue;
			}
			StructureStart start = Mineshafts.at(level, p.blockPosition());
			if (!start.isValid()) {
				continue;
			}
			for (StructurePiece piece : start.getPieces()) {
				if (!prison(piece)) {
					continue;
				}
				BoundingBox box = piece.getBoundingBox();
				long key = new BlockPos(box.minX(), box.minY(), box.minZ()).asLong();
				List<Long> seen = level.getAttachedOrElse(PRISONS, List.<Long>of());
				if (seen.contains(key) || box.getCenter().distToCenterSqr(p.position()) > PRISON_NEAR * PRISON_NEAR
					|| !Loaded.made(level, new BlockPos(box.minX(), 0, box.minZ()), new BlockPos(box.maxX(), 0, box.maxZ()))) {
					continue;
				}
				List<Long> next = new ArrayList<>(seen);
				next.add(key);
				level.setAttached(PRISONS, next);
				if (level.getRandom().nextFloat() < PRISONER) {
					lockUp(level, box);
				}
			}
		}
	}

	/** Whether {@code piece} is one of the shafts' prisons (the dark oak prison, the warden prison). */
	static boolean prison(StructurePiece piece) {
		return piece instanceof PoolElementStructurePiece pool && pool.getElement().toString().contains("prison");
	}

	/** Someone locked in a cell of the prison {@code box}: on a cell's bed if it has one, else on a floor by its bars. */
	private static void lockUp(ServerLevel level, BoundingBox box) {
		BlockPos spot = null;
		for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (level.getBlockState(at).is(BlockTags.BEDS) && open(level, at.above())) {
				spot = at.above().immutable();
				break;
			}
			if (spot == null && level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.IRON_BARS)) {
				for (BlockPos side : List.of(at.north(), at.south(), at.east(), at.west())) {
					if (open(level, side) && open(level, side.above()) && level.getBlockState(side.below()).isSolid() && box.isInside(side)) {
						spot = side.immutable();
						break;
					}
				}
			}
		}
		if (spot == null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(spot);
		Villager v = McaCompat.newVillager(level, at);
		if (v == null) {
			return;
		}
		v.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		v.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.EVENT, null);
		v.setAttached(FOLK, "prisoner");
		// (no home set: the cell's door keeps them, and once it's open they must be free to walk out with you)
		v.setPersistenceRequired();
		level.addFreshEntity(v);
		PRISONERS.put(v.getUUID(), v);
		JaymosKingdoms.LOGGER.debug("someone locked in a shaft's prison at {}", spot);
	}

	private static boolean open(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty();
	}

	/** A player close enough to see a prisoner finds them: their tale begins, once for each player. */
	private static void found(ServerLevel level) {
		for (Villager v : List.copyOf(PRISONERS.values())) {
			if (v.level() != level || !v.isAlive()) {
				continue;
			}
			for (ServerPlayer p : level.players()) {
				// (by distance alone: the cell's bars would stop a line of sight)
				if (p.isSpectator() || p.distanceToSqr(v) > FIND * FIND) {
					continue;
				}
				List<String> found = v.getAttachedOrElse(FOUND, List.<String>of());
				String who = p.getUUID().toString();
				if (found.contains(who)) {
					continue;
				}
				List<String> next = new ArrayList<>(found);
				next.add(who);
				v.setAttached(FOUND, next);
				Tales.found(level, p, TALE, v);
			}
		}
	}
}
