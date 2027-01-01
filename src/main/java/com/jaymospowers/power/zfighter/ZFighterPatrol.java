package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * (0.18.6) Andy (2026-10-29): "galactic patrolmen will now appear as well, they are villager z fighters who are constantly
 * battling with evil forces, and also use a pod to get around. they will tell you of their travels, after an introduction,
 * and judging on your power level will recruit you to be one as well. giving you a galactic patrol job, a pod and a license
 * to fight crime on various planets."
 * <p>
 * <b>The visits</b> (needs Jaymo's Kingdoms and MCA). (0.19.1, Andy: "they shouldnt just appear. they always need a reason.")
 * A patrolman never drops in at random any more; every pod that comes down has a {@link Cause}:
 * <ul>
 * <li>{@link Cause#PURSUIT}: a raider band ({@link ZFighterRaiders}) came down by a town and the Patrol is on its tail
 * ({@link #PURSUIT_CHANCE}): his pod lands {@link #PURSUIT_DELAY} after theirs, he runs the band's raiders down wherever they
 * are, and once the band is beaten or gone he lingers {@link #PURSUIT_LINGER} and leaves.</li>
 * <li>{@link Cause#RECRUIT}: word of a strong fighter (power {@link #RECRUIT_POWER}, Borderlands open, no officer yet) has
 * reached the Patrol: a patrolman comes down by them, walks to them to make his offer, and leaves once they have answered,
 * gone or {@link #RECRUIT_STAY} has passed. A refusal is asked again after {@link #RECRUIT_GAP}.</li>
 * </ul>
 * The patrolman ({@link #TAG}, an MCA villager through Kingdoms' {@code ZFighterFolk}, in the patrol's uniform) steps out with a
 * Z Fighter's gift ({@link Gifted}). One with no cause (from an older save, or come some other way) goes straight home. Nobody can
 * take his pod.
 * <p>
 * <b>Talking</b> ("Talk about work" in MCA's menu, which a stranger only gets once introduced): he tells of his travels, a
 * piece a talk ({@link #STORIES}), and weighs your power level ({@link ZFighterScouter#powerLevel}): at {@link #RECRUIT_POWER}
 * or more he offers to take you on. Joining ({@link #join}) makes you a patrol officer ({@link #MEMBER}) and gives you a pod
 * full of fuel and a {@link #LICENSE}. A patrolman you meet after that will fuel you once a visit ({@link #FUEL_GIFT}).
 * <p>
 * <b>Warrants</b>: with the license on you, every far world your pod lands on has a wanted criminal to bring down
 * ({@link #arrived}), at most once a world in {@link #WARRANT_GAP}: a rogue fighter, tougher the higher your rank. Each warrant is a
 * case ({@link PatrolCases}): ask where he was seen, find his tracks (he glows once you have), then the bust. Bring him down for the
 * bounty (silver, and TP for a Z Fighter); every arrest counts toward your rank ({@link #RANKS}). Leave the world and he gets away.
 * The license, used, shows your rank and any warrant you hold.
 * <p>
 * The scenes around all this (a pursuit's drink and story, the recruiter's reading and the oath, a partner's ways, the crook's
 * private word, a relief run's patient and lure, the Commander's word) are {@link ZFighterPatrolBeats}.
 */
public final class ZFighterPatrol {
	// ---- tuning ----
	/** How far from where he is headed his pod lands. */
	static final int LAND_MIN = 14, LAND_MAX = 30;
	/** (0.19.1) Pursuit: the chance the Patrol follows a raider band down, how long after them (ticks), how long he stays at most,
	 * how long he lingers once the band is beaten or gone, and how far he will go after one of its raiders. */
	static final float PURSUIT_CHANCE = 0.6F;
	static final int PURSUIT_DELAY = 600, PURSUIT_STAY = 14000, PURSUIT_LINGER = 1200;
	static final double PURSUIT_RANGE = 96.0;
	/**
	 * Showdowns (NPC fights 4): the Patrol sends an officer after a tyrant. From world tier {@link #SHOWDOWN_TIER} (Dread) with a player
	 * within {@link #SHOWDOWN_NEAR} of him, a landed band or raid has this chance ({@link #SHOWDOWN_CHANCE}) of a pod {@link #SHOWDOWN_DELAY}
	 * ticks later, {@link #SHOWDOWN_MIN} to {@link #SHOWDOWN_MAX} blocks off him. The officer flies at the tyrant while farther than
	 * {@link #SHOWDOWN_FLY} blocks (the tyrant flies to meet him within {@link #SHOWDOWN_MEET}), stays at most {@link #SHOWDOWN_STAY}
	 * ticks and, the tyrant down or gone, lingers {@link #SHOWDOWN_LINGER}. Tyrants and raiders are his foes first within {@link #RIVAL_RANGE}.
	 */
	static final int SHOWDOWN_TIER = 3, SHOWDOWN_DELAY = 400, SHOWDOWN_MIN = 40, SHOWDOWN_MAX = 80, SHOWDOWN_STAY = 12000, SHOWDOWN_LINGER = 600;
	static final float SHOWDOWN_CHANCE = 0.35F;
	static final double SHOWDOWN_NEAR = 160.0, SHOWDOWN_FLY = 12.0, SHOWDOWN_MEET = 64.0, RIVAL_RANGE = 48.0;
	/** How many ways the rumour of a showdown is told. */
	static final int SHOWDOWN_LINES = 3;
	/** (0.19.1) Recruiting: how long he stays at most, how long after the answer he leaves, the wait before a refusal is asked
	 * again (ticks), how near he walks to them, and how far off they may get before he gives up. */
	static final int RECRUIT_STAY = 6000, ANSWERED_STAY = 300;
	static final long RECRUIT_GAP = 7 * 24000L;
	static final double RECRUIT_CLOSE = 3.0, RECRUIT_LOST = 128.0;
	/** A patrolman with something to do near a player only fights monsters this near him on the way. */
	static final double SIDE_FIGHT = 8.0;
	/** How far he goes for a foe, how far he roams from his pod, how hard his fists land and how often. */
	static final double FIGHT_RANGE = 24.0, ROAM = 22.0, REACH = 2.6;
	static final float PUNCH = 7.0F;
	/**
	 * (NPC fights 1b) A patrolman's own rank (an index into {@link #RANKS}: Rookie to Commander), picked when he lands. By rank: his rank for
	 * the fighter brain ({@code Brawl}, before the world tier; a Commander is about a tyrant's), his health and armour, how hard he
	 * hits, and how likely each rank is to be sent ({@link #RANK_WEIGHT}, more so the higher the world tier is above what it needs).
	 */
	static final float[] BRAWL_RANKS = {0.15F, 0.3F, 0.45F, 0.6F, 0.8F};
	static final double[] HEALTH_BY_RANK = {1.0, 1.15, 1.3, 1.5, 1.8}, ARMOR_BY_RANK = {0.0, 1.0, 2.0, 4.0, 6.0};
	static final float[] PUNCH_BY_RANK = {1.0F, 1.1F, 1.25F, 1.4F, 1.6F};
	static final int[] RANK_WEIGHT = {6, 4, 3, 2, 1};
	/** The lowest rank a showdown's patrolman holds (Inspector). */
	static final int SHOWDOWN_RANK = 3;
	static final int ROAM_EVERY = 240, THINK_EVERY = 10;
	/** His ki's colour (the Patrol's gold). */
	static final int PATROL_KI_COLOR = 0xFFC830;
	/** The power level he wants to see before he offers to take you on. */
	public static final int RECRUIT_POWER = 1500;
	/** The fuel a patrolman gives an officer once a visit (blaze powder: two fuel each). */
	static final int FUEL_GIFT = 4;
	/** A warrant: the wait before the same world has another (ticks), his health and blows (shares of a tyrant's). */
	static final long WARRANT_GAP = 24000L;
	static final double WARRANT_HEALTH = 0.35, WARRANT_DAMAGE = 0.7, RANK_TOUGHER = 0.25;
	/** The bounty: emeralds and TP, more for each rank. */
	static final int BOUNTY_EMERALDS = 12, BOUNTY_TP = 300;
	static final double RANK_PAYS = 0.5;
	/** The arrests each rank needs: Rookie, Officer, Sergeant, Inspector, Commander. */
	static final int[] RANKS = {0, 3, 8, 15, 25};
	/**
	 * (0.18.54, "Ranks Follow Rungs") The world tier (0 Hearth ... 4 Legend) each rank needs open through Kingdoms' deeds as well as
	 * its arrests: Rookie Borderlands, Officer (the Patrolman) Wildlands, Sergeant and Inspector Dread, Commander Legend. Without
	 * Kingdoms the Patrol goes by power and arrests alone.
	 */
	static final int[] RANK_TIER = {1, 2, 3, 3, 4};
	/** A travel story about the landing yard, told once: its bit in {@link #TOLD}. */
	static final int YARD_STORY_BIT = 1 << 30;
	/** How many ways each line is said, and how many travel stories there are. */
	static final int GREET_LINES = 3, STORIES = 9, NOT_YET_LINES = 3, OFFER_LINES = 2, REST_LINES = 2, NAMES = 10;
	/** The pod's arrival and departure: how high it starts, how fast it comes down or goes up (blocks a tick). */
	static final int ARRIVE_HEIGHT = 60;
	/** (GP1) A patrolman's pod comes in at a slant from this far off (blocks, flat), its streak drawn while higher than this. */
	static final double STREAK_OUT = 50.0, STREAK_LOW = 6.0;
	static final double ARRIVE_SPEED = 0.7, DEPART_SPEED = 1.2;
	static final int DEPART_TICKS = 90;
	/** Anything with a nose comes in from this far off to one side (blocks), nose down along its way, and levels off this high; leaving, it lifts this long (ticks), then goes up this steep (degrees). */
	static final double APPROACH_OUT = 34.0, FLARE = 12.0;
	static final int LIFTS = 18;
	static final float LEAVES_NOSE = 62.0F;
	/** A drop pod falls from this high, this fast, and its thrusters catch it at the last (its speed, for each block still to fall); its landing shakes whoever is this near. */
	static final int DROP_HEIGHT = 130;
	static final double DROP_FAST = 2.8, DROP_CATCH = 0.17, DROP_SLOW = 0.4, DROP_SHAKES = 48.0;
	/** Its sides shut this long before it lifts off (ticks). */
	static final int DROP_SHUTS = 16;

	public static final String TAG = "jaymospowers.patrolman";
	public static final String POD_TAG = "jaymospowers.patrol_pod";
	static final String WANTED_TAG = "jaymospowers.wanted";
	/** On a patrol pod while it flies (not while it stands parked). */
	public static final String FLYING_TAG = "jaymospowers.patrol_pod_flying";
	static final long DAY = 24000L;

	/** (0.19.1) Why a patrolman came down: there is always a reason. NONE is only an older save's, and he goes home. */
	public enum Cause {
		NONE, PURSUIT, RECRUIT, ARREST, PARTNER, SHOWDOWN, SQUAD, POST, GUARD, ASK, ENLIST, SPAR, CALLED;

		static Cause of(String name) {
			for (Cause c : values()) {
				if (c.name().equals(name)) {
					return c;
				}
			}
			return NONE;
		}
	}

	/** A patrolman's visit: where his pod stands, when he leaves, why he came, and who for (the band he chases, the fighter he recruits). */
	public record Visit(BlockPos pod, long leave, Cause cause, java.util.Optional<UUID> target) {
		public static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pod").forGetter(Visit::pod),
			Codec.LONG.fieldOf("leave").forGetter(Visit::leave),
			Codec.STRING.optionalFieldOf("cause", "NONE").xmap(Cause::of, Cause::name).forGetter(Visit::cause),
			net.minecraft.core.UUIDUtil.CODEC.optionalFieldOf("target").forGetter(Visit::target)).apply(i, Visit::new));

		Visit leaving(long at) {
			return new Visit(pod, Math.min(leave, at), cause, target);
		}
	}

	/** An officer of the patrol: arrests made, and the patrolman visit (his leave time) that last fuelled him. */
	public record Member(int arrests, long fuelled) {
		public static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("arrests").forGetter(Member::arrests),
			Codec.LONG.fieldOf("fuelled").forGetter(Member::fuelled)).apply(i, Member::new));
	}

	public static final AttachmentType<Visit> VISIT = AttachmentRegistry.create(JaymosPowers.id("patrol_visit"),
		builder -> builder.persistent(Visit.CODEC));
	/** The travel stories a patrolman has told (bits). */
	public static final AttachmentType<Integer> TOLD = AttachmentRegistry.create(JaymosPowers.id("patrol_told"),
		builder -> builder.persistent(Codec.INT));
	/** (NPC fights 1b) On a patrolman: his rank, an index into {@link #RANKS} (none: a Rookie). */
	public static final AttachmentType<Integer> RANK = AttachmentRegistry.create(JaymosPowers.id("patrol_rank"),
		builder -> builder.persistent(Codec.INT).syncWith(net.minecraft.network.codec.ByteBufCodecs.INT, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));
	public static final AttachmentType<Member> MEMBER = AttachmentRegistry.create(JaymosPowers.id("patrol_member"),
		builder -> builder.persistent(Member.CODEC).copyOnDeath());
	/** (0.19.1) No longer used: patrolmen stopped coming on a timer. Kept registered so older saves load cleanly. */
	public static final AttachmentType<Long> NEXT = AttachmentRegistry.create(JaymosPowers.id("patrol_next"),
		builder -> builder.persistent(Codec.LONG));
	/** (0.19.1) On a player: when the Patrol may next come to recruit them (game time). */
	public static final AttachmentType<Long> RECRUIT_NEXT = AttachmentRegistry.create(JaymosPowers.id("patrol_recruit_next"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	public static Item LICENSE;

	/** (0.19.1) A pursuit on its way down: the band, where it came down, and when the patrolman's pod follows. */
	private record Pursuit(ServerLevel level, UUID band, BlockPos where, long at) {
	}

	private static final List<Pursuit> PURSUITS = new ArrayList<>();

	/** A showdown on its way: where the tyrant is, who he is (his id, or the band whose chief he is), and when the pod starts down. */
	private record Showdown(ServerLevel level, BlockPos near, @Nullable UUID tyrant, @Nullable UUID band, long at) {
	}

	private static final List<Showdown> SHOWDOWNS = new ArrayList<>();

	/** A fighter flying at his rival until he is there ({@link Brawl#flyTo} wants a call every few ticks, more often than the patrol thinks). */
	private record Trip(Mob mob, UUID rival) {
	}

	private static final List<Trip> TRIPS = new ArrayList<>();

	/** A pod coming down (and what steps out when it lands), or going up with whoever flew it gone. */
	static final class Flier {
		final PodEntity pod;
		final BlockPos ground;
		final boolean arriving;
		final int name;
		final java.util.function.@Nullable Consumer<Flier> landed;
		/** Where it starts out from over its landing (flat), coming in at a slant: a streak across the sky (null: straight down). */
		@Nullable Vec3 slant;
		/** Whether it leaves a trail of fire seen from far away. */
		boolean streaks;
		int ticks;

		Flier(PodEntity pod, BlockPos ground, boolean arriving, int name, java.util.function.@Nullable Consumer<Flier> landed) {
			this.pod = pod;
			this.ground = ground;
			this.arriving = arriving;
			this.name = name;
			this.landed = landed;
		}
	}

	private static final List<Flier> FLIERS = new ArrayList<>();
	/** When each officer may next get a warrant on each world ("uuid|planet"). */
	private static final Map<String, Long> NEXT_WARRANT = new HashMap<>();

	private ZFighterPatrol() {
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("patrol_license"));
		LICENSE = Registry.register(BuiltInRegistries.ITEM, key, new LicenseItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE)
			.component(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.translatable("item.jaymospowers.patrol_license.desc")
				.withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(LICENSE));
		ServerTickEvents.END_SERVER_TICK.register(ZFighterPatrol::tick);
		ServerTickEvents.END_SERVER_TICK.register(PatrolLaw::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(ZFighterPatrol::afterDeath);
		ZFighterPatrolRelief.init();
		ZFighterPatrolBeats.init();
		PatrolCases.init();
		PatrolBaton.init();
		PatrolSquad.init();
		PatrolPost.init();
		PatrolRides.init();
		PatrolRecruits.init();
		PatrolStart.init();
		ServerTickEvents.END_SERVER_TICK.register(PatrolRecruits::tick);
		ServerTickEvents.END_SERVER_TICK.register(PatrolDays::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PatrolDays.forget());
		ServerTickEvents.END_SERVER_TICK.register(PatrolSquad::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FLIERS.clear();
			PURSUITS.clear();
				SHOWDOWNS.clear();
				TRIPS.clear();
			NEXT_WARRANT.clear();
		});
		// a flying pod or a criminal left over from before the server stopped goes
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(WANTED_TAG) && !PatrolCases.tracked(entity) || entity.entityTags().contains(FLYING_TAG) && !flying(entity)) {
				entity.discard();
			}
		});
	}

	/** Whether {@code e} is one of the Patrol. */
	static boolean patrolman(Entity e) {
		return e instanceof LivingEntity && e.entityTags().contains(TAG);
	}

	public static boolean member(Player player) {
		return player.getAttached(MEMBER) != null;
	}

	/** The rank (0 Rookie to 4 Commander) {@code player} goes by, held back to what the world tiers allow; -1 if they're not one of the Patrol. */
	public static int standing(Player player) {
		Member member = player.getAttached(MEMBER);
		return member == null ? -1 : rank(player, member.arrests());
	}

	/** The arrests {@code player} has made, closed cases counted with them. */
	public static int arrests(Player player) {
		Member member = player.getAttached(MEMBER);
		return member == null ? 0 : member.arrests();
	}

	/** How many the rank after {@code player}'s takes, or 0 if there's none. */
	public static int nextRank(Player player) {
		int rank = standing(player);
		return rank < 0 || rank + 1 >= RANKS.length ? 0 : RANKS[rank + 1];
	}

	/** The rank (0: Rookie) an officer with {@code arrests} holds. */
	static int rank(int arrests) {
		int rank = 0;
		for (int i = 0; i < RANKS.length; i++) {
			if (arrests >= RANKS[i]) {
				rank = i;
			}
		}
		return rank;
	}

	/** The rank an officer with {@code arrests} holds, held back to what the world tiers open to {@code player} allow. */
	static int rank(Player player, int arrests) {
		int rank = rank(arrests);
		int tier = ZFighterKingdoms.openTier(player);
		while (tier >= 0 && rank > 0 && RANK_TIER[rank] > tier) {
			rank--;
		}
		return rank;
	}

	/** {@code man}, one of the Patrol, is of {@code rank}: kept on him, and he is dressed for it. */
	static void setRank(LivingEntity man, int rank) {
		man.setAttached(RANK, rank);
		PatrolDress.issue(man, rank);
	}

	/** {@code man}'s own rank (0: Rookie). */
	static int manRank(LivingEntity man) {
		return Mth.clamp(man.getAttachedOrElse(RANK, 0), 0, RANKS.length - 1);
	}

	/**
	 * The rank a patrolman who lands near {@code at} holds: weighted toward the ranks the nearest player's world tier opens
	 * ({@link #RANK_TIER}), more so the higher the tier is above what a rank needs; never below {@code min}.
	 */
	static int pickRank(ServerLevel level, Vec3 at, int min) {
		Player near = level.getNearestPlayer(at.x, at.y, at.z, 256.0, false);
		int tier = near == null ? 0 : Math.max(0, ZFighterKingdoms.worldTier(near));
		int[] weight = new int[RANKS.length];
		int total = 0;
		for (int r = min; r < RANKS.length; r++) {
			if (r == 0 || RANK_TIER[r] <= tier) {
				weight[r] = RANK_WEIGHT[r] * (1 + Math.max(0, tier - RANK_TIER[r]));
				total += weight[r];
			}
		}
		if (total == 0) {
			return min;
		}
		int roll = level.getRandom().nextInt(total);
		for (int r = min; r < RANKS.length; r++) {
			roll -= weight[r];
			if (roll < 0) {
				return r;
			}
		}
		return min;
	}

	public static Component rankName(int rank) {
		return Component.translatable("patrol.jaymospowers.rank." + rank);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		if (!FLIERS.isEmpty()) {
			fliers();
		}
		if (!TRIPS.isEmpty()) {
			trips();
		}
		long ticks = server.getTickCount();
		if (ticks % THINK_EVERY == 0) {
			for (ServerLevel level : server.getAllLevels()) {
				if (!level.players().isEmpty()) {
					patrolmen(level);
				}
			}
		}
		if (ticks % 20 == 0 && !PURSUITS.isEmpty()) {
			pursuits(server);
		}
		if (ticks % 20 == 0 && !SHOWDOWNS.isEmpty()) {
			showdowns();
		}
		if (ticks % 600 == 0) {
			recruiters(server);
		}
	}

	/** (0.19.1) A raider band came down by {@code where}: the Patrol may be on its tail, a little behind it. */
	static void pursue(ServerLevel level, UUID band, BlockPos where) {
		if (!ZFighterNpcs.villagers() || !ZFighterKingdoms.present() || level.getRandom().nextFloat() >= PURSUIT_CHANCE) {
			return;
		}
		PURSUITS.add(new Pursuit(level, band, where, level.getGameTime() + PURSUIT_DELAY));
	}

	/** Pursuits whose time has come: the patrolman's pod comes down by where the band landed, if the band is still there. */
	private static void pursuits(MinecraftServer server) {
		for (Iterator<Pursuit> it = PURSUITS.iterator(); it.hasNext();) {
			Pursuit p = it.next();
			if (p.level().getGameTime() < p.at()) {
				continue;
			}
			it.remove();
			// (GP1) the band already beaten by someone near: he comes down all the same, annoyed and grateful at once
			if (!ZFighterRaiders.raiders(p.band()).isEmpty() || ZFighterPatrolBeats.lateFor(p.level(), p.band(), p.where())) {
				arrive(p.level(), p.where(), p.level().getRandom().nextInt(NAMES), Cause.PURSUIT, p.band(), PURSUIT_STAY);
			}
		}
	}

	/**
	 * A tyrant is down ({@code tyrant}'s id, or the raider band {@code band} whose chief he is) at {@code near}: from a late world tier
	 * the Patrol may send an officer after him, a pod coming down a little later.
	 */
	static void showdown(ServerLevel level, BlockPos near, @Nullable UUID tyrant, @Nullable UUID band) {
		if (!ZFighterNpcs.villagers() || !ZFighterKingdoms.present() || level.getRandom().nextFloat() >= SHOWDOWN_CHANCE
			|| level.getNearestPlayer(near.getX(), near.getY(), near.getZ(), SHOWDOWN_NEAR,
				p -> !p.isSpectator() && ZFighterKingdoms.worldTier((Player)p) >= SHOWDOWN_TIER) == null) {
			return;
		}
		SHOWDOWNS.add(new Showdown(level, near, tyrant, band, level.getGameTime() + SHOWDOWN_DELAY));
	}

	/** Showdowns whose time has come: if the tyrant still stands, a pod comes down off him and the players near hear a rumour. */
	private static void showdowns() {
		for (Iterator<Showdown> it = SHOWDOWNS.iterator(); it.hasNext();) {
			Showdown s = it.next();
			if (s.level().getGameTime() < s.at()) {
				continue;
			}
			it.remove();
			LivingEntity tyrant = null;
			if (s.tyrant() != null && s.level().getEntity(s.tyrant()) instanceof LivingEntity e && e.isAlive()) {
				tyrant = e;
			} else if (s.band() != null) {
				for (LivingEntity r : ZFighterRaiders.raiders(s.band())) {
					if (tyrant == null || r instanceof ZFighterRogue rogue && rogue.tyrant()) {
						tyrant = r;
					}
				}
			}
			if (tyrant == null) {
				continue;
			}
			ServerLevel level = s.level();
			if (arrive(level, tyrant.blockPosition(), level.getRandom().nextInt(NAMES), Cause.SHOWDOWN, tyrant.getUUID(), SHOWDOWN_STAY, SHOWDOWN_MIN, SHOWDOWN_MAX, false)) {
				String line = "news.jaymospowers.showdown." + level.getRandom().nextInt(SHOWDOWN_LINES);
				for (ServerPlayer player : level.players()) {
					if (player.distanceToSqr(tyrant) <= SHOWDOWN_NEAR * SHOWDOWN_NEAR) {
						ZFighterKingdoms.word(player, Component.translatable(line));
					}
				}
			}
		}
	}

	/** Every tick: the fighters on their way to a rival fly on, and are let go once they have arrived (or the rival is gone). */
	private static void trips() {
		for (Iterator<Trip> it = TRIPS.iterator(); it.hasNext();) {
			Trip t = it.next();
			if (t.mob().isRemoved() || !t.mob().isAlive() || !(t.mob().level() instanceof ServerLevel level)
				|| !(level.getEntity(t.rival()) instanceof LivingEntity rival) || !rival.isAlive() || Brawl.flyTo(t.mob(), rival)) {
				it.remove();
			}
		}
	}

	/** {@code mob} flies at {@code rival} until he is there. */
	private static void flyAt(Mob mob, LivingEntity rival) {
		for (Trip t : TRIPS) {
			if (t.mob() == mob) {
				return;
			}
		}
		TRIPS.add(new Trip(mob, rival.getUUID()));
	}

	/** (0.19.1) Now and then, by day: a strong fighter out under the sky whom the Patrol has heard of gets a recruiter. */
	private static void recruiters(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (!ZFighterNpcs.villagers() || !ZFighterKingdoms.present() || !level.isBrightOutside()) {
			return;
		}
		long now = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || member(player) || now < player.getAttachedOrElse(RECRUIT_NEXT, 0L)
				|| ZFighterScouter.powerLevel(player) < RECRUIT_POWER || !level.canSeeSky(player.blockPosition().above())) {
				continue;
			}
			int tier = ZFighterKingdoms.openTier(player);
			if (tier >= 0 && tier < RANK_TIER[0] || recruiterFor(level, player)) {
				continue;
			}
			if (arrive(level, player.blockPosition(), level.getRandom().nextInt(NAMES), Cause.RECRUIT, player.getUUID(), RECRUIT_STAY)) {
				player.setAttached(RECRUIT_NEXT, now + RECRUIT_GAP);
				return;
			}
		}
	}

	/** Whether a recruiter is already down (or coming down) for {@code player}. */
	private static boolean recruiterFor(ServerLevel level, ServerPlayer player) {
		for (PathfinderMob man : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(RECRUIT_LOST), ZFighterPatrol::patrolman)) {
			Visit v = man.getAttached(VISIT);
			if (v != null && v.cause() == Cause.RECRUIT && v.target().filter(player.getUUID()::equals).isPresent()) {
				return true;
			}
		}
		return false;
	}

	/** A patrolman's pod starts down over open ground by {@code seat}, for {@code cause}; true if a spot was found. */
	static boolean arrive(ServerLevel level, BlockPos seat, int name, Cause cause, UUID target, int stay) {
		return arrive(level, seat, name, cause, target, stay, LAND_MIN, LAND_MAX, true);
	}

	/** The same, landing {@code min} to {@code max} blocks off {@code seat}, on a landing yard's pad only if {@code yard}. */
	static boolean arrive(ServerLevel level, BlockPos seat, int name, Cause cause, UUID target, int stay, int min, int max, boolean yard) {
		RandomSource random = level.getRandom();
		// (0.18.54) a landing yard within reach: down on a free pad, and the town named for it
		BlockPos pad = yard ? ZFighterYard.freePad(level, seat) : null;
		if (pad != null) {
			streak(level, land(level, pad, name, PodLook.CUTTER, f -> {
				stepOut((ServerLevel)f.pod.level(), f, cause, target, stay);
				ZFighterKingdoms.yardTouched((ServerLevel)f.pod.level(), f.ground);
			}));
			level.playSound(null, pad.getX(), pad.getY() + 20, pad.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 3.0F, 0.6F);
			return true;
		}
		for (int tries = 0; tries < 12; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = min + random.nextDouble() * (max - min);
			int x = seat.getX() + (int)Math.round(Math.cos(angle) * distance), z = seat.getZ() + (int)Math.round(Math.sin(angle) * distance);
			BlockPos ground = ZFighterSpace.surface(level, x, z);
			if (ground == null) {
				continue;
			}
			streak(level, land(level, ground, name, PodLook.CUTTER, f -> stepOut((ServerLevel)f.pod.level(), f, cause, target, stay)));
			level.playSound(null, ground.getX(), ground.getY() + 20, ground.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 3.0F, 0.6F);
			return true;
		}
		return false;
	}

	/**
	 * (GP1) A patrolman's pod comes in at a slant from {@link #STREAK_OUT} blocks off, a trail of fire seen from far away (the
	 * particles reach every player in range, past the usual limit).
	 */
	static void streak(ServerLevel level, Flier f) {
		double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
		f.streaks = true;
		slant(f, angle, STREAK_OUT);
	}

	/** It comes in from {@code out} blocks off in the direction {@code angle}, its nose the way it goes. */
	private static void slant(Flier f, double angle, double out) {
		f.slant = new Vec3(Math.cos(angle) * out, 0.0, Math.sin(angle) * out);
		f.pod.setPos(f.ground.getX() + 0.5 + f.slant.x, f.pod.getY(), f.ground.getZ() + 0.5 + f.slant.z);
		f.pod.setYRot((float) Math.toDegrees(Math.atan2(f.slant.x, -f.slant.z)));
		f.pod.tilt((float) Math.toDegrees(Math.atan2(ARRIVE_HEIGHT, out)), 0.0F);
	}

	/** A space pod starts down out of the sky toward {@code ground}; {@code landed} runs when it sets down. */
	static Flier land(ServerLevel level, BlockPos ground, int name, java.util.function.Consumer<Flier> landed) {
		return land(level, ground, name, PodLook.OWN, landed);
	}

	/** The same in a craft that looks like {@code look}: nose first down a slant, or, a drop pod, straight down and fast. */
	static Flier land(ServerLevel level, BlockPos ground, int name, PodLook look, java.util.function.Consumer<Flier> landed) {
		PodEntity pod = pod(level, new Vec3(ground.getX() + 0.5, ground.getY() + (look.drops() ? DROP_HEIGHT : ARRIVE_HEIGHT), ground.getZ() + 0.5));
		pod.setLook(look);
		Flier flier = new Flier(pod, ground, true, name, landed);
		FLIERS.add(flier);
		pod.addTag(FLYING_TAG);
		pod.setHovering(true);
		pod.setBurn(look.drops() ? PodEntity.COASTING : PodEntity.BURNING);
		if (!look.drops()) {
			slant(flier, level.getRandom().nextDouble() * Math.PI * 2.0, APPROACH_OUT);
		}
		return flier;
	}

	/** Where the {@code i}th of {@code of} who step out of {@code pod} stand: out on its right, or spread round a drop pod's fallen sides. */
	public static Vec3 beside(ServerLevel level, PodEntity pod, int i, int of) {
		double a = Math.toRadians(pod.getYRot()) + (pod.look().drops() ? Math.PI * 2.0 * i / Math.max(1, of) : 0.0), out = pod.look().beside();
		double x = pod.getX() - Math.cos(a) * out, z = pod.getZ() - Math.sin(a) * out;
		int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
		// (a slope's step up or down; under a roof or by a cliff, level with it)
		return new Vec3(x, Math.abs(ground - pod.getY()) <= 2.0 ? ground : pod.getY(), z);
	}

	/**
	 * A Patrol craft comes down out of the sky to {@code ground}, and {@code landed} runs with it when it sets down.
	 */
	public static PodEntity dropPod(ServerLevel level, BlockPos ground, java.util.function.Consumer<PodEntity> landed) {
		return dropPod(level, ground, PodLook.CUTTER, landed);
	}

	/** The same in somebody else's (Future's strike teams come down in their own). */
	public static PodEntity dropPod(ServerLevel level, BlockPos ground, PodLook look, java.util.function.Consumer<PodEntity> landed) {
		return land(level, ground, 0, look, f -> landed.accept(f.pod)).pod;
	}

	/** A Patrol cutter hanging at {@code at} in deep space (incursion.Answer moves it). */
	public static PodEntity guardPod(ServerLevel level, Vec3 at) {
		PodEntity pod = pod(level, at);
		pod.setLook(PodLook.CUTTER);
		pod.setHovering(true);
		return pod;
	}

	/** A patrolman comes down after {@code foe}, one of a falling world's raiders by {@code near} (incursion.Answer). */
	public static boolean answer(ServerLevel level, BlockPos near, UUID foe) {
		return ZFighterNpcs.villagers() && arrive(level, near, level.getRandom().nextInt(NAMES), Cause.SHOWDOWN, foe, SHOWDOWN_LINGER * 2);
	}

	/** A patrolman comes down by {@code near}, where somebody wrote of a falling world ({@code incursion.SkyWatch}), and looks the town over for {@code stay} ticks, fighting what he finds. */
	public static boolean called(ServerLevel level, BlockPos near, int stay) {
		return ZFighterNpcs.villagers() && arrive(level, near, level.getRandom().nextInt(NAMES), Cause.CALLED, new UUID(0L, 0L), stay);
	}

	/** How long the two who come to ask for something back stay for an answer (ticks). */
	private static final int ASK_STAY = 4000;

	/** Two of the Patrol come down to ask {@code player} for what they brought out of a day gone by ({@code farwatch.FarwatchRecovers}). False if they can't. */
	public static boolean asks(ServerPlayer player) {
		return ZFighterNpcs.villagers() && arrive(player.level(), player.blockPosition(), player.getRandom().nextInt(NAMES), Cause.ASK, player.getUUID(), ASK_STAY);
	}

	/** (An operator's) a sergeant comes for somebody near {@code player} now. */
	public static boolean enlistNow(ServerPlayer player) {
		return PatrolRecruits.comes(player);
	}

	/** {@code man} has his answer: he goes home. */
	public static void sent(LivingEntity man) {
		Visit visit = man.getAttached(VISIT);
		if (visit != null) {
			man.setAttached(VISIT, visit.leaving(man.level().getGameTime()));
		}
	}

	/** {@code man} has come to ask somebody for something: he walks up and waits for their answer, and goes once he's had it. */
	private static void asking(ServerLevel level, PathfinderMob man, Visit visit, long now) {
		man.setTarget(null);
		ServerPlayer player = visit.target().map(level::getPlayerByUUID).orElse(null) instanceof ServerPlayer p && p.isAlive() && man.distanceTo(p) < RECRUIT_LOST ? p : null;
		if (player == null || !com.jaymospowers.power.zfighter.farwatch.FarwatchRecovers.wants(player)) {
			man.setAttached(VISIT, visit.leaving(now + ANSWERED_STAY));
			return;
		}
		man.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (man.distanceTo(player) > RECRUIT_CLOSE) {
			man.getNavigation().moveTo(player, 0.8);
			return;
		}
		man.getNavigation().stop();
		if (man.addTag("jaymospowers.patrol_hailed")) {
			ZFighterKingdoms.say(man, com.jaymospowers.power.zfighter.farwatch.FarwatchRecovers.hail(player), 0xFFFFFFFF, 24.0);
		}
	}

	/** Whether {@code e} is a patrolman. */
	public static boolean patrol(Entity e) {
		return patrolman(e);
	}

	/** (Black Panther r7) A parked pod lifts off and is gone. */
	public static void liftOff(ServerLevel level, PodEntity pod) {
		takeOff(level, pod);
	}

	/** A parked pod at {@code at} goes up and away. */
	static void takeOff(ServerLevel level, PodEntity pod) {
		FLIERS.add(new Flier(pod, pod.blockPosition(), false, 0, null));
		pod.addTag(FLYING_TAG);
		pod.setHovering(true);
		pod.setOpen(false);
		level.playSound(null, pod.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 3.0F, 0.5F);
	}

	/** A pod nobody can take (0.18.49: a complete pod entity, locked by {@link #POD_TAG}). */
	static PodEntity pod(ServerLevel level, Vec3 at) {
		PodEntity pod = PodEntity.spawn(level, at, true, ZFighterSpace.MAX_FUEL);
		// a Patrol keel has every socket
		pod.setSockets(com.jaymospowers.power.zfighter.pod.PodModules.MOST_SOCKETS);
		pod.addTag(POD_TAG);
		return pod;
	}

	/** Pods coming down and going up. */
	private static void fliers() {
		// walk a copy: a landed callback (an arrest pickup's writLeave) sends the pod back up through takeOff, which adds to FLIERS
		for (Flier f : new ArrayList<>(FLIERS)) {
			if (!FLIERS.contains(f)) {
				continue;
			}
			if (f.pod.isRemoved() || !(f.pod.level() instanceof ServerLevel level)) {
				FLIERS.remove(f);
				continue;
			}
			Vec3 at = f.pod.position();
			f.ticks++;
			boolean drops = f.pod.look().drops();
			if (drops) {
				if (f.arriving ? at.y - f.ground.getY() < DROP_FAST / DROP_CATCH : f.ticks > DROP_SHUTS) {
					// (its four thrusters, lit to catch it)
					level.sendParticles(ParticleTypes.FLAME, at.x, at.y - 0.2, at.z, 14, f.pod.look().width * 0.3, 0.1, f.pod.look().width * 0.3, 0.09);
					level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y - 0.6, at.z, 5, 0.7, 0.2, 0.7, 0.04);
				} else if (f.arriving) {
					level.sendParticles(ParticleTypes.FLAME, true, true, at.x, at.y + f.pod.look().height, at.z, 4, 0.5, 0.6, 0.5, 0.02);
					level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, at.x, at.y + f.pod.look().height + 1.0, at.z, 1, 0.2, 0.4, 0.2, 0.0);
				}
			} else {
				// (out behind it, whichever way its nose is)
				Vec3 tail = at.add(0.0, f.pod.getBbHeight() * 0.4, 0.0).subtract(Vec3.directionFromRotation(f.pod.getXRot(), f.pod.getYRot()).scale(f.pod.getBbWidth() * 0.9));
				level.sendParticles(ParticleTypes.FLAME, tail.x, tail.y, tail.z, 6, 0.25, 0.15, 0.25, 0.05);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, tail.x, tail.y, tail.z, 2, 0.3, 0.15, 0.3, 0.02);
			}
			if (f.arriving && drops) {
				falls(level, f, at);
				continue;
			}
			if (f.arriving) {
				double left = at.y - f.ground.getY();
				double speed = Mth.clamp(left * 0.05, 0.12, ARRIVE_SPEED);
				if (f.slant != null) {
					// nose down along its way, level again by the time it's down
					double steep = Math.toDegrees(Math.atan2(ARRIVE_HEIGHT, f.slant.length()));
					f.pod.tilt((float) (steep * Mth.smoothstep((float) Mth.clamp((left - 1.0) / FLARE, 0.0, 1.0))), 0.0F);
				}
				if (f.slant != null && left > speed && f.ticks <= 600) {
					// at a slant: the way across shrinks with the height, and the streak is drawn for everyone in sight
					double share = Math.max(0.0, (left - speed) / ARRIVE_HEIGHT);
					double x = f.ground.getX() + 0.5 + f.slant.x * share, z = f.ground.getZ() + 0.5 + f.slant.z * share;
					if (f.streaks && left > STREAK_LOW) {
						level.sendParticles(ParticleTypes.FLAME, true, true, at.x, at.y, at.z, 4, 0.2, 0.2, 0.2, 0.01);
						level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, at.x, at.y + 0.3, at.z, 1, 0.1, 0.1, 0.1, 0.0);
					}
					f.pod.setPos(x, at.y - speed, z);
					continue;
				}
				if (left <= speed || f.ticks > 600) {
					down(level, f);
					level.playSound(null, f.ground, SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 1.0F, 0.7F);
					continue;
				}
				f.pod.setPos(at.x, at.y - speed, at.z);
			} else if (drops) {
				// its sides drawn up, then straight up, faster and faster
				int up = f.ticks - DROP_SHUTS;
				f.pod.setBurn(up > 0 ? PodEntity.BOOSTING : PodEntity.COASTING);
				f.pod.setPos(at.x, at.y + Mth.clamp(up * 0.05, 0.0, DROP_FAST), at.z);
				if (up >= DEPART_TICKS) {
					f.pod.discard();
					FLIERS.remove(f);
				}
			} else {
				// up off the ground, then its nose up and away along it
				double speed = Math.min(DEPART_SPEED, 0.1 + f.ticks * 0.03), nose = LEAVES_NOSE * Mth.smoothstep((float) Mth.clamp((f.ticks - LIFTS) / 24.0, 0.0, 1.0));
				Vec3 on = Vec3.directionFromRotation((float) -nose, f.pod.getYRot()), way = new Vec3(0.0, 1.0, 0.0).lerp(on, nose / LEAVES_NOSE).normalize().scale(speed);
				f.pod.tilt((float) -nose, 0.0F);
				f.pod.setBurn(f.ticks > LIFTS ? PodEntity.BOOSTING : PodEntity.BURNING);
				f.pod.setPos(at.x + way.x, at.y + way.y, at.z + way.z);
				if (f.ticks >= DEPART_TICKS) {
					f.pod.discard();
					FLIERS.remove(f);
				}
			}
		}
	}

	/** On the ground: it stands there level with its fire out, and whoever it brought steps out. */
	private static void down(ServerLevel level, Flier f) {
		f.pod.setPos(f.ground.getX() + 0.5, f.ground.getY(), f.ground.getZ() + 0.5);
		f.pod.tilt(0.0F, 0.0F);
		f.pod.setBurn(PodEntity.PARKED);
		f.pod.removeTag(FLYING_TAG);
		f.pod.setHovering(false);
		level.sendParticles(ParticleTypes.CLOUD, f.ground.getX() + 0.5, f.ground.getY() + 0.2, f.ground.getZ() + 0.5, 30, 1.4, 0.1, 1.4, 0.1);
		clear(level, f.pod);
		// (first off the list: what steps out may send it straight back up)
		FLIERS.remove(f);
		if (f.landed != null) {
			f.landed.accept(f);
		}
	}

	/** Whoever was standing where {@code pod} has come down is put beside it: a craft is solid, and they'd be shut in it for good. */
	private static void clear(ServerLevel level, PodEntity pod) {
		int i = 0;
		for (LivingEntity under : level.getEntitiesOfClass(LivingEntity.class, pod.getBoundingBox(), e -> e.isAlive() && !e.isSpectator() && e.getVehicle() == null)) {
			Vec3 at = beside(level, pod, i++, 6);
			under.teleportTo(at.x, at.y, at.z);
		}
	}

	/** A drop pod on its way down: falling, caught by its thrusters at the last, down with a thump that shakes the ground, its sides falling open. */
	private static void falls(ServerLevel level, Flier f, Vec3 at) {
		double left = at.y - f.ground.getY(), speed = Mth.clamp(left * DROP_CATCH, DROP_SLOW, DROP_FAST);
		if (left > speed && f.ticks <= 600) {
			f.pod.setBurn(speed < DROP_FAST ? PodEntity.BOOSTING : PodEntity.COASTING);
			f.pod.setPos(at.x, at.y - speed, at.z);
			return;
		}
		BlockPos under = f.ground.below();
		if (!level.getBlockState(under).isAir()) {
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(under)), at.x, f.ground.getY() + 0.2, at.z, 60, 1.6, 0.2, 1.6, 0.3);
		}
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, f.ground.getY() + 0.3, at.z, 16, 1.5, 0.1, 1.5, 0.03);
		level.playSound(null, f.ground, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 2.0F, 0.6F);
		level.playSound(null, f.ground, SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 1.6F, 0.6F);
		for (ServerPlayer player : level.players()) {
			double far = player.position().distanceTo(at);
			if (far < DROP_SHAKES) {
				com.jaymospowers.core.Shakes.send(player, (float) (1.0 - far / DROP_SHAKES), Vec3.atBottomCenterOf(f.ground));
			}
		}
		f.pod.setOpen(true);
		down(level, f);
	}

	/** Down: the patrolman steps out beside his cutter, with his gift, for a stay. */
	private static void stepOut(ServerLevel level, Flier f, Cause cause, UUID target, int stay) {
		BlockPos ground = f.ground;
		Vec3 feet = beside(level, f.pod, 0, 1);
		LivingEntity man = ZFighterNpcs.villager(level, feet, level.getRandom().nextFloat() * 360.0F, TAG, "entity.jaymospowers.patrolman_" + f.name,
			f.name % 4 == 1);
		if (man == null) {
			f.pod.discard();
			return;
		}
		man.setAttached(VISIT, new Visit(ground, level.getGameTime() + stay, cause, java.util.Optional.of(target)));
		// (NPC fights 1b) his rank: at least a Sergeant, who has the gift and leads; a showdown's officer is at least an Inspector
		enlist(man, f.name, pickRank(level, feet, cause == Cause.SHOWDOWN ? SHOWDOWN_RANK : PatrolSquad.LEADS));
		if (cause != Cause.RECRUIT && cause != Cause.ENLIST) {
			PatrolSquad.with(level, man, f.name, ground, level.getGameTime() + stay, cause == Cause.ASK ? 1 : PatrolSquad.MANY);
		}
		ZFighterPatrolBeats.landed(level, man, cause, target);
	}

	/** {@code man} is {@code name} of the Patrol, of {@code rank}: stored on him, shown in his name, and what he's made of; from Sergeant up with the gift, below it with a baton. */
	static void enlist(LivingEntity man, int name, int rank) {
		setRank(man, rank);
		if (rank >= PatrolSquad.LEADS) {
			Gifted.give(man, "zfighter", Gifted.BOLD, true, true);
		} else {
			armed(man);
		}
		man.setCustomName(Component.translatable("entity.jaymospowers.patrol_ranked", rankName(rank), Component.translatable("entity.jaymospowers.patrol_name." + name)));
		var health = man.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(health.getBaseValue() * HEALTH_BY_RANK[rank]);
			man.setHealth(man.getMaxHealth());
		}
		var armour = man.getAttribute(Attributes.ARMOR);
		if (armour != null) {
			armour.setBaseValue(armour.getBaseValue() + ARMOR_BY_RANK[rank]);
		}
	}

	/** {@code man} has his baton in his hand. */
	static void armed(LivingEntity man) {
		man.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(PatrolBaton.ITEM));
		if (man instanceof Mob mob) {
			mob.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0.0F);
		}
	}

	/** Every half second: each patrolman fights what is near, roams, or, his stay over, goes home. */
	private static void patrolmen(ServerLevel level) {
		List<PathfinderMob> men = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			for (PathfinderMob man : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(96.0), e -> e.isAlive() && patrolman(e))) {
				if (!men.contains(man)) {
					men.add(man);
				}
			}
		}
		long now = level.getGameTime();
		for (PathfinderMob man : men) {
			patrol(level, man, now);
		}
	}

	private static void patrol(ServerLevel level, PathfinderMob man, long now) {
		Visit visit = man.getAttached(VISIT);
		if (visit == null || visit.cause() == Cause.NONE) {
			// (0.19.1) one with no reason to be here (an older save's, or come some other way): he goes home now
			visit = new Visit(visit == null ? man.blockPosition() : visit.pod(), now, Cause.NONE, java.util.Optional.empty());
			man.setAttached(VISIT, visit);
		}
		if (visit.cause() == Cause.POST) {
			PatrolPost.step(level, man, visit);
			return;
		}
		if (visit.cause() == Cause.GUARD) {
			PatrolPost.guards(level, man, visit, now);
			return;
		}
		if (visit.cause() == Cause.SPAR) {
			// (farwatch.hold.HoldSpar has him, till the bout's over; one left by a save goes)
			if (now > visit.leave()) {
				man.discard();
			}
			return;
		}
		if (visit.cause() == Cause.SQUAD) {
			PatrolSquad.step(level, man, visit, now);
			return;
		}
		// (GP1, GP3) his scenes: a drink he's sharing, a question for an officer who let a framed man go
		if (ZFighterPatrolBeats.think(level, man, visit, now)) {
			return;
		}
		visit = man.getAttachedOrElse(VISIT, visit);
		Vec3 pod = Vec3.atBottomCenterOf(visit.pod());
		if (now >= visit.leave()) {
			if (man.distanceToSqr(pod) < 9.0 || now > visit.leave() + 1200) {
				depart(level, man, visit);
			} else {
				man.setTarget(null);
				man.getNavigation().moveTo(pod.x, pod.y, pod.z, 0.8);
			}
			return;
		}
		// the Patrol as lawmen (PatrolLaw): one come for a crooked officer, or an officer's partner
		if (visit.cause() == Cause.ARREST && PatrolLaw.arrest(level, man, visit)) {
			return;
		}
		if (visit.cause() == Cause.ENLIST) {
			PatrolRecruits.enlists(level, man, visit, now);
			return;
		}
		if (visit.cause() == Cause.ASK) {
			asking(level, man, visit, now);
			return;
		}
		if (visit.cause() == Cause.PARTNER) {
			PatrolLaw.partnerStep(level, man, visit);
			return;
		}
		LivingEntity foe = null;
		@Nullable ServerPlayer recruit = null;
		if (visit.cause() == Cause.PURSUIT) {
			// the band he came after, wherever its raiders are; once it is beaten or gone he lingers a little and leaves
			UUID band = visit.target().orElse(null);
			List<? extends LivingEntity> raiders = band == null ? List.of() : ZFighterRaiders.raiders(band);
			if (raiders.isEmpty()) {
				if (visit.leave() > now + PURSUIT_LINGER) {
					visit = visit.leaving(now + PURSUIT_LINGER);
					man.setAttached(VISIT, visit);
					// (GP1) the band is beaten: whoever fought it is paid, and the nearest gets a drink and a story
					if (band != null) {
						ZFighterPatrolBeats.bandDown(level, man, visit, band);
					}
				}
			} else {
				foe = nearest(man, raiders, PURSUIT_RANGE);
			}
		} else if (visit.cause() == Cause.RECRUIT) {
			UUID id = visit.target().orElse(null);
			recruit = id != null && level.getPlayerByUUID(id) instanceof ServerPlayer p && p.isAlive() && man.distanceTo(p) < RECRUIT_LOST ? p : null;
			if (recruit == null || member(recruit)) {
				// they are gone, or already sworn in: nothing left for him here
				man.setAttached(VISIT, visit.leaving(now + ANSWERED_STAY));
			}
		}
		if (visit.cause() == Cause.SHOWDOWN) {
			// the tyrant he came for: he flies at him until he is near, the tyrant flying to meet him; once the tyrant has fallen or gone he lingers and leaves
			UUID id = visit.target().orElse(null);
			LivingEntity tyrant = id != null && level.getEntity(id) instanceof LivingEntity e && e.isAlive() ? e : null;
			if (tyrant == null) {
				if (visit.leave() > now + SHOWDOWN_LINGER) {
					man.setAttached(VISIT, visit.leaving(now + SHOWDOWN_LINGER));
				}
			} else {
				foe = tyrant;
				double apart = man.distanceTo(tyrant);
				if (apart > SHOWDOWN_FLY) {
					man.setTarget(tyrant);
					flyAt(man, tyrant);
					if (apart < SHOWDOWN_MEET && tyrant instanceof Mob rogue) {
						rogue.setTarget(man);
						flyAt(rogue, man);
					}
					return;
				}
			}
		}
		if (foe == null) {
			foe = foe(level, man, visit.cause() == Cause.RECRUIT ? SIDE_FIGHT : FIGHT_RANGE);
		}
		if (foe != null) {
			fight(level, man, foe, PUNCH);
			return;
		}
		man.setTarget(null);
		if (recruit != null && !member(recruit)) {
			// he came for them: he walks up and waits by them for their answer
			man.getLookControl().setLookAt(recruit, 30.0F, 30.0F);
			if (man.distanceTo(recruit) > RECRUIT_CLOSE) {
				man.getNavigation().moveTo(recruit, 0.8);
			} else {
				man.getNavigation().stop();
				// (GP2) the scouter, the number over their head, the whistle and the private word
				ZFighterPatrolBeats.recruitNear(level, man, recruit);
			}
			return;
		}
		if (man.getNavigation().isDone() && man.getRandom().nextInt(ROAM_EVERY / THINK_EVERY) == 0) {
			// the band beaten, he looks the ground over by his pod before he goes
			RandomSource random = man.getRandom();
			double x = pod.x + (random.nextDouble() * 2.0 - 1.0) * ROAM, z = pod.z + (random.nextDouble() * 2.0 - 1.0) * ROAM;
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
			man.getNavigation().moveTo(x, y, z, 0.6);
		}
	}

	/**
	 * He closes on {@code foe} and fights it: strings of blows of {@code damage} (his punch, by rank) with a finisher that throws it, a rush
	 * after it and a follow-up ({@link ZFighterStrings}), and a beam, a seeking volley or a charged blast at range ({@link ZFighterNpcKi}). The
	 * old single punch every 16 ticks is gone.
	 */
	static void fight(ServerLevel level, PathfinderMob man, LivingEntity foe, float damage) {
		if (manRank(man) < PatrolSquad.LEADS && Gifted.power(man) == null) {
			PatrolSquad.fight(level, man, foe, damage / PUNCH * PUNCH_BY_RANK[manRank(man)]);
			return;
		}
		man.setTarget(foe);
		man.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		// the fighter brain ({@link Brawl}): he flies at a foe in the air, dashes, dodges, guards (his rank is his Patrol's, before the world tier)
		Brawl.tick(level, man, foe, Brawl.Profile.gifted(BRAWL_RANKS[manRank(man)], man), ZFighterStrings.engaged(man) || man.distanceTo(foe) <= REACH,
			ZFighterStrings.rushing(man));
		int rank = manRank(man);
		double fists = damage * PUNCH_BY_RANK[rank];
		if (ZFighterStrings.rushing(man)) {
			return;
		}
		if (man.distanceTo(foe) > REACH) {
			if (!Brawl.flying(man) && !ZFighterStrings.engaged(man)) {
				man.getNavigation().moveTo(foe, 1.0);
			}
		} else {
			man.getNavigation().stop();
		}
		ZFighterStrings.engage(level, man, foe, ZFighterStrings.Cfg.patrol(fists, rank));
		ZFighterNpcKi.decide(level, man, foe, fists, PATROL_KI_COLOR);
	}

	/**
	 * {@code mob}, one of the Farwatch (farwatch.Farwatch), closes on {@code foe} and fights it as the best of the Patrol do; {@code
	 * ki} if they throw it. Whatever else they can do is their gift's own business.
	 */
	public static void champion(ServerLevel level, PathfinderMob mob, LivingEntity foe, float damage, boolean ki) {
		brawl(level, mob, foe, damage, BRAWL_RANKS.length - 1);
		if (ki && !ZFighterStrings.rushing(mob)) {
			ZFighterNpcKi.decide(level, mob, foe, damage, PATROL_KI_COLOR);
		}
	}

	/** {@code mob} closes on {@code foe} and fights it with fists or what's in their hand, as well as a patrolman of {@code rank} (0-4) would. */
	public static void brawl(ServerLevel level, PathfinderMob mob, LivingEntity foe, float damage, int rank) {
		int top = Math.clamp(rank, 0, BRAWL_RANKS.length - 1);
		mob.setTarget(foe);
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		Brawl.tick(level, mob, foe, Brawl.Profile.gifted(BRAWL_RANKS[top], mob), ZFighterStrings.engaged(mob) || mob.distanceTo(foe) <= REACH,
			ZFighterStrings.rushing(mob));
		if (ZFighterStrings.rushing(mob)) {
			return;
		}
		if (mob.distanceTo(foe) > REACH) {
			if (!Brawl.flying(mob) && !ZFighterStrings.engaged(mob)) {
				mob.getNavigation().moveTo(foe, 1.1);
			}
		} else {
			mob.getNavigation().stop();
		}
		ZFighterStrings.engage(level, mob, foe, ZFighterStrings.Cfg.patrol(damage, top));
	}

	/** The nearest of {@code from} within {@code range} of him, or null. */
	private static @Nullable LivingEntity nearest(PathfinderMob man, List<? extends LivingEntity> from, double range) {
		LivingEntity best = null;
		double bestD = range * range;
		for (LivingEntity e : from) {
			double d = man.distanceToSqr(e);
			if (e.level() == man.level() && d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** The nearest monster or rogue fighter within reach of him, or null. */
	static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob man, double range) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		// his sworn foes first: a tyrant or one of a raider band's men within RIVAL_RANGE (a recruiter keeps to what is at hand)
		if (range > SIDE_FIGHT) {
			for (ZFighterRogue e : level.getEntitiesOfClass(ZFighterRogue.class, man.getBoundingBox().inflate(Math.max(range, RIVAL_RANGE)),
				e -> e.isAlive() && (e.tyrant() || e.raider()))) {
				double d = man.distanceToSqr(e);
				if (d < bestD) {
					bestD = d;
					best = e;
				}
			}
			if (best != null) {
				return best;
			}
		}
		AABB box = man.getBoundingBox().inflate(range);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e instanceof Enemy && !(e instanceof Player))) {
			double d = man.distanceToSqr(e);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** His stay is over: he climbs in and the pod goes up. */
	private static void depart(ServerLevel level, PathfinderMob man, Visit visit) {
		Vec3 at = Vec3.atBottomCenterOf(visit.pod());
		PodEntity pod = null;
		for (PodEntity d : level.getEntitiesOfClass(PodEntity.class, new AABB(visit.pod()).inflate(3.0), d -> d.entityTags().contains(POD_TAG))) {
			pod = d;
		}
		if (pod == null) {
			pod = pod(level, at);
			pod.setLook(PodLook.CUTTER);
		}
		PatrolSquad.leaves(level, man);
		man.discard();
		takeOff(level, pod);
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 30, 1.4, 0.2, 1.4, 0.1);
	}

	// ---------------------------------------------------------------- talking

	/** "Talk about work" with a patrolman ({@code ZFighterNpcs.talk}): his greeting and what to ask. */
	static void talk(ServerPlayer player, LivingEntity man) {
		if (man instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		if (ZFighterPatrolBeats.asksFirst(player, man)) {
			// (GP3) he has a question about the framed man you let go
			return;
		}
		Member member = player.getAttached(MEMBER);
		// (0.19.1) he says why he is here: the band he chases, or the fighter he came to find
		Visit visit = man.getAttached(VISIT);
		if (visit != null && visit.cause() == Cause.ASK && visit.target().filter(player.getUUID()::equals).isPresent()
			&& com.jaymospowers.power.zfighter.farwatch.FarwatchRecovers.wants(player)) {
			com.jaymospowers.power.zfighter.farwatch.FarwatchRecovers.patrol(player, man);
			return;
		}
		Cause cause = visit == null ? Cause.NONE : visit.cause();
		boolean forThem = cause == Cause.RECRUIT && visit.target().filter(player.getUUID()::equals).isPresent();
		// (Andy, 2026-12-31: "the lines were not accurate") what they're really here on, or the job you're on together
		Component work = PatrolWork.line(player, man);
		if (work == null) {
			String greet = member != null ? "greet.officer" : forThem ? "greet.recruit" : PatrolWork.chasing(man) ? "greet.pursuit"
				: ZFighterScouter.powerLevel(player) >= RECRUIT_POWER ? "greet.strong" : "greet";
			// (an officer's asked after their warrants only while they hold one: the last of those lines)
			work = line(greet, member != null && !PatrolWork.working(player) ? GREET_LINES - 1 : GREET_LINES, man);
		}
		menu(player, man, work, member);
	}

	private static void menu(ServerPlayer player, LivingEntity man, Component words, @Nullable Member member) {
		Runnable back = () -> menu(player, man, line("again", GREET_LINES, man), player.getAttached(MEMBER));
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.travels", true, () -> ZFighterNpcs.ask(player, man, story(man),
			List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		com.jaymospowers.power.zfighter.outer.OuterLaw.option(player, man, options, back);
		if (member == null) {
			if (PatrolLaw.warrant(player).crimes() > 0) {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.quietly", true, () -> {
					PatrolLaw.served(player, man, true);
					ZFighterNpcs.ask(player, man, Component.translatable("talk.jaymospowers.patrol.quietly"), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}));
			}
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.join", PatrolLaw.warrant(player).crimes() <= 0, () -> {
				if (ZFighterScouter.powerLevel(player) < RECRUIT_POWER) {
					ZFighterNpcs.ask(player, man, line("not_yet", NOT_YET_LINES, man), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
					return;
				}
				// (0.18.54) power is not enough: a Rookie has the first deed (Borderlands) behind them
				int tier = ZFighterKingdoms.openTier(player);
				if (tier >= 0 && tier < RANK_TIER[0]) {
					ZFighterNpcs.ask(player, man, Component.translatable("talk.jaymospowers.patrol.deeds"),
						List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
					return;
				}
				ZFighterNpcs.ask(player, man, line("offer", OFFER_LINES, man), List.of(
					// (GP2) sworn: "I swear it", and the license pinned on in a low shot
					ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.swear", true, () -> ZFighterPatrolBeats.sworn(player, man)),
					ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.later", true, () -> {
						// (0.19.1) a recruiter has his answer: he heads home, and asks again another time
						answered(man, player);
						back.run();
					})));
			}));
		} else {
			if (PatrolPost.desk(man)) {
				// the duty sergeant: what's on the board, and a lift down
				options.add(0, ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.board", com.jaymospowers.past.Cases.may(player), () -> com.jaymospowers.past.CaseRoom.open(player)));
				options.add(1, ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.trouble", true, () -> {
					net.minecraft.network.chat.MutableComponent out = Component.translatable("talk.jaymospowers.patrol.trouble");
					com.jaymospowers.power.zfighter.outer.OuterTroubles.board(player).forEach(one -> out.append("\n").append(one));
					ZFighterNpcs.ask(player, man, out, List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}));
				options.add(2, ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.down", !PatrolRides.riding(player), () -> {
					if (PatrolStart.waiting(player)) {
						PatrolStart.goes(player, man);
						return;
					}
					ZFighterKingdoms.say(man, line("down", REST_LINES, man), 0xFFFFFFFF, 24.0);
					PatrolRides.down(player);
				}));
			}
			Visit visit = man.getAttached(VISIT);
			long stay = visit == null ? 0L : visit.leave();
			boolean fuelled = member.fuelled() == stay;
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.fuel", !fuelled, () -> {
				player.setAttached(MEMBER, new Member(member.arrests(), stay));
				ZFighterSagas.give(player, new ItemStack(Items.BLAZE_POWDER, FUEL_GIFT));
				ZFighterNpcs.ask(player, man, line("fuel", REST_LINES, man), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
			}));
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.writ", officerRank(player) >= WRIT_RANK,
				() -> com.jaymospowers.power.zfighter.farworld.PatrolWrit.ask(player, man, back)));
			if (PatrolLaw.warrant(player).crimes() > 0) {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.quietly", true, () -> {
					PatrolLaw.served(player, man, true);
					ZFighterNpcs.ask(player, man, Component.translatable("talk.jaymospowers.patrol.quietly"), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}));
			}
			boolean partnered = player.getAttached(PatrolLaw.PARTNER) != null;
			if (ZFighterPatrolBeats.partnerOf(player) == man) {
				if (PatrolStart.waiting(player)) {
					options.add(0, ZFighterNpcs.Option.of("talk.jaymospowers.patrol.first.opt.go", !PatrolRides.riding(player), () -> PatrolStart.goes(player, man)));
				}
				// (GP4) your own partner: argue how he fights today, or play your parts on a case
				options.add(ZFighterNpcs.Option.of("patrol.jaymospowers.partner.opt.word", true, () -> ZFighterPatrolBeats.partnerWord(player, man, back)));
			}
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.partner", !partnered && officerRank(player) >= PatrolLaw.PARTNER_RANK
				&& PatrolLaw.warrant(player).crimes() <= 0, () -> {
				PatrolLaw.givePartner(player);
				ZFighterNpcs.ask(player, man, Component.translatable("talk.jaymospowers.patrol.partnered"), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
			}));
			if (PatrolSquad.with(player, man)) {
				// (one of the two who came along)
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.squad.home", true, () -> {
					ZFighterKingdoms.say(man, PatrolSquad.words("home", man), 0xFFFFFFFF, 24.0);
					PatrolSquad.home(player);
				}));
			} else if (!player.hasAttached(PatrolSquad.SQUAD)) {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.squad", PatrolSquad.may(player), () -> {
					PatrolSquad.give(player);
					ZFighterNpcs.ask(player, man, PatrolSquad.words("given", man), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}));
			}
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.relief", true, () -> ZFighterPatrolRelief.ask(player, man, back)));
			int own = rank(player, member.arrests()), on = PatrolDress.worn(player);
			boolean armed = player.getInventory().contains(stack -> stack.is(PatrolBaton.ITEM));
			if ((on != own || !armed) && PatrolDress.worn(man) >= 0) {
				// the uniform of your rank, for one in their own clothes or in an old rank's, and a baton for one without
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.uniform", true, () -> {
					PatrolDress.issue(player, own);
					if (!armed) {
						ZFighterSagas.give(player, new ItemStack(PatrolBaton.ITEM));
					}
					ZFighterNpcs.ask(player, man, Component.translatable("talk.jaymospowers.patrol.uniform"), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}));
			}
			// your Patrol file: rank, arrests on warrant, skip writs drawn, relief runs done
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.report", true, () -> ZFighterNpcs.ask(player, man,
				Component.translatable("talk.jaymospowers.patrol.file", rankName(rank(player, member.arrests())), member.arrests(),
					Integer.bitCount(player.getAttachedOrElse(com.jaymospowers.power.zfighter.farworld.PatrolWrit.ISSUED, 0)),
					ZFighterPatrolRelief.of(player).done()),
				List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		}
		// a pinch of stardust for one line of hint about the sky
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.stardust", com.jaymospowers.power.zfighter.pod.PodStardust.has(player), () -> {
			Component hint = com.jaymospowers.power.zfighter.pod.PodStardust.hint(player);
			ZFighterNpcs.ask(player, man, hint == null ? Component.translatable("talk.jaymospowers.stardust.none") : hint,
				List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
		}));
		ZFighterNpcs.ask(player, man, words, options);
	}

	/** A recruiter who came for {@code player} has had their answer: he leaves soon. */
	static void answered(LivingEntity man, ServerPlayer player) {
		Visit visit = man.getAttached(VISIT);
		if (visit != null && visit.cause() == Cause.RECRUIT && visit.target().filter(player.getUUID()::equals).isPresent()) {
			man.setAttached(VISIT, visit.leaving(man.level().getGameTime() + ANSWERED_STAY));
		}
	}

	/** The next of his travel stories, or that he has told them all. */
	static Component story(LivingEntity man) {
		int told = man.getAttachedOrElse(TOLD, 0);
		if ((told & YARD_STORY_BIT) == 0 && man.level() instanceof ServerLevel here) {
			// (0.18.54) a landing yard near: the town is a stop he names
			String town = ZFighterKingdoms.yardName(here, man.blockPosition(), ZFighterYard.RANGE);
			if (!town.isEmpty()) {
				man.setAttached(TOLD, told | YARD_STORY_BIT);
				return Component.translatable("talk.jaymospowers.patrol.yard", town);
			}
		}
		List<Integer> left = new ArrayList<>();
		for (int i = 0; i < STORIES; i++) {
			if ((told & (1 << i)) == 0) {
				left.add(i);
			}
		}
		if (left.isEmpty()) {
			return line("told", REST_LINES, man);
		}
		int next = left.get(man.getRandom().nextInt(left.size()));
		man.setAttached(TOLD, told | 1 << next);
		return Component.translatable("talk.jaymospowers.patrol.story." + next);
	}

	private static Component line(String name, int count, LivingEntity man) {
		return Component.translatable("talk.jaymospowers.patrol." + name + "." + (1 + man.getRandom().nextInt(count)));
	}

	/** Sworn in: an officer, with a pod full of fuel and the license. */
	static void join(ServerPlayer player) {
		player.setAttached(MEMBER, new Member(0, 0L));
		PatrolDress.issue(player, 0);
		ServerLevel level = player.level();
		// (0.18.49) a pod is no longer an item: a complete one, full of fuel, is set down beside the new officer
		PodEntity.spawn(level, ZFighterPodTrip.roomFor(level, player.blockPosition()), true, ZFighterSpace.MAX_FUEL)
			.setSockets(com.jaymospowers.power.zfighter.pod.PodModules.MOST_SOCKETS);
		ZFighterSagas.give(player, new ItemStack(LICENSE));
		ZFighterSagas.give(player, new ItemStack(PatrolBaton.ITEM));
		// (0.18.53) and the chart of Rustfall, where the Patrol's work is
		ZFighterSagas.give(player, com.jaymospowers.power.zfighter.sky.Charts.stack(ZFighterSpace.RUSTFALL));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.2F);
	}

	// ---------------------------------------------------------------- warrants

	/** Whether there's a Patrol warrant on {@code player}. */
	public static boolean wanted(ServerPlayer player) {
		return PatrolLaw.warrant(player).crimes() > 0;
	}

	/** {@code player} has shot down one of the Patrol's cutters: on the warrant. */
	public static void shotOneDown(ServerPlayer player) {
		PatrolLaw.Warrant w = PatrolLaw.warrant(player);
		player.setAttached(PatrolLaw.WARRANT, new PatrolLaw.Warrant(w.crimes() + 1, w.lastUntil(), w.nextLanding()));
	}

	/** One more thing on the Patrol's warrant for {@code player}, one of theirs (or of the Farwatch's): the board's shut to them, and somebody comes. */
	static void written(ServerPlayer player) {
		shotOneDown(player);
	}

	private static boolean licensed(ServerPlayer player) {
		if (!member(player)) {
			return false;
		}
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(LICENSE)) {
				return true;
			}
		}
		return false;
	}

	private static boolean flying(Entity e) {
		for (Flier f : FLIERS) {
			if (f.pod == e) {
				return true;
			}
		}
		return false;
	}

	/** Down on a far world ({@code ZFighterSpace.arrived}): a licensed officer may find a warrant out there. */
	static void arrived(ServerPlayer player, ZFighterSpace.@Nullable Dest dest) {
		PatrolLaw.arrived(player);
		issue(player, dest);
	}

	/** What {@link #issue} came to. */
	static final int ISSUED = 0, NO_LICENSE = 1, HOLDING = 2, NOTHING = 3;

	/** A licensed officer on {@code dest} is given a warrant if none is held, none was given for this world a day ago, and a rogue can be found. */
	private static int issue(ServerPlayer player, ZFighterSpace.@Nullable Dest dest) {
		if (dest == null || !licensed(player)) {
			return NO_LICENSE;
		}
		int planet = -1;
		for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
			if (ZFighterSpace.DESTS[i] == dest) {
				planet = i;
			}
		}
		if (planet < 0 || planet == ZFighterSpace.FUTURE || planet >= ZFighterSpace.SOLMERE) {
			return NOTHING;
		}
		if (PatrolCases.holding(player)) {
			return HOLDING;
		}
		ServerLevel level = player.level();
		String key = player.getUUID() + "|" + planet;
		long now = level.getGameTime();
		if (now < NEXT_WARRANT.getOrDefault(key, 0L)) {
			return NOTHING;
		}
		// (GP3) every warrant is a case: his camp far off, found by asking, his tracks, then the bust (PatrolCases)
		if (!PatrolCases.open(player, dest, planet, rank(player, player.getAttached(MEMBER).arrests()))) {
			return NOTHING;
		}
		NEXT_WARRANT.put(key, now + WARRANT_GAP);
		return ISSUED;
	}

	/** (Patch 9, tr_patrol) The warrant board of a Patrol post: an officer asks for the day's warrant on the world below, and is told why not. */
	public static void postWarrant(ServerPlayer player) {
		int result = issue(player, ZFighterSpace.here(player.level()));
		if (result != ISSUED) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.post_warrant." + result).withStyle(ChatFormatting.GRAY));
		}
	}

	static int bounty(int rank) {
		return (int)Math.round(BOUNTY_EMERALDS * (1.0 + RANK_PAYS * rank));
	}

	/** A criminal down outright: his officer is paid and the arrest counted ({@link PatrolCases}). */
	private static void afterDeath(LivingEntity dead, DamageSource source) {
		PatrolLaw.fell(dead);
		if (dead.entityTags().contains(WANTED_TAG)) {
			PatrolCases.died(dead);
		}
	}

	/**
	 * {@code owner} made an arrest ({@code name}): counted toward their rank, with training; {@code pay}: the Patrol's bounty
	 * too (an arrest for a realm is paid by the realm). A new rank is announced.
	 */
	static void countArrest(ServerPlayer owner, Component name, boolean pay) {
		Member member = owner.getAttachedOrElse(MEMBER, new Member(0, 0L)), now = new Member(member.arrests() + 1, member.fuelled());
		int was = rank(owner, member.arrests());
		owner.setAttached(MEMBER, now);
		if (pay) {
			ZFighterSagas.paySilver(owner, bounty(was)); // (0.20.0) the bounty is silver coins
		}
		trains(owner, was);
		PatrolRecruits.serves(owner);
		if (pay) {
			owner.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.arrest", name, KingdomsMoney.text(owner, KingdomsMoney.worth(bounty(was))), now.arrests())
				.withStyle(ChatFormatting.AQUA));
		} else {
			owner.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.arrest_handed", name, now.arrests()).withStyle(ChatFormatting.AQUA));
		}
		int rank = rank(owner, now.arrests());
		if (rank(now.arrests()) > rank(member.arrests()) && rank <= was) {
			// (0.18.54) the arrests are enough for the next rank; the deeds are not
			owner.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.held_back", rankName(rank(now.arrests()))).withStyle(ChatFormatting.GRAY));
		}
		if (promotes(owner, was, rank)) {
			owner.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.promoted", rankName(rank)).withStyle(ChatFormatting.GOLD));
		}
	}

	private static void trains(ServerPlayer owner, int rank) {
		if (Powers.has(owner, ZFighterPower.INSTANCE)) {
			ZFighterTraining.grant(owner, (int)Math.round(BOUNTY_TP * (1.0 + RANK_PAYS * rank)));
		}
	}

	/** {@code owner}, who was of rank {@code was}, is dressed for {@code rank}; whether that's a promotion. */
	private static boolean promotes(ServerPlayer owner, int was, int rank) {
		PatrolDress.keepUp(owner, rank);
		if (rank > was) {
			owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
		return rank > was;
	}

	/**
	 * {@code player} has closed one of the Farwatch's cases ({@code past.Cases}): for one of the Patrol it counts toward their rank as an arrest does, and
	 * is paid. What to tell them, or null if they're not of the Patrol.
	 */
	public static @Nullable Component caseClosed(ServerPlayer player) {
		Member member = player.getAttached(MEMBER);
		if (member == null) {
			return null;
		}
		int was = rank(player, member.arrests()), many = member.arrests() + 1;
		player.setAttached(MEMBER, new Member(many, member.fuelled()));
		ZFighterSagas.paySilver(player, bounty(was));
		trains(player, was);
		PatrolRecruits.serves(player);
		PatrolStart.closed(player);
		int rank = rank(player, many), next = nextRank(player);
		return promotes(player, was, rank) ? Component.translatable("message.jaymospowers.case.patrol.promoted", rankName(rank))
			: next > many ? Component.translatable("message.jaymospowers.case.patrol", many, next, rankName(rank + 1)) : Component.translatable("message.jaymospowers.case.patrol.closed");
	}

	// ---------------------------------------------------------------- (0.18.55) the skip writ (farworld/PatrolWrit)

	/** The rank an officer needs to be given a skip writ: Sergeant (the index into {@link #RANKS}). */
	public static final int WRIT_RANK = 2;

	/** The rank (0 Rookie to 4 Commander) of {@code player}, or -1 if he is no officer. */
	public static int officerRank(Player player) {
		Member member = player.getAttached(MEMBER);
		return member == null ? -1 : rank(member.arrests());
	}

	/** Whether a patrolman can be called down at all (they are MCA villagers, through Kingdoms). */
	public static boolean writCanLand() {
		return ZFighterNpcs.villagers() && ZFighterKingdoms.present();
	}

	/** Open ground for a called patrolman's pod near {@code player} on the far world he stands on, or null. */
	public static @Nullable BlockPos writGround(ServerLevel level, ServerPlayer player, ZFighterSpace.Kind kind) {
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 16; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = 12.0 + random.nextDouble() * 10.0;
			int x = Mth.floor(player.getX() + Math.cos(angle) * distance), z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
			level.getChunk(x >> 4, z >> 4);
			BlockPos ground = kind == ZFighterSpace.Kind.FORGE ? ZFighterSpace.forgeFloor(level, x, z) : ZFighterSpace.surface(level, x, z);
			if (ground != null) {
				return ground;
			}
		}
		return null;
	}

	/** A pod (nobody can take it) comes down over {@code ground}; {@code landed} runs when it sets down. */
	public static void writLand(ServerLevel level, BlockPos ground, java.util.function.Consumer<PodEntity> landed) {
		land(level, ground, 0, PodLook.CUTTER, f -> landed.accept(f.pod));
		level.playSound(null, ground.getX(), ground.getY() + 20, ground.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 3.0F, 0.6F);
	}

	/** The called patrolman's pod goes up and away. */
	public static void writLeave(ServerLevel level, PodEntity pod) {
		takeOff(level, pod);
	}

	/** The called patrolman, a Commander, as an MCA villager (null without MCA); {@code tag} keeps him out of the visiting patrolmen's roaming. */
	public static @Nullable LivingEntity writMan(ServerLevel level, Vec3 feet, String tag, String nameKey, boolean female) {
		LivingEntity man = ZFighterNpcs.villager(level, feet, level.getRandom().nextFloat() * 360.0F, tag, nameKey, female);
		if (man != null) {
			PatrolDress.issue(man, RANKS.length - 1);
			Gifted.give(man, "zfighter", Gifted.BOLD, true, true);
		}
		return man;
	}

	// ---------------------------------------------------------------- the license

	/** The Patrol's warrant card: use it to see your rank, your arrests and any warrant you hold. */
	static final class LicenseItem extends Item {
		LicenseItem(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer server) {
				Member member = server.getAttached(MEMBER);
				if (member == null) {
					server.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.not_yours").withStyle(ChatFormatting.GRAY));
					return InteractionResult.SUCCESS;
				}
				if (server.isSecondaryUseActive()) {
					// (crouching: a pod to the rock)
					PatrolRides.up(server);
					return InteractionResult.SUCCESS;
				}
				Component case_ = PatrolCases.held(server);
				Component held = case_ != null ? case_ : Component.translatable("message.jaymospowers.patrol.no_warrant");
				server.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.license", rankName(rank(server, member.arrests())), member.arrests(), held)
					.withStyle(ChatFormatting.GOLD));
			}
			return InteractionResult.SUCCESS;
		}
	}
}
