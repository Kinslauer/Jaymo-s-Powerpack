package com.jaymospowers.power.zfighter.solmere;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.mortal.gravitas.ChargedPunch;
import com.jaymospowers.mortal.gravitas.WholeGold;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Solmeri, the people of {@link Solmere} (Andy's picks, 2026-12-23): Z Fighters who train their bodies and hardly ever their
 * ki. Every one of them flies, hits far harder than a night-raid tyrant and shrugs off blows; none of them throws a blast (Andy,
 * 2026-12-24: theirs is a blood that never takes a power, Powers' {@code HeavyBlood}). MCA villagers (Kingdoms' {@code ZFighterFolk}) whom this class walks, flies and fights; without Kingdoms and MCA
 * the homeland stands empty.
 * <ul>
 * <li><b>Homes.</b> Everyone lives at a place in the homeland ({@code solmere/homes.json}, read off the beds, doors and people of
 * the map), and comes to it the first time a player is near ({@link #fill}). One who is killed is not replaced: the home stands
 * empty until a child is born to it ({@link #BIRTH_EVERY}), who grows up there.</li>
 * <li><b>Golden arms.</b> Every one of them has Gravitas, some more of it than others ({@link SolmereArms}, Kingdoms' {@code Gravitas}).</li>
 * <li><b>The Gravitas moves</b> (Andy's picks, 2026-12-24): in a fight, now and then one of the moves their gold has reached
 * (Powers' {@code mortal.gravitas.GravitasActs#npc}): an ordinary one knows a few, a warrior more, the ruler all of them, and
 * {@link WholeGold} once in a fight. A
 * lodestone among them (one in twenty, dark red bands through the gold) fights with Polestar's kit too ({@code mortal.gravitas.Lodestones}).</li>
 * <li><b>Polearms, javelins and rocks</b> (Andy's picks, 2026-12-26): what each carries and wears is {@link SolmereGear}, how they
 * throw it {@link SolmereThrows}.</li>
 * <li><b>Children</b> fly, and nothing hurts them.</li>
 * <li><b>Whom they fight</b> ({@link #foe}): a visitor who crossed them ({@link SolmereVisitors}), whoever struck them, the one
 * they duel ({@link SolmereDuel}), the ruler's challenger ({@link SolmereThrone}); those out conquering, whom {@link SolmereCampaign} says. Never one of
 * their own, but for one who has turned on them.</li>
 * </ul>
 */
public final class Solmeri {
	/** On every one of them: Kingdoms' {@code ZFighterFolk} knows them by it. */
	public static final String TAG = "jaymospowers_solmeri";
	/** On those who sail the homeland's ships (Kingdoms' {@code SolmereShips}): aboard they keep their posts, off her they fly back to her. */
	static final String CREW_TAG = "jaymospowers_solmeri_crew";
	/** A home's or a person's standing: an ordinary one, a warrior, the ruler, a child. */
	public static final int ORDINARY = 0, WARRIOR = 1, RULER = 2, CHILD = 3;

	// ---- tuning (by standing: ordinary, warrior, ruler, child) ----
	static final double[] HEALTH = {200.0, 400.0, 1500.0, 20.0};
	/** The blow a string is built from: a tyrant's is 4, so twice, three times and four and a half times as hard. */
	static final double[] FISTS = {8.0, 12.0, 18.0, 0.0};
	static final double[] ARMOR = {4.0, 8.0, 12.0, 0.0}, STANDS_FIRM = {0.6, 0.75, 0.9, 0.0};
	/** The fighter brain's rank ({@link Brawl}) before the world tier. */
	static final float[] RANK = {0.35F, 0.6F, 0.9F, 0.0F};
	/** Shares of the blow: each blow of a string, its finisher, the slam after it (a tyrant's own shares). */
	static final float BLOW = 0.35F, FINISHER = 0.9F, SLAM = 0.4F;
	static final int[] BLOW_TICKS = {8, 7, 6, 8}, REST = {20, 16, 12, 20};
	static final double[] RUSH = {1.1, 1.3, 1.6, 0.0};
	/** The pale wake they leave in the air. */
	static final int COLOR = 0xE6ECF5;
	/** How many walls one they throw goes through at most (see {@code WallBreak}). */
	static final int[] WALLS = {2, 3, 5, 0};
	/** Someone hurt mends this share of their health a second, once nobody fights them. */
	static final float MENDS = 0.02F;
	/** How far they go for a visitor who crossed them, how far for anyone who struck them, and how many go for one visitor at once. */
	static final double HUNTS = 64.0, RULER_HUNTS = 40.0, ANSWERS = 48.0;
	static final int AT_ONCE = 6;
	static final double REACH = 2.6, FLY_FROM = 10.0;
	/** Homes are filled when a player is this near, looked at this often; they only move with a player this near. */
	static final double FILL_NEAR = 112.0, AWAKE = 96.0;
	/** One come to see somebody hovers this far off them in the air, and stays up this long (ticks) after it was last asked for. */
	static final double BESIDE = 2.5;
	static final int BESIDE_HOLD = 20;
	static final int STEP = 4, FILL_EVERY = 40, FILL_MOST = 4;
	/** A child is born to an empty home this often (ticks), somewhere in the homeland, and is grown this long after. */
	static final long BIRTH_EVERY = 10 * 24000L, GROWN_AFTER = 20 * 24000L;
	/** Idle: about how often (steps) they stroll or fly off, how far they stroll, how far they fly, how high over the roofs. */
	static final int IDLE_EVERY = 60;
	static final double STROLL = 10.0, FLY_LEAST = 20.0, FLY_MOST = 90.0, OVER_ROOFS = 16.0;
	static final float FLIES = 0.3F;

	/** One place somebody lives. */
	record Home(BlockPos at, int standing) {
	}

	static final List<Home> HOMES = read();

	/** On Solmere: which homes anyone ever came to, which stand empty since (their people killed), and when the next child is born. */
	record Folk(List<Integer> settled, List<Integer> empty, long nextBirth) {
		static final Codec<Folk> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.listOf().fieldOf("settled").forGetter(Folk::settled),
			Codec.INT.listOf().fieldOf("empty").forGetter(Folk::empty),
			Codec.LONG.fieldOf("next_birth").forGetter(Folk::nextBirth)).apply(i, Folk::new));
		static final Folk NONE = new Folk(List.of(), List.of(), 0L);
	}

	static final AttachmentType<Folk> FOLK = AttachmentRegistry.create(JaymosPowers.id("solmeri_folk"), builder -> builder.persistent(Folk.CODEC));
	/** On one of them: their standing (synced). */
	public static final AttachmentType<Integer> STANDING = AttachmentRegistry.create(JaymosPowers.id("solmeri_standing"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On one of them: their home (an index into {@link #HOMES}); one with none was called or came to challenge. */
	static final AttachmentType<Integer> HOME = AttachmentRegistry.create(JaymosPowers.id("solmeri_home"), builder -> builder.persistent(Codec.INT));
	/** On a child born since: when (game time). */
	static final AttachmentType<Long> BORN = AttachmentRegistry.create(JaymosPowers.id("solmeri_born"), builder -> builder.persistent(Codec.LONG));

	/** Every one of them that is loaded. */
	private static final Set<PathfinderMob> LOADED = new LinkedHashSet<>();

	/** Someone's flight about the city: up over the roofs, across, and down on open ground. */
	private static final class Flight {
		final List<Vec3> way = new ArrayList<>();
		long until;
	}

	private static final Map<PathfinderMob, Flight> FLIGHTS = new WeakHashMap<>();

	private static @Nullable Method spawn, stand, look, dress, post;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms") && FabricLoader.getInstance().isModLoaded("mca")) {
			try {
				Class<?> folk = Class.forName("com.jaymoskingdoms.ZFighterFolk");
				spawn = folk.getMethod("solmeri", ServerLevel.class, Vec3.class, float.class, boolean.class, boolean.class);
				stand = folk.getMethod("solmeriStanding", LivingEntity.class, int.class);
				look = folk.getMethod("look", Entity.class);
				dress = folk.getMethod("dress", LivingEntity.class, String.class, CompoundTag.class);
				post = Class.forName("com.jaymoskingdoms.SolmereShips").getMethod("post", LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				spawn = null;
				stand = null;
			}
		}
	}

	private Solmeri() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (is(entity) && entity instanceof PathfinderMob mob) {
				if (SolmereThrone.astray(mob) || SolmereCampaign.astray(mob) || SolmereCameDown.astray(mob) || SolmereChild.astray(mob) || SolmereBell.astray(mob)
					|| SolmereScouts.astray(mob)) {
					// (one who was called or came to challenge, left over from before the server stopped)
					mob.discard();
				} else {
					LOADED.add(mob);
				}
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob) {
				LOADED.remove(mob);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Solmeri::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			FLIGHTS.clear();
			SolmereArms.clear();
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Solmeri::allowDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> died(entity));
	}

	private static List<Home> read() {
		List<Home> out = new ArrayList<>();
		try (Reader in = new InputStreamReader(Objects.requireNonNull(Solmeri.class.getResourceAsStream("/data/jaymospowers/solmere/homes.json")),
			StandardCharsets.UTF_8)) {
			for (JsonElement e : JsonParser.parseReader(in).getAsJsonArray()) {
				JsonArray a = e.getAsJsonArray();
				out.add(new Home(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), a.get(3).getAsInt()));
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.error("The Solmeri's homes couldn't be read", e);
		}
		return List.copyOf(out);
	}

	// ---- who they are ---------------------------------------------------------------------------------------------------

	/** Whether {@code e} is one of the Solmeri. */
	public static boolean is(@Nullable Entity e) {
		return e instanceof LivingEntity && e.entityTags().contains(TAG);
	}

	public static int standing(Entity e) {
		return Math.clamp(e.getAttachedOrElse(STANDING, ORDINARY), ORDINARY, CHILD);
	}

	public static boolean child(Entity e) {
		return standing(e) == CHILD;
	}

	/** How many walls somebody {@code by} throws goes through; 0 for anyone who isn't one of them. */
	public static int walls(@Nullable Entity by) {
		return is(by) ? WALLS[standing(by)] : 0;
	}

	/** Every one of them loaded in {@code level}. */
	static List<PathfinderMob> in(ServerLevel level) {
		List<PathfinderMob> out = new ArrayList<>();
		for (PathfinderMob mob : LOADED) {
			if (mob.level() == level && mob.isAlive() && !mob.isRemoved()) {
				out.add(mob);
			}
		}
		return out;
	}

	/** The nearest grown one to {@code at} within {@code range} that {@code level} has loaded, or null. */
	static @Nullable PathfinderMob nearest(ServerLevel level, Entity at, double range) {
		PathfinderMob best = null;
		double bestD = range * range;
		for (PathfinderMob mob : in(level)) {
			double d = mob.distanceToSqr(at);
			if (d < bestD && !child(mob) && !mob.isSleeping()) {
				bestD = d;
				best = mob;
			}
		}
		return best;
	}

	/** One of them at {@code at}, of {@code standing}, in the world; null without Kingdoms and MCA. */
	static @Nullable PathfinderMob make(ServerLevel level, Vec3 at, float yaw, int standing) {
		return make(level, at, yaw, standing, level.getRandom().nextBoolean());
	}

	static @Nullable PathfinderMob make(ServerLevel level, Vec3 at, float yaw, int standing, boolean female) {
		if (spawn == null) {
			return null;
		}
		try {
			if (!(spawn.invoke(null, level, at, yaw, female, standing == CHILD) instanceof PathfinderMob mob)) {
				return null;
			}
			become(mob, standing);
			LOADED.add(mob);
			return mob;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("One of the Solmeri couldn't be made", e);
			spawn = null;
			return null;
		}
	}

	/** {@code mob}, whom Kingdoms made one of them, is of {@code standing} and goes by this class from here on. */
	static void join(PathfinderMob mob, int standing) {
		become(mob, standing);
		LOADED.add(mob);
	}

	/** Called by Kingdoms (reflection): whether the homeland stands in {@code level}, its cities and all. */
	public static boolean homeland(ServerLevel level) {
		return level.dimension() == Solmere.LEVEL && SolmereMap.ready();
	}

	/** Called by Kingdoms (reflection): an open place in the city, on {@code level}; null while the homeland isn't there. */
	public static @Nullable BlockPos landing(ServerLevel level) {
		return homeland(level) ? Solmere.landing(level) : null;
	}

	/** Called by Kingdoms (reflection): one of a ship's crew at {@code at}, a warrior if {@code captain}; null without MCA. */
	public static @Nullable LivingEntity hand(ServerLevel level, Vec3 at, float yaw, boolean captain) {
		PathfinderMob mob = make(level, at, yaw, captain ? WARRIOR : ORDINARY);
		if (mob != null) {
			mob.addTag(CREW_TAG);
		}
		return mob;
	}

	/** Whether {@code e} is one of a ship's crew. */
	static boolean sails(Entity e) {
		return e.entityTags().contains(CREW_TAG);
	}

	/** One of a ship's crew off her with nobody left to fight: back through the air to their post aboard. */
	private static void aboard(ServerLevel level, PathfinderMob mob) {
		if (post == null) {
			return;
		}
		try {
			if (post.invoke(null, mob) instanceof Vec3 at) {
				Brawl.flyOver(mob, at, STEP + 4);
			} else if (!mob.isPassenger() && level.getNearestPlayer(mob, 48.0) == null) {
				// (her ship is gone, and nobody sees them go)
				mob.discard();
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("One of the Solmeri couldn't find their ship", e);
			post = null;
		}
	}

	/** How {@code mob} looks (MCA's face, build and hair, not their clothes), to be worn again by {@link #seenBefore}. */
	static CompoundTag look(PathfinderMob mob) {
		if (look == null) {
			return new CompoundTag();
		}
		try {
			CompoundTag tag = ((CompoundTag)look.invoke(null, mob)).copy();
			tag.remove("clothes");
			return tag;
		} catch (ReflectiveOperationException | RuntimeException e) {
			look = null;
			return new CompoundTag();
		}
	}

	/** {@code mob} is someone met before: called {@code name}, with the look kept by {@link #look}. */
	static void seenBefore(PathfinderMob mob, String name, CompoundTag as) {
		if (dress == null || as.isEmpty()) {
			return;
		}
		try {
			dress.invoke(null, mob, name, as);
		} catch (ReflectiveOperationException | RuntimeException e) {
			dress = null;
		}
	}

	/** {@code mob} is of {@code standing} from now on: as hardy as that makes them, whole. */
	static void become(PathfinderMob mob, int standing) {
		mob.setAttached(STANDING, standing);
		if (stand != null) {
			try {
				stand.invoke(null, mob, standing);
			} catch (ReflectiveOperationException | RuntimeException e) {
				stand = null;
			}
		}
		base(mob, Attributes.MAX_HEALTH, HEALTH[standing]);
		base(mob, Attributes.ARMOR, ARMOR[standing]);
		base(mob, Attributes.KNOCKBACK_RESISTANCE, STANDS_FIRM[standing]);
		mob.setHealth(mob.getMaxHealth());
	}

	/** Each step harder ({@link #harden}): this much more health and harm (shares), and armour. */
	private static final double MORE_HEALTH = 0.08, MORE_HARM = 0.06, MORE_ARMOUR = 0.5;
	private static final Identifier HARDER = JaymosPowers.id("solmeri_harder");

	/** {@code mob} has trained {@code steps} for this: hardier and harder-hitting than others of their standing, and whole. */
	static void harden(LivingEntity mob, float steps) {
		more(mob, Attributes.MAX_HEALTH, steps * MORE_HEALTH, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		more(mob, Attributes.ATTACK_DAMAGE, steps * MORE_HARM, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		more(mob, Attributes.ARMOR, steps * MORE_ARMOUR, AttributeModifier.Operation.ADD_VALUE);
		mob.setHealth(mob.getMaxHealth());
	}

	private static void more(LivingEntity mob, Holder<Attribute> attribute, double by, AttributeModifier.Operation how) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(HARDER, by, how));
		}
	}

	/** How much harder {@code mob}'s moves are for it: 1 for everyone who hasn't ({@link #harden}). */
	public static float harder(LivingEntity mob) {
		AttributeInstance harm = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		AttributeModifier more = harm == null ? null : harm.getModifier(HARDER);
		return more == null ? 1.0F : 1.0F + (float)more.amount();
	}

	private static void base(PathfinderMob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	// ---- their homes ----------------------------------------------------------------------------------------------------

	/** The homes near players nobody ever came to get their people; an empty one a child, once one is due. */
	static void fill(ServerLevel level, long now) {
		Folk folk = level.getAttachedOrElse(FOLK, Folk.NONE);
		if (folk.nextBirth() == 0L) {
			folk = new Folk(folk.settled(), folk.empty(), now + BIRTH_EVERY);
			level.setAttached(FOLK, folk);
		}
		int made = 0;
		for (int i = 0; i < HOMES.size() && made < FILL_MOST; i++) {
			Home home = HOMES.get(i);
			boolean settled = folk.settled().contains(i), empty = folk.empty().contains(i);
			if (settled && !(empty && (now >= folk.nextBirth() || home.standing() == RULER))) {
				continue;
			}
			if (!level.isPositionEntityTicking(home.at()) || level.getNearestPlayer(home.at().getX() + 0.5, home.at().getY(), home.at().getZ() + 0.5, FILL_NEAR, false) == null) {
				continue;
			}
			// (the seat is never empty for long: whoever is strongest takes it)
			boolean born = settled && home.standing() != RULER;
			PathfinderMob mob = make(level, Vec3.atBottomCenterOf(home.at()), home.standing() == RULER ? -90.0F : level.getRandom().nextFloat() * 360.0F,
				born ? CHILD : home.standing());
			if (mob == null) {
				return;
			}
			mob.setAttached(HOME, i);
			if (home.standing() == RULER) {
				SolmereThrone.seated(level, mob);
			}
			if (born) {
				mob.setAttached(BORN, now);
			}
			List<Integer> all = new ArrayList<>(folk.settled()), left = new ArrayList<>(folk.empty());
			if (!settled) {
				all.add(i);
			}
			left.remove(Integer.valueOf(i));
			folk = new Folk(List.copyOf(all), List.copyOf(left), born ? now + BIRTH_EVERY : folk.nextBirth());
			level.setAttached(FOLK, folk);
			made++;
		}
	}

	/** One of them is dead: their home stands empty. */
	private static void died(LivingEntity entity) {
		if (!is(entity) || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		Integer home = entity.getAttached(HOME);
		if (home != null && level.dimension() == Solmere.LEVEL) {
			empty(level, home);
		}
		SolmereThrone.fell(level, entity);
	}

	static void empty(ServerLevel level, int home) {
		Folk folk = level.getAttachedOrElse(FOLK, Folk.NONE);
		if (!folk.empty().contains(home)) {
			List<Integer> left = new ArrayList<>(folk.empty());
			left.add(home);
			level.setAttached(FOLK, new Folk(folk.settled(), List.copyOf(left), folk.nextBirth()));
		}
	}

	static @Nullable Home home(PathfinderMob mob) {
		Integer i = mob.getAttached(HOME);
		return i == null || i < 0 || i >= HOMES.size() ? null : HOMES.get(i);
	}

	// ---- what hurts them ------------------------------------------------------------------------------------------------

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (!is(victim) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		Entity by = source.getEntity();
		if (by instanceof ServerPlayer player && by != victim && !SolmereCampaign.struck(player, victim) && !SolmereCameDown.struck(victim) && !SolmereChild.is(victim) && !SolmereBell.is(victim)
			&& !SolmereScouts.is(victim)) {
			// (struck, or struck at: a child is out of anyone's reach, but they all saw it)
			SolmereVisitors.struck(player, victim);
		}
		return !child(victim) && !SolmereChild.is(victim) && !SolmereBell.is(victim) && !SolmereScouts.is(victim) && !source.is(DamageTypeTags.IS_FALL) && !(is(by) && !SolmereThrone.serves(by) && !SolmereCampaign.defector(by) && !SolmereCampaign.defector(victim)
			&& !SolmereCameDown.against(by, victim));
	}

	// ---- their day ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int ticks = server.getTickCount();
		ServerLevel solmere = server.getLevel(Solmere.LEVEL);
		if (solmere != null && ticks % FILL_EVERY == 7 && SolmereMap.ready() && !solmere.players().isEmpty()) {
			fill(solmere, solmere.getGameTime());
		}
		if (ticks % STEP != 0 || LOADED.isEmpty()) {
			return;
		}
		Map<LivingEntity, Integer> hunted = new HashMap<>();
		for (PathfinderMob mob : new ArrayList<>(LOADED)) {
			if (mob.isRemoved() || !mob.isAlive()) {
				LOADED.remove(mob);
			} else if (mob.level() instanceof ServerLevel level && level.getNearestPlayer(mob, AWAKE) != null && !com.jaymospowers.core.wounds.Downed.isDowned(mob)) {
				step(level, mob, hunted);
			}
		}
	}

	private static void step(ServerLevel level, PathfinderMob mob, Map<LivingEntity, Integer> hunted) {
		SolmereGear.keep(level, mob);
		if (SolmereScouts.leads(mob)) {
			return;
		}
		long now = level.getGameTime();
		Long born = mob.getAttached(BORN);
		if (born != null && now - born >= GROWN_AFTER) {
			growUp(mob);
		}
		if (child(mob)) {
			if (SolmereChild.leads(level, mob, now)) {
				return;
			}
			SolmereArms.meet(level, mob, now);
			idle(level, mob, now);
			return;
		}
		SolmereThrone.unseated(level, mob);
		SolmereArms.lines(level, mob);
		LivingEntity foe = foe(level, mob, hunted);
		if (foe != null) {
			FLIGHTS.remove(mob);
			mob.stopRiding();
			fight(level, mob, foe);
			return;
		}
		if (mob.getTarget() != null || Brawl.fighting(mob) && ZFighterStrings.engaged(mob)) {
			mob.setTarget(null);
			ZFighterStrings.release(mob);
		}
		if (Brawl.fighting(mob) && !FLIGHTS.containsKey(mob)) {
			Brawl.tick(level, mob, null, profile(mob), false, false);
		}
		SolmereGear.calm(level, mob, now);
		if (mob.getHealth() < mob.getMaxHealth()) {
			mob.heal(mob.getMaxHealth() * MENDS * STEP / 20.0F);
		}
		if (sails(mob)) {
			if (!mob.isPassenger()) {
				aboard(level, mob);
			}
			return;
		}
		if (!SolmereArms.locked(level, mob, now) && !SolmereDuel.leads(level, mob, now) && !SolmereThrone.leads(level, mob, now) && !SolmereTesters.leads(level, mob)
			&& !SolmereChild.leads(level, mob, now) && !SolmereBell.leads(level, mob, now)
			&& !SolmereCameDown.leads(level, mob, now) && !SolmereHearing.leads(level, mob, now) && !SolmereCampaign.leads(level, mob, now) && !SolmereReturn.leads(level, mob, now) && !SolmereVisitors.errand(level, mob, now)
			&& !SolmereGear.fetch(level, mob)) {
			SolmereArms.meet(level, mob, now);
			idle(level, mob, now);
		}
	}

	/** A child born since is grown: of their home's own standing. */
	private static void growUp(PathfinderMob mob) {
		mob.removeAttached(BORN);
		Home home = home(mob);
		become(mob, home == null || home.standing() == CHILD ? ORDINARY : home.standing());
	}

	// ---- whom they fight --------------------------------------------------------------------------------------------------

	/** Whom {@code mob} fights now, or null. {@code hunted}: how many are already after each visitor this step. */
	private static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob mob, Map<LivingEntity, Integer> hunted) {
		if (SolmereDuel.dueling(mob)) {
			return SolmereDuel.foe(level, mob);
		}
		if (SolmereThrone.busy(mob)) {
			return SolmereThrone.foe(level, mob);
		}
		if (SolmereCampaign.is(mob) || SolmereCampaign.defector(mob)) {
			return SolmereCampaign.foe(level, mob);
		}
		if (SolmereScouts.is(mob)) {
			// (on their way home, with nothing to prove)
			return null;
		}
		if (SolmereChild.is(mob)) {
			// (none of hers fights anyone, nor does she)
			return null;
		}
		if (SolmereBell.is(mob)) {
			return SolmereBell.foe(mob);
		}
		if (SolmereCameDown.is(mob)) {
			return SolmereCameDown.foe(level, mob);
		}
		LivingEntity last = mob.getLastHurtByMob();
		if (last != null && last.isAlive() && last.level() == level && !is(last) && mob.distanceTo(last) < ANSWERS
			&& !(last instanceof ServerPlayer p && !SolmereVisitors.crossed(p))) {
			return last;
		}
		if (level.dimension() != Solmere.LEVEL) {
			return null;
		}
		LivingEntity best = null;
		boolean ruler = standing(mob) == RULER;
		// (the ruler doesn't leave the hall for anyone)
		double bestD = ruler ? RULER_HUNTS * RULER_HUNTS : HUNTS * HUNTS;
		for (ServerPlayer player : level.players()) {
			double d = player.distanceToSqr(mob);
			if (d >= bestD || !SolmereVisitors.crossed(player) || !player.isAlive() || player.isSpectator() || player.isCreative()) {
				continue;
			}
			// (those already on them keep on; a few at a time come, never the whole city; but in the great castle every guard does)
			boolean guards = ruler || standing(mob) == WARRIOR && SolmereVisitors.inCastle(player.blockPosition());
			if (!guards && mob.getTarget() != player && hunted.getOrDefault(player, 0) >= AT_ONCE) {
				continue;
			}
			bestD = d;
			best = player;
		}
		if (best != null) {
			hunted.merge(best, 1, Integer::sum);
		}
		return best;
	}

	static Brawl.Profile profile(PathfinderMob mob) {
		return Brawl.Profile.ki(RANK[standing(mob)], COLOR);
	}

	/** The same for a Solmeri of the Farwatch (farwatch.Farwatch), who isn't one of the homeland's. */
	public static void champion(ServerLevel level, PathfinderMob mob, LivingEntity foe) {
		fight(level, mob, foe);
	}

	/** One step of {@code mob}'s fight with {@code foe}: javelins and rocks from a distance, else flown to if it is far, then strings, throws and rushes. */
	static void fight(ServerLevel level, PathfinderMob mob, LivingEntity foe) {
		int standing = standing(mob);
		mob.setTarget(foe);
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		// (Andy's picks, 2026-12-29) the ruler, below half: their arms glow, and then the gold covers them
		if (!ZFighterStrings.rushing(mob) && !ZFighterStrings.engaged(mob) && WholeGold.npc(level, mob, foe, standing)) {
			return;
		}
		// (Andy's picks, 2026-12-26: the elite) an arm drawn back for a charged punch: nothing else till it has gone
		if ((ChargedPunch.busy(mob) || !ZFighterStrings.rushing(mob) && !ZFighterStrings.engaged(mob)) && ChargedPunch.npc(level, mob, foe, standing)) {
			return;
		}
		double gap = mob.distanceTo(foe), reach = REACH + SolmereGear.reach(mob);
		if (SolmereThrows.fight(level, mob, foe, gap)) {
			// (from a distance, what they throw)
			return;
		}
		if (gap > FLY_FROM && !ZFighterStrings.rushing(mob) && !ZFighterStrings.engaged(mob)) {
			Brawl.flyTo(mob, foe);
		} else {
			Brawl.tick(level, mob, foe, profile(mob), ZFighterStrings.engaged(mob) || gap <= reach, ZFighterStrings.rushing(mob));
		}
		if (ZFighterStrings.rushing(mob)) {
			return;
		}
		if (gap > reach) {
			if (!Brawl.flying(mob) && !ZFighterStrings.engaged(mob)) {
				mob.getNavigation().moveTo(foe, 1.2);
			}
		} else {
			mob.getNavigation().stop();
		}
		double fists = FISTS[standing];
		ZFighterStrings.engage(level, mob, foe, new ZFighterStrings.Cfg(fists, BLOW, FINISHER, SLAM, BLOW_TICKS[standing], REST[standing], null, COLOR,
			RUSH[standing], false));
		// (Andy's picks, 2026-12-24) the Gravitas moves their gold has reached, in place of the blasts they never throw
		com.jaymospowers.mortal.gravitas.GravitasActs.npc(level, mob, foe, standing);
		// (Andy's picks, 2026-12-24) a lodestone among them pulls, throws back, tears iron out of walls and turns arrows
		com.jaymospowers.mortal.gravitas.Lodestones.npc(level, mob, foe);
	}

	// ---- idle -----------------------------------------------------------------------------------------------------------

	/** A stroll about home, a flight across the city and back, an eye on a stranger. */
	private static void idle(ServerLevel level, PathfinderMob mob, long now) {
		Flight flight = FLIGHTS.get(mob);
		if (flight != null) {
			if (now > flight.until || flight.way.isEmpty()) {
				FLIGHTS.remove(mob);
			} else {
				Vec3 to = flight.way.getFirst();
				if (mob.position().distanceTo(to) < (flight.way.size() == 1 ? 1.5 : 5.0)) {
					flight.way.removeFirst();
				} else if (!Brawl.flyOver(mob, to, STEP + 4)) {
					FLIGHTS.remove(mob);
				}
			}
			return;
		}
		Home home = home(mob);
		if (home == null || Brawl.flying(mob)) {
			return;
		}
		Player near = level.getNearestPlayer(mob, 8.0);
		if (near != null) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
		if (home.standing() == RULER) {
			// (on the seat, unless something draws them off it)
			Home place = new Home(SolmereThrone.place(level, home.at()), RULER);
			if (mob.distanceToSqr(Vec3.atBottomCenterOf(place.at())) > 4.0 && mob.getNavigation().isDone()) {
				back(level, mob, place, now);
			}
			return;
		}
		RandomSource random = mob.getRandom();
		if (!mob.getNavigation().isDone() || random.nextInt(IDLE_EVERY) != 0) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(home.at());
		boolean away = mob.distanceToSqr(at) > (STROLL + 6.0) * (STROLL + 6.0);
		if (away || random.nextFloat() < FLIES) {
			if (away) {
				back(level, mob, home, now);
			} else {
				outing(level, mob, now);
			}
			return;
		}
		mob.getNavigation().moveTo(at.x + (random.nextDouble() * 2.0 - 1.0) * STROLL, at.y, at.z + (random.nextDouble() * 2.0 - 1.0) * STROLL, 0.6);
	}

	/** Home again: on foot if it is near, else over the roofs. */
	private static void back(ServerLevel level, PathfinderMob mob, Home home, long now) {
		Vec3 at = Vec3.atBottomCenterOf(home.at());
		if (mob.distanceToSqr(at) < 32.0 * 32.0 && mob.getNavigation().moveTo(at.x, at.y, at.z, 0.7) && mob.getNavigation().getPath() != null
			&& mob.getNavigation().getPath().canReach()) {
			return;
		}
		if (level.canSeeSky(mob.blockPosition().above()) && level.canSeeSky(home.at().above())) {
			fly(level, mob, at, now);
		} else if (level.getNearestPlayer(mob, 24.0) == null && level.getNearestPlayer(at.x, at.y, at.z, 24.0, false) == null) {
			// (indoors, no way there, and nobody to see it)
			mob.teleportTo(at.x, at.y, at.z);
		}
	}

	/** Off across the city to some open ground by another's home. */
	private static void outing(ServerLevel level, PathfinderMob mob, long now) {
		if (!level.canSeeSky(mob.blockPosition().above())) {
			return;
		}
		RandomSource random = mob.getRandom();
		for (int tries = 0; tries < 12; tries++) {
			BlockPos to = HOMES.get(random.nextInt(HOMES.size())).at();
			double d = Math.sqrt(to.distSqr(mob.blockPosition()));
			if (d < FLY_LEAST || d > FLY_MOST || !level.isPositionEntityTicking(to) || SolmereVisitors.inCastle(to)) {
				continue;
			}
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, to.getX(), to.getZ());
			if (Math.abs(top - to.getY()) <= 2) {
				fly(level, mob, new Vec3(to.getX() + 0.5, top, to.getZ() + 0.5), now);
				return;
			}
		}
	}

	private static void fly(ServerLevel level, PathfinderMob mob, Vec3 to, long now) {
		// over whatever stands between
		double high = Math.max(mob.getY(), to.y);
		for (double s = 0.0; s <= 1.0; s += 0.1) {
			int x = (int)Math.floor(mob.getX() + (to.x - mob.getX()) * s), z = (int)Math.floor(mob.getZ() + (to.z - mob.getZ()) * s);
			if (level.hasChunk(x >> 4, z >> 4)) {
				high = Math.max(high, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
			}
		}
		high = Math.min(high + OVER_ROOFS * (0.5 + mob.getRandom().nextDouble()), level.getMaxY() - 8.0);
		Flight flight = new Flight();
		flight.way.add(new Vec3(mob.getX(), high, mob.getZ()));
		flight.way.add(new Vec3(to.x, high, to.z));
		flight.way.add(to);
		flight.until = now + 20L * 60L;
		FLIGHTS.put(mob, flight);
	}

	/** {@code mob} says {@code words}, heard by whoever is near. */
	static void say(Entity mob, Component words) {
		if (!ZFighterKingdoms.say(mob, words, 0xFFFFFF, 32.0) && mob.level() instanceof ServerLevel level) {
			for (ServerPlayer player : level.players()) {
				if (player.distanceTo(mob) < 32.0) {
					player.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", mob.getDisplayName(), words));
				}
			}
		}
	}

	/** Whether {@code player} is up in the air, flying or on their way down. */
	static boolean aloft(ServerPlayer player) {
		return !player.onGround() && !player.isInWater() && !player.isPassenger() && !player.onClimbable();
	}

	/** {@code mob} hovers in the air close by {@code player}, turned to them, on the side they are on now: near enough to be spoken to. */
	static void beside(PathfinderMob mob, ServerPlayer player) {
		Vec3 off = mob.position().subtract(player.position()).horizontal();
		off = off.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : off.normalize();
		Brawl.flyOver(mob, player.position().add(off.scale(BESIDE)), BESIDE_HOLD, player);
	}

	/** One of {@code n} ways {@code mob} says {@code key}. */
	static Component line(Entity mob, String key, int n) {
		return Component.translatable("talk.jaymospowers.solmeri." + key + "." + mob.getRandom().nextInt(n));
	}

	/** (For {@code /solmere people} and the tests.) */
	static Collection<PathfinderMob> loaded() {
		return List.copyOf(LOADED);
	}
}
