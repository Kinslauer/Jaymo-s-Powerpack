package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.stats.StatsCounter;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * What draws a wreath to somebody: things they've done that belong to its element. Never said and never shown: nobody is told what they did,
 * nor that it counted. Enough of them ({@link #ENOUGH}) and the wreath comes in a dream ({@link WreathCalls}).
 * <p>
 * The four that villains had first (Crimson Wrath, Amber Dread, Ochre Avarice and Ashen Eclipse) count from the start as the others do, but
 * call only once they're out in the world. Eclipse goes besides by where somebody died ({@link #DARK}).
 * <p>
 * A deed counts for {@link #A_DAY} at most in one day, so a wreath goes by a life lived its way, not by one thing done over and over. Things
 * the game keeps count of already (crops planted, blocks flown) are read off that count now and then, from the first time we see somebody.
 */
public final class WreathDeeds {
	// ---- tuning ----
	/** How much of a wreath's element somebody must have in them for it to call, and the most one deed adds in a day. */
	static final int ENOUGH = 100, A_DAY = 40;
	/** How often the game's own counts are read, and how often what goes on round somebody is looked at (ticks). */
	static final int READ_EVERY = 200, LOOK_EVERY = 20;
	/** Earth: the least harm (points) of a fall that counts. Air: the least fall (blocks) somebody is caught out of. */
	private static final float HARD_FALL = 10.0F;
	private static final double CAUGHT_FALL = 5.0;
	/** Water: at this share of their breath or less, whoever is carried out of the water was drowning. */
	private static final float DROWNING = 0.35F;
	/** Ice: the ticks of a night spent frozen, and the ticks of one spent by a fire with a companion in the cold. */
	private static final int COLD_NIGHT = 3000, WARM_NIGHT = 3000;
	/** Restoration: the ticks of a night watched through under the sky. */
	private static final int WATCH = 6000;
	/** Lightning: the ticks out under a thunderstorm. Death: the ticks in the deep dark. */
	private static final int STORMED = 2400, DEEP = 2400;
	/** Blood: with this much health left (points) or less, somebody has lost enough of it. */
	private static final float BLED_WHITE = 4.0F;
	private static final double COMPANION = 6.0, HIGH_ABOVE_SEA = 180.0;

	/** The things that count, each for one wreath or more. */
	enum Deed {
		// earth
		FALL(35, SigilWreath.RESOLVE), PLANTED(1, SigilWreath.RESOLVE), SAPLING(3, SigilWreath.RESOLVE), SHIELDED(1, SigilWreath.RESOLVE),
		DUG(1, SigilWreath.RESOLVE), GOLEM(30, SigilWreath.RESOLVE),
		// water
		CURED(40, SigilWreath.HOPE, SigilWreath.DAWN), RAISED(20, SigilWreath.HOPE, SigilWreath.DAWN), DROWNING(40, SigilWreath.HOPE),
		FISHED(2, SigilWreath.HOPE), SWUM(1, SigilWreath.HOPE), DROWNED(3, SigilWreath.HOPE),
		// air
		FLOWN(1, SigilWreath.MERCY), LIGHTNING(40, SigilWreath.MERCY, SigilWreath.DREAD), CAUGHT(30, SigilWreath.MERCY), PHANTOM(5, SigilWreath.MERCY),
		BEES(8, SigilWreath.MERCY), HEIGHT(10, SigilWreath.MERCY),
		// ice
		FROZEN(40, SigilWreath.DEVOTION), WARMED(40, SigilWreath.DEVOTION), TAMED(25, SigilWreath.DEVOTION), BRED(8, SigilWreath.DEVOTION),
		STRAY(3, SigilWreath.DEVOTION), SNOWMAN(15, SigilWreath.DEVOTION),
		// restoration
		UNDEAD(1, SigilWreath.DAWN), WATCHED(30, SigilWreath.DAWN), RAID(40, SigilWreath.DAWN),
		// fire
		LAVA(35, SigilWreath.WRATH), BURNT(2, SigilWreath.WRATH), KINDLED(1, SigilWreath.WRATH), BLAZE(4, SigilWreath.WRATH), GHAST(5, SigilWreath.WRATH),
		// lightning (and being struck by it, above)
		STORM(40, SigilWreath.DREAD), BOLT(10, SigilWreath.DREAD), CHARGED(30, SigilWreath.DREAD), ROD(5, SigilWreath.DREAD),
		// blood
		BLED(25, SigilWreath.AVARICE), PERSON(20, SigilWreath.AVARICE), SLAUGHTER(1, SigilWreath.AVARICE), RAW(4, SigilWreath.AVARICE),
		// death
		SLAIN(1, SigilWreath.ECLIPSE), WITHERED(20, SigilWreath.ECLIPSE), WITHER_SKELETON(4, SigilWreath.ECLIPSE), WITHER(40, SigilWreath.ECLIPSE),
		DEPTHS(30, SigilWreath.ECLIPSE);

		final int worth;
		final List<SigilWreath> wreaths;

		Deed(int worth, SigilWreath... wreaths) {
			this.worth = worth;
			this.wreaths = List.of(wreaths);
		}
	}

	/** A count the game keeps itself: {@code each} of it is the deed once. */
	private record Counted(Deed deed, int each, ToIntFunction<StatsCounter> count) {
	}

	private static final List<Counted> COUNTED = List.of(
		new Counted(Deed.PLANTED, 1, stats -> used(stats, ItemTags.VILLAGER_PLANTABLE_SEEDS)),
		new Counted(Deed.SAPLING, 1, stats -> used(stats, ItemTags.SAPLINGS)),
		// (tenths of a point of harm)
		new Counted(Deed.SHIELDED, 40, stats -> custom(stats, Stats.DAMAGE_BLOCKED_BY_SHIELD)),
		new Counted(Deed.DUG, 48, WreathDeeds::dug),
		new Counted(Deed.FISHED, 1, stats -> custom(stats, Stats.FISH_CAUGHT)),
		// (centimetres: every 50 blocks swum, every 100 flown)
		new Counted(Deed.SWUM, 5_000, stats -> custom(stats, Stats.SWIM_ONE_CM)),
		new Counted(Deed.FLOWN, 10_000, stats -> custom(stats, Stats.AVIATE_ONE_CM) + custom(stats, Stats.FLY_ONE_CM)),
		new Counted(Deed.RAID, 1, stats -> custom(stats, Stats.RAID_WIN)),
		new Counted(Deed.KINDLED, 4, stats -> used(stats, List.of(Items.FLINT_AND_STEEL, Items.FIRE_CHARGE))),
		new Counted(Deed.ROD, 1, stats -> used(stats, Items.LIGHTNING_ROD.asList())),
		new Counted(Deed.RAW, 1, stats -> used(stats, List.of(Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.RABBIT))),
		new Counted(Deed.SLAIN, 10, stats -> custom(stats, Stats.MOB_KILLS)));

	/** On a player: what each wreath has counted ("azure_hope"), kept through death. */
	public static final AttachmentType<Map<String, Integer>> COUNT = AttachmentRegistry.create(JaymosPowers.id("wreath_deeds"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** On a player: where each of the game's counts stood when last read, by deed, kept through death. */
	public static final AttachmentType<Map<String, Integer>> READ = AttachmentRegistry.create(JaymosPowers.id("wreath_deeds_read"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** On a player: what each deed has added today, and the day it is ("day"), kept through death. */
	public static final AttachmentType<Map<String, Integer>> TODAY = AttachmentRegistry.create(JaymosPowers.id("wreath_deeds_today"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	/** On a player: they have died in the deep dark, or been left for dead there, kept through death. Ashen Eclipse calls nobody else. */
	public static final AttachmentType<Boolean> DARK = AttachmentRegistry.create(JaymosPowers.id("wreath_dark_death"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** What's going on round somebody just now: the ticks of tonight so far, of storm and of the deep dark, whether they're in lava, and whom they're carrying. */
	private static final class Night {
		int frozen, warm, watched, storm, deep;
		boolean lava;
		@Nullable UUID carried;
		boolean drowning;
	}

	private static final Map<UUID, Night> NIGHTS = new HashMap<>();
	private WreathDeeds() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && player.isAlive() && !Downed.isDowned(player)) {
				if (source.is(DamageTypes.FALL) && taken >= HARD_FALL) {
					did(player, Deed.FALL);
				} else if (source.is(DamageTypes.LIGHTNING_BOLT)) {
					did(player, Deed.LIGHTNING);
				} else if (source.is(DamageTypes.WITHER)) {
					did(player, Deed.WITHERED);
				}
				if (taken > 0.0F && player.getHealth() <= BLED_WHITE) {
					did(player, Deed.BLED);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(WreathDeeds::killed);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				fell(player);
			}
		});
		Downed.WENT_DOWN_LISTENERS.add((player, source) -> did(player, Deed.BLED));
		Downed.BROUGHT_ROUND_LISTENERS.add((player, body) -> did(player, Deed.RAISED));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> NIGHTS.remove(handler.player.getUUID()));
	}

	static void clear() {
		NIGHTS.clear();
	}

	// ---- what's counted -----------------------------------------------------------------------------------------------

	/** How much {@code wreath} has counted of {@code player}'s. */
	static int count(ServerPlayer player, SigilWreath wreath) {
		return player.getAttachedOrElse(COUNT, Map.of()).getOrDefault(wreath.id, 0);
	}

	/** {@code wreath} starts afresh with {@code player}: they took it, or wouldn't have it. */
	static void forget(ServerPlayer player, SigilWreath wreath) {
		Map<String, Integer> count = new HashMap<>(player.getAttachedOrElse(COUNT, Map.of()));
		count.remove(wreath.id);
		player.setAttached(COUNT, Map.copyOf(count));
	}

	static void did(ServerPlayer player, Deed deed) {
		did(player, deed, 1);
	}

	/** {@code player} did {@code deed}, {@code times} over. */
	static void did(ServerPlayer player, Deed deed, int times) {
		if (times <= 0 || player.isCreative() || player.isSpectator()) {
			return;
		}
		Map<String, Integer> today = new HashMap<>(player.getAttachedOrElse(TODAY, Map.of()));
		int day = (int) (player.level().getOverworldClockTime() / 24000L);
		if (today.getOrDefault("day", -1) != day) {
			today.clear();
			today.put("day", day);
		}
		int already = today.getOrDefault(deed.name(), 0), more = (int) Math.min((long) deed.worth * times, A_DAY - already);
		if (more <= 0) {
			return;
		}
		today.put(deed.name(), already + more);
		player.setAttached(TODAY, Map.copyOf(today));
		Map<String, Integer> count = new HashMap<>(player.getAttachedOrElse(COUNT, Map.of()));
		for (SigilWreath wreath : deed.wreaths) {
			count.merge(wreath.id, more, (a, b) -> Math.min(ENOUGH * 2, a + b));
		}
		player.setAttached(COUNT, Map.copyOf(count));
	}

	/** {@code player} has died where they are, or been left for dead there. */
	public static void fell(ServerPlayer player) {
		if (!player.isCreative() && deepDark(player)) {
			player.setAttached(DARK, true);
		}
	}

	private static boolean deepDark(ServerPlayer player) {
		return player.level().getBiome(player.blockPosition()).is(Biomes.DEEP_DARK);
	}

	private static void killed(LivingEntity body, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer player) || body == player) {
			return;
		}
		if (WreathWork.undead(body)) {
			did(player, Deed.UNDEAD);
		}
		if (body.is(EntityTypes.DROWNED)) {
			did(player, Deed.DROWNED);
		} else if (body.is(EntityTypes.PHANTOM)) {
			did(player, Deed.PHANTOM);
		} else if (body.is(EntityTypes.STRAY)) {
			did(player, Deed.STRAY);
		} else if (body.is(EntityTypes.BLAZE)) {
			did(player, Deed.BLAZE);
		} else if (body.is(EntityTypes.GHAST)) {
			did(player, Deed.GHAST);
		} else if (body.is(EntityTypes.WITHER_SKELETON)) {
			did(player, Deed.WITHER_SKELETON);
		} else if (body.is(EntityTypes.WITHER)) {
			did(player, Deed.WITHER);
		} else if (body instanceof Creeper creeper && creeper.isPowered()) {
			did(player, Deed.CHARGED);
		} else if (body instanceof AbstractVillager || body instanceof ServerPlayer) {
			did(player, Deed.PERSON);
		} else if (body instanceof Animal) {
			did(player, Deed.SLAUGHTER);
		}
		if (body.isOnFire()) {
			did(player, Deed.BURNT);
		}
		if (source.is(DamageTypeTags.IS_LIGHTNING)) {
			did(player, Deed.BOLT);
		}
	}

	/** (from the game's own trigger) {@code player} tamed {@code animal}. */
	public static void tamed(ServerPlayer player, Animal animal) {
		if (cold(player.level(), animal.blockPosition())) {
			did(player, Deed.TAMED);
		}
	}

	/** (from the game's own trigger) {@code player} bred {@code animal}. */
	public static void bred(ServerPlayer player, Animal animal) {
		if (animal instanceof Bee) {
			did(player, Deed.BEES);
		} else if (cold(player.level(), animal.blockPosition())) {
			did(player, Deed.BRED);
		}
	}

	/** (from the game's own trigger) {@code player} built or called up {@code body}. */
	public static void made(ServerPlayer player, Entity body) {
		if (body instanceof IronGolem) {
			did(player, Deed.GOLEM);
		} else if (body instanceof SnowGolem) {
			did(player, Deed.SNOWMAN);
		}
	}

	/** (from the game's own trigger) {@code player} cured one of the dead back into a villager. */
	public static void cured(ServerPlayer player) {
		did(player, Deed.CURED);
	}

	/** Somebody takes hold of {@code body}, which had fallen {@code fallen} blocks and was falling still. */
	public static void caught(ServerPlayer player, Entity body, double fallen) {
		if (body instanceof LivingEntity && !body.onGround() && fallen >= CAUGHT_FALL) {
			did(player, Deed.CAUGHT);
		}
	}

	// ---- looked at now and then ---------------------------------------------------------------------------------------

	static void tick(ServerPlayer player, int tick) {
		if (player.isCreative() || player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (tick % READ_EVERY == 0) {
			read(player);
		}
		if (tick % LOOK_EVERY == 0) {
			look(player);
		}
	}

	/** What the game has counted since it was last read. The first time only marks where the counts stand. */
	static void read(ServerPlayer player) {
		Map<String, Integer> was = player.getAttachedOrElse(READ, Map.of()), now = new HashMap<>(was);
		for (Counted counted : COUNTED) {
			String key = counted.deed.name();
			int stands = counted.count.applyAsInt(player.getStats());
			Integer from = was.get(key);
			// (counts wiped by hand start over)
			if (from == null || stands < from) {
				now.put(key, stands);
				continue;
			}
			int times = (stands - from) / counted.each;
			if (times > 0) {
				now.put(key, from + times * counted.each);
				did(player, counted.deed, times);
			}
		}
		if (!now.equals(was)) {
			player.setAttached(READ, Map.copyOf(now));
		}
	}

	private static void look(ServerPlayer player) {
		ServerLevel level = player.level();
		Night night = NIGHTS.computeIfAbsent(player.getUUID(), id -> new Night());
		BlockPos at = player.blockPosition();
		boolean sky = level.canSeeSky(at);
		if (level.isDarkOutside()) {
			night.frozen += player.getTicksFrozen() > 0 ? LOOK_EVERY : 0;
			night.watched += sky && !player.isSleeping() ? LOOK_EVERY : 0;
			night.warm += cold(level, at) && fire(level, at) && companion(player) ? LOOK_EVERY : 0;
		} else if (level.isBrightOutside()) {
			if (night.frozen >= COLD_NIGHT) {
				did(player, Deed.FROZEN);
			}
			if (night.warm >= WARM_NIGHT) {
				did(player, Deed.WARMED);
			}
			if (night.watched >= WATCH) {
				did(player, Deed.WATCHED);
			}
			night.frozen = night.warm = night.watched = 0;
		}
		// (once a day: it's the going up that counts)
		if (sky && at.getY() >= level.getSeaLevel() + HIGH_ABOVE_SEA && !player.getAttachedOrElse(TODAY, Map.of()).containsKey(Deed.HEIGHT.name())) {
			did(player, Deed.HEIGHT);
		}
		if (level.isThundering() && sky && (night.storm += LOOK_EVERY) >= STORMED) {
			night.storm = 0;
			did(player, Deed.STORM);
		}
		if (deepDark(player) && (night.deep += LOOK_EVERY) >= DEEP) {
			night.deep = 0;
			did(player, Deed.DEPTHS);
		}
		// (out of it, and no longer burning)
		if (player.isInLava()) {
			night.lava = !Downed.isDowned(player);
		} else if (night.lava && !player.isOnFire()) {
			night.lava = false;
			if (!Downed.isDowned(player)) {
				did(player, Deed.LAVA);
			}
		}
		carrying(player, night);
	}

	/** Water: somebody nearly out of breath, carried up out of it by {@code player}. */
	private static void carrying(ServerPlayer player, Night night) {
		LivingEntity body = carried(player);
		if (body == null) {
			night.carried = null;
			night.drowning = false;
			return;
		}
		if (!body.getUUID().equals(night.carried)) {
			night.carried = body.getUUID();
			night.drowning = false;
		}
		boolean under = body.isEyeInFluid(FluidTags.WATER);
		if (under && body.getAirSupply() <= body.getMaxAirSupply() * DROWNING) {
			night.drowning = true;
		} else if (!under && night.drowning) {
			night.drowning = false;
			did(player, Deed.DROWNING);
		}
	}

	private static @Nullable LivingEntity carried(ServerPlayer player) {
		if (!Carry.isCarrying(player)) {
			return null;
		}
		for (LivingEntity body : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(3.0))) {
			if (Carry.carrierOf(body) == player) {
				return body;
			}
		}
		return null;
	}

	private static boolean companion(ServerPlayer player) {
		return !player.level().getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(COMPANION),
			pet -> pet.isAlive() && pet.isOwnedBy(player)).isEmpty();
	}

	/** Whether a fire burns within a few blocks of {@code at}. */
	private static boolean fire(ServerLevel level, BlockPos at) {
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-4, -1, -4), at.offset(4, 1, 4))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state)) {
				return true;
			}
		}
		return false;
	}

	/** Whether snow would lie at {@code at}. */
	static boolean cold(ServerLevel level, BlockPos at) {
		return level.getBiome(at).value().coldEnoughToSnow(at, level.getSeaLevel());
	}

	// ---- the game's own counts ----------------------------------------------------------------------------------------

	private static int custom(StatsCounter stats, net.minecraft.resources.Identifier id) {
		return stats.getValue(Stats.CUSTOM.get(id));
	}

	private static int used(StatsCounter stats, net.minecraft.tags.TagKey<Item> what) {
		int sum = 0;
		for (var item : BuiltInRegistries.ITEM.getTagOrEmpty(what)) {
			sum += stats.getValue(Stats.ITEM_USED, item.value());
		}
		return sum;
	}

	private static int used(StatsCounter stats, List<Item> items) {
		int sum = 0;
		for (Item item : items) {
			sum += stats.getValue(Stats.ITEM_USED, item);
		}
		return sum;
	}

	private static int dug(StatsCounter stats) {
		int sum = 0;
		for (var block : BuiltInRegistries.BLOCK.getTagOrEmpty(BlockTags.BASE_STONE_OVERWORLD)) {
			sum += stats.getValue(Stats.BLOCK_MINED, (Block) block.value());
		}
		return sum;
	}
}
