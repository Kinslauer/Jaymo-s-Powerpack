package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * The three houses inside the adventurers' guild (Andy's RPG ports picks rg-three and rg-standing, 2026-12-28; the lore is
 * Lore.md's "The three houses"): the Gilded Compass pays for trips and trade, the Ashborne Watch for camps, bounties and
 * monsters, the Thornward Syndicate for whispers and the dark half of the side jobs.
 * <ul>
 * <li><b>Colours.</b> Every guild tavern ({@link GuildTaverns}) and lodge ({@link TavernLodges}) flies one house's banners.
 * Which is chosen from its place ({@link #at}) and kept in the tavern's variant; a player who holds one picks its house from
 * the steward ({@link HouseOrders}), and changing it later costs them {@link #LEAVE} standing with the house they leave.</li>
 * <li><b>Standing.</b> What each house makes of each player, {@link #LEAST} to {@link #MOST}. It rises where
 * {@link TavernGuild} is told of a job, and the other two lose {@link #RIVAL_SHARE} of what the first gains. It's kept on
 * the Overworld, by the player's id (a mask's own, while they wear one), so it lives through death and a trip that comes
 * home while its owner is away still counts.</li>
 * <li><b>Shown</b> by how a house's adventurers greet you, what they ask to be hired and the ledger's page. A cold house
 * is short with you and dear, never worse.</li>
 * </ul>
 */
final class GuildHouses {
	/** Standing for each point of renown a job is worth ({@link TavernGuild}: a bounty 3, a quest 1). */
	static final int PER_POINT = 10;
	/** Of what one house's work earns, this share comes off each of the other two. */
	static final float RIVAL_SHARE = 0.3F;
	static final int LEAST = -500, MOST = 1000;
	/** What taking a tavern's colours down costs with the house they were. */
	static final int LEAVE = 200;
	/** Standing each step starts at: cold (anything below the next), a stranger, known, trusted, one of theirs. */
	static final int[] STEPS = {LEAST, -149, 100, 300, 700};
	static final int COLD = 0, STRANGER = 1, TRUSTED = 3;
	/** What a hire costs in a house's tavern at each step, of the usual price. */
	static final float[] HIRE = {1.5F, 1.0F, 0.9F, 0.8F, 0.65F};
	/** How many ways each house has of greeting someone it's cold to, and someone it trusts. */
	static final int GREETINGS = 2;

	enum House {
		COMPASS("compass", DyeColor.YELLOW, List.of(new Layer(BannerPatterns.STRIPE_BOTTOM, DyeColor.BROWN), new Layer(BannerPatterns.GLOBE, DyeColor.BROWN),
			new Layer(BannerPatterns.BORDER, DyeColor.WHITE))),
		WATCH("watch", DyeColor.GRAY, List.of(new Layer(BannerPatterns.GRADIENT_UP, DyeColor.ORANGE), new Layer(BannerPatterns.STRIPE_CENTER, DyeColor.LIGHT_GRAY),
			new Layer(BannerPatterns.TRIANGLES_BOTTOM, DyeColor.BLACK))),
		SYNDICATE("syndicate", DyeColor.GREEN, List.of(new Layer(BannerPatterns.FLOWER, DyeColor.PURPLE), new Layer(BannerPatterns.CURLY_BORDER, DyeColor.BLACK)));

		final String key;
		/** Its banners' cloth, and what's on it. */
		final DyeColor field;
		private final List<Layer> design;

		House(String key, DyeColor field, List<Layer> design) {
			this.key = key;
			this.field = field;
			this.design = design;
		}

		Component title() {
			return Component.translatable("guild_house.jaymoskingdoms." + this.key);
		}
	}

	private record Layer(ResourceKey<BannerPattern> pattern, DyeColor colour) {
	}

	/** On the Overworld: player (or mask) → house → standing. */
	static final AttachmentType<Map<String, Map<String, Integer>>> STANDING = AttachmentRegistry.create(JaymosKingdoms.id("guild_house_standing"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.INT))));
	/**
	 * On a level: the taverns and lodges whose banners have been put up where any were missing (taverns stood before their
	 * drawings had them by the door). Once each: one taken down after that stays down.
	 */
	static final AttachmentType<List<String>> HUNG = AttachmentRegistry.create(JaymosKingdoms.id("guild_banners_hung"),
		b -> b.persistent(Codec.STRING.listOf()));

	private GuildHouses() {
	}

	/** Loads the class, so what it saves is known before a world is read. */
	static void register() {
		JaymosKingdoms.LOGGER.debug("guild house attachments: {} {}", STANDING, HUNG);
	}

	// ---- whose tavern --------------------------------------------------------------------------------------------------

	/** The house a tavern at {@code place} flies for if nobody has picked: from the world and the place, the same every time. */
	static House at(ServerLevel level, BlockPos place) {
		long h = level.getSeed() ^ place.getX() * 0x9E3779B97F4A7C15L ^ place.getZ() * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 32;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		h *= 0x94D049BB133111EBL;
		h ^= h >>> 32;
		return House.values()[(int)Math.floorMod(h, (long)House.values().length)];
	}

	private static House ofLodge(ServerLevel level, StructureStart start) {
		return at(level, new BlockPos(start.getChunkPos().x(), 0, start.getChunkPos().z()));
	}

	/** The house whose tavern {@code at} is in: a player's, a town's or a lodge; null anywhere else (an inn, an old tavern). */
	static @Nullable House here(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		if (level == Factions.level(server)) {
			for (HouseOrders.Order o : HouseOrders.all(server).values()) {
				Faction f = o.stage == HouseOrders.HANDED && HouseOrders.guild(o) && BoundingBox.fromCorners(o.min, o.max).isInside(at)
					? Factions.get(server, o.faction) : null;
				if (f != null) {
					return GuildTaverns.houseOf(level, f, o.variant);
				}
			}
			Faction f = Factions.around(server, level, at, Adventurers.NEAR);
			if (f != null) {
				for (Works.Built b : Works.of(server, f.id()).built()) {
					if (b.entry().equals(Planner.TAVERN) && GuildTaverns.marked(b.variant()) && BoundingBox.fromCorners(b.min(), b.top()).isInside(at)) {
						return GuildTaverns.houseOf(level, f, b.variant());
					}
				}
			}
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (StructureStart start : Loaded.startsForStructure(level, at.getX() >> 4, at.getZ() >> 4, s -> structures.wrapAsHolder(s).is(TavernLodges.TAG))) {
			if (start.isValid() && start.getBoundingBox().isInside(at)) {
				return ofLodge(level, start);
			}
		}
		return null;
	}

	// ---- standing ------------------------------------------------------------------------------------------------------

	/** What {@code player} goes by with the houses: their own id, or a mask's while they wear one. */
	static String key(ServerPlayer player) {
		String mask = Identities.maskedAs(player);
		return mask == null || Prejudice.shows(player) ? player.getStringUUID() : "mask:" + mask;
	}

	private static int stored(MinecraftServer server, String who, House house) {
		return Factions.level(server).getAttachedOrElse(STANDING, Map.<String, Map<String, Integer>>of()).getOrDefault(who, Map.of()).getOrDefault(house.key, 0);
	}

	/** What {@code house} makes of {@code player} now (the Void Crown on their head: the worst). */
	static int standing(ServerPlayer player, House house) {
		return Reputation.voidCrowned(player) ? LEAST : stored(player.level().getServer(), key(player), house);
	}

	/** The step {@code standing} is on, 0 (cold) to 4 (one of theirs). */
	static int step(int standing) {
		int s = 0;
		for (int i = 0; i < STEPS.length; i++) {
			if (standing >= STEPS[i]) {
				s = i;
			}
		}
		return s;
	}

	static int step(ServerPlayer player, House house) {
		return step(standing(player, house));
	}

	static Component word(int step) {
		return Component.translatable("guild_house.jaymoskingdoms.step." + step);
	}

	/** {@code player} did a job for {@code house} worth {@code points} of renown. */
	static void worked(ServerPlayer player, House house, int points) {
		worked(player.level().getServer(), key(player), house, points);
	}

	/** As above, for the owner of a guild whose party came home: they may be away themselves. */
	static void worked(MinecraftServer server, UUID owner, House house, int points) {
		worked(server, owner.toString(), house, points);
	}

	private static void worked(MinecraftServer server, String who, House house, int points) {
		// (and a job finished counts to their own rank, whichever house it was for: GuildRank)
		GuildRank.finished(server, who);
		int earned = points * PER_POINT;
		Map<House, Integer> by = new HashMap<>();
		for (House h : House.values()) {
			by.put(h, h == house ? earned : -Math.round(earned * RIVAL_SHARE));
		}
		change(server, who, by);
	}

	private static void change(MinecraftServer server, String who, Map<House, Integer> by) {
		ServerLevel level = Factions.level(server);
		Map<String, Map<String, Integer>> all = new HashMap<>(level.getAttachedOrElse(STANDING, Map.of()));
		Map<String, Integer> theirs = new HashMap<>(all.getOrDefault(who, Map.of()));
		by.forEach((house, n) -> theirs.merge(house.key, Mth.clamp(n, LEAST, MOST), (a, b) -> Mth.clamp(a + b, LEAST, MOST)));
		all.put(who, Map.copyOf(theirs));
		level.setAttached(STANDING, Map.copyOf(all));
	}

	/** The house a paid quest was work for: quiet work the Syndicate's, fighting and saving people the Watch's, the rest the Compass's. */
	static House of(Quest q) {
		if (PairedWork.dark(q) || JailQuests.is(q) || q.kind() == Quest.GRUDGE) {
			return House.SYNDICATE;
		}
		return switch (q.kind()) {
			case Quest.SLAY, Quest.CHAMPION, Quest.CHIEF, Quest.REGICIDE, Quest.WARBAND, Quest.HUNT, Quest.SURVIVE, Quest.RESCUE, Quest.PACK, Quest.ELITE,
				Quest.DEFEND, Quest.INCURSION, Quest.HOSTAGE, Quest.CAPTURE -> House.WATCH;
			default -> House.COMPASS;
		};
	}

	// ---- how they take you ----------------------------------------------------------------------------------------------

	/** What one of {@code house}'s adventurers asks of {@code player}, {@code price} being the usual. */
	static int price(ServerPlayer player, @Nullable House house, int price) {
		return house == null || price <= 0 ? price : Math.max(1, Math.round(price * HIRE[step(player, house)]));
	}

	/** {@code v}'s greeting to {@code player} where their house's feeling shows (cold, or trusted and up); null: as they'd greet anyone. */
	static @Nullable Component greeting(ServerPlayer player, Villager v, @Nullable House house) {
		if (house == null) {
			return null;
		}
		int step = step(player, house);
		// (nobody wary of you for reasons of their own greets you warmly for the house's sake)
		String how = step == COLD ? "cold" : step >= TRUSTED && !Introductions.wary(player, v) ? "warm" : null;
		return how == null ? null : Component.translatable("adventurer.jaymoskingdoms.house." + how + "." + house.key + "." + v.getRandom().nextInt(GREETINGS));
	}

	/** Each house and what it makes of {@code player}, a line each (the ledger's page). */
	static List<Component> lines(ServerPlayer player) {
		List<Component> out = new ArrayList<>();
		for (House h : House.values()) {
			out.add(Component.translatable("guild.jaymoskingdoms.ledger.houses.line", h.title(), word(step(player, h)), standing(player, h)));
		}
		return out;
	}

	// ---- a holder's pick -------------------------------------------------------------------------------------------------

	/** {@code player}'s tavern {@code o} flies {@code house}'s colours from now: the first pick is free, a change costs standing with the old house. */
	static void fly(ServerLevel level, ServerPlayer player, Faction f, HouseOrders.Order o, House house) {
		MinecraftServer server = level.getServer();
		House was = GuildTaverns.houseOf(level, f, o.variant);
		if (o.picked && was != house) {
			change(server, key(player), Map.of(was, -LEAVE));
		}
		o.picked = true;
		long before = o.variant;
		o.variant = GuildTaverns.withHouse(before, house);
		HouseOrders.save(server);
		if (o.variant == before) {
			return;
		}
		// (the town's book has it too, and what's drawn from it is drawn over)
		Works.update(server, f.id(), s -> s.withBuilt(s.built().stream().map(b -> b.entry().equals(o.entry) && b.min().equals(o.min) && GuildTaverns.marked(b.variant())
			? new Works.Built(b.entry(), b.min(), b.max(), b.rotation(), o.variant, b.ruined(), b.finished()) : b).toList()));
		RoomMarks.carry(o.entry, before, o.variant);
		Planner.forget(f.id());
		hang(level, f, o.variant, o.min, o.rotation());
	}

	// ---- the banners -----------------------------------------------------------------------------------------------------

	/** A town's guild tavern {@code b} has its house's banners where its drawing has banners (a few blocks looked at). */
	static void hang(ServerLevel level, Faction f, Works.Built b) {
		if (b.entry().equals(Planner.TAVERN) && b.ruined() == 0L && b.rotation().isPresent() && GuildTaverns.marked(b.variant())) {
			hang(level, f, b.variant(), b.min(), b.rotation().get());
		}
	}

	private static void hang(ServerLevel level, Faction f, long variant, BlockPos origin, Rotation rotation) {
		Blueprint banners = GuildTaverns.banners(level, f, GuildTaverns.tierOf(variant));
		if (banners == null) {
			return;
		}
		Map<BlockPos, BlockState> at = new HashMap<>();
		for (Blueprint.Placement pl : banners.blocks()) {
			at.put(origin.offset(Planner.turn(banners, pl.offset(), rotation)), pl.state().rotate(rotation));
		}
		hang(level, "t" + origin.asLong() + "." + GuildTaverns.tierOf(variant), GuildTaverns.houseOf(level, f, variant), at);
	}

	/** Lodge {@code start}'s banners are its house's (where its drawing, tier 4 or 5's, has them). */
	static void hangLodge(ServerLevel level, StructureStart start) {
		String key = "g" + start.getChunkPos().x() + "," + start.getChunkPos().z();
		if (level.getAttachedOrElse(HUNG, List.<String>of()).contains(key)) {
			return;
		}
		Map<BlockPos, BlockState> at = new HashMap<>();
		for (StructurePiece piece : start.getPieces()) {
			if (!(piece instanceof PoolElementStructurePiece pool) || !(pool.getElement() instanceof SinglePoolElement single)) {
				continue;
			}
			StructureTemplate drawn = level.getServer().getStructureTemplateManager().get(single.getTemplateLocation()).orElse(null);
			if (drawn == null) {
				continue;
			}
			StructurePlaceSettings turned = new StructurePlaceSettings().setRotation(pool.getRotation());
			for (DyeColor colour : DyeColor.values()) {
				for (StructureTemplate.StructureBlockInfo info : drawn.filterBlocks(pool.getPosition(), turned, Blocks.WALL_BANNER.pick(colour))) {
					at.put(info.pos(), info.state());
				}
			}
		}
		hang(level, key, ofLodge(level, start), at);
	}

	/** {@code banners} (each where it's drawn) are {@code house}'s; the first time for {@code key}, any missing goes up on its wall. */
	static void hang(ServerLevel level, String key, House house, Map<BlockPos, BlockState> banners) {
		List<String> hung = level.getAttachedOrElse(HUNG, List.of());
		boolean first = !hung.contains(key);
		if (first && !banners.keySet().stream().allMatch(p -> Loaded.made(level, p))) {
			// (all of it, or not yet)
			return;
		}
		banners.forEach((at, state) -> {
			if (first && level.getBlockState(at).isAir() && state.canSurvive(level, at)) {
				level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
			paint(level, at, house);
		});
		if (first) {
			List<String> now = new ArrayList<>(hung);
			now.add(key);
			level.setAttached(HUNG, List.copyOf(now));
		}
	}

	/** The banner at {@code at}, if there is one, is {@code house}'s. One with a name or a design of its own is somebody's: it's let be. */
	static void paint(ServerLevel level, BlockPos at, House house) {
		if (!Loaded.made(level, at)) {
			return;
		}
		BlockState state = level.getBlockState(at);
		if (!state.is(BlockTags.BANNERS) || !(level.getBlockEntity(at) instanceof BannerBlockEntity old) || old.getCustomName() != null) {
			return;
		}
		BannerPatternLayers wanted = design(level.registryAccess(), house), has = old.getPatterns();
		if (old.getBaseColor() == house.field && has.equals(wanted)) {
			return;
		}
		if (!has.layers().isEmpty() && !ours(level.registryAccess(), old.getBaseColor(), has)) {
			return;
		}
		BlockPos pos = at.immutable();
		Block cloth = state.getBlock() instanceof WallBannerBlock ? Blocks.WALL_BANNER.pick(house.field) : Blocks.BANNER.pick(house.field);
		BlockState now = cloth.withPropertiesOf(state);
		level.setBlock(pos, now, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
		if (level.getBlockEntity(pos) instanceof BannerBlockEntity banner) {
			ItemStack stack = new ItemStack(Items.BANNER.pick(house.field));
			stack.set(DataComponents.BANNER_PATTERNS, wanted);
			banner.applyComponentsFromItemStack(stack);
			banner.setChanged();
			level.sendBlockUpdated(pos, now, now, Block.UPDATE_CLIENTS);
		}
	}

	private static boolean ours(RegistryAccess access, DyeColor field, BannerPatternLayers layers) {
		for (House h : House.values()) {
			if (h.field == field && design(access, h).equals(layers)) {
				return true;
			}
		}
		return false;
	}

	static BannerPatternLayers design(RegistryAccess access, House house) {
		Registry<BannerPattern> patterns = access.lookupOrThrow(Registries.BANNER_PATTERN);
		BannerPatternLayers.Builder builder = new BannerPatternLayers.Builder();
		for (Layer l : house.design) {
			patterns.get(l.pattern()).ifPresent(p -> builder.add(p, l.colour()));
		}
		return builder.build();
	}
}
