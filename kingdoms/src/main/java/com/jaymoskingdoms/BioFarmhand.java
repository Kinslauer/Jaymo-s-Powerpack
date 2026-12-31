package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Thralls;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Tinkerer's Children (Andy's Z Fighter beat sheet, TC; his answers of 2026-12-03): one of the Mad Tinkerer's test
 * units that didn't stay scrap. Andy: "A bio built mca who will absorb and evolve as time goes on, and will mention
 * that." An MCA villager of the Bio-built blood ({@link VillagerHeritage#born}), out of every settlement and family tree,
 * that Jaymo's Powers places for a fighter's tale ({@code zf_children}) and that lives by this class's say from then on.
 * <ul>
 * <li><b>Before it's followed</b> ({@link #WILD}): it walks by the road near a farm and stops to watch whoever is at
 * work.</li>
 * <li><b>Its days</b> ({@link #TAILED}, and once left be, {@link #FARM}): by day it works the farm's field, badly at
 * first: it swings at bare soil and pulls green crops as often as ripe ones ({@link #workChance}); each day worked it
 * gets better ({@link Hand#skill}). At dusk it goes home to the little house of scrap it built itself, a lightning rod
 * on top ({@link #house}).</li>
 * <li><b>It absorbs</b> (Andy's pick: downed monsters that come at the farm at night, never people or the farm's
 * animals): a monster downed or crippled near the field at night ({@link BioBuilt#helpless}) it walks out to and takes
 * in, a hand on it, as a Bio-built player does, and its worth grows by the same rule ({@link BioBuilt#worth},
 * {@link BioBuilt#FORM_AT}: 16 for the second form, 48 for Perfect). Its body goes through the three forms
 * ({@link BioBuilt#FORM}, drawn by the client's {@code BioForms}), and it's stronger and bigger with each.</li>
 * <li><b>It mentions it</b>: talk to it ("Talk about work") and it says what it took in lately and what's changing in
 * it; and after each change it hails the one who let it be ({@link Hand#friend}) the next time they pass. It nods to
 * them otherwise.</li>
 * <li><b>Word spreads</b> person to person: the farm's nearest neighbour knows of each change first, and tells whoever
 * they stand by ({@link #spread}); anyone who knows says it to a player who comes near.</li>
 * <li><b>Perfect</b>: still a farmhand, but by night it keeps the farm: it goes for monsters near the field, and buds
 * two small copies of itself when it does ({@link BioBud}, through {@link Thralls}), as a Bio-built player does.</li>
 * <li><b>Harmed</b> by a player or by one of the farm's own people, it leaves the farm for good ({@link #LEAVING}).</li>
 * <li><b>The legion</b> (TC4): when an android legion lays siege to a town near its farm, it comes and turns on the
 * Tinkerer's machines at the end, harder the more it has grown ({@link #turn}).</li>
 * </ul>
 * Jaymo's Powers drives the tale round it (finding it, following it, the Tinkerer's ask) by reflection on this class's
 * public calls.
 */
public final class BioFarmhand {
	/** On it (Powers' tag, listed among Powers' characters so their talk and step come here). */
	public static final String TAG = "jaymospowers_bio_farmhand";
	static final String KIND = "bio_farmhand";

	/** What it's doing with its life. */
	static final int WILD = 0, TAILED = 1, FARM = 2, FOLLOWING = 3, TAKEN = 4, LEAVING = 5;

	/** How often it thinks (ticks). */
	static final int EVERY = 10;
	/** By the road: how far it walks from its spot, how far it sees someone at work. */
	static final double ROAD_ROAM = 10.0, WATCH_RANGE = 16.0;
	/** The field: how far it works from the middle; how near it must be to work a block. */
	static final int FIELD_REACH = 6;
	static final double WORK_NEAR = 2.2;
	/** Its work: the chance of doing it right at first, the more each day of work adds, and each form; the most skill. */
	static final float WORK_FIRST = 0.25F, WORK_PER_SKILL = 0.06F, WORK_PER_FORM = 0.1F, WORK_MOST = 0.95F;
	static final int SKILL_MOST = 10;
	/** The days of work at which its work changes enough to be talked about. */
	static final int[] SKILL_NEWS = {3, 6, 10};
	/** Time of day: it goes home at dusk; night until the grey (ticks of the day). */
	static final long DUSK = 12000L, NIGHT = 13000L, DAWN = 23000L;
	/** At night: how far from the field it looks for monsters; how near it must be to take one in, and how long that takes (ticks). */
	static final double NIGHT_REACH = 24.0, TOUCH = 2.0;
	static final int ABSORB_TICKS = BioBuilt.ABSORB_TICKS;
	/** Lately taken in: how many it remembers. */
	static final int LATELY = 3;
	/** Its health and blow by form, and its size (a share added) by form. */
	static final double[] HEALTH = {20.0, 30.0, 40.0}, BLOW = {3.0, 5.0, 8.0};
	/** Perfect: how near the field it keeps; how near it must be to strike; its buds' wait (ticks). */
	static final double GUARD_REACH = 20.0, STRIKE = 2.4;
	static final int STRIKE_EVERY = 20, BUD_WAIT = 20 * 30;
	/** Its friend: nodded to within this; hailed with news within this (and once a change). */
	static final double NOD_NEAR = 6.0, HAIL_NEAR = 10.0;
	static final int NOD_AGAIN = 20 * 30;
	/** Word of it: passed on this often (ticks) to someone this near; told to a player this near; at most this many know. */
	static final int SPREAD_EVERY = 200;
	static final double SPREAD_NEAR = 6.0, TELL_NEAR = 5.0;
	static final int KNOWERS = 48, TOLD_BY = 3;
	/** Its family: a villager this near the field. */
	static final double FAMILY_NEAR = 48.0;
	/** Following: it keeps this near; leaving: it's gone this far from the field with nobody near. */
	static final double KEEP_NEAR = 3.0, GONE_FAR = 64.0, GONE_UNSEEN = 24.0;
	/** The legion: farms this near a besieged town's seat send theirs; how far off it's set down at the line. */
	static final double LEGION_NEAR = 320.0;
	/** Its blows on the legion's machines when it turns, as many times its own blow as its form. */
	static final double[] TURN = {1.5, 2.25, 3.0};
	private static final DustParticleOptions NODE = new DustParticleOptions(0xE8A23C, 0.8F);

	/** What it is: its farm (the field's middle, its house, its spot by the road), what it's doing, its growth, its friend. */
	record Hand(BlockPos field, BlockPos house, BlockPos road, int phase, int worth, int skill, long workDay, List<String> lately, int change,
		String news, Optional<UUID> friend, Optional<UUID> follow, Optional<UUID> caller) {
		static final Codec<Hand> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("field").forGetter(Hand::field),
			BlockPos.CODEC.fieldOf("house").forGetter(Hand::house),
			BlockPos.CODEC.fieldOf("road").forGetter(Hand::road),
			Codec.INT.fieldOf("phase").forGetter(Hand::phase),
			Codec.INT.optionalFieldOf("worth", 0).forGetter(Hand::worth),
			Codec.INT.optionalFieldOf("skill", 0).forGetter(Hand::skill),
			Codec.LONG.optionalFieldOf("work_day", -1L).forGetter(Hand::workDay),
			Codec.STRING.listOf().optionalFieldOf("lately", List.of()).forGetter(Hand::lately),
			Codec.INT.optionalFieldOf("change", 0).forGetter(Hand::change),
			Codec.STRING.optionalFieldOf("news", "").forGetter(Hand::news),
			UUIDUtil.CODEC.optionalFieldOf("friend").forGetter(Hand::friend),
			UUIDUtil.CODEC.optionalFieldOf("follow").forGetter(Hand::follow),
			UUIDUtil.CODEC.optionalFieldOf("caller").forGetter(Hand::caller)).apply(i, Hand::new));

		Hand phase(int p) {
			return new Hand(this.field, this.house, this.road, p, this.worth, this.skill, this.workDay, this.lately, this.change, this.news,
				this.friend, this.follow, this.caller);
		}

		Hand grown(int w, List<String> l) {
			return new Hand(this.field, this.house, this.road, this.phase, w, this.skill, this.workDay, l, this.change, this.news, this.friend,
				this.follow, this.caller);
		}

		Hand worked(int s, long day) {
			return new Hand(this.field, this.house, this.road, this.phase, this.worth, s, day, this.lately, this.change, this.news, this.friend,
				this.follow, this.caller);
		}

		Hand changed(String key) {
			return new Hand(this.field, this.house, this.road, this.phase, this.worth, this.skill, this.workDay, this.lately, this.change + 1, key,
				this.friend, this.follow, this.caller);
		}

		Hand people(Optional<UUID> f, Optional<UUID> fol, Optional<UUID> c) {
			return new Hand(this.field, this.house, this.road, this.phase, this.worth, this.skill, this.workDay, this.lately, this.change, this.news,
				f, fol, c);
		}
	}

	/** On it: what it is. Saved. */
	static final AttachmentType<Hand> HAND = AttachmentRegistry.create(JaymosKingdoms.id("bio_farmhand"),
		builder -> builder.persistent(Hand.CODEC));

	/** Those in the world now. */
	private static final Set<PathfinderMob> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Still and staring until (game time): it saw someone following it. */
	private static final Map<UUID, Long> SPOOKED = new HashMap<>();
	/** What it's working at or taking in, and since when. */
	private static final Map<UUID, BlockPos> WORKING = new HashMap<>();
	private static final Map<UUID, LivingEntity> ABSORBING = new HashMap<>();
	private static final Map<UUID, Integer> HELD = new HashMap<>();
	/** Its next blow and next budding (game time). */
	private static final Map<UUID, Long> NEXT_BLOW = new HashMap<>(), NEXT_BUD = new HashMap<>();
	/** When it last nodded to whom, and the change each friend has been hailed with. */
	private static final Map<UUID, Long> NODDED = new HashMap<>();
	private static final Map<UUID, Integer> HAILED = new HashMap<>();
	/** Who it walks to (being taken in). */
	private static final Map<UUID, Entity> TAKEN_TO = new HashMap<>();
	/** The legion's machines it goes for (by farmhand), and how long it's at them. */
	private static final Map<UUID, Set<UUID>> TURNED = new HashMap<>();

	/** Word of it going round: the news, who knows it, and which players heard it from whom (how many times). */
	private static final class Word {
		final String key;
		final Set<UUID> knowers = new HashSet<>();
		final Map<UUID, Integer> heard = new HashMap<>();
		final Set<String> told = new HashSet<>();

		Word(String key) {
			this.key = key;
		}
	}

	private static final Map<UUID, Word> WORD = new HashMap<>();

	private BioFarmhand() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("bio farmhand attachment: {}", HAND);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob && entity.entityTags().contains(TAG)) {
				LOADED.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob) {
				LOADED.remove(mob);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(BioFarmhand::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> harmed(entity, source));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LOADED.clear();
			SPOOKED.clear();
			WORKING.clear();
			ABSORBING.clear();
			HELD.clear();
			NEXT_BLOW.clear();
			NEXT_BUD.clear();
			NODDED.clear();
			HAILED.clear();
			TAKEN_TO.clear();
			TURNED.clear();
			WORD.clear();
		});
	}

	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	private static @Nullable Hand hand(Entity e) {
		return e.getAttached(HAND);
	}

	// ---- Powers' calls -------------------------------------------------------------------------------------------------

	/**
	 * Called by Powers (reflection): the test unit for a fighter's tale, at {@code road} (by the road near the farm whose
	 * field's middle is {@code field}), its scrap house built for real at {@code house} (the 4 by 4's corner, on the
	 * ground). Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, BlockPos field, BlockPos road, BlockPos house) {
		if (!McaCompat.LOADED) {
			return null;
		}
		BlockPos inside = house(level, house);
		RandomSource random = level.getRandom();
		PathfinderMob unit = McaBridge.farmhand(level, Vec3.atBottomCenterOf(road), random.nextFloat() * 360.0F, random.nextBoolean(), inside);
		if (unit == null) {
			return null;
		}
		VillagerHeritage.born(unit, Heritage.Kind.BIOBUILT, null);
		unit.setAttached(HAND, new Hand(field, inside, road, WILD, 0, 0, -1L, List.of(), 0, "", Optional.empty(), Optional.empty(),
			Optional.empty()));
		unit.setAttached(BioBuilt.FORM, 0);
		body(unit, 0);
		LOADED.add(unit);
		return unit;
	}

	/** Called by Powers: it's being followed now (its days begin: the field, and home at dusk). */
	public static void tailed(Entity unit) {
		Hand h = hand(unit);
		if (h != null && h.phase() == WILD) {
			unit.setAttached(HAND, h.phase(TAILED));
		}
	}

	/** Called by Powers: it saw {@code by} following it: it stops still and stares for {@code ticks}. */
	public static void spooked(Entity unit, Player by, int ticks) {
		SPOOKED.put(unit.getUUID(), unit.level().getGameTime() + ticks);
		if (unit instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(by);
		}
	}

	/** Called by Powers: whether it's at home in its house (inside, by night or about to be). */
	public static boolean home(Entity unit) {
		Hand h = hand(unit);
		return h != null && unit.blockPosition().distSqr(h.house()) <= 2.0 && time(unit.level()) >= DUSK;
	}

	/** Called by Powers: its house (inside), or null. */
	public static @Nullable BlockPos houseOf(Entity unit) {
		Hand h = hand(unit);
		return h == null ? null : h.house();
	}

	/** Called by Powers: a friendly hail from {@code player} makes it follow them now. */
	public static void callable(Entity unit, UUID player) {
		Hand h = hand(unit);
		if (h != null) {
			unit.setAttached(HAND, h.people(h.friend(), h.follow(), Optional.of(player)));
		}
	}

	/** Called by Powers: who it follows, or null. */
	public static @Nullable UUID following(Entity unit) {
		Hand h = hand(unit);
		return h == null || h.phase() != FOLLOWING ? null : h.follow().orElse(null);
	}

	/** Called by Powers: it walks to {@code to} (the Tinkerer, come for it). */
	public static void taken(Entity unit, Entity to) {
		Hand h = hand(unit);
		if (h != null) {
			unit.setAttached(HAND, h.phase(TAKEN));
			TAKEN_TO.put(unit.getUUID(), to);
		}
	}

	/** Called by Powers: let be. It's the farm's from now on, and {@code friend}'s friend. */
	public static void settle(Entity unit, UUID friend) {
		Hand h = hand(unit);
		if (h != null) {
			unit.setAttached(HAND, h.phase(FARM).people(Optional.of(friend), Optional.empty(), Optional.empty()));
		}
	}

	/** Called by Powers: its form (0 to 2). */
	public static int formOf(Entity unit) {
		return BioBuilt.form(unit);
	}

	/**
	 * Called by Powers (an android legion's siege, as its tyrant lands): every farmhand of a farm within
	 * {@link #LEGION_NEAR} of {@code seat} comes to the line and goes for the legion's machines ({@code foes}). How many came.
	 */
	public static int turn(ServerLevel level, BlockPos seat, double line, List<UUID> foes) {
		int came = 0;
		for (PathfinderMob unit : List.copyOf(LOADED)) {
			Hand h = hand(unit);
			if (h == null || unit.level() != level || h.phase() != FARM || h.field().distSqr(seat) > LEGION_NEAR * LEGION_NEAR) {
				continue;
			}
			if (unit.distanceToSqr(Vec3.atCenterOf(seat)) > (line + 16.0) * (line + 16.0)) {
				// (it comes at a run: set down at the line on its farm's side)
				Vec3 dir = Vec3.atCenterOf(h.field()).subtract(Vec3.atCenterOf(seat)).normalize();
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					BlockPos.containing(seat.getX() + dir.x * line, seat.getY(), seat.getZ() + dir.z * line));
				unit.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
			}
			TURNED.put(unit.getUUID(), new HashSet<>(foes));
			level.sendParticles(NODE, unit.getX(), unit.getY(0.6), unit.getZ(), 30, 0.4, 0.6, 0.4, 0.05);
			level.playSound(null, unit.getX(), unit.getY(), unit.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.NEUTRAL, 1.0F, 0.7F);
			Speech.say(level, unit, Component.translatable("farmhand.jaymoskingdoms.legion.turn." + BioBuilt.form(unit)), Speech.GOLD, 32.0);
			came++;
		}
		return came;
	}

	// ---- the talk -------------------------------------------------------------------------------------------------------

	/** "Talk about work" with it: what it took in lately and what's changing (the talk box opens only when you open it). */
	static void talk(ServerPlayer player, LivingEntity unit) {
		Hand h = hand(unit);
		if (h == null) {
			return;
		}
		if (h.phase() == WILD || h.phase() == TAILED) {
			// (it doesn't talk yet: it watches you)
			Speech.tell(player.level(), unit, player, Component.translatable("farmhand.jaymoskingdoms.talk.wild"), Speech.WHITE);
			return;
		}
		int form = BioBuilt.form(unit);
		Component lately = h.lately().isEmpty() ? Component.translatable("farmhand.jaymoskingdoms.talk.nothing_lately")
			: Component.translatable("farmhand.jaymoskingdoms.talk.lately", names(h.lately()));
		Component growing = form + 1 < BioBuilt.FORM_AT.length
			? Component.translatable("farmhand.jaymoskingdoms.talk.growing." + form + "." + growth(h, form))
			: Component.translatable("farmhand.jaymoskingdoms.talk.perfect");
		Component work = Component.translatable("farmhand.jaymoskingdoms.talk.work." + Math.min(3, h.skill() / 3));
		Component words = Component.translatable("farmhand.jaymoskingdoms.talk.form." + form, lately, growing, work);
		ZFighterFolk.ask(player, unit, words, List.of(Component.translatable("farmhand.jaymoskingdoms.talk.ok")), List.of(true), pick -> {
		});
	}

	/** How near the next form it is, 0 (far) to 2 (near). */
	private static int growth(Hand h, int form) {
		int from = BioBuilt.FORM_AT[form], to = BioBuilt.FORM_AT[form + 1];
		float k = (float)(h.worth() - from) / Math.max(1, to - from);
		return k < 0.34F ? 0 : k < 0.75F ? 1 : 2;
	}

	private static Component names(List<String> lately) {
		Component out = Component.empty();
		for (int i = 0; i < lately.size(); i++) {
			if (i > 0) {
				out = Component.empty().append(out).append(Component.literal(i == lately.size() - 1 ? " and " : ", "));
			}
			out = Component.empty().append(out).append(Component.translatable(lately.get(i)));
		}
		return out;
	}

	/** A hail from {@code player}: friendly, from the one it's been told to go with, and it follows them. True if it was answered. */
	static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		Hand h = is(mob) ? hand(mob) : null;
		if (h == null) {
			return false;
		}
		if (act.topic == Hails.Topic.FRIENDLY && h.caller().isPresent() && h.caller().get().equals(player.getUUID())
			&& (h.phase() == WILD || h.phase() == TAILED)) {
			mob.setAttached(HAND, h.phase(FOLLOWING).people(h.friend(), Optional.of(player.getUUID()), Optional.empty()));
			mob.getLookControl().setLookAt(player);
			Speech.tell(level, mob, player, Component.translatable("farmhand.jaymoskingdoms.follows"), Speech.WHITE);
			return true;
		}
		if (h.phase() == WILD || h.phase() == TAILED) {
			// (it doesn't answer: it looks, and goes on)
			mob.getLookControl().setLookAt(player);
			return true;
		}
		return false;
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (LOADED.isEmpty()) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (PathfinderMob unit : List.copyOf(LOADED)) {
			if (!unit.isAlive() || unit.isRemoved() || !(unit.level() instanceof ServerLevel level)) {
				LOADED.remove(unit);
				continue;
			}
			Hand h = hand(unit);
			if (h == null) {
				continue;
			}
			LivingEntity held = ABSORBING.get(unit.getUUID());
			if (held != null) {
				absorbing(level, unit, h, held);
				continue;
			}
			if ((now + unit.getId()) % EVERY != 0) {
				continue;
			}
			think(level, unit, h, now);
		}
		if (now % SPREAD_EVERY == 0) {
			spread(server);
		}
	}

	private static void think(ServerLevel level, PathfinderMob unit, Hand h, long now) {
		Long spooked = SPOOKED.get(unit.getUUID());
		if (spooked != null) {
			if (now < spooked) {
				unit.getNavigation().stop();
				Player near = level.getNearestPlayer(unit, 24.0);
				if (near != null) {
					unit.getLookControl().setLookAt(near);
				}
				return;
			}
			SPOOKED.remove(unit.getUUID());
		}
		if (!TURNED.isEmpty() && turned(level, unit, now)) {
			return;
		}
		long time = time(level);
		switch (h.phase()) {
			case WILD -> road(level, unit, h);
			case TAILED, FARM -> day(level, unit, h, time, now);
			case FOLLOWING -> follow(level, unit, h);
			case TAKEN -> {
				Entity to = TAKEN_TO.get(unit.getUUID());
				if (to != null && to.isAlive() && unit.distanceToSqr(to) > TOUCH * TOUCH) {
					unit.getNavigation().moveTo(to, 0.55);
				} else if (to != null) {
					unit.getNavigation().stop();
					unit.getLookControl().setLookAt(to);
				}
			}
			case LEAVING -> leaving(level, unit, h);
			default -> {
			}
		}
		if (h.phase() == FARM) {
			friend(level, unit, h, now);
		}
	}

	/** By the road: a slow walk about its spot, stopping to watch someone at work. */
	private static void road(ServerLevel level, PathfinderMob unit, Hand h) {
		RandomSource random = level.getRandom();
		Villager working = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, unit.getBoundingBox().inflate(WATCH_RANGE), v -> v != unit && v.isAlive() && !is(v))) {
			working = v;
			break;
		}
		if (working != null && random.nextFloat() < 0.6F) {
			unit.getNavigation().stop();
			unit.getLookControl().setLookAt(working);
			return;
		}
		if (unit.getNavigation().isDone() && random.nextFloat() < 0.15F) {
			BlockPos to = h.road().offset(random.nextInt((int)ROAD_ROAM * 2 + 1) - (int)ROAD_ROAM, 0, random.nextInt((int)ROAD_ROAM * 2 + 1) - (int)ROAD_ROAM);
			to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, to);
			unit.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.45);
		}
	}

	/** Its day: the field by day, home at dusk, and the night's work. */
	private static void day(ServerLevel level, PathfinderMob unit, Hand h, long time, long now) {
		if (time >= DUSK) {
			if (time >= NIGHT && time < DAWN && night(level, unit, h, now)) {
				return;
			}
			// home: into its house, and stand there
			if (unit.blockPosition().distSqr(h.house()) > 1.0) {
				unit.getNavigation().moveTo(h.house().getX() + 0.5, h.house().getY(), h.house().getZ() + 0.5, 0.5);
			} else {
				unit.getNavigation().stop();
			}
			return;
		}
		work(level, unit, h, now);
	}

	/** By day: the field's work, done as well as it knows how. */
	private static void work(ServerLevel level, PathfinderMob unit, Hand h, long now) {
		RandomSource random = level.getRandom();
		BlockPos at = WORKING.get(unit.getUUID());
		if (at == null) {
			at = soil(level, h.field(), random);
			if (at == null) {
				// (no farmland left to work: it stands at the field's edge and watches)
				unit.getNavigation().moveTo(h.field().getX() + 0.5, h.field().getY(), h.field().getZ() + 0.5, 0.5);
				return;
			}
			WORKING.put(unit.getUUID(), at);
		}
		Vec3 spot = Vec3.atBottomCenterOf(at.above());
		if (unit.position().distanceTo(spot) > WORK_NEAR) {
			unit.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.5);
			return;
		}
		unit.getNavigation().stop();
		unit.getLookControl().setLookAt(spot.x, spot.y, spot.z);
		unit.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		WORKING.remove(unit.getUUID());
		BlockPos crop = at.above();
		BlockState state = level.getBlockState(crop);
		boolean right = random.nextFloat() < workChance(unit, h);
		if (state.getBlock() instanceof CropBlock cropBlock) {
			if (cropBlock.isMaxAge(state) && right) {
				// ripe, and taken right: the crop's drops, and the seed back in
				Block.dropResources(state, level, crop);
				level.setBlockAndUpdate(crop, cropBlock.getStateForAge(0));
			} else if (!cropBlock.isMaxAge(state) && !right) {
				// (badly: a green one pulled and put back, its growing lost)
				level.levelEvent(2001, crop, Block.getId(state));
				level.setBlockAndUpdate(crop, cropBlock.getStateForAge(0));
			}
		} else if (state.isAir() && right && level.getBlockState(at).is(Blocks.FARMLAND)) {
			// bare tilled soil: sown with what the field grows most
			BlockState seed = commonest(level, h.field());
			if (seed != null) {
				level.setBlockAndUpdate(crop, seed);
			}
		}
		// a day of work counted
		long day = Math.floorDiv(level.getOverworldClockTime(), 24000L);
		if (day != h.workDay() && h.skill() < SKILL_MOST) {
			int skill = h.skill() + 1;
			Hand next = h.worked(skill, day);
			for (int i = 0; i < SKILL_NEWS.length; i++) {
				if (skill == SKILL_NEWS[i] && next.phase() == FARM) {
					next = news(level, unit, next, "work." + i);
				}
			}
			unit.setAttached(HAND, next);
		} else if (day != h.workDay()) {
			unit.setAttached(HAND, h.worked(h.skill(), day));
		}
	}

	/** The chance it does a piece of work right. */
	static float workChance(Entity unit, Hand h) {
		return Math.min(WORK_MOST, WORK_FIRST + WORK_PER_SKILL * h.skill() + WORK_PER_FORM * BioBuilt.form(unit));
	}

	/** A piece of the field to work: farmland near its middle. */
	private static @Nullable BlockPos soil(ServerLevel level, BlockPos field, RandomSource random) {
		for (int tries = 0; tries < 12; tries++) {
			BlockPos at = field.offset(random.nextInt(FIELD_REACH * 2 + 1) - FIELD_REACH, 0, random.nextInt(FIELD_REACH * 2 + 1) - FIELD_REACH);
			for (int dy = 2; dy >= -2; dy--) {
				if (level.getBlockState(at.above(dy)).is(Blocks.FARMLAND)) {
					return at.above(dy);
				}
			}
		}
		return null;
	}

	/** The crop the field grows most, newly sown; null if none. */
	private static @Nullable BlockState commonest(ServerLevel level, BlockPos field) {
		Map<Block, Integer> count = new HashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(field.offset(-FIELD_REACH, -2, -FIELD_REACH), field.offset(FIELD_REACH, 2, FIELD_REACH))) {
			BlockState s = level.getBlockState(pos);
			if (s.getBlock() instanceof CropBlock) {
				count.merge(s.getBlock(), 1, Integer::sum);
			}
		}
		return count.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey() instanceof CropBlock c ? c.getStateForAge(0) : null)
			.orElse(null);
	}

	/** At night: a downed monster near the field is taken in; and (Perfect) the farm is kept. True if it's at it. */
	private static boolean night(ServerLevel level, PathfinderMob unit, Hand h, long now) {
		AABB round = new AABB(h.field()).inflate(NIGHT_REACH);
		LivingEntity downed = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, round, e -> takes(e))) {
			double d = e.distanceToSqr(unit);
			if (d < best) {
				best = d;
				downed = e;
			}
		}
		if (downed != null) {
			if (best <= TOUCH * TOUCH) {
				ABSORBING.put(unit.getUUID(), downed);
				HELD.put(unit.getUUID(), 0);
				unit.getNavigation().stop();
			} else {
				unit.getNavigation().moveTo(downed, 0.6);
			}
			return true;
		}
		if (BioBuilt.form(unit) < BioBuilt.FORM_AT.length - 1) {
			return false;
		}
		// (Perfect) it keeps the farm: the nearest monster on its feet near the field
		LivingEntity foe = null;
		best = GUARD_REACH * GUARD_REACH;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(h.field()).inflate(GUARD_REACH),
			e -> e instanceof Enemy && e.isAlive() && !BioBuilt.helpless(e) && !(e instanceof Player))) {
			double d = e.distanceToSqr(Vec3.atCenterOf(h.field()));
			if (d < best) {
				best = d;
				foe = e;
			}
		}
		if (foe == null) {
			return false;
		}
		fight(level, unit, foe, BLOW[BioBuilt.form(unit)], now);
		Long bud = NEXT_BUD.get(unit.getUUID());
		if ((bud == null || now >= bud) && Thralls.count(unit.getUUID()) < BioBuilt.BUDS) {
			NEXT_BUD.put(unit.getUUID(), now + BUD_WAIT);
			bud(level, unit, foe);
		}
		return true;
	}

	/** Whether it may take {@code e} in: a monster, downed or crippled, not too big, of no blood it lacks (never a person or an animal). */
	private static boolean takes(LivingEntity e) {
		return e instanceof Enemy && e.isAlive() && !(e instanceof Player) && !(e instanceof Villager) && !(e instanceof Folk) && BioBuilt.helpless(e)
			&& !BioBuilt.alien(e) && e.getMaxHealth() <= BioBuilt.ABSORB_MAX_HEALTH;
	}

	/** Taking one in: a hand on it, pulses through them both, and it shrinks away; a blow on it breaks it off. */
	private static void absorbing(ServerLevel level, PathfinderMob unit, Hand h, LivingEntity foe) {
		int held = HELD.merge(unit.getUUID(), 1, Integer::sum);
		if (!foe.isAlive() || foe.isRemoved() || unit.distanceToSqr(foe) > (TOUCH + 1.0) * (TOUCH + 1.0) || unit.hurtTime > 0) {
			ABSORBING.remove(unit.getUUID());
			HELD.remove(unit.getUUID());
			return;
		}
		unit.getLookControl().setLookAt(foe);
		if (held % 10 == 0) {
			unit.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.sendParticles(NODE, foe.getX(), foe.getY(0.5), foe.getZ(), 6, 0.3, 0.3, 0.3, 0.02);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.6F, 0.5F);
		}
		if (held < ABSORB_TICKS) {
			return;
		}
		ABSORBING.remove(unit.getUUID());
		HELD.remove(unit.getUUID());
		level.sendParticles(NODE, foe.getX(), foe.getY(0.5), foe.getZ(), 24, 0.35, 0.5, 0.35, 0.04);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.0F, 0.5F);
		List<String> lately = new ArrayList<>(h.lately());
		lately.addFirst(foe.getType().getDescriptionId());
		while (lately.size() > LATELY) {
			lately.removeLast();
		}
		int worth = h.worth() + BioBuilt.worth(foe);
		foe.discard();
		unit.heal(Math.min(BioBuilt.ABSORB_HEAL_MAX, foe.getMaxHealth() * BioBuilt.ABSORB_HEAL_SHARE));
		Hand next = h.grown(worth, List.copyOf(lately));
		int was = BioBuilt.form(unit), now = BioBuilt.formFor(worth);
		if (now > was) {
			unit.setAttached(BioBuilt.FORM, now);
			body(unit, now);
			level.sendParticles(NODE, unit.getX(), unit.getY(0.5), unit.getZ(), 60, 0.5, 0.8, 0.5, 0.08);
			level.playSound(null, unit.getX(), unit.getY(), unit.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.NEUTRAL, 1.2F, 0.6F);
			next = news(level, unit, next, "form." + now);
		}
		unit.setAttached(HAND, next);
	}

	/** Its body for {@code form}: health, blow and size. */
	private static void body(PathfinderMob unit, int form) {
		AttributeInstance health = unit.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH[form]);
			unit.setHealth(unit.getMaxHealth());
		}
		AttributeInstance scale = unit.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(1.0 + BioBuilt.SIZE[form]);
		}
	}

	/** A blow at {@code foe} when near enough, else a step to it. */
	private static void fight(ServerLevel level, PathfinderMob unit, LivingEntity foe, double blow, long now) {
		if (unit.distanceToSqr(foe) > STRIKE * STRIKE) {
			unit.getNavigation().moveTo(foe, 0.7);
			return;
		}
		unit.getNavigation().stop();
		unit.getLookControl().setLookAt(foe);
		Long next = NEXT_BLOW.get(unit.getUUID());
		if (next != null && now < next) {
			return;
		}
		NEXT_BLOW.put(unit.getUUID(), now + STRIKE_EVERY);
		unit.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		foe.hurtServer(level, level.damageSources().mobAttack(unit), (float)blow);
		// (a Bio-built's blows drain a little back)
		unit.heal((float)Math.min(BioBuilt.DRAIN_MAX, blow * BioBuilt.DRAIN[BioBuilt.form(unit)]));
	}

	/** Two small copies of it, for the fight at hand (weak, short-lived; risen through {@link Thralls}). */
	private static void bud(ServerLevel level, PathfinderMob unit, LivingEntity foe) {
		for (int i = Thralls.count(unit.getUUID()); i < BioBuilt.BUDS; i++) {
			Vec3 at = Sorcery.groundNear(level, unit);
			Mob copy = Thralls.raise(level, BioBud.TYPE, at, -1, unit.getUUID(), false, BioBuilt.BUD_LIFE, foe);
			if (copy == null) {
				continue;
			}
			copy.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			copy.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			copy.getAttribute(Attributes.SCALE).setBaseValue(BioBud.SIZE);
			copy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(BioBuilt.BUD_HEALTH);
			copy.setHealth(BioBuilt.BUD_HEALTH);
			copy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(BioBuilt.BUD_DAMAGE);
			copy.setCustomName(Component.translatable("entity.jaymoskingdoms.bio_bud", unit.getDisplayName()));
			level.sendParticles(NODE, at.x, at.y + 0.5, at.z, 16, 0.3, 0.4, 0.3, 0.04);
		}
		unit.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, unit.getX(), unit.getY(), unit.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.NEUTRAL, 1.0F, 0.7F);
	}

	/** Going with the one it follows: it keeps near them. */
	private static void follow(ServerLevel level, PathfinderMob unit, Hand h) {
		ServerPlayer leader = h.follow().map(id -> level.getServer().getPlayerList().getPlayer(id)).orElse(null);
		if (leader == null || leader.level() != level) {
			unit.getNavigation().stop();
			return;
		}
		if (unit.distanceToSqr(leader) > KEEP_NEAR * KEEP_NEAR) {
			unit.getNavigation().moveTo(leader, 0.6);
		} else {
			unit.getNavigation().stop();
			unit.getLookControl().setLookAt(leader);
		}
	}

	/** Gone from the farm for good: it walks off, and is gone once far away with nobody near. */
	private static void leaving(ServerLevel level, PathfinderMob unit, Hand h) {
		Vec3 away = unit.position().subtract(Vec3.atCenterOf(h.field()));
		if (away.horizontalDistance() >= GONE_FAR && level.getNearestPlayer(unit, GONE_UNSEEN) == null) {
			unit.discard();
			return;
		}
		if (unit.getNavigation().isDone()) {
			Vec3 dir = away.horizontalDistance() < 0.1 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(away.x, 0.0, away.z).normalize();
			Vec3 to = unit.position().add(dir.scale(16.0));
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to));
			unit.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.55);
		}
	}

	/** The legion: it goes for the Tinkerer's machines it was set on. True while there are any left. */
	private static boolean turned(ServerLevel level, PathfinderMob unit, long now) {
		Set<UUID> foes = TURNED.get(unit.getUUID());
		if (foes == null) {
			return false;
		}
		LivingEntity foe = null;
		double best = Double.MAX_VALUE;
		for (UUID id : List.copyOf(foes)) {
			if (!(level.getEntity(id) instanceof LivingEntity e) || !e.isAlive()) {
				foes.remove(id);
				continue;
			}
			double d = e.distanceToSqr(unit);
			if (d < best) {
				best = d;
				foe = e;
			}
		}
		if (foe == null) {
			TURNED.remove(unit.getUUID());
			return false;
		}
		int form = BioBuilt.form(unit);
		fight(level, unit, foe, BLOW[form] * TURN[form], now);
		if (form == BioBuilt.FORM_AT.length - 1) {
			Long bud = NEXT_BUD.get(unit.getUUID());
			if ((bud == null || now >= bud) && Thralls.count(unit.getUUID()) < BioBuilt.BUDS) {
				NEXT_BUD.put(unit.getUUID(), now + BUD_WAIT);
				bud(level, unit, foe);
			}
		}
		return true;
	}

	// ---- its friend, and word of it -----------------------------------------------------------------------------------

	/** The one who let it be, passing: hailed with what's changed since they last passed, or else a nod. */
	private static void friend(ServerLevel level, PathfinderMob unit, Hand h, long now) {
		ServerPlayer friend = h.friend().map(id -> level.getServer().getPlayerList().getPlayer(id)).orElse(null);
		if (friend == null || friend.level() != level || !unit.hasLineOfSight(friend)) {
			return;
		}
		double d = unit.distanceTo(friend);
		int seen = HAILED.getOrDefault(unit.getUUID(), 0);
		if (d <= HAIL_NEAR && h.change() > seen && !h.news().isEmpty()) {
			HAILED.put(unit.getUUID(), h.change());
			unit.getLookControl().setLookAt(friend);
			Speech.tell(level, unit, friend, Component.translatable("farmhand.jaymoskingdoms.hail." + h.news()), Speech.WHITE);
			return;
		}
		Long nodded = NODDED.get(unit.getUUID());
		if (nodded != null && now - nodded <= EVERY) {
			// (the nod's end: its look comes back up to them)
			unit.getLookControl().setLookAt(friend);
		} else if (d <= NOD_NEAR && (nodded == null || now - nodded >= NOD_AGAIN)) {
			NODDED.put(unit.getUUID(), now);
			// a nod: its look dips to their feet, and comes back up next time it looks
			unit.getLookControl().setLookAt(friend.getX(), friend.getY(), friend.getZ());
		}
	}

	/** Something changed in it: counted, told to its friend next time they pass, and the word starts with its nearest neighbour. */
	private static Hand news(ServerLevel level, PathfinderMob unit, Hand h, String key) {
		Hand next = h.changed(key);
		if (next.phase() != FARM) {
			return next;
		}
		Word word = new Word(key);
		Villager first = null;
		double best = FAMILY_NEAR * FAMILY_NEAR;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(h.field()).inflate(FAMILY_NEAR), v -> v.isAlive() && !v.isBaby() && !is(v))) {
			double d = v.distanceToSqr(Vec3.atCenterOf(h.field()));
			if (d < best) {
				best = d;
				first = v;
			}
		}
		if (first != null) {
			word.knowers.add(first.getUUID());
		}
		WORD.put(unit.getUUID(), word);
		return next;
	}

	/** Word passes person to person: each who knows tells one more near them, and says it to any player who comes close. */
	private static void spread(MinecraftServer server) {
		if (WORD.isEmpty()) {
			return;
		}
		RandomSource random = server.overworld().getRandom();
		for (Map.Entry<UUID, Word> entry : WORD.entrySet()) {
			Word word = entry.getValue();
			for (ServerLevel level : server.getAllLevels()) {
				List<UUID> knew = List.copyOf(word.knowers);
				for (UUID id : knew) {
					if (!(level.getEntity(id) instanceof Villager teller) || !teller.isAlive()) {
						continue;
					}
					if (word.knowers.size() < KNOWERS) {
						for (Villager other : level.getEntitiesOfClass(Villager.class, teller.getBoundingBox().inflate(SPREAD_NEAR),
							v -> v != teller && v.isAlive() && !v.isBaby() && !is(v) && !word.knowers.contains(v.getUUID()))) {
							word.knowers.add(other.getUUID());
							break;
						}
					}
					ServerPlayer near = level.getNearestPlayer(teller, TELL_NEAR) instanceof ServerPlayer p ? p : null;
					if (near == null || word.heard.getOrDefault(near.getUUID(), 0) >= TOLD_BY || !word.told.add(near.getUUID() + "|" + id)) {
						continue;
					}
					word.heard.merge(near.getUUID(), 1, Integer::sum);
					Speech.tell(level, teller, near, Component.translatable("farmhand.jaymoskingdoms.word." + word.key + "." + random.nextInt(2)),
						Speech.WHITE);
				}
			}
		}
	}

	/** Harmed by a player, or by one of the farm's own people: it leaves the farm for good. */
	private static void harmed(LivingEntity entity, DamageSource source) {
		if (!is(entity) || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		Hand h = hand(entity);
		if (h == null || h.phase() != FARM) {
			return;
		}
		Entity by = source.getEntity();
		boolean family = by instanceof Villager v && !is(v) && v.blockPosition().distSqr(h.field()) <= FAMILY_NEAR * FAMILY_NEAR;
		if (!(by instanceof Player) && !family) {
			return;
		}
		entity.setAttached(HAND, h.phase(LEAVING).changed("left"));
		if (by instanceof ServerPlayer player) {
			Speech.tell(level, entity, player, Component.translatable("farmhand.jaymoskingdoms.leaves"), Speech.WHITE);
		}
		Word word = new Word("left");
		Villager first = level.getEntitiesOfClass(Villager.class, new AABB(h.field()).inflate(FAMILY_NEAR), v -> v.isAlive() && !v.isBaby() && !is(v))
			.stream().findFirst().orElse(null);
		if (first != null) {
			word.knowers.add(first.getUUID());
		}
		WORD.put(entity.getUUID(), word);
	}

	// ---- its house ------------------------------------------------------------------------------------------------------

	/**
	 * Its house of scrap, about 4 by 4 with {@code corner} its north-west corner on the ground: walls of whatever it found
	 * (cobble, mossy stone, old planks, iron bars for a window, a weathered copper sheet), a door hole facing south, a flat
	 * roof and a lightning rod on top. The spot inside where it stands is returned.
	 */
	static BlockPos house(ServerLevel level, BlockPos corner) {
		RandomSource random = level.getRandom();
		BlockState[] scrap = {Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), Blocks.SPRUCE_PLANKS.defaultBlockState(),
			Blocks.OAK_PLANKS.defaultBlockState(), Blocks.COPPER_BLOCK.waxed().weathered().defaultBlockState(), Blocks.CUT_COPPER.waxed().exposed().defaultBlockState()};
		for (int x = 0; x < 4; x++) {
			for (int z = 0; z < 4; z++) {
				BlockPos floor = corner.offset(x, -1, z);
				if (!level.getBlockState(floor).isSolid()) {
					level.setBlockAndUpdate(floor, Blocks.COBBLESTONE.defaultBlockState());
				}
				boolean wall = x == 0 || x == 3 || z == 0 || z == 3;
				for (int y = 0; y < 3; y++) {
					BlockPos pos = corner.offset(x, y, z);
					BlockState set = Blocks.AIR.defaultBlockState();
					if (wall) {
						boolean door = z == 3 && (x == 1 || x == 2) && y < 2;
						boolean window = y == 1 && (x == 0 || x == 3) && (z == 1 || z == 2);
						set = door ? Blocks.AIR.defaultBlockState() : window ? Blocks.IRON_BARS.defaultBlockState() : scrap[random.nextInt(scrap.length)];
					}
					level.setBlockAndUpdate(pos, set);
				}
				// the roof: rusted slabs of whatever came to hand
				level.setBlockAndUpdate(corner.offset(x, 3, z), random.nextBoolean() ? Blocks.CUT_COPPER_SLAB.waxed().weathered().defaultBlockState()
					: Blocks.SPRUCE_SLAB.defaultBlockState());
			}
		}
		level.setBlockAndUpdate(corner.offset(1, 4, 1), Blocks.LIGHTNING_ROD.waxed().weathered().defaultBlockState());
		return corner.offset(1, 0, 1);
	}

	// ---- the time -----------------------------------------------------------------------------------------------------

	/** The time of day (ticks, 0 to 24000). */
	private static long time(net.minecraft.world.level.Level level) {
		return level instanceof ServerLevel server ? Math.floorMod(server.getOverworldClockTime(), 24000L) : 0L;
	}
}
