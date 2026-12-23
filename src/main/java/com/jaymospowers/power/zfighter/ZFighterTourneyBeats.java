package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Z Fighter beat sheet, Tournaments T1 to T6; Andy's answers to the wave 5 picks, q28 to q33) What goes on round the
 * tournament ring ({@link ZFighterTournaments}, {@link ZFighterBattleRoyale}), so it reads as a town's day out and not a
 * ring of light that turns up:
 * <ul>
 * <li>T1, word of it: a tournament is set a day ahead ({@link #announce}). One of the town's people walks its streets as
 * crier the day before, ringing a handbell and calling it in bubbles; a poster (a sign) goes up at the seat; townsfolk
 * say who they think will win. When it opens, the town comes to watch: grown-ups stand round the ring's fence, children
 * sit at its foot ({@link #opened}).</li>
 * <li>T2, signing up: stepping into the ring still enters you; the judge at his table by the ring (one of the town's
 * elders, when it has one) writes your name in his book, and the crowd cheers a fighter they know ({@link #entered}).
 * Before the first bout he reads the bracket out ({@link #readBracket}) and the bracket screen opens for each fighter.
 * Right-click his book (the lectern) to see it again; the command is for ops only now.</li>
 * <li>T3, before each bout: the two walk to the middle and face each other; tap sneak facing your foe to bow. Champions
 * always bow, a tyrant's men never do, and whoever doesn't is booed ({@link #boo}). The crowd's cheering follows whoever
 * is winning ({@link #cheer}).</li>
 * <li>T4, the champions: each kingdom keeps its own ({@link #roster}): names and styles (stone, wind, fist, ki) that come
 * back every tournament. One you've beaten twice greets you by name ({@link #words}). One of them is ill and fights
 * anyway: he coughs ({@link #illTick}) and is weaker, and if you step back and let the time run out on him the crowd
 * has a kind word for you ({@link #boutOver}).</li>
 * <li>T5, the prize: the ruler walks to the ring and hands it over, in a short shot ({@link #crowned}); the winner's name
 * goes on the post by the ring, a line a tournament; a beaten champion's family meets him at the fence.</li>
 * <li>T6, the last one standing: the ring's light tightens with a deep sound ({@link #tighten}), the crowd counts down
 * ({@link #count}), and fighters can ally on the hail wheel ({@link #hailed}): hail one friendly and, if they hail you
 * back, you can't hurt each other until only your side is left, when the alliance breaks with a bell.</li>
 * </ul>
 */
public final class ZFighterTourneyBeats {
	static final String CROWD_TAG = "jaymospowers_ring_crowd", CRIER_TAG = "jaymospowers_ring_crier", JUDGE_TAG = "jaymospowers_ring_judge",
		FAMILY_TAG = "jaymospowers_ring_family", LEAVING_TAG = "jaymospowers_ring_leaving", ILL_TAG = "jaymospowers_ring_ill",
		KI_TAG = "jaymospowers_style_ki";
	/** The champions' styles: stone (tough and slow), wind (quick, lighter), fist (hits hard), ki (blasts). */
	static final String[] STYLES = {"stone", "wind", "fist", "ki"};
	static final long DAY = 24000L;
	/** The crier works the streets while a player is this near the seat, calls when one is in earshot, this often (ticks). */
	static final double CRIER_NEAR = 96.0, EARSHOT = 20.0, SAY_RANGE = 24.0;
	static final int CRIER_EVERY = 200, ROUND_MIN = 8, ROUND_MAX = 32;
	/** Townsfolk say who they fancy this often (ticks), to a player this near. */
	static final int TALK_EVERY = 400;
	static final double TALK_NEAR = 12.0;
	/** The crowd: townsfolk from this near the ring, so many grown-ups and children at most. */
	static final double CROWD_FROM = 40.0;
	static final int CROWD_MOST = 12, KIDS_MOST = 4;
	/** A cheer this often in a bout (ticks); a lead is a share of health this much ahead. */
	static final int CHEER_EVERY = 60;
	static final float LEAD = 0.1F;
	/** Untouched this long before the clock ran out (ticks): a bout finished gently. */
	static final int GENTLE_TICKS = 300;
	/** The ruler has this long to reach the winner (ticks), from this near. */
	static final int RULER_TICKS = 600;
	static final double RULER_FROM = 96.0, HAND_REACH = 2.6;
	/** The family's meeting and leaving (ticks). */
	static final int FAMILY_MEET = 200, FAMILY_TALK = 120, FAMILY_GONE = 320;
	/** The crowd stays this long after the end (ticks). */
	static final int LINGER = 100;
	/** The ill champion: a cough on any second with this chance; his health and blows. */
	static final float COUGH_CHANCE = 1.0F / 7.0F, ILL_HEALTH = 0.75F, ILL_DAMAGE = 0.7F;
	static final int WORD_COLOR = 0xE8D9B0, CHEER_COLOR = 0xFFE070, BOO_COLOR = 0xD89070, RULER_COLOR = 0xFFD060;
	/** The hails that offer an alliance: friendly ones, and to one already fighting you, a calm one. */
	static final Set<String> ALLY_ACTS = Set.of("greet", "wave", "compliment", "thank", "encourage", "defuse", "stand_down");
	/** Chances that a champion, or a gifted villager, takes an alliance. */
	static final float ROGUE_ALLIES = 0.5F, GIFTED_ALLIES = 0.6F;

	/** The tournament set for tomorrow (on the overworld): where, when, which kind, its crier and poster. */
	public static final AttachmentType<CompoundTag> PLAN = AttachmentRegistry.create(JaymosPowers.id("zfighter_tourney_plan"),
		builder -> builder.persistent(CompoundTag.CODEC));
	/** Each kingdom's book (on the overworld): its champions, its winners, and how many bouts each player has won there. */
	public static final AttachmentType<CompoundTag> BOOKS = AttachmentRegistry.create(JaymosPowers.id("zfighter_tourney_books"),
		builder -> builder.persistent(CompoundTag.CODEC));

	/** A kingdom's champion: his name (a key of {@code entity.jaymospowers.rogue_fighter.champion}), style, and whether he is ill. */
	record Champion(String key, String style, boolean ill) {
		Component name() {
			return Component.translatable("entity.jaymospowers.rogue_fighter.champion." + key);
		}
	}

	/** The tournament that is on, round its ring: who of the town came to watch, the judge, the poster. */
	private static final class Event {
		final ServerLevel level;
		final String kingdom;
		final BlockPos seat;
		/** Where fighters stand at the ring's middle. */
		final BlockPos center;
		final Map<UUID, Vec3> crowd = new LinkedHashMap<>();
		final Set<UUID> kids = new HashSet<>();
		@Nullable UUID judge;
		@Nullable BlockPos poster;
		@Nullable Ceremony ceremony;
		long endAt = -1L;

		Event(ServerLevel level, String kingdom, BlockPos seat, BlockPos center) {
			this.level = level;
			this.kingdom = kingdom;
			this.seat = seat;
			this.center = center;
		}
	}

	/** The ruler on his way to the winner with the prize. */
	private record Ceremony(UUID ruler, UUID winner, Component name, Runnable prize, long until) {
	}

	/** A beaten champion and his family meeting at the fence, then going. */
	private static final class Family {
		final ServerLevel level;
		final UUID champion;
		final List<UUID> kin = new ArrayList<>();
		final Vec3 meet;
		final Vec3 away;
		final long start;
		long talkedAt = -1L;

		Family(ServerLevel level, UUID champion, Vec3 meet, Vec3 away, long start) {
			this.level = level;
			this.champion = champion;
			this.meet = meet;
			this.away = away;
			this.start = start;
		}
	}

	private static @Nullable Event event;
	private static final List<Family> FAMILIES = new ArrayList<>();
	/** When each ill champion was last struck by a player. */
	private static final Map<UUID, Long> STRUCK = new HashMap<>();
	/** (T6) Each allied fighter's side, and the alliances offered and not yet answered (who offered, to whom). */
	private static final Map<UUID, Integer> SIDES = new HashMap<>();
	private static final Map<UUID, Set<UUID>> OFFERS = new HashMap<>();
	private static int nextSide;
	/** While a family is being made (their first load isn't a leftover). */
	private static boolean spawning;

	private ZFighterTourneyBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterTourneyBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (event != null) {
				release(event);
			}
			event = null;
			FAMILIES.clear();
			STRUCK.clear();
			clearAlliances();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// what a restart left behind: a family that was walking off, townsfolk still marked as crowd, crier or judge
			if (entity.entityTags().contains(FAMILY_TAG) && !spawning && FAMILIES.stream().noneMatch(f -> f.kin.contains(entity.getUUID()))) {
				entity.discard();
				return;
			}
			if (entity.entityTags().contains(CROWD_TAG) && (event == null || !event.crowd.containsKey(entity.getUUID()))) {
				entity.removeTag(CROWD_TAG);
			}
			if (entity.entityTags().contains(JUDGE_TAG) && (event == null || !entity.getUUID().equals(event.judge))) {
				entity.removeTag(JUDGE_TAG);
			}
			if (entity.entityTags().contains(CRIER_TAG) && level.getServer().overworld().getAttached(PLAN) == null) {
				entity.removeTag(CRIER_TAG);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity.entityTags().contains(ILL_TAG) && source.getEntity() instanceof ServerPlayer && damageTaken > 0.0F) {
				STRUCK.put(entity.getUUID(), entity.level().getGameTime());
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			// (T2) the judge's book: the bracket again
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer server) || !(level instanceof ServerLevel sl)
				|| !sl.getBlockState(hit.getBlockPos()).is(Blocks.LECTERN) || !ringTable(sl, hit.getBlockPos())) {
				return InteractionResult.PASS;
			}
			ZFighterBracketNet.open(server, ZFighterTournaments.board());
			sl.playSound(null, hit.getBlockPos(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0F, 1.0F);
			return InteractionResult.SUCCESS;
		});
	}

	/** Whether the lectern at {@code pos} is the judge's table by one of the kingdoms' rings. */
	private static boolean ringTable(ServerLevel level, BlockPos pos) {
		for (BlockPos floor : level.getAttachedOrElse(ZFighterTournaments.SITES, Map.<String, BlockPos>of()).values()) {
			if (floor.distManhattan(pos) <= 32 && pos.equals(ZFighterArena.table(level, floor))) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- T1: the day before

	/**
	 * A tournament is set at {@code kingdom} for this time tomorrow: its ring laid (the floor, fence, table and post), its
	 * kind and theme drawn now so the crier and the poster can tell them, the poster put up at the seat. False if there's
	 * no proper ground for a ring there (then none is held).
	 */
	static boolean announce(ServerLevel level, BlockPos seat, String kingdom) {
		BlockPos center = ZFighterTournaments.site(level, seat, kingdom);
		if (center == null) {
			return false;
		}
		RandomSource random = level.getRandom();
		boolean royale = random.nextFloat() < ZFighterTournaments.ROYALE_CHANCE;
		int theme = random.nextFloat() < ZFighterTournaments.THEMED_CHANCE
			? (random.nextBoolean() ? ZFighterTournaments.THEME_TYRANT : ZFighterTournaments.THEME_FIVE) : ZFighterTournaments.THEME_NORMAL;
		String tyrant = ZFighterTournaments.TYRANTS[random.nextInt(ZFighterTournaments.TYRANTS.length)];
		CompoundTag plan = new CompoundTag();
		plan.putString("kingdom", kingdom);
		plan.putLong("seat", seat.asLong());
		plan.putLong("at", level.getGameTime() + DAY);
		plan.putBoolean("royale", royale);
		plan.putInt("theme", theme);
		plan.putString("tyrant", tyrant);
		BlockPos poster = poster(level, seat, kingdom, kind(royale, theme), tyrant);
		if (poster != null) {
			plan.putLong("poster", poster.asLong());
		}
		level.setAttached(PLAN, plan);
		roster(level, kingdom);
		return true;
	}

	/** Which kind of tournament, for the crier's lines and the poster: {@code tyrant}, {@code five}, {@code royale} or {@code bracket}. */
	private static String kind(boolean royale, int theme) {
		return theme == ZFighterTournaments.THEME_TYRANT ? "tyrant" : theme == ZFighterTournaments.THEME_FIVE ? "five" : royale ? "royale" : "bracket";
	}

	private static Component tyrantName(String key) {
		return Component.translatable("entity.jaymospowers.rogue_fighter.tyrant." + key);
	}

	/**
	 * The day before, every tick while a tournament is set (true then; false with none): the crier's round and the town's
	 * talk; and when its time comes (by day, with someone near the seat) it opens. Nobody near for a day after: it's off.
	 */
	static boolean planTick(ServerLevel overworld, long now) {
		CompoundTag plan = overworld.getAttached(PLAN);
		if (plan == null) {
			return false;
		}
		if (now % 20 != 0) {
			return true;
		}
		String kingdom = plan.getStringOr("kingdom", "");
		BlockPos seat = BlockPos.of(plan.getLongOr("seat", 0L));
		long at = plan.getLongOr("at", now);
		boolean royale = plan.getBooleanOr("royale", false);
		int theme = plan.getIntOr("theme", ZFighterTournaments.THEME_NORMAL);
		String tyrant = plan.getStringOr("tyrant", ZFighterTournaments.TYRANTS[0]);
		boolean someone = overworld.getNearestPlayer(seat.getX(), seat.getY(), seat.getZ(), ZFighterTournaments.NEAR, false) != null;
		if (now >= at && !overworld.isDarkOutside() && someone && !ZFighterBattleRoyale.active()) {
			overworld.removeAttached(PLAN);
			Entity crier = crierOf(overworld, plan);
			if (crier != null) {
				crier.removeTag(CRIER_TAG);
			}
			BlockPos poster = plan.contains("poster") ? BlockPos.of(plan.getLongOr("poster", 0L)) : null;
			if (!ZFighterTournaments.openPlanned(overworld, seat, kingdom, royale, theme, tyrant)) {
				takeDown(overworld, poster);
				return true;
			}
			if (event != null) {
				event.poster = poster;
				if (crier instanceof LivingEntity living && living.isAlive()) {
					say(living, Component.translatable("tourney.jaymospowers.crier.open." + overworld.getRandom().nextInt(2), kingdom), CHEER_COLOR, SAY_RANGE * 2.0);
					ring(overworld, living);
				}
			}
			return true;
		}
		if (now > at + DAY) {
			// (a day late and nobody came: off)
			overworld.removeAttached(PLAN);
			Entity crier = crierOf(overworld, plan);
			if (crier != null) {
				crier.removeTag(CRIER_TAG);
			}
			takeDown(overworld, plan.contains("poster") ? BlockPos.of(plan.getLongOr("poster", 0L)) : null);
			return true;
		}
		if (overworld.getNearestPlayer(seat.getX(), seat.getY(), seat.getZ(), CRIER_NEAR, false) == null) {
			return true;
		}
		crierTick(overworld, plan, seat, now, kind(royale, theme), kingdom, tyrant);
		if (now % TALK_EVERY == 0) {
			townTalk(overworld, seat, kingdom);
		}
		return true;
	}

	private static @Nullable Entity crierOf(ServerLevel level, CompoundTag plan) {
		String id = plan.getStringOr("crier", "");
		if (id.isEmpty()) {
			return null;
		}
		try {
			return level.getEntity(UUID.fromString(id));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** The crier: one of the town's grown-ups, walking from spot to spot round its streets, ringing and calling when someone is near. */
	private static void crierTick(ServerLevel level, CompoundTag plan, BlockPos seat, long now, String kind, String kingdom, String tyrant) {
		Entity known = crierOf(level, plan);
		Villager crier = known instanceof Villager v && v.isAlive() && free(level, v) ? v : null;
		if (crier == null) {
			if (known != null) {
				known.removeTag(CRIER_TAG);
			}
			Villager best = null;
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(seat).inflate(ROUND_MAX, 16.0, ROUND_MAX),
				v -> !v.isBaby() && free(level, v) && !borrowed(v))) {
				if (best == null || v.distanceToSqr(Vec3.atCenterOf(seat)) < best.distanceToSqr(Vec3.atCenterOf(seat))) {
					best = v;
				}
			}
			if (best == null) {
				return;
			}
			crier = best;
			crier.addTag(CRIER_TAG);
			plan.putString("crier", crier.getUUID().toString());
			plan.remove("way");
		}
		BlockPos way = plan.contains("way") ? BlockPos.of(plan.getLongOr("way", 0L)) : null;
		if (way == null || crier.distanceToSqr(Vec3.atBottomCenterOf(way)) < 4.0 || now > plan.getLongOr("wayUntil", 0L)) {
			// (the next street: somewhere round the seat)
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			double r = ROUND_MIN + level.getRandom().nextDouble() * (ROUND_MAX - ROUND_MIN);
			int x = Mth.floor(seat.getX() + Math.cos(a) * r), z = Mth.floor(seat.getZ() + Math.sin(a) * r);
			way = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			plan.putLong("way", way.asLong());
			plan.putLong("wayUntil", now + 600L);
		}
		walk(crier, Vec3.atBottomCenterOf(way), 0.6);
		if (now - plan.getLongOr("cried", 0L) >= CRIER_EVERY && level.getNearestPlayer(crier, EARSHOT) != null) {
			plan.putLong("cried", now);
			ring(level, crier);
			Object name = "tyrant".equals(kind) ? tyrantName(tyrant) : kingdom;
			say(crier, Component.translatable("tourney.jaymospowers.crier." + kind + "." + level.getRandom().nextInt(3), name, kingdom), CHEER_COLOR, SAY_RANGE);
		}
		level.setAttached(PLAN, plan);
	}

	/** The crier's handbell. */
	private static void ring(ServerLevel level, Entity crier) {
		level.playSound(null, crier.getX(), crier.getY() + 1.0, crier.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 0.7F, 1.8F);
	}

	/** Someone of the town near a player says who they fancy: one of the champions, the ill one, or a fighter they know. */
	private static void townTalk(ServerLevel level, BlockPos seat, String kingdom) {
		List<ServerPlayer> near = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(seat)) <= 64.0 * 64.0 && !player.isSpectator()) {
				near.add(player);
			}
		}
		if (near.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		ServerPlayer player = near.get(random.nextInt(near.size()));
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TALK_NEAR),
			v -> !v.isBaby() && free(level, v) && !borrowed(v) && v.hasLineOfSight(player));
		if (folk.isEmpty()) {
			return;
		}
		Villager speaker = folk.get(random.nextInt(folk.size()));
		List<Champion> roster = roster(level, kingdom);
		Component line;
		ServerPlayer known = null;
		for (ServerPlayer p : near) {
			if (known(level, kingdom, p)) {
				known = p;
			}
		}
		if (known != null && random.nextInt(3) == 0) {
			line = Component.translatable("tourney.jaymospowers.talk.player." + random.nextInt(3), com.jaymospowers.core.Names.of(known));
		} else if (random.nextInt(4) == 0 && roster.stream().anyMatch(Champion::ill)) {
			Champion ill = roster.stream().filter(Champion::ill).findFirst().orElseThrow();
			line = Component.translatable("tourney.jaymospowers.talk.ill." + random.nextInt(2), ill.name());
		} else {
			Champion pick = roster.get(random.nextInt(roster.size()));
			line = Component.translatable("tourney.jaymospowers.talk.champion." + random.nextInt(4), pick.name(),
				Component.translatable("tourney.jaymospowers.style." + pick.style()));
		}
		say(speaker, line, WORD_COLOR, TALK_NEAR + 4.0);
	}

	/** The poster: a sign by the seat telling the tournament, its writing facing out from the seat. Null if there's no room. */
	private static @Nullable BlockPos poster(ServerLevel level, BlockPos seat, String kingdom, String kind, String tyrant) {
		for (int r = 3; r <= 7; r++) {
			for (int i = 0; i < 8; i++) {
				double a = i * Math.PI / 4.0 + r;
				int x = Mth.floor(seat.getX() + 0.5 + Math.cos(a) * r), z = Mth.floor(seat.getZ() + 0.5 + Math.sin(a) * r);
				BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				BlockState there = level.getBlockState(at);
				if (Math.abs(at.getY() - seat.getY()) > 6 || !(there.isAir() || there.canBeReplaced()) || !level.getFluidState(at).isEmpty()
					|| !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) {
					continue;
				}
				float out = (float)Math.toDegrees(Math.atan2(-(x - seat.getX()), z - seat.getZ()));
				level.setBlock(at, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(out)), 3);
				Object name = "tyrant".equals(kind) ? tyrantName(tyrant) : kingdom;
				write(level, at, List.of(Component.translatable("tourney.jaymospowers.poster." + kind, name),
					Component.literal(kingdom), Component.translatable("tourney.jaymospowers.poster.when"),
					Component.translatable("tourney.jaymospowers.poster.how")), List.of());
				return at;
			}
		}
		return null;
	}

	/** The poster comes down (if it's still there). */
	private static void takeDown(ServerLevel level, @Nullable BlockPos poster) {
		if (poster != null && level.getBlockState(poster).is(Blocks.OAK_SIGN)) {
			level.setBlock(poster, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	/** Writes up to four lines on each face of the sign at {@code at}, sealed so no one edits it. */
	private static void write(ServerLevel level, BlockPos at, List<Component> front, List<Component> back) {
		if (!(level.getBlockEntity(at) instanceof SignBlockEntity sign)) {
			return;
		}
		sign.setText(text(front), SignTextSlot.FRONT);
		sign.setText(text(back), SignTextSlot.BACK);
		sign.setWaxed(true);
		sign.setChanged();
		BlockState state = level.getBlockState(at);
		level.sendBlockUpdated(at, state, state, 3);
	}

	private static SignText text(List<Component> lines) {
		List<Component> four = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			four.add(i < lines.size() ? lines.get(i) : Component.empty());
		}
		return new SignText(four, four, DyeColor.BLACK, false);
	}

	// ---------------------------------------------------------------- T4: the kingdom's book

	private static CompoundTag book(ServerLevel level, String kingdom) {
		CompoundTag all = level.getServer().overworld().getAttached(BOOKS);
		return all == null ? new CompoundTag() : all.getCompoundOrEmpty(kingdom);
	}

	private static void keep(ServerLevel level, String kingdom, CompoundTag book) {
		ServerLevel overworld = level.getServer().overworld();
		CompoundTag all = overworld.getAttached(BOOKS);
		CompoundTag next = all == null ? new CompoundTag() : all.copy();
		next.put(kingdom, book);
		overworld.setAttached(BOOKS, next);
	}

	/**
	 * {@code kingdom}'s champions, drawn the first time they're needed and kept: every name once, each a style, one of
	 * them ill. They are the same ones each tournament there.
	 */
	static List<Champion> roster(ServerLevel level, String kingdom) {
		CompoundTag book = book(level, kingdom);
		ListTag list = book.getListOrEmpty("champions");
		if (list.isEmpty()) {
			RandomSource random = level.getRandom();
			List<String> names = new ArrayList<>(List.of(ZFighterTournaments.CHAMPIONS));
			java.util.Collections.shuffle(names, new java.util.Random(random.nextLong()));
			int ill = random.nextInt(names.size());
			for (int i = 0; i < names.size(); i++) {
				CompoundTag c = new CompoundTag();
				c.putString("key", names.get(i));
				c.putString("style", STYLES[random.nextInt(STYLES.length)]);
				c.putBoolean("ill", i == ill);
				list.add(c);
			}
			book.put("champions", list);
			keep(level, kingdom, book);
		}
		List<Champion> out = new ArrayList<>();
		for (Tag t : list) {
			if (t instanceof CompoundTag c) {
				out.add(new Champion(c.getStringOr("key", "krell"), c.getStringOr("style", "fist"), c.getBooleanOr("ill", false)));
			}
		}
		return out;
	}

	static @Nullable Champion champion(ServerLevel level, String kingdom, String key) {
		for (Champion c : roster(level, kingdom)) {
			if (c.key().equals(key)) {
				return c;
			}
		}
		return null;
	}

	/** How many times {@code player} has beaten {@code key} at {@code kingdom}. */
	static int beaten(ServerLevel level, String kingdom, String key, UUID player) {
		for (Tag t : book(level, kingdom).getListOrEmpty("champions")) {
			if (t instanceof CompoundTag c && key.equals(c.getStringOr("key", ""))) {
				return c.getCompoundOrEmpty("beaten").getIntOr(player.toString(), 0);
			}
		}
		return 0;
	}

	/** {@code player} is known at {@code kingdom}'s ring: a winner there before, or a fighter with two bouts won there. */
	static boolean known(ServerLevel level, String kingdom, ServerPlayer player) {
		CompoundTag book = book(level, kingdom);
		return book.getCompoundOrEmpty("fame").getIntOr(player.getUUID().toString(), 0) >= 2
			|| book.getListOrEmpty("winners").stream().anyMatch(t -> t instanceof StringTag s && s.value().equals(com.jaymospowers.core.Names.of(player).getString()));
	}

	/**
	 * {@code champion} takes the ring as {@code key} of {@code kingdom}'s champions (after his round's health and blows are
	 * set): his style (stone tougher and slower, wind quicker and lighter, fist harder, ki more blasts) and, the ill one,
	 * weaker.
	 */
	static void dress(ZFighterRogue champion, String kingdom, String key) {
		Champion c = champion((ServerLevel)champion.level(), kingdom, key);
		if (c == null) {
			return;
		}
		double health = 1.0, damage = 1.0, speed = 1.0;
		switch (c.style()) {
			case "stone" -> {
				health = 1.3;
				speed = 0.9;
				scale(champion.getAttribute(Attributes.KNOCKBACK_RESISTANCE), 0.0, 0.4);
			}
			case "wind" -> {
				health = 0.85;
				speed = 1.25;
			}
			case "fist" -> damage = 1.3;
			case "ki" -> champion.addTag(KI_TAG);
			default -> {
			}
		}
		if (c.ill()) {
			champion.addTag(ILL_TAG);
			health *= ILL_HEALTH;
			damage *= ILL_DAMAGE;
		}
		scale(champion.getAttribute(Attributes.MAX_HEALTH), health, 0.0);
		scale(champion.getAttribute(Attributes.ATTACK_DAMAGE), damage, 0.0);
		scale(champion.getAttribute(Attributes.MOVEMENT_SPEED), speed, 0.0);
		champion.setHealth(champion.getMaxHealth());
	}

	private static void scale(@Nullable AttributeInstance attribute, double times, double plus) {
		if (attribute != null) {
			attribute.setBaseValue(attribute.getBaseValue() * (times == 0.0 ? 1.0 : times) + plus);
		}
	}

	/** Whether this champion fights in the ki style. */
	static boolean kiStyle(Entity champion) {
		return champion.entityTags().contains(KI_TAG);
	}

	// ---------------------------------------------------------------- the crowd

	/** {@code v} is free to be borrowed (Kingdoms' say; everyone, without it). */
	private static boolean free(ServerLevel level, Villager v) {
		return Boolean.TRUE.equals(KingdomsCompat.call("RingFolk", "free", new Class<?>[] {ServerLevel.class, Villager.class}, true, level, v));
	}

	private static boolean borrowed(Entity e) {
		return e.entityTags().contains(CROWD_TAG) || e.entityTags().contains(JUDGE_TAG) || e.entityTags().contains(CRIER_TAG)
			|| e.entityTags().contains(FAMILY_TAG);
	}

	/**
	 * The tournament opens at {@code center} ({@code seat}'s ring): the town comes. Its grown-ups stand round the fence,
	 * facing in, its children sit at the fence's foot, and the judge (an elder if there's one) takes his place behind
	 * the table.
	 */
	static void opened(ServerLevel level, String kingdom, BlockPos seat, BlockPos center) {
		if (event != null) {
			release(event);
		}
		Event e = new Event(level, kingdom, seat, center);
		event = e;
		clearAlliances();
		Vec3 c = Vec3.atBottomCenterOf(center);
		List<Villager> folk = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(center).inflate(CROWD_FROM, 16.0, CROWD_FROM),
			v -> free(level, v) && !borrowed(v)));
		folk.sort((a, b) -> Double.compare(a.distanceToSqr(c), b.distanceToSqr(c)));
		for (Villager v : folk) {
			if (!v.isBaby() && Boolean.TRUE.equals(KingdomsCompat.call("RingFolk", "elder", new Class<?>[] {Mob.class}, false, v))) {
				e.judge = v.getUUID();
				break;
			}
		}
		if (e.judge == null) {
			folk.stream().filter(v -> !v.isBaby()).findFirst().ifPresent(v -> e.judge = v.getUUID());
		}
		List<Villager> grown = new ArrayList<>();
		List<Villager> children = new ArrayList<>();
		for (Villager v : folk) {
			if (v.getUUID().equals(e.judge)) {
				v.addTag(JUDGE_TAG);
			} else if (v.isBaby() && children.size() < KIDS_MOST) {
				children.add(v);
			} else if (!v.isBaby() && grown.size() < CROWD_MOST) {
				grown.add(v);
			}
		}
		double out = ZFighterArena.FENCE + 2.5;
		for (int i = 0; i < grown.size(); i++) {
			// round the west, north and south of the ring: the east is the judge's
			double a = Math.toRadians(40.0 + 280.0 * (i + 0.5) / grown.size());
			Villager v = grown.get(i);
			v.addTag(CROWD_TAG);
			e.crowd.put(v.getUUID(), spot(level, c, a, out));
		}
		for (int i = 0; i < children.size(); i++) {
			double a = Math.toRadians(100.0 + 50.0 * i);
			Villager v = children.get(i);
			v.addTag(CROWD_TAG);
			e.crowd.put(v.getUUID(), spot(level, c, a, ZFighterArena.FENCE + 1.2));
			e.kids.add(v.getUUID());
		}
		UUID judge = e.judge;
		if (judge != null) {
			// (once he's at his table: how to enter)
			ZFighterSagaBeats.later(100, () -> {
				if (event == e && level.getEntity(judge) instanceof LivingEntity l && l.isAlive()) {
					say(l, Component.translatable("tourney.jaymospowers.judge.open"), CHEER_COLOR, SAY_RANGE * 2.0);
				}
			});
		}
	}

	private static Vec3 spot(ServerLevel level, Vec3 c, double angle, double r) {
		int x = Mth.floor(c.x + Math.cos(angle) * r), z = Mth.floor(c.z + Math.sin(angle) * r);
		return new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
	}

	/** The crowd and judge kept at their places, looking on. */
	private static void crowdTick(Event e) {
		Vec3 c = Vec3.atBottomCenterOf(e.center).add(0.0, 1.0, 0.0);
		for (Iterator<Map.Entry<UUID, Vec3>> it = e.crowd.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Vec3> entry = it.next();
			if (!(e.level.getEntity(entry.getKey()) instanceof Villager v) || !v.isAlive() || v.isSleeping()) {
				it.remove();
				e.kids.remove(entry.getKey());
				continue;
			}
			Vec3 to = entry.getValue();
			if (v.isPassenger()) {
				continue;
			}
			if (v.position().distanceToSqr(to) > 1.6 * 1.6) {
				walk(v, to, 0.6);
			} else if (e.kids.contains(v.getUUID())) {
				stand(v, c);
				KingdomsCompat.call("GroundSeats", "sitDown", new Class<?>[] {Mob.class, Vec3.class}, false, v, c);
			} else {
				stand(v, c);
			}
		}
		Entity judge = e.judge == null ? null : e.level.getEntity(e.judge);
		if (judge instanceof Villager v && v.isAlive()) {
			Vec3 to = Vec3.atBottomCenterOf(ZFighterArena.judgeSpot(e.level, e.center.below()));
			if (v.position().distanceToSqr(to) > 1.2 * 1.2) {
				walk(v, to, 0.55);
			} else {
				stand(v, c);
			}
		}
	}

	private static void walk(Mob mob, Vec3 to, double speed) {
		BlockPos at = BlockPos.containing(to);
		mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(at, (float)speed, 0));
		mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
	}

	private static void stand(Mob mob, Vec3 face) {
		mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(face);
	}

	/** Everyone borrowed goes back to their day: the children stand, the judge leaves his table, the poster comes down. */
	private static void release(Event e) {
		for (UUID id : e.crowd.keySet()) {
			Entity entity = e.level.getEntity(id);
			if (entity == null) {
				continue;
			}
			entity.removeTag(CROWD_TAG);
			if (entity instanceof Mob mob) {
				KingdomsCompat.call("GroundSeats", "standUp", new Class<?>[] {Mob.class}, null, mob);
				mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
		}
		e.crowd.clear();
		e.kids.clear();
		if (e.judge != null && e.level.getEntity(e.judge) instanceof Mob judge) {
			judge.removeTag(JUDGE_TAG);
			judge.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		takeDown(e.level, e.poster);
	}

	/** The tournament is over (or called off): the crowd lingers a moment, then goes. */
	static void over() {
		Event e = event;
		if (e != null && e.ceremony == null && e.endAt < 0L) {
			e.endAt = e.level.getGameTime() + LINGER;
		}
		clearAlliances();
	}

	/** {@code count} of the crowd's grown-ups (or fewer) each say a line of {@code key} (it has {@code lines}), with {@code sound}. */
	private static List<LivingEntity> crowdSays(String key, int lines, int color, int count, @Nullable SoundEvent sound, Object... args) {
		Event e = event;
		List<LivingEntity> said = new ArrayList<>();
		if (e == null) {
			return said;
		}
		List<LivingEntity> grown = new ArrayList<>();
		for (UUID id : e.crowd.keySet()) {
			if (!e.kids.contains(id) && e.level.getEntity(id) instanceof LivingEntity l && l.isAlive()) {
				grown.add(l);
			}
		}
		java.util.Collections.shuffle(grown, new java.util.Random(e.level.getRandom().nextLong()));
		for (int i = 0; i < Math.min(count, grown.size()); i++) {
			LivingEntity who = grown.get(i);
			say(who, Component.translatable(key + "." + e.level.getRandom().nextInt(lines), args), color, SAY_RANGE * 2.0);
			if (sound != null) {
				e.level.playSound(null, who.getX(), who.getY() + 1.0, who.getZ(), sound, SoundSource.NEUTRAL, 0.8F, 0.9F + e.level.getRandom().nextFloat() * 0.3F);
			}
			said.add(who);
		}
		return said;
	}

	private static @Nullable LivingEntity judge() {
		Event e = event;
		return e != null && e.judge != null && e.level.getEntity(e.judge) instanceof LivingEntity l && l.isAlive() ? l : null;
	}

	// ---------------------------------------------------------------- T2: the judge's book

	/** {@code player} stepped in: the judge writes the name down, and the crowd cheers one they know. */
	static void entered(ServerPlayer player) {
		Event e = event;
		LivingEntity judge = judge();
		if (judge != null) {
			say(judge, Component.translatable("tourney.jaymospowers.judge.wrote." + player.getRandom().nextInt(3), com.jaymospowers.core.Names.of(player)), WORD_COLOR, SAY_RANGE * 2.0);
			judge.level().playSound(null, judge.getX(), judge.getY() + 1.0, judge.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
		if (e != null && known(e.level, e.kingdom, player)) {
			crowdSays("tourney.jaymospowers.crowd.known", 3, CHEER_COLOR, 3, SoundEvents.VILLAGER_CELEBRATE, com.jaymospowers.core.Names.of(player));
		}
	}

	/**
	 * The judge reads the bracket out, a bout at a time ({@code pairs}: each bout's two names), then {@code then} runs (the
	 * bracket screen opened for each fighter). Answers how long the reading takes (ticks; none without a judge, when
	 * {@code then} runs now).
	 */
	static int readBracket(List<Component[]> pairs, Runnable then) {
		LivingEntity judge = judge();
		if (judge == null) {
			then.run();
			return 0;
		}
		UUID id = judge.getUUID();
		ServerLevel level = (ServerLevel)judge.level();
		say(judge, Component.translatable("tourney.jaymospowers.judge.reads"), CHEER_COLOR, SAY_RANGE * 2.0);
		int at = 40;
		for (Component[] pair : pairs) {
			ZFighterSagaBeats.later(at, () -> {
				if (level.getEntity(id) instanceof LivingEntity l && l.isAlive()) {
					say(l, Component.translatable("tourney.jaymospowers.judge.pair", pair[0], pair[1]), WORD_COLOR, SAY_RANGE * 2.0);
					level.playSound(null, l.getX(), l.getY() + 1.0, l.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 1.1F);
				}
			});
			at += 40;
		}
		ZFighterSagaBeats.later(at, then);
		return at + 20;
	}

	/** (T6) The judge tells the last-one-standing rules instead of a bracket. */
	static void readRoyale() {
		LivingEntity judge = judge();
		if (judge != null) {
			say(judge, Component.translatable("tourney.jaymospowers.judge.royale"), CHEER_COLOR, SAY_RANGE * 2.0);
		}
	}

	/** Nobody stepped in: the judge closes his book, and the crowd goes home. */
	static void calledOff() {
		LivingEntity judge = judge();
		if (judge != null) {
			say(judge, Component.translatable("tourney.jaymospowers.judge.off"), WORD_COLOR, SAY_RANGE * 2.0);
		}
		over();
	}

	// ---------------------------------------------------------------- T3: before each bout, and during it

	/**
	 * A champion's words before the bout, to {@code foe} (a player, or null for another champion): his greeting by name if
	 * {@code foe} has beaten him twice, else the ill one's, a tyrant's man's, or his style's.
	 */
	static void words(LivingEntity champion, String kingdom, String key, @Nullable ServerPlayer foe, boolean tyrantsMan) {
		ServerLevel level = (ServerLevel)champion.level();
		RandomSource random = level.getRandom();
		Champion c = key.isEmpty() ? null : champion(level, kingdom, key);
		Component line;
		if (foe != null && c != null && beaten(level, kingdom, key, foe.getUUID()) >= 2) {
			line = Component.translatable("tourney.jaymospowers.words.again." + random.nextInt(3), com.jaymospowers.core.Names.of(foe));
		} else if (tyrantsMan) {
			line = Component.translatable("tourney.jaymospowers.words.tyrant." + random.nextInt(3));
		} else if (c != null && c.ill()) {
			line = Component.translatable("tourney.jaymospowers.words.ill." + random.nextInt(2));
		} else if (c != null) {
			line = Component.translatable("tourney.jaymospowers.words." + c.style() + "." + random.nextInt(3));
		} else {
			return;
		}
		say(champion, line, WORD_COLOR, SAY_RANGE * 2.0);
	}

	/** A champion bows: he bends at the waist a moment. */
	static void bow(LivingEntity champion) {
		champion.setPose(Pose.CROUCHING);
		champion.setXRot(35.0F);
		java.lang.ref.WeakReference<LivingEntity> ref = new java.lang.ref.WeakReference<>(champion);
		ZFighterSagaBeats.later(16, () -> {
			LivingEntity l = ref.get();
			if (l != null && l.isAlive() && l.getPose() == Pose.CROUCHING) {
				l.setPose(Pose.STANDING);
				l.setXRot(0.0F);
			}
		});
	}

	/** A bow seen: a ripple of approval. */
	static void bowed() {
		crowdSays("tourney.jaymospowers.crowd.bow", 2, CHEER_COLOR, 1, SoundEvents.VILLAGER_CELEBRATE);
	}

	/** {@code who} didn't bow: a few boos. */
	static void boo(Component who) {
		crowdSays("tourney.jaymospowers.crowd.boo", 3, BOO_COLOR, 3, SoundEvents.VILLAGER_NO, who);
	}

	/** In a bout, now and then: the crowd cheers whoever is ahead (or both, when it's even). */
	static void cheer(LivingEntity a, LivingEntity b, Component aName, Component bName, long now) {
		if (now % CHEER_EVERY != 0 || event == null) {
			return;
		}
		float ra = a.getHealth() / a.getMaxHealth(), rb = b.getHealth() / b.getMaxHealth();
		if (Math.abs(ra - rb) < LEAD) {
			crowdSays("tourney.jaymospowers.crowd.even", 3, CHEER_COLOR, 1, SoundEvents.VILLAGER_CELEBRATE);
		} else {
			crowdSays("tourney.jaymospowers.crowd.cheer", 4, CHEER_COLOR, 2, SoundEvents.VILLAGER_CELEBRATE, ra > rb ? aName : bName);
		}
	}

	/** The ill champion, in a bout: now and then he coughs, bent over, slow for a moment. */
	static void illTick(LivingEntity fighter, long now) {
		if (now % 20 != 0 || !fighter.entityTags().contains(ILL_TAG) || !(fighter.level() instanceof ServerLevel level)
			|| level.getRandom().nextFloat() >= COUGH_CHANCE) {
			return;
		}
		SoundEvent cough = BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", "blight.cough"))
			.orElse(SoundEvents.PLAYER_HURT_DROWN);
		level.playSound(null, fighter.getX(), fighter.getEyeY(), fighter.getZ(), cough, SoundSource.NEUTRAL, 1.0F, 0.9F);
		Vec3 mouth = fighter.getEyePosition().add(fighter.getLookAngle().scale(0.4));
		level.sendParticles(ParticleTypes.POOF, mouth.x, mouth.y - 0.1, mouth.z, 3, 0.05, 0.05, 0.05, 0.01);
		fighter.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 3, false, false));
		fighter.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 1, false, false));
	}

	/**
	 * A bout is decided. Who won it is counted ({@code winPlayer}'s bouts at the kingdom, and a champion {@code loseKey}
	 * beaten by them); an ill champion beaten on time by a player who'd stopped striking him gets the crowd's kind word
	 * for that player; a beaten champion ({@code loser}) is met by his family at the fence. True if this took the beaten
	 * champion off the ring's hands (he walks off with them: not to be sent away).
	 */
	static boolean boutOver(ServerLevel level, String kingdom, BlockPos center, @Nullable LivingEntity loser, String loseKey,
		@Nullable ServerPlayer winPlayer, String how) {
		if (winPlayer != null) {
			CompoundTag book = book(level, kingdom);
			CompoundTag fame = book.getCompoundOrEmpty("fame").copy();
			String id = winPlayer.getUUID().toString();
			fame.putInt(id, fame.getIntOr(id, 0) + 1);
			book.put("fame", fame);
			if (!loseKey.isEmpty()) {
				ListTag list = book.getListOrEmpty("champions").copy();
				for (Tag t : list) {
					if (t instanceof CompoundTag c && loseKey.equals(c.getStringOr("key", ""))) {
						CompoundTag beaten = c.getCompoundOrEmpty("beaten").copy();
						beaten.putInt(id, beaten.getIntOr(id, 0) + 1);
						c.put("beaten", beaten);
					}
				}
				book.put("champions", list);
			}
			keep(level, kingdom, book);
			if (loser != null && "time".equals(how) && loser.entityTags().contains(ILL_TAG)
				&& level.getGameTime() - STRUCK.getOrDefault(loser.getUUID(), Long.MIN_VALUE / 2) >= GENTLE_TICKS) {
				if (crowdSays("tourney.jaymospowers.crowd.kind", 3, CHEER_COLOR, 2, SoundEvents.VILLAGER_CELEBRATE, com.jaymospowers.core.Names.of(winPlayer)).isEmpty()) {
					LivingEntity judge = judge();
					if (judge != null) {
						say(judge, Component.translatable("tourney.jaymospowers.crowd.kind.0", com.jaymospowers.core.Names.of(winPlayer)), CHEER_COLOR, SAY_RANGE * 2.0);
					}
				}
			}
		}
		if (loser != null) {
			STRUCK.remove(loser.getUUID());
		}
		Event e = event;
		if (loser instanceof ZFighterRogue champion && !loseKey.isEmpty() && e != null && !e.crowd.isEmpty() && !ZFighterRival.hask(champion)) {
			return family(level, center, champion);
		}
		return false;
	}

	/** (T5) His family comes to the fence on his side of the ring; he walks out to them. False if they couldn't be made. */
	private static boolean family(ServerLevel level, BlockPos center, ZFighterRogue champion) {
		if (!ZFighterNpcs.villagers()) {
			return false;
		}
		Vec3 c = Vec3.atBottomCenterOf(center);
		Vec3 dir = champion.position().subtract(c).multiply(1.0, 0.0, 1.0);
		dir = dir.lengthSqr() < 1.0E-3 ? new Vec3(-1.0, 0.0, 0.0) : dir.normalize();
		double angle = Math.atan2(dir.z, dir.x);
		RandomSource random = level.getRandom();
		Family f = new Family(level, champion.getUUID(), spot(level, c, angle, ZFighterArena.FENCE + 2.0), spot(level, c, angle, 44.0), level.getGameTime());
		Vec3 from = spot(level, c, angle, ZFighterArena.FENCE + 12.0);
		float yaw = (float)Math.toDegrees(Math.atan2(-(c.x - from.x), c.z - from.z));
		Component name = Component.translatable("entity.jaymospowers.zfighter_champion_kin", champion.getDisplayName());
		spawning = true;
		LivingEntity kin;
		LivingEntity child = null;
		try {
			kin = ZFighterNpcs.villager(level, from, yaw, FAMILY_TAG, "entity.jaymospowers.zfighter_champion_kin", random.nextBoolean());
			if (kin != null && random.nextBoolean()) {
				child = ZFighterNpcs.villager(level, from.add(dir.z, 0.0, -dir.x), yaw, FAMILY_TAG, "entity.jaymospowers.zfighter_champion_kin", random.nextBoolean());
			}
		} finally {
			spawning = false;
		}
		if (kin == null) {
			return false;
		}
		kin.setCustomName(name);
		f.kin.add(kin.getUUID());
		if (child != null) {
			if (child instanceof net.minecraft.world.entity.AgeableMob young) {
				young.setBaby(true);
			}
			child.setCustomName(name);
			f.kin.add(child.getUUID());
		}
		champion.addTag(LEAVING_TAG);
		champion.setTarget(null);
		champion.setHealth(champion.getMaxHealth());
		FAMILIES.add(f);
		return true;
	}

	/** Whether {@code rogue} is a beaten champion walking out to his family. */
	static boolean leaving(ZFighterRogue rogue) {
		return rogue.entityTags().contains(LEAVING_TAG) && FAMILIES.stream().anyMatch(f -> f.champion.equals(rogue.getUUID()));
	}

	private static void familyTick(long now) {
		for (Iterator<Family> it = FAMILIES.iterator(); it.hasNext();) {
			Family f = it.next();
			Entity champion = f.level.getEntity(f.champion);
			List<LivingEntity> kin = new ArrayList<>();
			for (UUID id : f.kin) {
				if (f.level.getEntity(id) instanceof LivingEntity l && l.isAlive()) {
					kin.add(l);
				}
			}
			if (now - f.start > FAMILY_MEET + FAMILY_TALK + FAMILY_GONE || champion == null && kin.isEmpty()) {
				if (champion != null) {
					champion.discard();
				}
				for (LivingEntity l : kin) {
					l.discard();
				}
				it.remove();
				continue;
			}
			if (f.talkedAt < 0L) {
				boolean met = champion != null && champion.position().distanceToSqr(f.meet) < 2.5 * 2.5
					&& kin.stream().allMatch(l -> l.position().distanceToSqr(f.meet) < 3.0 * 3.0);
				if (met || now - f.start > FAMILY_MEET) {
					f.talkedAt = now;
					talk(f, champion, kin);
				} else {
					if (champion instanceof Mob mob) {
						mob.getNavigation().moveTo(f.meet.x, f.meet.y, f.meet.z, 0.8);
					}
					for (LivingEntity l : kin) {
						if (l instanceof Mob mob) {
							walk(mob, f.meet, 0.7);
						}
					}
				}
			} else if (now - f.talkedAt > FAMILY_TALK) {
				// (and off they go, together)
				if (champion instanceof Mob mob) {
					mob.getNavigation().moveTo(f.away.x, f.away.y, f.away.z, 0.6);
				}
				for (LivingEntity l : kin) {
					if (l instanceof Mob mob) {
						walk(mob, f.away, 0.6);
					}
				}
			}
		}
	}

	/** At the fence: a word from his own, from the child, and from him. */
	private static void talk(Family f, @Nullable Entity champion, List<LivingEntity> kin) {
		RandomSource random = f.level.getRandom();
		if (!kin.isEmpty()) {
			say(kin.get(0), Component.translatable("tourney.jaymospowers.family.kin." + random.nextInt(3)), WORD_COLOR, SAY_RANGE);
		}
		if (kin.size() > 1) {
			LivingEntity child = kin.get(1);
			ZFighterSagaBeats.later(40, () -> {
				if (child.isAlive()) {
					say(child, Component.translatable("tourney.jaymospowers.family.child." + random.nextInt(2)), WORD_COLOR, SAY_RANGE);
				}
			});
		}
		if (champion != null) {
			ZFighterSagaBeats.later(80, () -> {
				if (champion.isAlive()) {
					say(champion, Component.translatable("tourney.jaymospowers.family.champion." + random.nextInt(2)), WORD_COLOR, SAY_RANGE);
				}
			});
		}
	}

	// ---------------------------------------------------------------- T5: the prize

	/**
	 * The last one is standing: {@code name} goes on the winners' post, and the prize ({@code prize}) is handed over. To a
	 * player, by the ruler: he walks to the ring and gives it, in a short shot; with no ruler about (or too far), or to a
	 * champion, the judge says the name and it is given at once.
	 */
	static void crowned(ServerLevel level, @Nullable ServerPlayer winner, Component name, Runnable prize) {
		Event e = event;
		if (e == null) {
			prize.run();
			return;
		}
		post(level, e.kingdom, e.center, name);
		LivingEntity ruler = winner == null ? null
			: KingdomsCompat.call("SiegeNight", "ruler", new Class<?>[] {ServerLevel.class, BlockPos.class}, null, level, e.seat) instanceof LivingEntity l ? l : null;
		if (ruler == null || ruler.level() != level || ruler.distanceToSqr(Vec3.atCenterOf(e.center)) > RULER_FROM * RULER_FROM) {
			handedByJudge(name, prize);
			over();
			return;
		}
		winner.sendOverlayMessage(Component.translatable("tourney.jaymospowers.overlay.ruler"));
		crowdSays("tourney.jaymospowers.crowd.ruler", 2, CHEER_COLOR, 2, null, ruler.getDisplayName());
		e.ceremony = new Ceremony(ruler.getUUID(), winner.getUUID(), name, prize, level.getGameTime() + RULER_TICKS);
	}

	private static void handedByJudge(Component name, Runnable prize) {
		LivingEntity judge = judge();
		if (judge != null) {
			say(judge, Component.translatable("tourney.jaymospowers.judge.prize", name), CHEER_COLOR, SAY_RANGE * 2.0);
		}
		crowdSays("tourney.jaymospowers.crowd.champion", 3, CHEER_COLOR, 3, SoundEvents.VILLAGER_CELEBRATE, name);
		prize.run();
	}

	private static void ceremonyTick(Event e, long now) {
		Ceremony c = e.ceremony;
		if (c == null) {
			return;
		}
		Entity rulerEntity = e.level.getEntity(c.ruler());
		ServerPlayer winner = e.level.getServer().getPlayerList().getPlayer(c.winner());
		if (!(rulerEntity instanceof Mob ruler) || !ruler.isAlive() || winner == null || winner.level() != e.level || now > c.until()) {
			e.ceremony = null;
			handedByJudge(c.name(), c.prize());
			over();
			return;
		}
		if (ruler.distanceTo(winner) > HAND_REACH) {
			walk(ruler, winner.position(), 0.7);
			return;
		}
		// (he hands it over: a short shot from low by the floor, looking up at the two of them)
		e.ceremony = null;
		stand(ruler, winner.getEyePosition());
		say(ruler, Component.translatable("tourney.jaymospowers.ruler.prize." + e.level.getRandom().nextInt(2), c.name(), e.kingdom), RULER_COLOR, SAY_RANGE * 2.0);
		Vec3 between = winner.position().add(ruler.position()).scale(0.5);
		Vec3 side = ruler.position().subtract(winner.position()).multiply(1.0, 0.0, 1.0);
		side = side.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-side.z, 0.0, side.x).normalize();
		ZFighterScenes.low(winner, between.add(side.scale(2.2)).add(0.0, 0.35, 0.0), ruler, 70);
		c.prize().run();
		crowdSays("tourney.jaymospowers.crowd.champion", 3, CHEER_COLOR, 4, SoundEvents.VILLAGER_CELEBRATE, c.name());
		over();
	}

	/** The winners' post by the ring: {@code name} at the top, the others a line down (four on the front, four on the back). */
	private static void post(ServerLevel level, String kingdom, BlockPos center, Component name) {
		CompoundTag book = book(level, kingdom);
		ListTag winners = book.getListOrEmpty("winners").copy();
		String kept = name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? "#" + t.getKey() : name.getString();
		winners.add(0, StringTag.valueOf(kept));
		while (winners.size() > 8) {
			winners.remove(winners.size() - 1);
		}
		book.put("winners", winners);
		keep(level, kingdom, book);
		BlockPos post = ZFighterArena.post(level, center.below());
		if (post == null) {
			return;
		}
		List<Component> lines = new ArrayList<>();
		for (Tag t : winners) {
			String s = t instanceof StringTag st ? st.value() : "";
			lines.add(s.startsWith("#") ? Component.translatable(s.substring(1)) : Component.literal(s));
		}
		write(level, post, lines.subList(0, Math.min(4, lines.size())), lines.size() > 4 ? lines.subList(4, lines.size()) : List.of());
	}

	// ---------------------------------------------------------------- T6: the last one standing

	/** The crowd counts the start down (5 to 1), and calls the fight ({@code seconds} 0). */
	static void count(int seconds) {
		if (seconds < 0 || seconds > 5) {
			return;
		}
		crowdSays(seconds == 0 ? "tourney.jaymospowers.crowd.fight" : "tourney.jaymospowers.crowd.count_" + seconds, 1, CHEER_COLOR, 3, null);
	}

	/** The ring's light tightens: a deep sound, the first time louder. */
	static void tighten(ServerLevel level, BlockPos center, boolean first) {
		if (first) {
			level.playSound(null, center, SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 4.0F, 0.5F);
			crowdSays("tourney.jaymospowers.crowd.closing", 2, CHEER_COLOR, 2, null);
		}
		level.playSound(null, center, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.NEUTRAL, 3.0F, 0.5F);
	}

	/**
	 * (Called by Jaymo's Kingdoms' hails wheel, PowersCompat.ringHailed) {@code player} said {@code act} to {@code who}. In a
	 * last-one-standing fight, to another fighter, a friendly word offers an alliance: another player takes it by hailing
	 * back; a champion or a gifted villager answers at once. True when it was answered here (nothing else replies).
	 */
	public static boolean hailed(ServerPlayer player, LivingEntity who, String act) {
		if (ZFighterOtherWorldBeats.hailed(player, who, act)) {
			// (the Other World, O1 to O3) one of the dead, or the living kin of a road spirit
			return true;
		}
		if (ZFighterDemonBeats.hailed(player, who, act)) {
			// (the demon realm, V3 and V5) the one who wants out, or the Master of the Abyss's offer
			return true;
		}
		if (!ALLY_ACTS.contains(act) || !ZFighterBattleRoyale.fighting(player.getUUID()) || !ZFighterBattleRoyale.fighting(who.getUUID())) {
			return false;
		}
		if (allied(player.getUUID(), who.getUUID())) {
			player.sendOverlayMessage(Component.translatable("tourney.jaymospowers.alliance.already", who.getDisplayName()));
			return who instanceof Mob;
		}
		if (who instanceof ServerPlayer other) {
			OFFERS.computeIfAbsent(player.getUUID(), k -> new HashSet<>()).add(other.getUUID());
			if (OFFERS.getOrDefault(other.getUUID(), Set.of()).contains(player.getUUID())) {
				ally(player, other);
			} else {
				player.sendOverlayMessage(Component.translatable("tourney.jaymospowers.alliance.offered", com.jaymospowers.core.Names.of(other)));
				other.sendOverlayMessage(Component.translatable("tourney.jaymospowers.alliance.offered_you", com.jaymospowers.core.Names.of(player)));
			}
			return false;
		}
		RandomSource random = player.getRandom();
		boolean yes = random.nextFloat() < (who instanceof ZFighterRogue ? ROGUE_ALLIES : GIFTED_ALLIES);
		say(who, Component.translatable("tourney.jaymospowers.alliance." + (yes ? "yes." : "no.") + random.nextInt(2), com.jaymospowers.core.Names.of(player)), WORD_COLOR, SAY_RANGE);
		if (yes) {
			ally(player, who);
			if (who instanceof Mob mob && mob.getTarget() == player) {
				mob.setTarget(null);
			}
		}
		return true;
	}

	private static void ally(LivingEntity a, LivingEntity b) {
		Integer sa = SIDES.get(a.getUUID()), sb = SIDES.get(b.getUUID());
		int side = sa != null ? sa : sb != null ? sb : nextSide++;
		if (sb != null && sb != side) {
			SIDES.replaceAll((id, s) -> s == (int)sb ? side : s);
		}
		SIDES.put(a.getUUID(), side);
		SIDES.put(b.getUUID(), side);
		OFFERS.remove(a.getUUID());
		OFFERS.remove(b.getUUID());
		if (a instanceof ServerPlayer p) {
			p.sendOverlayMessage(Component.translatable("tourney.jaymospowers.alliance.made", b.getDisplayName()));
		}
		if (b instanceof ServerPlayer p) {
			p.sendOverlayMessage(Component.translatable("tourney.jaymospowers.alliance.made", a.getDisplayName()));
		}
	}

	/** Whether {@code a} and {@code b} are on one side (they can't hurt each other). */
	static boolean allied(UUID a, UUID b) {
		Integer sa = SIDES.get(a);
		return sa != null && sa.equals(SIDES.get(b));
	}

	/**
	 * After each change in who is still in ({@code left}): if only one side is left, the alliance is over: a bell, a word
	 * from the crowd, and every one of them is on their own again.
	 */
	static void stillIn(ServerLevel level, BlockPos center, List<UUID> left) {
		if (left.size() < 2 || SIDES.isEmpty()) {
			return;
		}
		Integer side = SIDES.get(left.get(0));
		for (UUID id : left) {
			if (side == null || !side.equals(SIDES.get(id))) {
				return;
			}
		}
		clearAlliances();
		level.playSound(null, center, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 3.0F, 1.2F);
		crowdSays("tourney.jaymospowers.crowd.alliance_over", 2, CHEER_COLOR, 2, null);
		for (UUID id : left) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
			if (player != null) {
				player.sendOverlayMessage(Component.translatable("tourney.jaymospowers.alliance.over"));
			}
		}
	}

	private static void clearAlliances() {
		SIDES.clear();
		OFFERS.clear();
	}

	// ---------------------------------------------------------------- the tick, and small helpers

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!FAMILIES.isEmpty() && now % 10 == 0) {
			familyTick(now);
		}
		Event e = event;
		if (e == null) {
			return;
		}
		if (now % 10 == 0) {
			ceremonyTick(e, now);
		}
		if (now % 20 == 0) {
			crowdTick(e);
		}
		if (e.endAt >= 0L && now >= e.endAt) {
			release(e);
			if (event == e) {
				event = null;
			}
		}
	}

	private static void say(Entity who, Component words, int color, double range) {
		ZFighterKingdoms.say(who, words, color, range);
	}
}
