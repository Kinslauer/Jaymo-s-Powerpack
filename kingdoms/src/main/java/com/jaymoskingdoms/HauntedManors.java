package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The haunted fen manors (Andy's grand castle pick w2, 2026-12-19: "a rare haunted manor in swamps, its lord's heirs
 * wanting it back; restored (by a realm, or by you with its deed) it becomes a lived-in swamp seat"). PaleoTech's
 * Forgotten Manor, cut whole with its island and its dead trees ({@code PALEOTECH-HOMESTEADS-CREDITS.md}), stands in
 * swamps and mangroves ({@code jaymoskingdoms:fen_manor}, placed by {@link ReadySteadings}'s template site), and only
 * where its lord's heirs still live within a few hundred blocks ({@code ruins_with_heirs}: {@link PlacementReasons}).
 * <ul>
 * <li><b>Haunted</b>: when a player first comes near, out of their sight, {@link #SHADES} wraiths of the old household
 * (The Graveyard's) rise through its rooms and keep to the house.</li>
 * <li><b>Laid</b>: once none of them is left, the house falls quiet, and the lord's deed turns up in a chest of the
 * house (a deed in a chest of its own by the door, if it has none): a paper that names it.</li>
 * <li><b>Restored by a realm</b>: left laid and unwatched ({@link #HIDE}), the heirs' kingdom (the nearest with room for
 * a fief, as for a lost castle: {@link LostCastles}) moves in and makes it a lived-in fiefdom's seat.</li>
 * <li><b>Restored by you</b>: use the deed inside the laid house to found your own realm there ({@link Crowns#found},
 * at no cost: the deed is the right to it); the manor is your seat ({@link KingdomEvents#found}).</li>
 * </ul>
 * State per manor (by its start's chunk) in the level attachment {@code fen_manors}.
 */
final class HauntedManors {
	static final Identifier ID = JaymosKingdoms.id("fen_manor");
	/** The wraiths that haunt one. */
	static final int SHADES = 5;
	/** A player this near wakes the haunting; one this near keeps the heirs from moving in; how near players the manors are looked at. */
	static final double WAKE = 64.0, HIDE = 64.0;
	static final int LOOK = 112, CHECK_TICKS = 40;
	/** No shade within this of the house: laid. */
	static final double GONE_REACH = 48.0;
	static final String SHADE_TAG = "jaymoskingdoms_manor_shade";
	/** The deed's mark (custom data): the manor's start, by its chunk. */
	static final String DEED = "jaymoskingdoms_manor_deed";
	/** States: haunted (its shades risen), laid (the deed lies there), taken (someone's seat). No state: not yet come to. */
	static final int HAUNTED = -1, LAID = -2, TAKEN = -3;

	static final AttachmentType<Map<String, Integer>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("fen_manors"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private HauntedManors() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HauntedManors::tick);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !stack.is(Items.PAPER) || deedOf(stack) == null) {
				return InteractionResult.PASS;
			}
			claim(sp, stack);
			return InteractionResult.SUCCESS;
		});
	}

	static boolean is(Holder<Structure> holder) {
		return holder.unwrapKey().map(k -> k.identifier().equals(ID)).orElse(false);
	}

	/** Whether {@code start} is a fen manor's (its house is the seat itself, no castle raised beside it). */
	static boolean manor(StructureStart start) {
		return start.getPieces().stream().anyMatch(p -> p instanceof ReadySteadings.Piece rp && rp.id().contains("fen_manor"));
	}

	// ---- the haunting -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % CHECK_TICKS != 0 || level.players().isEmpty()) {
			return;
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Structure manor = structures.getValue(ID);
		if (manor == null) {
			return;
		}
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4, r = LOOK >> 4;
			for (int cx = px - r; cx <= px + r; cx++) {
				for (int cz = pz - r; cz <= pz + r; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, s -> s == manor)) {
						if (seen.add(start.getChunkPos().pack())) {
							look(level, start);
						}
					}
				}
			}
		}
	}

	private static void look(ServerLevel level, StructureStart start) {
		String key = key(start);
		Integer state = level.getAttachedOrElse(STATE, Map.of()).get(key);
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !level.isPositionEntityTicking(middle)) {
			return;
		}
		if (state == null) {
			if (nearest(level, middle) <= WAKE) {
				put(level, key, haunt(level, start) > 0 ? HAUNTED : laid(level, start));
			}
			return;
		}
		if (state == HAUNTED) {
			AABB reach = AABB.of(box).inflate(GONE_REACH);
			if (level.getEntitiesOfClass(Mob.class, reach, m -> m.isAlive() && m.entityTags().contains(SHADE_TAG)).isEmpty()) {
				put(level, key, laid(level, start));
			}
			return;
		}
		if (state == LAID && nearest(level, middle) > HIDE) {
			Faction heirs = heirs(level.getServer(), middle);
			if (heirs != null && GrimSites.foundFief(level, start, "fen_manor", heirs, "message.jaymoskingdoms.fen_manor.fiefdom") != null) {
				GrandSeats.empty(level, box);
				put(level, key, TAKEN);
			}
		}
	}

	/** The old household's shades, through the house's rooms, kept to it. How many rose (none on Peaceful). */
	private static int haunt(ServerLevel level, StructureStart start) {
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return 0;
		}
		EntityType<? extends Mob> wraith = com.jaymoskingdoms.graveyard.init.TGEntities.WRAITH.get();
		List<BlockPos> rooms = rooms(level, start.getBoundingBox());
		RandomSource random = level.getRandom();
		int risen = 0;
		for (int i = 0; i < SHADES && !rooms.isEmpty(); i++) {
			BlockPos at = rooms.get(random.nextInt(rooms.size()));
			Mob shade = wraith.spawn(level, at, EntitySpawnReason.STRUCTURE);
			if (shade != null) {
				shade.setPersistenceRequired();
				shade.addTag(SHADE_TAG);
				shade.setHomeTo(at, 16);
				risen++;
			}
		}
		JaymosKingdoms.LOGGER.info("The fen manor at {} is haunted by {} shades", start.getBoundingBox().getCenter(), risen);
		return risen;
	}

	/** Spots to stand under the house's roof (air over a floor, a roof within 6 above), near its middle first. */
	private static List<BlockPos> rooms(ServerLevel level, BoundingBox box) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		BlockPos middle = box.getCenter();
		int r = Math.min(14, Math.min(box.getXSpan(), box.getZSpan()) / 2);
		for (int x = middle.getX() - r; x <= middle.getX() + r; x += 2) {
			for (int z = middle.getZ() - r; z <= middle.getZ() + r; z += 2) {
				for (int y = box.minY() + 2; y < box.maxY() - 2; y++) {
					at.set(x, y, z);
					if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && level.getBlockState(at.below()).isSolid()
						&& roofed(level, at)) {
						out.add(at.immutable());
					}
				}
			}
		}
		return out;
	}

	private static boolean roofed(ServerLevel level, BlockPos at) {
		for (int dy = 2; dy <= 6; dy++) {
			if (!level.getBlockState(at.above(dy)).isAir()) {
				return true;
			}
		}
		return false;
	}

	/** The house laid: the lord's deed in one of its chests (or a chest of its own by the middle). Returns {@link #LAID}. */
	private static int laid(ServerLevel level, StructureStart start) {
		BoundingBox box = start.getBoundingBox();
		ItemStack deed = deed(start);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = box.minY(); y <= box.maxY(); y++) {
					at.set(x, y, z);
					if (level.getBlockEntity(at) instanceof ChestBlockEntity chest) {
						for (int slot = 0; slot < chest.getContainerSize(); slot++) {
							if (chest.getItem(slot).isEmpty()) {
								chest.setItem(slot, deed);
								chest.setChanged();
								JaymosKingdoms.LOGGER.info("The fen manor at {} is laid; its deed is in the chest at {}", box.getCenter(), at);
								return LAID;
							}
						}
					}
				}
			}
		}
		List<BlockPos> rooms = rooms(level, box);
		BlockPos spot = rooms.isEmpty() ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, box.getCenter()) : rooms.getFirst();
		level.setBlockAndUpdate(spot, Blocks.CHEST.defaultBlockState());
		BlockEntity be = level.getBlockEntity(spot);
		if (be instanceof ChestBlockEntity chest) {
			chest.setItem(0, deed);
			chest.setChanged();
		}
		JaymosKingdoms.LOGGER.info("The fen manor at {} is laid; its deed is in a chest at {}", box.getCenter(), spot);
		return LAID;
	}

	// ---- the deed -----------------------------------------------------------------------------------------------------

	/** The deed to the manor of {@code start}: a paper, named for the house. */
	static ItemStack deed(StructureStart start) {
		ItemStack paper = new ItemStack(Items.PAPER);
		paper.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.manor_deed"));
		CustomData.update(DataComponents.CUSTOM_DATA, paper, tag -> tag.putString(DEED, key(start)));
		return paper;
	}

	/** The manor a deed is to (its start's key), or null if {@code stack} isn't a deed. */
	static @Nullable String deedOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String key = data == null ? "" : data.copyTag().getStringOr(DEED, "");
		return key.isEmpty() ? null : key;
	}

	/** {@code player} uses the deed inside its laid manor: their realm, founded there, the house its seat. */
	private static void claim(ServerPlayer player, ItemStack deed) {
		ServerLevel level = Factions.level(player.level().getServer());
		if (player.level() != level) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.manor_deed.inside"));
			return;
		}
		StructureStart start = claimable(level, player.blockPosition());
		if (start == null || !key(start).equals(deedOf(deed))) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.manor_deed.inside"));
			return;
		}
		Component failed = Crowns.found(player, null, player.blockPosition(), true);
		if (failed != null) {
			player.sendOverlayMessage(failed);
			return;
		}
		deed.shrink(1);
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** The laid fen manor (nobody's yet) whose bounds hold {@code at}, for a deed's founding; null if none. */
	static @Nullable StructureStart claimable(ServerLevel level, BlockPos at) {
		StructureStart start = Loaded.structureAt(level, at, HauntedManors::is);
		if (start == StructureStart.INVALID_START || !start.isValid()) {
			return null;
		}
		Integer state = level.getAttachedOrElse(STATE, Map.of()).get(key(start));
		return state != null && state == LAID ? start : null;
	}

	/** A player's deed took {@code start}: their seat now. */
	static void crowned(ServerLevel level, StructureStart start) {
		GrandSeats.empty(level, start.getBoundingBox());
		put(level, key(start), TAKEN);
	}

	// ---- helpers ------------------------------------------------------------------------------------------------------

	private static String key(StructureStart start) {
		return Long.toString(start.getChunkPos().pack());
	}

	private static void put(ServerLevel level, String key, int state) {
		Map<String, Integer> states = new HashMap<>(level.getAttachedOrElse(STATE, Map.of()));
		states.put(key, state);
		level.setAttached(STATE, Map.copyOf(states));
	}

	private static double nearest(ServerLevel level, BlockPos at) {
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - at.getX(), dz = p.getZ() - at.getZ();
			best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
		}
		return best;
	}

	/** The heirs: the nearest standing kingdom within {@link GrimSites#RANGE} with room for another fief, or null. */
	private static @Nullable Faction heirs(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = GrimSites.RANGE * GrimSites.RANGE;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() != FactionType.KINGDOM || GrimSites.count(server, f, true) >= GrimSites.FIEFS_PER_KINGDOM) {
				continue;
			}
			double d = f.seat().distSqr(at);
			if (d <= bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}
}
