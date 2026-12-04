package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The hunt for the wish orbs (Andy's Z Fighter beat sheet, W1 to W3 and W6), around {@link ZFighterWishes} and
 * {@link ZFighterSites}:
 * <ul>
 * <li><b>The radar</b> (W1): bought from the Hermit, it comes with his story of the last one who gathered all seven and
 * what they wished, and his question: what would you wish for? He remembers the answer, and after your wish he says so
 * ({@link #hermitGreet}).</li>
 * <li><b>Digging an orb</b> (W2): at night an orb still in its shrine glows up through the soil; when one comes into your
 * pack its stars turn (its texture) and it chimes. One shrine in three has a keeper who won't give it up for nothing: a
 * farmer who thinks it's the harvest's luck (a season's help: bring the harvest in, sow it again, feed the soil), a child
 * who found it first (a trade, or a game of tag), an old woman who wants a story of where you've been. Until they're
 * satisfied, the shrine's stone and chest won't be dug or opened while they're up and about.</li>
 * <li><b>Others want them</b> (W3): each time the orbs scatter, a band of hunters holds one to three of them at a camp in
 * the wild: the Ash Rival's lackeys, a dark master's pupil, or a Patrol officer gone bad. Their radar pings yours (the
 * radar points at them too). Take the orbs back by beating their leader (who carries them), lifting them from behind
 * him unseen (each lift raises the chance he feels it; the Rogue's path halves it), or buying them on the hails wheel.
 * They come for yours at night once you carry four or more, and take every orb you have if you go down near their
 * leader.</li>
 * <li><b>They wake</b> (W6): on the third day after a wish, everyone who has hunted them feels the nearest one wake
 * ({@link ZFighterScenes#sense}).</li>
 * </ul>
 * The hunt's state (the keepers, the band, the round of scattering) is kept on the overworld ({@link #STATE}).
 */
public final class ZFighterOrbHunt {
	// ---- tuning ----
	/** One shrine in this many has a keeper. */
	static final int KEEPER_ONE_IN = 3;
	/** A keeper guards the shrine within this many blocks of it, comes to ask a player this near, and asks a player again after this long (ticks). */
	static final double KEEPER_GUARD = 24.0, KEEPER_ASKS = 7.0;
	static final int ASK_GAP = 1200;
	/** The farmer's plot: this many blocks out from its middle (5 by 5), seeds back in this many squares, bone meal brought. */
	static final int PLOT = 2, SOW_NEEDED = 12, BONE_MEAL = 6;
	/** The child's game of tag: how long you have (ticks), how near counts as a touch, how far they run off each time. */
	static final int TAG_TICKS = 600;
	static final double TAG_REACH = 1.6, TAG_RUN = 7.0;
	/** A shrine's glow is seen from this near (blocks), at night. */
	static final double GLOW_NEAR = 40.0;
	/** The hunters' camp: this far from the world's middle; built when a player comes this near. */
	static final int CAMP_MIN = 400, CAMP_MAX = 1600, CAMP_NEAR = 64;
	/** Their radar pings yours this often (ticks) from this far. */
	static final int PING_EVERY = 600;
	static final double PING_FAR = 800.0;
	/** They come at night for one who carries this many orbs, looked at this often (ticks), from this far off. */
	static final int RAID_AT = 4, RAID_EVERY = 200;
	static final double RAID_FROM = 22.0;
	/** Gone down this near their leader in a raid, he takes your orbs. */
	static final double TAKE_NEAR = 12.0;
	/** An orb bought from them (silver), and the catch chance when lifting: the first lift, each one more, a Rogue's share. */
	static final int ORB_PRICE = 60;
	static final float CATCH_FIRST = 0.25F, CATCH_STEP = 0.2F, ROGUE_CATCH = 0.5F;
	/** The leader's health, and his men's (a champion's is 80). */
	static final double LEADER_HEALTH = 140.0, HAND_HEALTH = 70.0;
	/** Lines spoken this far apart (ticks). */
	static final int LINE_GAP = 60;
	/** The Hermit's stories of the last ones who gathered all seven. */
	static final int STORIES = 3;
	/** The orb's glow and the chime when one comes into your pack. */
	static final int GLOW_COLOR = 0xFFB040, STAR_COLOR = 0xFFF2C8;

	static final String KEEPER_TAG = "jaymospowers_shrine_keeper";
	static final String BAND_TAG = "jaymospowers_orb_hunter";
	static final String LEADER_TAG = "jaymospowers_orb_hunter_leader";
	static final String[] KEEPERS = {"farmer", "child", "elder"};
	static final String[] BANDS = {"lackeys", "pupil", "officer"};
	/** What the child would take for it. */
	static final Item[] WANTS = {Items.COOKIE, Items.FEATHER, Items.APPLE, Items.COD, Items.SWEET_BERRIES, Items.POPPY};
	/** The answers to the Hermit's question, and the places the old woman can be told of. */
	static final String[] ANSWERS = {"power", "riches", "back", "everyone", "self", "unsure"};
	static final String[] PLACES = {"home", "lookout", "chamber", "nether", "end", "otherworld"};

	// ---- per player notes (ZFighterMemory) ----
	static final String HERMIT_ANSWER = "hermitWish", HERMIT_STORY = "hermitStory", WISHED = "orbWished", RECALLED = "hermitRecalled",
		HUNTER = "orbHunter";

	/** The hunt's state on the overworld: the round, the wake felt, the keepers, the band. */
	public static final AttachmentType<CompoundTag> STATE = AttachmentRegistry.create(JaymosPowers.id("zfighter_orb_hunt"),
		builder -> builder.persistent(CompoundTag.CODEC));

	/** A shrine's keeper: which orb, what kind, who, where they live, the farmer's plot, the job they're on, whether satisfied, the child's want. */
	static final class Keeper {
		int orb;
		String kind = "farmer";
		UUID id = new UUID(0L, 0L);
		BlockPos home = BlockPos.ZERO;
		BlockPos plot = BlockPos.ZERO;
		int job;
		boolean done;
		String want = "";

		CompoundTag save() {
			CompoundTag t = new CompoundTag();
			t.putInt("orb", orb);
			t.putString("kind", kind);
			t.putString("id", id.toString());
			t.putLong("home", home.asLong());
			t.putLong("plot", plot.asLong());
			t.putInt("job", job);
			t.putBoolean("done", done);
			t.putString("want", want);
			return t;
		}

		static Keeper load(CompoundTag t) {
			Keeper k = new Keeper();
			k.orb = t.getIntOr("orb", 0);
			k.kind = t.getStringOr("kind", "farmer");
			k.id = uuid(t.getStringOr("id", ""));
			k.home = BlockPos.of(t.getLongOr("home", 0L));
			k.plot = BlockPos.of(t.getLongOr("plot", 0L));
			k.job = t.getIntOr("job", 0);
			k.done = t.getBooleanOr("done", false);
			k.want = t.getStringOr("want", "");
			return k;
		}
	}

	/** The band of hunters: its kind, the orbs it holds (bits), its camp, whether the camp is built, its leader and men, the last day it raided, the lifts taken from it. */
	static final class Band {
		String kind = "lackeys";
		int orbs;
		BlockPos camp = BlockPos.ZERO;
		boolean built;
		UUID leader = new UUID(0L, 0L);
		List<UUID> men = new ArrayList<>();
		long raided = -1L;
		int lifts;
		/** On a raid: who they came for (null when at camp). */
		@Nullable UUID raiding;

		CompoundTag save() {
			CompoundTag t = new CompoundTag();
			t.putString("kind", kind);
			t.putInt("orbs", orbs);
			t.putLong("camp", camp.asLong());
			t.putBoolean("built", built);
			t.putString("leader", leader.toString());
			ListTag list = new ListTag();
			for (UUID m : men) {
				list.add(net.minecraft.nbt.StringTag.valueOf(m.toString()));
			}
			t.put("men", list);
			t.putLong("raided", raided);
			t.putInt("lifts", lifts);
			if (raiding != null) {
				t.putString("raiding", raiding.toString());
			}
			return t;
		}

		static Band load(CompoundTag t) {
			Band b = new Band();
			b.kind = t.getStringOr("kind", "lackeys");
			b.orbs = t.getIntOr("orbs", 0);
			b.camp = BlockPos.of(t.getLongOr("camp", 0L));
			b.built = t.getBooleanOr("built", false);
			b.leader = uuid(t.getStringOr("leader", ""));
			for (Tag m : t.getListOrEmpty("men")) {
				m.asString().ifPresent(s -> b.men.add(uuid(s)));
			}
			b.raided = t.getLongOr("raided", -1L);
			b.lifts = t.getIntOr("lifts", 0);
			String raiding = t.getStringOr("raiding", "");
			b.raiding = raiding.isEmpty() ? null : uuid(raiding);
			return b;
		}
	}

	/** The state as last read (cleared when the server stops); saved back whenever it changes. */
	private static int round = -1, bandRound = -1;
	private static long woke;
	private static @Nullable List<Keeper> keepers;
	private static @Nullable Band band;
	/** When each keeper last asked each player (game time), not saved. */
	private static final Map<String, Long> ASKED = new HashMap<>();
	/** The orbs each player carried a second ago (bits), for the chime when one comes in. */
	private static final Map<UUID, Integer> CARRIED = new HashMap<>();
	/** Games of tag on: the child's id to the game. */
	private static final Map<UUID, TagGame> TAGS = new HashMap<>();
	/** The Hermit's story being told, so a second buy doesn't start another. */
	private static final java.util.Set<UUID> TELLING = new java.util.HashSet<>();

	/** A game of tag: who's it, and when it's over (game time). */
	private record TagGame(UUID player, long until) {
	}

	private ZFighterOrbHunt() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterOrbHunt::tick);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !(player instanceof ServerPlayer sp) || !guarded(sp, pos));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer sp && level.getBlockState(hit.getBlockPos()).is(Blocks.CHEST) && guarded(sp, hit.getBlockPos())) {
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			if (entity.entityTags().contains(KEEPER_TAG) && handIn(sp, entity)) {
				return InteractionResult.SUCCESS;
			}
			if (entity.entityTags().contains(LEADER_TAG) && lift(sp, entity)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity.entityTags().contains(BAND_TAG) && source.getEntity() instanceof ServerPlayer player) {
				turnOn(entity.level().getServer(), player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			round = -1;
			bandRound = -1;
			woke = 0L;
			keepers = null;
			band = null;
			ASKED.clear();
			CARRIED.clear();
			TAGS.clear();
			TELLING.clear();
		});
	}

	// ---------------------------------------------------------------- the state

	private static void load(MinecraftServer server) {
		if (keepers != null) {
			return;
		}
		CompoundTag t = server.overworld().getAttachedOrElse(STATE, new CompoundTag());
		round = t.getIntOr("round", 0);
		bandRound = t.getIntOr("band_round", -1);
		woke = t.getLongOr("woke", 0L);
		keepers = new ArrayList<>();
		for (Tag k : t.getListOrEmpty("keepers")) {
			if (k instanceof CompoundTag c) {
				keepers.add(Keeper.load(c));
			}
		}
		CompoundTag b = t.getCompoundOrEmpty("band");
		band = b.isEmpty() ? null : Band.load(b);
	}

	private static void save(MinecraftServer server) {
		if (keepers == null) {
			return;
		}
		CompoundTag t = new CompoundTag();
		t.putInt("round", round);
		t.putInt("band_round", bandRound);
		t.putLong("woke", woke);
		ListTag list = new ListTag();
		for (Keeper k : keepers) {
			list.add(k.save());
		}
		t.put("keepers", list);
		if (band != null) {
			t.put("band", band.save());
		}
		server.overworld().setAttached(STATE, t);
	}

	/** (From {@link ZFighterWishes}' scattering) The orbs have gone to new shrines: the old keepers and band are done with. */
	static void scattered(MinecraftServer server) {
		load(server);
		round++;
		keepers.clear();
		if (band != null) {
			ServerLevel level = server.overworld();
			for (Entity e : bandMen(level, band)) {
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, e.getX(), e.getY() + 1.0, e.getZ(), 10, 0.3, 0.6, 0.3, 0.05);
				e.discard();
			}
		}
		band = null;
		save(server);
	}

	/** Whether the hunters hold orb {@code orb} (so its shrine is empty). */
	static boolean bandHolds(MinecraftServer server, int orb) {
		load(server);
		return band != null && (band.orbs & 1 << orb) != 0;
	}

	/** Where the hunters' orbs are (their leader, or their camp), for the radar; null when they hold none. */
	static @Nullable Vec3 huntersAt(ServerLevel overworld) {
		load(overworld.getServer());
		if (band == null || band.orbs == 0) {
			return null;
		}
		Entity leader = overworld.getEntity(band.leader);
		return leader != null && leader.isAlive() ? leader.position() : Vec3.atBottomCenterOf(band.camp);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (!TAGS.isEmpty() && now % 5 == 0) {
			tags(level, now);
		}
		if (now % 20 != 0) {
			return;
		}
		load(server);
		ZFighterSites.Data data = ZFighterSites.data(server);
		if (bandRound != round && now >= data.restUntil()) {
			makeBand(server, data);
		}
		boolean dark = level.isDarkOutside();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			carried(player);
			if (dark) {
				glow(level, data, player);
			}
			keepersNear(level, player, now);
		}
		farms(level);
		if (band != null) {
			bandTick(level, now, dark);
		}
		if (data.restUntil() > 0L && now >= data.restUntil() && woke < data.restUntil()) {
			woke = data.restUntil();
			save(server);
			wake(level, data);
		}
	}

	// ---------------------------------------------------------------- W1: the Hermit's story

	/** (From {@link ZFighterSites}' Hermit) {@code player} bought a radar: his story and his question the first time, else false. */
	static boolean radarBought(ServerPlayer player, LivingEntity hermit) {
		ZFighterMemory.note(player, HUNTER, "1");
		if (!ZFighterMemory.note(player, HERMIT_ANSWER).isEmpty() || !TELLING.add(player.getUUID())) {
			return false;
		}
		int story = player.getRandom().nextInt(STORIES);
		ZFighterMemory.note(player, HERMIT_STORY, Integer.toString(story));
		for (int i = 0; i < 4; i++) {
			Component line = Component.translatable("orbhunt.jaymospowers.hermit.story." + story + "." + i);
			ZFighterSagaBeats.later(1 + i * LINE_GAP, () -> {
				if (hermit.isAlive() && !player.isRemoved()) {
					face(hermit, player.position());
					ZFighterTales.tell(player, hermit, line);
				}
			});
		}
		ZFighterSagaBeats.later(4 * LINE_GAP, () -> {
			TELLING.remove(player.getUUID());
			if (hermit.isAlive() && !player.isRemoved()) {
				askWish(player, hermit);
			}
		});
		return true;
	}

	/** "And you? What would you wish for?" */
	private static void askWish(ServerPlayer player, LivingEntity hermit) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String answer : ANSWERS) {
			options.add(ZFighterNpcs.Option.of("orbhunt.jaymospowers.hermit.answer." + answer, true, () -> {
				ZFighterMemory.note(player, HERMIT_ANSWER, answer);
				ZFighterTales.tell(player, hermit, Component.translatable("orbhunt.jaymospowers.hermit.noted." + answer));
			}));
		}
		ZFighterNpcs.ask(player, hermit, Component.translatable("orbhunt.jaymospowers.hermit.ask"), options);
	}

	/** Which of the Hermit's answers a wish was ({@link #ANSWERS}). */
	static String answerOf(String wish) {
		return switch (wish) {
			case "power", "awaken", "armor_set", "fighter_weapon", "pod" -> "power";
			case "riches", "materials" -> "riches";
			case "revive", "revive_friends", "call_back" -> "back";
			case "blessing" -> "everyone";
			default -> "self";
		};
	}

	/**
	 * (From {@link ZFighterSites#hermitTalk}) After a wish, once: the Hermit remembers what you told him you'd wish for, and
	 * says what you did wish. Null otherwise (his usual greeting).
	 */
	static @Nullable Component hermitGreet(ServerPlayer player) {
		String wished = ZFighterMemory.note(player, WISHED);
		String answer = ZFighterMemory.note(player, HERMIT_ANSWER);
		if (wished.isEmpty() || answer.isEmpty() || wished.equals(ZFighterMemory.note(player, RECALLED))) {
			return null;
		}
		ZFighterMemory.note(player, RECALLED, wished);
		String key = wished.contains("@") ? wished.substring(0, wished.indexOf('@')) : wished;
		Component wish = Component.translatable("wish.jaymospowers.zfighter." + key);
		Component said = Component.translatable("orbhunt.jaymospowers.hermit.said." + answer);
		String how = "unsure".equals(answer) ? "unsure" : answer.equals(answerOf(key)) ? "match" : "differ";
		return Component.translatable("orbhunt.jaymospowers.hermit.recall." + how, said, wish);
	}

	// ---------------------------------------------------------------- W2: the glow, the lift

	/** At night, each shrine near {@code player} that still holds its orb glows up through the soil. */
	private static void glow(ServerLevel level, ZFighterSites.Data data, ServerPlayer player) {
		for (int i = 0; i < ZFighterSites.ORBS; i++) {
			BlockPos spot = data.shrines().get(i);
			double dx = player.getX() - spot.getX() - 0.5, dz = player.getZ() - spot.getZ() - 0.5;
			if (!data.isBuilt(i) || dx * dx + dz * dz > GLOW_NEAR * GLOW_NEAR || !ZFighterSites.holdsOrb(level, data, i)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot);
			double y = top.getY() - 0.9;
			// a warm light seeping up round the middle stone, and motes rising off it
			player.level().sendParticles(player, MagicFx.wisp(GLOW_COLOR, 1.6F), true, false, spot.getX() + 0.5, y, spot.getZ() + 0.5, 6, 0.6, 0.1, 0.6, 0.0);
			player.level().sendParticles(player, MagicFx.mote(GLOW_COLOR, 0.6F), true, false, spot.getX() + 0.5, y + 0.6, spot.getZ() + 0.5, 3, 0.8, 0.4, 0.8, 0.02);
		}
	}

	/** An orb come into {@code player}'s pack: it chimes, and its stars catch the light a moment. */
	private static void carried(ServerPlayer player) {
		int bits = 0;
		for (int s = 0; s < player.getInventory().getContainerSize(); s++) {
			ItemStack stack = player.getInventory().getItem(s);
			for (int i = 0; i < ZFighterSites.ORBS; i++) {
				if (stack.is(ZFighterWishes.ORB[i])) {
					bits |= 1 << i;
				}
			}
		}
		Integer before = CARRIED.put(player.getUUID(), bits);
		if (before != null && (bits & ~before) != 0) {
			ZFighterMemory.note(player, HUNTER, "1");
			Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.35, 0.0);
			player.level().sendParticles(MagicFx.mote(STAR_COLOR, 0.4F), hand.x, hand.y, hand.z, 10, 0.15, 0.15, 0.15, 0.01);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.7F);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.4F, 1.6F);
		}
	}

	/** How many of the seven {@code player} carries. */
	static int orbsCarried(Player player) {
		int bits = 0;
		for (int s = 0; s < player.getInventory().getContainerSize(); s++) {
			ItemStack stack = player.getInventory().getItem(s);
			for (int i = 0; i < ZFighterSites.ORBS; i++) {
				if (stack.is(ZFighterWishes.ORB[i])) {
					bits |= 1 << i;
				}
			}
		}
		return Integer.bitCount(bits);
	}

	// ---------------------------------------------------------------- W2: the keepers

	/**
	 * (From {@link ZFighterSites}' shrine building) Shrine {@code orb} was just built at {@code spot} (its floor at
	 * {@code floorY}): one in {@link #KEEPER_ONE_IN} gets a keeper.
	 */
	static void shrineBuilt(ServerLevel level, BlockPos spot, int floorY, int orb) {
		MinecraftServer server = level.getServer();
		load(server);
		RandomSource random = level.getRandom();
		if (bandHolds(server, orb) || random.nextInt(KEEPER_ONE_IN) != 0) {
			return;
		}
		Keeper k = new Keeper();
		k.orb = orb;
		k.kind = KEEPERS[random.nextInt(KEEPERS.length)];
		k.home = new BlockPos(spot.getX() + 5, floorY, spot.getZ());
		if ("farmer".equals(k.kind)) {
			k.plot = new BlockPos(spot.getX() + 9, floorY, spot.getZ());
			plot(level, k.plot);
		}
		LivingEntity made = keeper(level, k);
		if (made == null) {
			return;
		}
		k.id = made.getUUID();
		keepers.add(k);
		save(server);
	}

	/** The farmer's field: five by five, water in the middle, the wheat ripe. */
	private static void plot(ServerLevel level, BlockPos middle) {
		for (int dx = -PLOT; dx <= PLOT; dx++) {
			for (int dz = -PLOT; dz <= PLOT; dz++) {
				BlockPos ground = middle.offset(dx, -1, dz);
				level.setBlock(ground.below(), Blocks.DIRT.defaultBlockState(), 2);
				boolean water = dx == 0 && dz == 0;
				level.setBlock(ground, water ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState()
					.setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7), 2);
				level.setBlock(ground.above(), water ? Blocks.AIR.defaultBlockState() : Blocks.WHEAT.defaultBlockState()
					.setValue(CropBlock.AGE, CropBlock.MAX_AGE), 2);
				for (int up = 2; up <= 3; up++) {
					level.setBlock(ground.above(up), Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}

	private static @Nullable LivingEntity keeper(ServerLevel level, Keeper k) {
		RandomSource random = level.getRandom();
		boolean female = "elder".equals(k.kind) || random.nextBoolean();
		Vec3 at = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, k.home));
		float yaw = 90.0F;
		LivingEntity made = KingdomsCompat.call("OrbHunt", "keeper", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class,
			boolean.class, boolean.class, BlockPos.class, String.class}, null, level, at, yaw, female, "child".equals(k.kind), "elder".equals(k.kind),
			k.home, KEEPER_TAG) instanceof LivingEntity e ? e : null;
		if (made == null) {
			Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (villager == null) {
				return null;
			}
			villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
			if ("child".equals(k.kind)) {
				villager.setAge(-Integer.MAX_VALUE / 2);
			}
			villager.setCustomName(Component.translatable("entity.jaymospowers.shrine_keeper." + k.kind));
			villager.setPersistenceRequired();
			villager.addTag(KEEPER_TAG);
			if (!level.addFreshEntity(villager)) {
				return null;
			}
			made = villager;
		}
		// (a word to them on the hails wheel comes here: ZFighterWords)
		made.addTag(ZFighterWords.TAG);
		return made;
	}

	private static @Nullable Keeper keeperOf(Entity e) {
		if (keepers == null) {
			return null;
		}
		for (Keeper k : keepers) {
			if (k.id.equals(e.getUUID())) {
				return k;
			}
		}
		return null;
	}

	/** A keeper still up and about, unsatisfied, by shrine {@code orb}. */
	private static @Nullable LivingEntity standing(ServerLevel level, Keeper k) {
		Entity e = level.getEntity(k.id);
		return e instanceof LivingEntity living && living.isAlive() && !Downed.isDowned(living) ? living : null;
	}

	/** Whether digging or opening at {@code pos} is a shrine's that its keeper won't give up yet (and they say so). */
	private static boolean guarded(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld() || player.isCreative()) {
			return false;
		}
		load(level.getServer());
		if (keepers.isEmpty()) {
			return false;
		}
		ZFighterSites.Data data = ZFighterSites.data(level.getServer());
		for (Keeper k : keepers) {
			if (k.done) {
				continue;
			}
			BlockPos spot = data.shrines().get(k.orb);
			if (pos.getX() != spot.getX() || pos.getZ() != spot.getZ()) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (!state.is(Blocks.CHISELED_STONE_BRICKS) && !state.is(Blocks.CHEST)) {
				continue;
			}
			LivingEntity keeper = standing(level, k);
			if (keeper == null || keeper.distanceToSqr(Vec3.atCenterOf(spot)) > KEEPER_GUARD * KEEPER_GUARD) {
				continue;
			}
			face(keeper, player.position());
			ZFighterTales.tell(player, keeper, Component.translatable("orbhunt.jaymospowers." + k.kind + ".stop"));
			ZFighterScenes.glance(player, keeper);
			String key = k.id + "/" + player.getUUID();
			Long last = ASKED.get(key);
			if (last == null || level.getGameTime() - last > LINE_GAP * 2) {
				ASKED.put(key, level.getGameTime());
				ZFighterSagaBeats.later(LINE_GAP, () -> ask(player, keeper, k));
			}
			return true;
		}
		return false;
	}

	/** Keepers come to a player who walks up: they turn, and ask for what they want. */
	private static void keepersNear(ServerLevel level, ServerPlayer player, long now) {
		if (keepers.isEmpty()) {
			return;
		}
		for (Keeper k : keepers) {
			if (k.done) {
				continue;
			}
			LivingEntity keeper = standing(level, k);
			if (keeper == null || keeper.distanceToSqr(player) > KEEPER_ASKS * KEEPER_ASKS || TAGS.containsKey(k.id)) {
				continue;
			}
			String key = k.id + "/" + player.getUUID();
			Long last = ASKED.get(key);
			if (last != null && now - last < ASK_GAP) {
				continue;
			}
			ASKED.put(key, now);
			face(keeper, player.position());
			ask(player, keeper, k);
		}
	}

	/** What the keeper wants, put to {@code player} on the hails bubble, as far as it's got. */
	private static void ask(ServerPlayer player, LivingEntity keeper, Keeper k) {
		if (k.done || player.isRemoved() || !keeper.isAlive()) {
			return;
		}
		String base = "orbhunt.jaymospowers." + k.kind;
		switch (k.kind) {
			case "farmer" -> {
				if (k.job > 0) {
					ZFighterTales.tell(player, keeper, Component.translatable(base + ".job." + k.job, BONE_MEAL));
					return;
				}
				ZFighterNpcs.ask(player, keeper, Component.translatable(base + ".ask"), List.of(
					ZFighterNpcs.Option.of(base + ".help", true, () -> {
						k.job = 1;
						save(player.level().getServer());
						ZFighterTales.tell(player, keeper, Component.translatable(base + ".job.1", BONE_MEAL));
					}),
					ZFighterNpcs.Option.of("orbhunt.jaymospowers.later", true, () -> ZFighterTales.tell(player, keeper, Component.translatable(base + ".later")))));
			}
			case "child" -> {
				if (!k.want.isEmpty()) {
					ZFighterTales.tell(player, keeper, Component.translatable(base + ".wants", want(k).getDefaultInstance().getHoverName()));
					return;
				}
				ZFighterNpcs.ask(player, keeper, Component.translatable(base + ".ask"), List.of(
					ZFighterNpcs.Option.of(base + ".trade", true, () -> {
						k.want = BuiltInRegistries.ITEM.getKey(WANTS[player.getRandom().nextInt(WANTS.length)]).toString();
						save(player.level().getServer());
						ZFighterTales.tell(player, keeper, Component.translatable(base + ".wants", want(k).getDefaultInstance().getHoverName()));
					}),
					ZFighterNpcs.Option.of(base + ".play", true, () -> {
						TAGS.put(k.id, new TagGame(player.getUUID(), player.level().getGameTime() + TAG_TICKS));
						ZFighterTales.tell(player, keeper, Component.translatable(base + ".tag"));
						player.level().playSound(null, keeper.getX(), keeper.getY(), keeper.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.6F);
					}),
					ZFighterNpcs.Option.of("orbhunt.jaymospowers.later", true, () -> ZFighterTales.tell(player, keeper, Component.translatable(base + ".later")))));
			}
			default -> {
				List<ZFighterNpcs.Option> options = new ArrayList<>();
				for (String place : PLACES) {
					if (been(player, place)) {
						options.add(ZFighterNpcs.Option.of(base + ".place." + place, true, () -> {
							satisfied(player, keeper, k, Component.translatable(base + ".heard." + place));
						}));
					}
				}
				options.add(ZFighterNpcs.Option.of(base + ".lie", true, () -> {
					ZFighterBlessing.deed(player, "lie");
					ZFighterTales.tell(player, keeper, Component.translatable(base + ".lied"));
				}));
				options.add(ZFighterNpcs.Option.of("orbhunt.jaymospowers.later", true, () -> ZFighterTales.tell(player, keeper, Component.translatable(base + ".later"))));
				ZFighterNpcs.ask(player, keeper, Component.translatable(base + ".ask"), options);
			}
		}
	}

	/** Whether {@code player} has been to {@code place} ({@link #PLACES}), to tell the old woman of it truly. */
	private static boolean been(ServerPlayer player, String place) {
		return switch (place) {
			case "home" -> true;
			case "lookout" -> player.getAttached(ZFighterSites.BLESSED) != null;
			case "chamber" -> ZFighterMemory.count(player, ZFighterChamberWorn.VISITS) > 0;
			case "nether" -> advanced(player, "nether/root");
			case "end" -> advanced(player, "end/root");
			case "otherworld" -> player.getAttached(ZFighterAfterlife.HOME) != null;
			default -> false;
		};
	}

	private static boolean advanced(ServerPlayer player, String id) {
		var holder = player.level().getServer().getAdvancements().get(Identifier.withDefaultNamespace(id));
		return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
	}

	private static Item want(Keeper k) {
		Identifier id = Identifier.tryParse(k.want);
		return id == null ? Items.COOKIE : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.COOKIE);
	}

	/** A right click on a keeper with what they want in hand: the child's trade, the farmer's bone meal. */
	private static boolean handIn(ServerPlayer player, Entity entity) {
		load(player.level().getServer());
		Keeper k = keeperOf(entity);
		if (k == null || k.done || !(entity instanceof LivingEntity keeper)) {
			return false;
		}
		ItemStack hand = player.getMainHandItem();
		if ("child".equals(k.kind) && !k.want.isEmpty() && hand.is(want(k))) {
			hand.shrink(1);
			satisfied(player, keeper, k, Component.translatable("orbhunt.jaymospowers.child.traded"));
			return true;
		}
		if ("farmer".equals(k.kind) && k.job == 3 && hand.is(Items.BONE_MEAL) && hand.getCount() >= BONE_MEAL) {
			hand.shrink(BONE_MEAL);
			satisfied(player, keeper, k, Component.translatable("orbhunt.jaymospowers.farmer.done"));
			return true;
		}
		return false;
	}

	/** They're satisfied: they say so, and the shrine is yours to dig. */
	private static void satisfied(ServerPlayer player, LivingEntity keeper, Keeper k, Component line) {
		k.done = true;
		TAGS.remove(k.id);
		save(player.level().getServer());
		face(keeper, player.position());
		ZFighterTales.tell(player, keeper, line);
		player.level().playSound(null, keeper.getX(), keeper.getY(), keeper.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, "child".equals(k.kind) ? 1.5F : 0.9F);
	}

	/** The farmer's season, followed in the field: the harvest in, then sown again; then the bone meal is brought. */
	private static void farms(ServerLevel level) {
		if (keepers.isEmpty()) {
			return;
		}
		for (Keeper k : keepers) {
			if (k.done || !"farmer".equals(k.kind) || (k.job != 1 && k.job != 2) || !com.jaymospowers.core.Loaded.made(level, k.plot)) {
				continue;
			}
			int ripe = 0, sown = 0;
			for (int dx = -PLOT; dx <= PLOT; dx++) {
				for (int dz = -PLOT; dz <= PLOT; dz++) {
					BlockState crop = level.getBlockState(k.plot.offset(dx, 0, dz));
					if (crop.getBlock() instanceof CropBlock block) {
						sown++;
						if (block.isMaxAge(crop)) {
							ripe++;
						}
					}
				}
			}
			int next = k.job == 1 && ripe == 0 ? 2 : k.job == 2 && sown >= SOW_NEEDED ? 3 : k.job;
			if (next != k.job) {
				k.job = next;
				save(level.getServer());
				LivingEntity keeper = standing(level, k);
				if (keeper != null) {
					for (ServerPlayer near : level.players()) {
						if (near.distanceToSqr(keeper) < 24.0 * 24.0) {
							ZFighterTales.tell(near, keeper, Component.translatable("orbhunt.jaymospowers.farmer.job." + next, BONE_MEAL));
							break;
						}
					}
				}
			}
		}
	}

	/** The child's games of tag: they run from whoever's it, and a touch wins it; too slow, and they laugh. */
	private static void tags(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, TagGame>> it = TAGS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, TagGame> e = it.next();
			Entity child = level.getEntity(e.getKey());
			Keeper k = child == null ? null : keeperOf(child);
			ServerPlayer it_ = level.getServer().getPlayerList().getPlayer(e.getValue().player());
			if (k == null || !(child instanceof LivingEntity kid) || !kid.isAlive() || it_ == null || it_.level() != level) {
				it.remove();
				continue;
			}
			if (it_.distanceToSqr(kid) <= TAG_REACH * TAG_REACH) {
				it.remove();
				satisfied(it_, kid, k, Component.translatable("orbhunt.jaymospowers.child.caught"));
				continue;
			}
			if (now >= e.getValue().until()) {
				it.remove();
				ZFighterTales.tell(it_, kid, Component.translatable("orbhunt.jaymospowers.child.slow"));
				level.playSound(null, kid.getX(), kid.getY(), kid.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.7F);
				ASKED.put(k.id + "/" + it_.getUUID(), now);
				continue;
			}
			if (now % 20 == 0 && kid instanceof Mob mob) {
				// off they go, away from whoever's it, never far from the shrine
				Vec3 away = kid.position().subtract(it_.position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
				double turn = (level.getRandom().nextDouble() - 0.5) * 1.4;
				Vec3 dir = new Vec3(away.x * Math.cos(turn) - away.z * Math.sin(turn), 0.0, away.x * Math.sin(turn) + away.z * Math.cos(turn));
				Vec3 to = kid.position().add(dir.scale(TAG_RUN));
				Vec3 home = Vec3.atBottomCenterOf(k.home);
				if (to.distanceToSqr(home) > 14.0 * 14.0) {
					to = home.add(dir.scale(-4.0));
				}
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to));
				mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(ground, 0.75F, 0));
				mob.getNavigation().moveTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, 0.75);
			}
		}
	}

	// ---------------------------------------------------------------- W3: the band

	/** This round's band of hunters: one to three orbs whose shrines aren't built yet, at a camp in the wild. */
	private static void makeBand(MinecraftServer server, ZFighterSites.Data data) {
		bandRound = round;
		RandomSource random = server.overworld().getRandom();
		List<Integer> free = new ArrayList<>();
		for (int i = 0; i < ZFighterSites.ORBS; i++) {
			if (!data.isBuilt(i)) {
				free.add(i);
			}
		}
		if (free.isEmpty()) {
			save(server);
			return;
		}
		java.util.Collections.shuffle(free, new java.util.Random(random.nextLong()));
		Band b = new Band();
		b.kind = BANDS[random.nextInt(BANDS.length)];
		int count = Math.min(free.size(), 1 + random.nextInt(3));
		for (int i = 0; i < count; i++) {
			b.orbs |= 1 << free.get(i);
		}
		float angle = random.nextFloat() * Mth.TWO_PI;
		double distance = CAMP_MIN + random.nextDouble() * (CAMP_MAX - CAMP_MIN);
		b.camp = new BlockPos(Mth.floor(Math.cos(angle) * distance), 0, Mth.floor(Math.sin(angle) * distance));
		band = b;
		save(server);
	}

	private static List<LivingEntity> bandMen(ServerLevel level, Band b) {
		List<LivingEntity> men = new ArrayList<>();
		if (level.getEntity(b.leader) instanceof LivingEntity leader && leader.isAlive()) {
			men.add(leader);
		}
		for (UUID id : b.men) {
			if (level.getEntity(id) instanceof LivingEntity man && man.isAlive()) {
				men.add(man);
			}
		}
		return men;
	}

	private static void bandTick(ServerLevel level, long now, boolean dark) {
		Band b = band;
		MinecraftServer server = level.getServer();
		// the camp is pitched when someone comes near
		if (!b.built && b.raiding == null) {
			for (ServerPlayer player : level.players()) {
				double dx = player.getX() - b.camp.getX(), dz = player.getZ() - b.camp.getZ();
				if (!player.isSpectator() && dx * dx + dz * dz < CAMP_NEAR * CAMP_NEAR) {
					camp(level, b);
					save(server);
					break;
				}
			}
		}
		// the leader down (or dead) drops what they hold
		Entity leader = level.getEntity(b.leader);
		if (leader instanceof LivingEntity l && (!l.isAlive() || Downed.isDowned(l)) && b.orbs != 0) {
			beaten(level, b, l);
			return;
		}
		if (b.orbs == 0) {
			return;
		}
		if (now % PING_EVERY == 0) {
			pings(level, b);
		}
		if (b.raiding != null) {
			raidTick(level, b, dark);
		} else if (dark && now % RAID_EVERY == 0) {
			long today = now / ZFighterSites.DAY;
			if (b.raided != today) {
				for (ServerPlayer player : level.players()) {
					if (!player.isSpectator() && !player.isCreative() && orbsCarried(player) >= RAID_AT) {
						raid(level, b, player, today);
						break;
					}
				}
			}
		}
	}

	/** Their camp: a fire, logs round it, bedrolls; the leader and two men. */
	private static void camp(ServerLevel level, Band b) {
		level.getChunk(b.camp.getX() >> 4, b.camp.getZ() >> 4);
		BlockPos fire = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.camp);
		b.camp = fire;
		if (level.getFluidState(fire.below()).isEmpty()) {
			level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true), 3);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos seat = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fire.relative(d, 3));
				level.setBlock(seat, Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, d.getClockWise().getAxis()), 3);
				BlockPos roll = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fire.relative(d, 5).relative(d.getClockWise(), 2));
				level.setBlock(roll, Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.BROWN).defaultBlockState(), 3);
			}
		}
		spawnBand(level, b, Vec3.atBottomCenterOf(fire));
		b.built = true;
	}

	/** The leader and two men round {@code at}, each a fighter of the band's kind. */
	private static void spawnBand(ServerLevel level, Band b, Vec3 at) {
		b.men.clear();
		for (int i = 0; i < 3; i++) {
			double angle = Math.PI * 2.0 * i / 3.0 + 0.4;
			Vec3 spot = at.add(Math.cos(angle) * 2.0, 0.0, Math.sin(angle) * 2.0);
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(spot));
			ZFighterRogue man = man(level, Vec3.atBottomCenterOf(ground), b, i == 0);
			if (man == null) {
				continue;
			}
			if (i == 0) {
				b.leader = man.getUUID();
			} else {
				b.men.add(man.getUUID());
			}
		}
	}

	private static @Nullable ZFighterRogue man(ServerLevel level, Vec3 at, Band b, boolean leader) {
		if (ZFighterRaids.ROGUE == null) {
			return null;
		}
		ZFighterRogue man = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (man == null) {
			return null;
		}
		man.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		man.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.orb_hunter." + b.kind + (leader ? ".leader" : ".hand")));
		double health = leader ? LEADER_HEALTH : HAND_HEALTH;
		var max = man.getAttribute(Attributes.MAX_HEALTH);
		if (max != null) {
			max.setBaseValue(health);
		}
		man.setHealth((float)health);
		man.setPersistenceRequired();
		man.addTag(BAND_TAG);
		if (leader) {
			man.addTag(LEADER_TAG);
			man.addTag(ZFighterWords.TAG);
		}
		level.addFreshEntity(man);
		return man;
	}

	/** Their radar answers yours: a low ping, and which way. */
	private static void pings(ServerLevel level, Band b) {
		Vec3 at = huntersAt(level);
		if (at == null) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!carriesRadar(player) || player.position().distanceToSqr(at) > PING_FAR * PING_FAR) {
				continue;
			}
			double dx = at.x - player.getX(), dz = at.z - player.getZ();
			int distance = (int)Math.sqrt(dx * dx + dz * dz);
			float yaw = (float)(Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
			int arrow = Math.floorMod(Math.round(Mth.wrapDegrees(yaw - player.getYRot()) / 45.0F), 8);
			player.sendOverlayMessage(Component.translatable("orbhunt.jaymospowers.ping", ARROWS[arrow], distance).withStyle(ChatFormatting.RED));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.6F, 0.6F);
			ZFighterSagaBeats.later(6, () -> player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_BIT.value(),
				SoundSource.PLAYERS, 0.5F, 0.5F));
		}
	}

	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

	private static boolean carriesRadar(Player player) {
		for (int s = 0; s < player.getInventory().getContainerSize(); s++) {
			if (player.getInventory().getItem(s).is(ZFighterWishes.RADAR)) {
				return true;
			}
		}
		return false;
	}

	/** Night, and {@code player} carries four or more: the band comes out of the dark for them. */
	private static void raid(ServerLevel level, Band b, ServerPlayer player, long today) {
		b.raided = today;
		b.raiding = player.getUUID();
		Vec3 back = player.getLookAngle().multiply(-1.0, 0.0, -1.0);
		back = back.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : back.normalize();
		Vec3 from = player.position().add(back.scale(RAID_FROM));
		List<LivingEntity> men = bandMen(level, b);
		if (men.isEmpty()) {
			spawnBand(level, b, from);
			men = bandMen(level, b);
		} else {
			for (int i = 0; i < men.size(); i++) {
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(from.add(i * 2.0 - 2.0, 0.0, 0.0)));
				men.get(i).teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			}
		}
		b.built = false;
		save(level.getServer());
		for (LivingEntity man : men) {
			if (man instanceof Mob mob) {
				mob.setTarget(player);
			}
			if (man.entityTags().contains(LEADER_TAG)) {
				ZFighterScenes.arrive(player, man, man.getDisplayName(), ZFighterScenes.Entrance.HAZE);
				LivingEntity said = man;
				ZFighterSagaBeats.later(40, () -> {
					if (said.isAlive() && !player.isRemoved()) {
						ZFighterTales.tell(player, said, Component.translatable("orbhunt.jaymospowers.band." + b.kind + ".raid"));
					}
				});
			}
		}
	}

	/** A raid on: a player who went down near the leader loses their orbs to him; dawn, or a long way off, ends it. */
	private static void raidTick(ServerLevel level, Band b, boolean dark) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(b.raiding);
		Entity leader = level.getEntity(b.leader);
		boolean over = player == null || player.level() != level || !dark || !(leader instanceof LivingEntity l) || !l.isAlive()
			|| leader.distanceToSqr(player) > 96.0 * 96.0;
		if (!over && Downed.isDowned(player) && leader.distanceToSqr(player) < TAKE_NEAR * TAKE_NEAR) {
			int took = 0;
			for (int s = 0; s < player.getInventory().getContainerSize(); s++) {
				ItemStack stack = player.getInventory().getItem(s);
				for (int i = 0; i < ZFighterSites.ORBS; i++) {
					if (stack.is(ZFighterWishes.ORB[i])) {
						b.orbs |= 1 << i;
						stack.shrink(1);
						took++;
					}
				}
			}
			if (took > 0) {
				ZFighterTales.tell(player, leader, Component.translatable("orbhunt.jaymospowers.band." + b.kind + ".took"));
			}
			over = true;
		}
		if (over) {
			for (LivingEntity man : bandMen(level, b)) {
				if (Downed.isDowned(man)) {
					continue;
				}
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, man.getX(), man.getY() + 1.0, man.getZ(), 10, 0.3, 0.6, 0.3, 0.05);
				man.discard();
			}
			b.raiding = null;
			b.built = false;
			save(level.getServer());
		}
	}

	/** The leader is down: the orbs he carried fall where he lies, and his men break and go. */
	private static void beaten(ServerLevel level, Band b, LivingEntity leader) {
		for (int i = 0; i < ZFighterSites.ORBS; i++) {
			if ((b.orbs & 1 << i) != 0) {
				ItemEntity orb = new ItemEntity(level, leader.getX(), leader.getY() + 0.5, leader.getZ(), new ItemStack(ZFighterWishes.ORB[i]));
				orb.setDefaultPickUpDelay();
				level.addFreshEntity(orb);
			}
		}
		for (ServerPlayer near : level.players()) {
			if (near.distanceToSqr(leader) < 32.0 * 32.0) {
				ZFighterTales.tell(near, leader, Component.translatable("orbhunt.jaymospowers.band." + b.kind + ".beaten"));
				break;
			}
		}
		for (UUID id : b.men) {
			if (level.getEntity(id) instanceof LivingEntity man && man.isAlive() && !Downed.isDowned(man)) {
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, man.getX(), man.getY() + 1.0, man.getZ(), 10, 0.3, 0.6, 0.3, 0.05);
				man.discard();
			}
		}
		b.orbs = 0;
		b.raiding = null;
		band = null;
		save(level.getServer());
	}

	/** Hurt one of them and they all turn on you. */
	private static void turnOn(MinecraftServer server, ServerPlayer player) {
		load(server);
		if (band == null) {
			return;
		}
		for (LivingEntity man : bandMen(server.overworld(), band)) {
			if (man instanceof Mob mob && mob.getTarget() == null) {
				mob.setTarget(player);
			}
		}
	}

	/** Sneaking up behind the leader, bare-handed, while he isn't fighting: lift an orb, unless he feels it. */
	private static boolean lift(ServerPlayer player, Entity entity) {
		load(player.level().getServer());
		Band b = band;
		if (b == null || b.orbs == 0 || !entity.getUUID().equals(b.leader) || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()
			|| !(entity instanceof Mob leader) || leader.getTarget() != null || Downed.isDowned(leader)) {
			return false;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, leader.getYHeadRot());
		Vec3 toYou = player.position().subtract(leader.position()).multiply(1.0, 0.0, 1.0);
		if (toYou.lengthSqr() < 1.0E-4 || facing.dot(toYou.normalize()) > -0.2) {
			return false;
		}
		float catchChance = (CATCH_FIRST + CATCH_STEP * b.lifts) * (ZFighterKingdoms.rogue(player) ? ROGUE_CATCH : 1.0F);
		b.lifts++;
		if (player.getRandom().nextFloat() < catchChance) {
			face(leader, player.position());
			ZFighterTales.tell(player, leader, Component.translatable("orbhunt.jaymospowers.band." + b.kind + ".caught"));
			save(player.level().getServer());
			turnOn(player.level().getServer(), player);
			return true;
		}
		int orb = Integer.numberOfTrailingZeros(b.orbs);
		b.orbs &= ~(1 << orb);
		save(player.level().getServer());
		ItemStack lifted = new ItemStack(ZFighterWishes.ORB[orb]);
		if (!player.getInventory().add(lifted)) {
			player.drop(lifted, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.PLAYERS, 0.4F, 1.2F);
		return true;
	}

	// ---------------------------------------------------------------- the hails wheel

	/**
	 * (From {@link ZFighterWords#hailed}) A word to a shrine's keeper (what they want, or their thanks after) or to the
	 * hunters' leader (buy an orb, or fight for them). True if it was one of them.
	 */
	static boolean hailed(ServerPlayer player, LivingEntity who, String act) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld()) {
			return false;
		}
		load(level.getServer());
		if (who.entityTags().contains(KEEPER_TAG)) {
			Keeper k = keeperOf(who);
			if (k == null) {
				return false;
			}
			if (k.done) {
				ZFighterTales.tell(player, who, Component.translatable("orbhunt.jaymospowers." + k.kind + ".after"));
			} else {
				ASKED.put(k.id + "/" + player.getUUID(), level.getGameTime());
				ask(player, who, k);
			}
			return true;
		}
		if (!who.entityTags().contains(LEADER_TAG) || band == null || !who.getUUID().equals(band.leader) || band.orbs == 0) {
			return false;
		}
		Band b = band;
		String base = "orbhunt.jaymospowers.band." + b.kind;
		boolean mean = switch (act) {
			case "antagonize", "mock", "rude_gesture", "tease" -> true;
			default -> false;
		};
		if (mean || (who instanceof Mob mob && mob.getTarget() != null)) {
			ZFighterTales.tell(player, who, Component.translatable(base + ".fight"));
			turnOn(level.getServer(), player);
			return true;
		}
		long price = KingdomsMoney.worth(ORB_PRICE);
		ZFighterNpcs.ask(player, who, Component.translatable(base + ".ask", Integer.bitCount(b.orbs)), List.of(
			ZFighterNpcs.Option.of("orbhunt.jaymospowers.band.buy", KingdomsMoney.canPay(player, price), () -> buy(player, who, b), KingdomsMoney.text(player, price)),
			ZFighterNpcs.Option.of("orbhunt.jaymospowers.band.challenge", true, () -> {
				ZFighterTales.tell(player, who, Component.translatable(base + ".fight"));
				turnOn(level.getServer(), player);
			})));
		return true;
	}

	private static void buy(ServerPlayer player, LivingEntity leader, Band b) {
		if (band != b || b.orbs == 0 || !KingdomsMoney.charge(player, KingdomsMoney.worth(ORB_PRICE))) {
			return;
		}
		int orb = Integer.numberOfTrailingZeros(b.orbs);
		b.orbs &= ~(1 << orb);
		save(player.level().getServer());
		ItemStack sold = new ItemStack(ZFighterWishes.ORB[orb]);
		if (!player.getInventory().add(sold)) {
			player.drop(sold, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		ZFighterTales.tell(player, leader, Component.translatable("orbhunt.jaymospowers.band." + b.kind + ".sold"));
	}

	// ---------------------------------------------------------------- W6: they wake

	/** Three days on, the orbs wake: everyone who has hunted them feels the nearest one, wherever they are on the overworld. */
	private static void wake(ServerLevel level, ZFighterSites.Data data) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || (ZFighterMemory.note(player, HUNTER).isEmpty() && !carriesRadar(player))) {
				continue;
			}
			BlockPos nearest = null;
			double best = Double.MAX_VALUE;
			for (BlockPos spot : data.shrines()) {
				double d = spot.distSqr(player.blockPosition().atY(0));
				if (d < best) {
					best = d;
					nearest = spot;
				}
			}
			if (nearest != null) {
				Vec3 at = new Vec3(nearest.getX() + 0.5, player.getY(), nearest.getZ() + 0.5);
				ZFighterScenes.sense(player, at, 0.7F, false);
			}
		}
	}

	// ---------------------------------------------------------------- bits

	private static void face(LivingEntity who, Vec3 at) {
		Vec3 to = at.subtract(who.position());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		who.setYRot(yaw);
		who.setYBodyRot(yaw);
		who.setYHeadRot(yaw);
	}

	private static UUID uuid(String s) {
		try {
			return UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return new UUID(0L, 0L);
		}
	}
}
