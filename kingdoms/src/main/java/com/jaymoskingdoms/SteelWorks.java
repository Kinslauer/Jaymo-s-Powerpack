package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * The steel works (Andy's grand castle pick m3, 2026-12-19: "the steel works of the richest steel realm, where its
 * steel blueprint is kept"). PaleoTech's copper-and-brick factory with its two smokestacks and its glasshouse, cut from
 * the Steampunk Isle map ({@code PALEOTECH-HOMESTEADS-CREDITS.md}), the island under it left out.
 * <ul>
 * <li><b>Raised</b>: the first time the richest kingdom is a steel realm ({@link SteelRealms#richestSteel}) while its
 * seat is in play, its builders raise the works beside its town, on the flattest open ground {@link #NEAR} to
 * {@link #FAR} blocks out ({@link Castle#site}), its banners in the realm's colour, kept from the builders' tearing down
 * ({@link Holds}). Once.</li>
 * <li><b>The blueprint's keeping</b>: from then on the realm's steel blueprint is kept in the works' strongbox (the chest
 * highest in the building, under its roof) instead of a smith's pocket ({@link SteelRealms}); a blueprint taken from it is
 * drawn up again only after {@link SteelRealms#RECOPY}, as one lifted off a smith is.</li>
 * </ul>
 * Each realm's works (their box and strongbox) in the level attachment {@code steel_works}.
 */
final class SteelWorks {
	/** The works' pattern book (read as a library castle is: whole, its entrance north). */
	static final Library.Book BOOK = new Library.Book("steel_works", "The steel works", "jaymoskingdoms:steel_works/steel_works", List.of(), List.of(),
		List.of(), "PaleoTech", "All Rights Reserved, used with permission", false, false, false, false, 1);
	/** How often the richest steel realm is looked at (ticks). */
	static final long EVERY = 6000L;
	/** The works stand this far from the seat (blocks, past their own half): out of the town's middle, within its reach. */
	static final int NEAR = 40, FAR = 120;

	/** Realm id: the works' box (min x y z, max x y z) and strongbox (x y z). */
	static final AttachmentType<Map<String, List<Integer>>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("steel_works"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf())));

	private SteelWorks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SteelWorks::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % EVERY != 211) {
			return;
		}
		for (Faction f : Factions.all(server, FactionType.KINGDOM)) {
			if (f.fallen() || FarRealms.finished(server, f) || has(level, f) || !level.isPositionEntityTicking(f.seat()) || !SteelRealms.richestSteel(server, f)) {
				continue;
			}
			raise(level, f);
			return;
		}
	}

	/** Whether {@code realm} has raised its works. */
	static boolean has(ServerLevel level, Faction realm) {
		return level.getAttachedOrElse(STATE, Map.of()).containsKey(Integer.toString(realm.id()));
	}

	/** {@code realm}'s works' strongbox, or null if it has none. */
	static @Nullable BlockPos strongbox(ServerLevel level, Faction realm) {
		List<Integer> v = level.getAttachedOrElse(STATE, Map.of()).get(Integer.toString(realm.id()));
		return v == null || v.size() < 9 ? null : new BlockPos(v.get(6), v.get(7), v.get(8));
	}

	/**
	 * Puts {@code blueprint} in the strongbox at {@code at} if none is in it already and {@code may} (the realm may draw one
	 * up now). True if it was put there; false if the strongbox holds one already, is gone, or is full.
	 */
	static boolean stow(ServerLevel level, BlockPos at, ItemStack blueprint, boolean may) {
		if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof Container box)) {
			return false;
		}
		for (int i = 0; i < box.getContainerSize(); i++) {
			if (box.getItem(i).is(SteelRealms.BLUEPRINT)) {
				return false;
			}
		}
		if (!may) {
			return false;
		}
		for (int i = 0; i < box.getContainerSize(); i++) {
			if (box.getItem(i).isEmpty()) {
				box.setItem(i, blueprint);
				box.setChanged();
				return true;
			}
		}
		return false;
	}

	/** Raises the works beside {@code realm}'s town (see the class note). False if the book can't be read or no land is clear for it. */
	static boolean raise(ServerLevel level, Faction realm) {
		MinecraftServer server = level.getServer();
		Blueprint bp = Library.whole(server, BOOK);
		if (bp == null) {
			JaymosKingdoms.LOGGER.warn("The steel works' template can't be read");
			return false;
		}
		bp = Library.banners(server, realm, bp);
		int half = Math.max(bp.width(), bp.depth()) / 2 + GrandSeats.SITE_MARGIN;
		Castle.Site site = Castle.site(level, realm.seat(), half, half + NEAR, half + FAR, 0.0);
		if (site == null) {
			// (nowhere clear of what stands there: looked for again later)
			return false;
		}
		// (its entrance is north in the blueprint: turned to face the way the site's gate does, toward the seat)
		Rotation turn = switch (site.facing()) {
			case EAST -> Rotation.CLOCKWISE_90;
			case SOUTH -> Rotation.CLOCKWISE_180;
			case WEST -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
		boolean across = turn == Rotation.CLOCKWISE_90 || turn == Rotation.COUNTERCLOCKWISE_90;
		int w = across ? bp.depth() : bp.width(), d = across ? bp.width() : bp.depth();
		BlockPos corner = new BlockPos(site.center().getX() - w / 2, site.floor(), site.center().getZ() - d / 2);
		BoundingBox box = new BoundingBox(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + w - 1, corner.getY() + bp.height() - 1,
			corner.getZ() + d - 1);
		List<BlockPos> chests = new ArrayList<>();
		Blueprint plan = bp;
		// (water a block is laid in goes, not pushed up into the works: StillWater)
		StillWater.hold(() -> {
			GrandSeats.clear(level, List.of(box), site.floor(), box.maxY());
			for (Blueprint.Placement pl : plan.blocks()) {
				BlockPos at = corner.offset(CtovHalls.turn(pl.offset(), plan.width(), plan.depth(), turn));
				level.setBlock(at, pl.state().rotate(turn), Block.UPDATE_CLIENTS);
				if (pl.state().is(Blocks.CHEST)) {
					chests.add(at);
				}
			}
			GrandSeats.footing(level, box, site.floor());
		});
		Holds.guard(server, realm.id(), box);
		// the strongbox: the chest highest in the works, then nearest its middle
		BlockPos middle = box.getCenter();
		BlockPos strong = chests.stream().max((a, b) -> a.getY() != b.getY() ? Integer.compare(a.getY(), b.getY())
			: Double.compare(b.distSqr(middle), a.distSqr(middle))).orElse(null);
		if (strong == null) {
			strong = Construction.standable(level, middle.atY(site.floor() + 1), 12);
			level.setBlock(strong, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		Map<String, List<Integer>> all = new HashMap<>(level.getAttachedOrElse(STATE, Map.of()));
		all.put(Integer.toString(realm.id()), List.of(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), strong.getX(),
			strong.getY(), strong.getZ()));
		level.setAttached(STATE, Map.copyOf(all));
		JaymosKingdoms.LOGGER.info("{} raises its steel works at {} ({} by {}); its blueprint's strongbox at {}", realm.name(), box.getCenter(), w, d,
			strong);
		return true;
	}
}
