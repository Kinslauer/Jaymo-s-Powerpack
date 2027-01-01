package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The crests of Mohknee's houses (Andy's Mohknee pick mo-crest: "A mark on its banners, its gate and its people's clothes, so
 * you know whose land you're on"). A house is any realm or village sworn to one of the two clans ({@link BlossomClans}): it keeps
 * its clan's colours and has a crest of its own, one of twelve ({@code tools/gen_house_crests.py}), given to it once and saved. No
 * two houses of a clan share one until all twelve are borne. The clans' own realms keep the clans' arms.
 * <ul>
 * <li><b>Its banners and shields</b>: the crest is the device of its arms ({@link Outfits#heraldry}), so its keep's banners are
 * rewoven with it ({@link KeepColours}).</li>
 * <li><b>Its gate</b>: a banner either side of its torii, put up once.</li>
 * <li><b>Its people's clothes</b>: worn on the back and the breast by everyone of the place ({@link #WORN}, drawn by the
 * client's {@code CrestLook}); the clans' own people wear the clan's mark, the sun or the disc.</li>
 * </ul>
 */
public final class HouseCrests {
	/** The crests, by their files' names. A house's crest is saved as its place in this list, so only ever add to its end. */
	static final List<String> NAMES = List.of("blossom", "tomoe", "moon", "scales", "diamonds", "crane", "wave", "fan", "maple", "bamboo", "mountain", "eyes");
	/** The marks on cloth: the houses' crests, then the two clans' own. */
	private static final List<String> MARKS = java.util.stream.Stream.concat(NAMES.stream(), java.util.stream.Stream.of("sun", "disc")).toList();
	/** In {@code Outfits.Heraldry#device}, a house's crest is this and its place in {@link #NAMES}. */
	static final int DEVICE = 1000;
	/** How far from the bell a settlement's people are given their mark. */
	static final double RANGE = 64.0;
	/** The gate's banners stand this far either side of the torii's middle; its pillars, this far. */
	static final int FLAG_OFF = 4, PILLAR_OFF = 2;

	/** House (faction id) → its crest, and → the crest and clan its gate's banners were put up in. On the Overworld, saved. */
	static final AttachmentType<Map<String, Integer>> CRESTS = AttachmentRegistry.create(JaymosKingdoms.id("house_crests"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	static final AttachmentType<Map<String, Integer>> GATES = AttachmentRegistry.create(JaymosKingdoms.id("house_gate_banners"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On one of a settlement's people: the mark on their clothes (its place among the marks) and its colour over it ({@link #pack}). */
	public static final AttachmentType<Integer> WORN = AttachmentRegistry.create(JaymosKingdoms.id("house_mark"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private HouseCrests() {
	}

	/** Loads this class, so what it saves and syncs is known from the start. */
	static void register() {
	}

	// ---- whose is which --------------------------------------------------------------------------------------------------

	/** {@code f} is a house under a clan, not the clan's own realm. */
	private static boolean house(Faction f) {
		return BlossomClans.ownClan(f) == null || f.overlord() >= 0;
	}

	/** {@code f}'s crest (its place in {@link #NAMES}), or -1 if it has none (yet). */
	static int of(MinecraftServer server, Faction f) {
		return house(f) ? Factions.level(server).getAttachedOrElse(CRESTS, Map.of()).getOrDefault(Integer.toString(f.id()), -1) : -1;
	}

	/** {@code f}'s crest, given to it now if it has none: from its id, the first after that borne by fewest of its clan's other houses. */
	static int give(MinecraftServer server, Faction f, BlossomClans.Clan clan) {
		int had = of(server, f);
		if (had >= 0 || !house(f)) {
			return had;
		}
		int[] borne = new int[NAMES.size()];
		for (Faction other : Factions.all(server)) {
			int c = other.id() == f.id() || other.fallen() || BlossomClans.of(server, other) != clan ? -1 : of(server, other);
			if (c >= 0 && c < borne.length) {
				borne[c]++;
			}
		}
		int crest = pick(f.id(), borne);
		ServerLevel level = Factions.level(server);
		Map<String, Integer> saved = new HashMap<>(level.getAttachedOrElse(CRESTS, Map.of()));
		saved.put(Integer.toString(f.id()), crest);
		level.setAttached(CRESTS, Map.copyOf(saved));
		return crest;
	}

	static int pick(int id, int[] borne) {
		int from = (int)Math.floorMod((id * 0x9E3779B97F4A7C15L) >>> 40, (long)borne.length), best = from;
		for (int i = 1; i < borne.length; i++) {
			int c = (from + i) % borne.length;
			if (borne[c] < borne[best]) {
				best = c;
			}
		}
		return best;
	}

	/** The banner pattern of a crest given as a device of arms ({@link #DEVICE}); null for any other device. */
	static @Nullable ResourceKey<BannerPattern> pattern(int device) {
		int crest = device - DEVICE;
		return crest >= 0 && crest < NAMES.size() ? ResourceKey.create(Registries.BANNER_PATTERN, JaymosKingdoms.id("crest_" + NAMES.get(crest))) : null;
	}

	// ---- where it shows --------------------------------------------------------------------------------------------------

	/** {@code f}, of {@code clan}, has its crest, its people wear it and its gate flies it (every few seconds, while it's loaded). */
	static void tend(ServerLevel level, Faction f, BlossomClans.Clan clan) {
		int crest = give(level.getServer(), f, clan);
		mark(level, f, pack(crest >= 0 ? crest : NAMES.size() + clan.ordinal(), clan.charge.getTextureDiffuseColor()));
		if (crest >= 0) {
			gate(level, f, clan, crest);
		}
	}

	private static void mark(ServerLevel level, Faction f, int worn) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(RANGE), v -> v.isAlive())) {
			Integer has = v.getAttached(WORN);
			if (has != null && has == worn || Visitors.is(v) || Envoys.is(v) || v instanceof Worker w && w.role() >= 0 && w.factionId() != f.id()) {
				continue;
			}
			Faction on = Factions.at(level.getServer(), level, v.blockPosition());
			if (on == null || on.id() == f.id()) {
				v.setAttached(WORN, worn);
			}
		}
	}

	static int pack(int mark, int rgb) {
		return mark << 24 | rgb & 0xFFFFFF;
	}

	/** The mark {@code body} wears on their clothes: its texture's name; null for none. */
	public static @Nullable String worn(LivingEntity body) {
		Integer worn = body.getAttached(WORN);
		int mark = worn == null ? -1 : worn >>> 24;
		return mark < 0 || mark >= MARKS.size() ? null : MARKS.get(mark);
	}

	/** The colour (0xRRGGBB) of the mark {@code body} wears. */
	public static int colour(LivingEntity body) {
		return body.getAttachedOrElse(WORN, 0xFFFFFF) & 0xFFFFFF;
	}

	/** A banner in {@code f}'s arms either side of its torii, once; put up again in their new arms if it changes clans. */
	private static void gate(ServerLevel level, Faction f, BlossomClans.Clan clan, int crest) {
		String key = Integer.toString(f.id());
		int flown = clan.ordinal() * 100 + crest;
		Map<String, Integer> gates = level.getAttachedOrElse(GATES, Map.of());
		if (gates.getOrDefault(key, -1) == flown) {
			return;
		}
		for (int out : BlossomVillages.TORII_OUT) {
			if (raise(level, f, WalledTowns.frontOf(level.getServer(), f), out)) {
				Map<String, Integer> saved = new HashMap<>(gates);
				saved.put(key, flown);
				level.setAttached(GATES, Map.copyOf(saved));
				return;
			}
		}
	}

	/** Puts them up by the torii {@code off} blocks out toward {@code front}; false if it isn't loaded or no torii stands there. */
	static boolean raise(ServerLevel level, Faction f, Direction front, int off) {
		BlockPos middle = f.seat().relative(front, off);
		Direction side = front.getClockWise();
		if (!Loaded.made(level, middle.relative(side, FLAG_OFF), middle.relative(side, -FLAG_OFF))
			|| !level.getBlockState(middle.relative(side, PILLAR_OFF)).is(Blossom.VERMILION.getBlock())
			|| !level.getBlockState(middle.relative(side, -PILLAR_OFF)).is(Blossom.VERMILION.getBlock())) {
			return false;
		}
		ItemStack cloth = Outfits.banner(level, f);
		BlockState state = Blocks.BANNER.pick(Outfits.heraldry(f, level.getServer()).field()).defaultBlockState()
			.setValue(BannerBlock.ROTATION, RotationSegment.convertToSegment(front));
		for (int s : new int[] {FLAG_OFF, -FLAG_OFF}) {
			BlockPos at = middle.relative(side, s);
			boolean ours = level.getBlockEntity(at) instanceof BannerBlockEntity old && crested(old);
			// (whatever else stands there is left alone)
			if (!ours && !(level.getBlockState(at).canBeReplaced() && level.getFluidState(at).isEmpty() && level.getBlockState(at.above()).isAir())
				|| !state.canSurvive(level, at)) {
				continue;
			}
			level.setBlock(at, state, Block.UPDATE_ALL);
			if (level.getBlockEntity(at) instanceof BannerBlockEntity banner) {
				banner.applyComponentsFromItemStack(cloth);
				banner.setChanged();
				level.sendBlockUpdated(at, state, state, Block.UPDATE_ALL);
			}
		}
		return true;
	}

	/** {@code banner} bears one of the houses' crests. */
	static boolean crested(BannerBlockEntity banner) {
		return banner.getPatterns().layers().stream().anyMatch(l -> l.pattern().unwrapKey()
			.map(k -> k.identifier().getNamespace().equals(JaymosKingdoms.MOD_ID) && k.identifier().getPath().startsWith("crest_")).orElse(false));
	}
}
