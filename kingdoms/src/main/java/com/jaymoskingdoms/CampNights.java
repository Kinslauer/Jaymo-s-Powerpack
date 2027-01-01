package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.BandLeaders;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, the captive-escape picks): a camp holding a player in chains keeps a night of its own round them.
 * <ul>
 * <li><b>Sleep</b>: at {@link #BED} most of the band lies down round the fire, on the ground where they sit or in a ring
 * about it ({@link #ASLEEP}, drawn lying on their side by the client's {@code CampSleepPose}); those already in a tent's
 * bed stay there. Sleepers see nothing ({@link CaptiveConduct#watched} passes them over), are woken by a noise near them
 * ({@link #noise}: a chain beaten, a beast's bark, a captive dealt with), get up at dawn ({@link #DAWN}), and all of them
 * at once when the camp is in a fight.</li>
 * <li><b>The beat</b>: one stays up as the watch and walks a fixed loop round the captives ({@link #BEAT_POINTS} posts,
 * {@link #BEAT_RADIUS} out), pausing at each; walking his beat he sees only what's in front of him ({@link #walking},
 * {@link Exposure#sees}). At midnight ({@link #MIDNIGHT}) he wakes another and lies down.</li>
 * <li><b>A drinking night</b>: after a share-out ({@link CaptorRounds} SHARE) a jug goes round the fire and they sing louder
 * ({@link Firesides}); they go to bed late ({@link #BED_DRUNK}) and sleep till mid-morning ({@link #WAKE_DRUNK}), through
 * any small noise; after midnight the watch now and then sits down and dozes for a minute ({@link #DOZE_TICKS}).</li>
 * <li><b>The keeper</b>: one of the band carries the key to the camp's chains ({@link #KEEPER}, {@link #KEY_ON}). At dusk
 * ({@link #DUSK_FROM}) he goes round the captives, standing over each to look at their chain. On a drinking night he dozes
 * off sitting by the captives. His key is lifted as any pocket is ({@link Pickpocket}): a captive caught at it is acting
 * up. The key ({@link #key}) opens this camp's chains at once: your own (use it) and any fellow captive's (use it on them).
 * He misses it the next time he wakes or checks the chains: one still in chains who has it is found out, and the camp hunts
 * whoever got loose ({@link StoryHard#missed}). He has a spare by the next dusk.</li>
 * <li><b>The watch beast</b>: each camp keeps one tied up by its captives ({@link #BEAST}): a wolf for bandits and
 * barbarians, a hoglin for orcs, a froglin for goblins, a ravager for illagers, a parrot for pirates. It barks at a captive
 * at their bonds or the ground, slipping their shackle or loose ({@link #barks}), which wakes the camp near it; scraps of
 * food tossed to it win it over, {@link #TRUST} and it lets that captive be.</li>
 * <li><b>Searches</b>: at dawn, and right after a captive's been dealt with for acting up, a captor pats them down and takes
 * rocks, flint, shards, blades, lockpicks and keys ({@link #contraband}). What's buried in the ground beside them
 * ({@link CaptiveHands}) is never found.</li>
 * </ul>
 */
public final class CampNights {
	/** Looked over this often (ticks). */
	static final int EVERY = 10;
	/** When the band goes to bed, and gets up (time of day): an ordinary night, and a drinking night. */
	static final long BED = 15000L, DAWN = 23500L, BED_DRUNK = 17500L, WAKE_DRUNK = 4000L;
	/** The watch hands over at midnight. */
	static final long MIDNIGHT = 18000L;
	/** The keeper goes round the chains between these times (before supper). */
	static final long DUSK_FROM = 11200L, DUSK_TO = 12000L;
	/** The jug goes round from supper's end till bed on a drinking night. */
	static final long JUG_FROM = 13800L;
	/** The camp's people this near the captives (blocks) are the band. */
	static final double BAND = 48.0;
	/** The beat: how many posts, how far out from the captives (blocks), how long he stops at each (ticks). */
	static final int BEAT_POINTS = 6, PAUSE_LEAST = 60, PAUSE_MORE = 80;
	static final double BEAT_RADIUS = 6.0;
	/** Close enough to a spot (blocks). */
	static final double ARRIVE = 1.4;
	/** A drinking night after midnight: the chance at each post the watch dozes off, and for how long (ticks). */
	static final float DOZE_CHANCE = 0.3F;
	static final int DOZE_TICKS = 1200;
	/** How long one woken by a noise stays up before lying down again (ticks). */
	static final int WOKEN_TICKS = 400;
	/** How long one walks to bed before lying down where they are (ticks). */
	static final int BED_WALK = 600;
	/** After a fight, how long nobody sleeps (ticks). */
	static final int ALARM_TICKS = 2400;
	/** The keeper: how long he stands over each captive at dusk (ticks), and how long he tries to reach one. */
	static final int CHECK_TICKS = 50, CHECK_WALK = 300;
	/** How close the keeper sits by the captives on a drinking night (blocks). */
	static final double KEEPER_BY = 2.5;
	/** A search: how close the searcher comes (blocks), and how long they try to reach the captive (ticks). */
	static final double SEARCH_REACH = 2.0;
	static final int SEARCH_WALK = 400;
	/** The beast: how far it sees (blocks), how far from the captives it's tied (blocks), how often it may bark (ticks). */
	static final double BEAST_SIGHT = 12.0, BEAST_POST = 3.5, BEAST_EATS = 2.5;
	static final int BARK_GAP = 60, BEAST_RETRY = 6000;
	/** Scraps fed before it lets a captive be. */
	static final int TRUST = 3;
	/** The chance its bark brings a captor down on a slam or a saw stroke it saw. */
	static final float BARK_DRAWS = 0.5F;
	/** How far a noise carries to sleepers (blocks): a small one (a bark, a stake rocked), a big one (a chain beaten, a beating). */
	static final double SMALL_NOISE = 10.0, BIG_NOISE = 16.0;
	/** The chance each sleeper near a noise wakes: a small one, a big one, a big one on a drinking night. */
	static final float WAKE_SMALL = 0.5F, WAKE_BIG = 0.8F, WAKE_DRUNK_BIG = 0.1F;
	/** How far their words carry (blocks). */
	static final double SPEECH = 20.0;
	/** Lines per kind (lang part {@code camp-nights.json}). */
	static final int LINES = 3;

	/** Lying asleep ({@link #LIE}) or dozing where they sit ({@link #DOZE}), for the client to draw. Not kept. */
	public static final int LIE = 1, DOZE = 2;
	public static final AttachmentType<Integer> ASLEEP = AttachmentRegistry.create(JaymosKingdoms.id("camp_asleep"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On the keeper: the camp whose chains he keeps. */
	static final AttachmentType<Integer> KEEPER = AttachmentRegistry.create(JaymosKingdoms.id("camp_keeper"), builder -> builder.persistent(Codec.INT));
	/** On the keeper: he has the key on him. */
	static final AttachmentType<Boolean> KEY_ON = AttachmentRegistry.create(JaymosKingdoms.id("camp_key_on"), builder -> builder.persistent(Codec.BOOL));
	/** On the keeper: the day (game time / a day) he found the key gone; a spare comes the dusk after. */
	static final AttachmentType<Long> KEY_LOST = AttachmentRegistry.create(JaymosKingdoms.id("camp_key_lost"), builder -> builder.persistent(Codec.LONG));
	/** On a watch beast: the camp it's kept by. */
	static final AttachmentType<Integer> BEAST = AttachmentRegistry.create(JaymosKingdoms.id("camp_beast"), builder -> builder.persistent(Codec.INT));
	/** On a watch beast: player → the scraps they've fed it. */
	static final AttachmentType<Map<String, Integer>> FED = AttachmentRegistry.create(JaymosKingdoms.id("camp_beast_fed"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** A shackle key's lock id: this, with the camp's id in the low half. */
	static final long KEY_BASE = 0x4348414E00000000L;

	/** One camp's night (and the dusk and dawn either side). */
	private static final class Night {
		final int camp;
		boolean sleeping;
		long alarmUntil;
		@Nullable Mob watch;
		/** (a plot told on: PrisonTalk) a second one kept up by the captives all night. */
		@Nullable Mob guard;
		boolean second;
		int post;
		long pauseUntil, dozeUntil;
		final Map<Mob, Long> walking = new IdentityHashMap<>(), woken = new IdentityHashMap<>();
		long checkedDay = -1L;
		@Nullable Mob checking;
		final Deque<LivingEntity> toCheck = new ArrayDeque<>();
		long checkSince, checkAt;
		@Nullable Mob searcher;
		final Deque<UUID> toSearch = new ArrayDeque<>();
		long searchSince;
		@Nullable Mob beast;
		long beastTried = Long.MIN_VALUE, jugAt;
		final Map<UUID, Long> barked = new HashMap<>();
		long seen;
		/** Where its captives are held (or were: an empty chain), the middle of them. */
		Vec3 anchor = Vec3.ZERO;
		/** (Andy's sleep pick s1) The places to sleep in its tents, found once a night, and who has which. */
		@Nullable List<Bed> beds;
		final Map<Mob, Bed> bedOf = new IdentityHashMap<>();
		/** (Andy's escape pick e1) Till when the cry that a captive is loose is still going round: a fight doesn't wake all at once. */
		long cryUntil = Long.MIN_VALUE;

		Night(int camp) {
			this.camp = camp;
		}
	}

	private static final Map<Integer, Night> NIGHTS = new HashMap<>();
	/** Camp → until when (game time) its watch is doubled: a breakout plot told on ({@link PrisonTalk}). */
	private static final Map<Integer, Long> ALERT = new HashMap<>();
	/** Camp → the game time its drinking night is over (mid-morning after). */
	private static final Map<Integer, Long> DRUNK = new HashMap<>();
	/** Everyone a night has its hands on (asleep, walking to bed, on the beat, at the chains, searching): left alone by the fire. */
	private static final Set<Mob> CLAIMED = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

	private CampNights() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CampNights::tick);
		ServerTickEvents.END_SERVER_TICK.register(server -> holdStill());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STILL.clear();
			ROUSE.clear();
			NIGHTS.clear();
			ALERT.clear();
			DRUNK.clear();
			CLAIMED.clear();
		});
		// the keeper's key: used in chains, it opens your own shackle
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel) || hand != InteractionHand.MAIN_HAND || !StoryHard.shackled(sp)) {
				return InteractionResult.PASS;
			}
			int camp = keyCamp(sp.getMainHandItem());
			if (camp < 0 || camp != StoryHard.shackleCamp(sp)) {
				return InteractionResult.PASS;
			}
			sp.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			sp.level().playSound(null, sp.getX(), sp.getEyeY() - 0.3, sp.getZ(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.PLAYERS, 0.6F, 1.4F);
			StoryHard.free(sp, "key");
			return InteractionResult.SUCCESS;
		});
		// the keeper's key falls where he does
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.hasAttached(KEEPER) && Boolean.TRUE.equals(entity.getAttached(KEY_ON)) && entity.level() instanceof ServerLevel level) {
				entity.setAttached(KEY_ON, false);
				entity.spawnAtLocation(level, key(entity.getAttachedOrElse(KEEPER, -1)));
			}
		});
		// (Jaymo's Powers asks whether someone is asleep here: its stealth kill takes a sleeper from any side)
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:camp_asleep",
			(java.util.function.Predicate<net.minecraft.world.entity.Entity>) e -> e instanceof LivingEntity living && asleep(living));
	}

	// ---- asked by the rest -------------------------------------------------------------------------------------------

	/** {@code e} is asleep (lying down or dozing) at a camp's night. */
	public static boolean asleep(LivingEntity e) {
		return e.hasAttached(ASLEEP);
	}

	/**
	 * {@code m} falls asleep ({@link #LIE} or {@link #DOZE}) where it is, and stays put till woken. (Andy, 2026-12-18: "NOONE IN
	 * THE CAMP WAS ACTUALLY ASLEEP, THEY WERE STILL MOVING AND SPEAKING ON THE GROUND") The lying is only drawn; its brain went
	 * on turning it about and walking it off, so it's held still every tick ({@link #holdStill}), and it says nothing
	 * ({@link Speech}).
	 */
	static void lay(Mob m, int kind) {
		m.setAttached(ASLEEP, kind);
		m.getNavigation().stop();
		STILL.put(m, new Still(m.yBodyRot, m.getX(), m.getZ()));
	}

	/** Where a sleeper lies and which way it faces. */
	private record Still(float yaw, double x, double z) {
	}

	/** Those asleep at a camp's night or post, held still till they wake. */
	private static final Map<Mob, Still> STILL = new java.util.WeakHashMap<>();
	/** How far a sleeper may be shoved before it's set back where it lay (blocks). */
	static final double STILL_DRIFT = 0.6;

	/** (Andy's sleep pick s2) A sleeper lying down snores now and then: looked at this often (ticks), this likely each time. */
	static final int SNORE_EVERY = 40;
	static final float SNORE_CHANCE = 0.25F;

	/** (s2) A snore: MCA's for its villagers, a deep breath for anyone else. */
	static void snore(Mob m) {
		net.minecraft.sounds.SoundEvent sound = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT
			.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("mca", McaCompat.female(m) ? "villager.female.snore" : "villager.male.snore"))
			.orElse(null);
		float pitch = 0.9F + m.getRandom().nextFloat() * 0.2F;
		if (sound == null) {
			sound = SoundEvents.FOX_SLEEP;
			pitch *= 0.6F;
		}
		m.level().playSound(null, m.getX(), m.getY(), m.getZ(), sound, SoundSource.NEUTRAL, 0.35F, pitch);
	}

	/** (Andy's escape picks e1, e2) The cry that a captive is loose: within this of it, all get up at once (blocks). */
	static final double CRY_NEAR = 16.0;
	/** (e2) How long one woken by the cry takes to get up and take up a weapon (ticks: 2 to 4 s); (e1) how long the cry takes to reach the rest. */
	static final int RISE_LEAST = 40, RISE_MORE = 40, CRY_SPREAD = 1200;

	/** One the cry will get up: its camp, and when. */
	private record Rouse(int camp, long at) {
	}

	private static final Map<Mob, Rouse> ROUSE = new java.util.WeakHashMap<>();

	/**
	 * (Andy's escape picks e1, e2, 2026-12-18) One of camp {@code camp} has seen a captive loose and cries it at {@code at}:
	 * those asleep within {@link #CRY_NEAR} get up after 2 to 4 seconds, the rest of the camp's sleepers as it reaches them over
	 * the next minute. Those at a post are left to their post.
	 */
	static void cry(ServerLevel level, int camp, Vec3 at) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		Night n = NIGHTS.get(camp);
		if (n != null) {
			n.cryUntil = now + CRY_SPREAD + RISE_LEAST + RISE_MORE + EVERY * 2;
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(BAND), m -> ofCamp(m, camp) && (asleep(m) || m.isSleeping())
			&& !CampPosts.posted(m))) {
			long rise = now + RISE_LEAST + random.nextInt(RISE_MORE + 1) + (m.distanceToSqr(at) > CRY_NEAR * CRY_NEAR ? random.nextInt(CRY_SPREAD) : 0);
			Rouse was = ROUSE.get(m);
			if (was == null || was.at() > rise) {
				ROUSE.put(m, new Rouse(camp, rise));
			}
		}
	}

	/** (e2) {@code m} gets up at the cry: off the ground or out of bed, looking about, not lying down again this night. */
	static void rouse(Mob m, int camp) {
		m.removeAttached(ASLEEP);
		GroundSeats.standUp(m);
		if (m.isSleeping()) {
			m.stopSleeping();
		}
		STILL.remove(m);
		long now = m.level().getGameTime();
		Night n = NIGHTS.get(camp);
		if (n != null) {
			n.woken.put(m, now + ALARM_TICKS);
		}
		if (m.level() instanceof ServerLevel level && level.getRandom().nextInt(2) == 0) {
			say(level, m, "woken", Speech.WHITE);
		}
	}

	/** Every tick: sleepers don't turn, look about or walk off; one shoved off where it lay is set back. Those the cry has reached get up. */
	private static void holdStill() {
		if (!ROUSE.isEmpty()) {
			for (Map.Entry<Mob, Rouse> e : new ArrayList<>(ROUSE.entrySet())) {
				Mob m = e.getKey();
				if (m.isRemoved() || !m.isAlive()) {
					ROUSE.remove(m);
				} else if (m.level().getGameTime() >= e.getValue().at()) {
					ROUSE.remove(m);
					rouse(m, e.getValue().camp());
				}
			}
		}
		if (STILL.isEmpty()) {
			return;
		}
		STILL.entrySet().removeIf(e -> {
			Mob m = e.getKey();
			if (m.isRemoved() || !m.isAlive() || !asleep(m)) {
				return true;
			}
			Still at = e.getValue();
			m.getNavigation().stop();
			if (m instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				v.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
			}
			if (m.getAttachedOrElse(ASLEEP, 0) == LIE && (m.level().getGameTime() + m.getId()) % SNORE_EVERY == 0L && m.getRandom().nextFloat() < SNORE_CHANCE) {
				snore(m);
			}
			m.setYRot(at.yaw());
			m.setYBodyRot(at.yaw());
			m.setYHeadRot(at.yaw());
			m.setXRot(0.0F);
			if (!m.isPassenger()) {
				Vec3 v = m.getDeltaMovement();
				m.setDeltaMovement(0.0, Math.min(0.0, v.y), 0.0);
				double dx = m.getX() - at.x(), dz = m.getZ() - at.z();
				if (dx * dx + dz * dz > STILL_DRIFT * STILL_DRIFT) {
					m.teleportTo(at.x(), m.getY(), at.z());
				}
			}
			return false;
		});
	}

	/** {@code m} walks the beat: he sees only what's in front of him. */
	static boolean walking(Mob m) {
		for (Night n : NIGHTS.values()) {
			if (n.watch == m) {
				return !asleep(m);
			}
		}
		return false;
	}

	/** {@code m} is in a night's hands just now (the fire leaves them be). */
	static boolean claimed(Mob m) {
		return CLAIMED.contains(m) || asleep(m);
	}

	/** Camp {@code camp} is on a drinking night (from the share-out till mid-morning after). */
	static boolean drinking(int camp, long now) {
		Long until = DRUNK.get(camp);
		return until != null && now < until;
	}

	/** A share-out at camp {@code camp} is done: tonight they drink. */
	static void sharedOut(ServerLevel level, int camp) {
		long dayTime = level.getOverworldClockTime() % 24000L;
		DRUNK.put(camp, level.getGameTime() + (24000L - dayTime) + WAKE_DRUNK);
	}

	/** {@code e} keeps a camp's chains and has the key on him: a pocket worth picking. */
	static boolean keyOn(LivingEntity e) {
		return e.hasAttached(KEEPER) && Boolean.TRUE.equals(e.getAttached(KEY_ON));
	}

	/** Lifted from {@code mark}: the key to its camp's chains, if he keeps them and has it on him; else nothing. */
	static ItemStack liftKey(LivingEntity mark) {
		if (!keyOn(mark)) {
			return ItemStack.EMPTY;
		}
		mark.setAttached(KEY_ON, false);
		return key(mark.getAttachedOrElse(KEEPER, -1));
	}

	/** The key to camp {@code camp}'s chains. */
	static ItemStack key(int camp) {
		ItemStack key = new ItemStack(Locks.KEY);
		key.set(Locks.LOCK_ID, KEY_BASE | (camp & 0xFFFFFFFFL));
		key.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.shackle_key"));
		return key;
	}

	/** The camp whose chains {@code stack} opens, or -1 (not a shackle key). */
	static int keyCamp(ItemStack stack) {
		if (stack.isEmpty() || Locks.KEY == null || !stack.is(Locks.KEY)) {
			return -1;
		}
		Long id = stack.get(Locks.LOCK_ID);
		return id == null || (id & 0xFFFFFFFF00000000L) != KEY_BASE ? -1 : (int)(id & 0xFFFFFFFFL);
	}

	/**
	 * {@code player} uses what's in their hand on {@code captive}, a fellow captive in chains: with the key to the chains of
	 * the camp holding them, they're free. True if it was that key.
	 */
	static boolean unlock(ServerLevel level, ServerPlayer player, Villager captive) {
		int camp = keyCamp(player.getMainHandItem());
		if (camp < 0) {
			return false;
		}
		Camps.CampData data = Camps.data(level.getServer(), camp);
		if (data == null || !captive.blockPosition().closerThan(data.center(), BAND + 16.0)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.wrong_key").withStyle(ChatFormatting.GRAY));
			return true;
		}
		level.playSound(null, captive.getX(), captive.getY(), captive.getZ(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.NEUTRAL, 0.6F, 1.4F);
		Captives.free(level, player, captive);
		return true;
	}

	/** Camp {@code camp}'s watch is doubled until {@code until} (game time): a breakout plot was told on ({@link PrisonTalk}). */
	static void alert(int camp, long until) {
		ALERT.put(camp, until);
		ALERT.values().removeIf(t -> t < until - 2L * 24000L);
	}

	/** A noise at {@code at}: sleepers near enough may wake (a {@code big} one carries further and rouses even the drunk now and then). */
	static void noise(ServerLevel level, Vec3 at, boolean big) {
		noise(level, at, big, big ? BIG_NOISE : SMALL_NOISE);
	}

	/** A small noise heard only {@code range} blocks off (a chain worked loose: {@link PrisonTalk}): light sleepers that near may wake. */
	static void noise(ServerLevel level, Vec3 at, double range) {
		noise(level, at, false, range);
	}

	private static void noise(ServerLevel level, Vec3 at, boolean big, double range) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		for (Night n : NIGHTS.values()) {
			if (!n.sleeping) {
				continue;
			}
			boolean drunk = drinking(n.camp, now);
			if (drunk && !big) {
				// (they sleep it off through any small noise)
				continue;
			}
			float chance = !big ? WAKE_SMALL : drunk ? WAKE_DRUNK_BIG : WAKE_BIG;
			for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(range), m -> m.getAttachedOrElse(ASLEEP, 0) == LIE)) {
				if (random.nextFloat() < chance && member(m, n.camp)) {
					wake(level, n, m, at, now);
				}
			}
		}
	}

	/** The camp's watch beast sees {@code player} at their bonds or the ground and barks (now and then). True if it saw. */
	static boolean barks(ServerPlayer player) {
		Night n = NIGHTS.get(StoryHard.shackleCamp(player));
		if (n == null || !sees(n, player)) {
			return false;
		}
		bark(player.level(), n, player);
		return true;
	}

	/**
	 * (Andy, 2026-12-03) Camp {@code camp}'s watch beast, about {@code near} (within {@link #BAND}), to lead its trackers
	 * ({@link CampChase}); null if it keeps none there.
	 */
	static @Nullable Mob beastOf(ServerLevel level, int camp, BlockPos near) {
		Night n = NIGHTS.get(camp);
		if (n != null && n.beast != null && n.beast.isAlive() && !n.beast.isRemoved() && n.beast.level() == level) {
			return n.beast;
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(near).inflate(BAND), m -> m.isAlive() && m.getAttachedOrElse(BEAST, -1) == camp)) {
			return m;
		}
		return null;
	}

	/** {@code player}'s camp keeps a watch beast, near them. */
	static boolean beastNear(ServerPlayer player) {
		Night n = NIGHTS.get(StoryHard.shackleCamp(player));
		return n != null && n.beast != null && n.beast.isAlive() && n.beast.distanceToSqr(player) < BAND * BAND;
	}

	/** The watch beast's bark at a captive's work brings a captor down on a slam or a stroke ({@link Shackles}). */
	static boolean barkDraws(ServerPlayer player) {
		return barks(player) && player.getRandom().nextFloat() < BARK_DRAWS;
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long dayTime = level.getOverworldClockTime() % 24000L;
		DRUNK.values().removeIf(until -> until <= now);
		Map<Integer, List<ServerPlayer>> held = new HashMap<>();
		Map<Integer, List<Vec3>> chains = new HashMap<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isSpectator() && player.level() == level && StoryHard.shackled(player)) {
				int camp = StoryHard.shackleCamp(player);
				if (camp >= 0) {
					held.computeIfAbsent(camp, k -> new ArrayList<>()).add(player);
					StoryHard.Shackle s = player.getAttached(StoryHard.SHACKLE);
					chains.computeIfAbsent(camp, k -> new ArrayList<>()).add(s != null ? Vec3.atBottomCenterOf(s.at()) : player.position());
				}
			}
		}
		// ((Andy's escape pick e1, 2026-12-18: "as soon as i slipped shackle the whole camp saw me") the night went on only while
		// someone was held: the last shackle off, it ended and every sleeper stood up at once. It goes on round an empty chain the
		// camp hasn't missed yet, and while the cry is going round)
		for (Map.Entry<Integer, List<BlockPos>> e : StoryHard.looseChains().entrySet()) {
			held.computeIfAbsent(e.getKey(), k -> new ArrayList<>());
			for (BlockPos at : e.getValue()) {
				chains.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(Vec3.atBottomCenterOf(at));
			}
		}
		for (Night n : NIGHTS.values()) {
			if (now < n.cryUntil) {
				held.computeIfAbsent(n.camp, k -> new ArrayList<>());
			}
		}
		for (Map.Entry<Integer, List<ServerPlayer>> e : held.entrySet()) {
			Night n = NIGHTS.computeIfAbsent(e.getKey(), Night::new);
			n.seen = now;
			List<Vec3> at = chains.get(e.getKey());
			if (at != null && !at.isEmpty()) {
				double x = 0.0, y = 0.0, z = 0.0;
				for (Vec3 v : at) {
					x += v.x;
					y += v.y;
					z += v.z;
				}
				n.anchor = new Vec3(x / at.size(), y / at.size(), z / at.size());
			}
			if (n.anchor == Vec3.ZERO) {
				continue;
			}
			step(level, n, e.getValue(), now, dayTime);
		}
		for (Night n : new ArrayList<>(NIGHTS.values())) {
			if (n.seen != now) {
				// nobody held there now: the camp goes back to its own ways
				end(level, n);
				NIGHTS.remove(n.camp);
			}
		}
	}

	private static void step(ServerLevel level, Night n, List<ServerPlayer> players, long now, long dayTime) {
		Faction f = Factions.get(level.getServer(), n.camp);
		if (f == null) {
			end(level, n);
			return;
		}
		Camps.CampData data = Camps.data(level.getServer(), n.camp);
		BlockPos center = data != null ? data.center() : f.seat();
		Vec3 anchor = n.anchor;
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(BlockPos.containing(anchor)).inflate(BAND), m -> member(m, n.camp));
		boolean drunk = drinking(n.camp, now);
		boolean fight = false;
		for (Mob m : band) {
			if (m.getTarget() != null || Comrades.target(m) != null) {
				fight = true;
				break;
			}
		}
		if (fight && now >= n.cryUntil) {
			// ((e1) while the cry that a captive's loose goes round, the camp is woken by it, a few at a time: cry)
			n.alarmUntil = now + ALARM_TICKS;
		}
		boolean night = now >= n.alarmUntil && (drunk ? dayTime >= BED_DRUNK || dayTime < WAKE_DRUNK : dayTime >= BED && dayTime < DAWN);
		Mob keeper = keeper(level, n, band, dayTime, now);
		if (night) {
			sleep(level, n, band, keeper, anchor, center, now, dayTime, drunk);
		} else if (n.sleeping) {
			dawn(level, n, players, keeper, now, fight);
		} else {
			if (keeper != null && dayTime >= DUSK_FROM && dayTime < DUSK_TO && n.checkedDay != now / 24000L && n.searcher != keeper) {
				startCheck(level, n, keeper, players, anchor, now);
			}
			if (drunk && dayTime >= JUG_FROM) {
				jug(level, n, band, now);
			}
		}
		check(level, n, players, now);
		search(level, n, band, now);
		beast(level, n, players, anchor, now);
	}

	/** {@code player} is still to be searched this dawn (or being searched). */
	static boolean searching(ServerPlayer player) {
		for (Night n : NIGHTS.values()) {
			if (n.toSearch.contains(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** One of camp {@code camp}'s band at hand for the night: {@link #ofCamp}, and not off at a post, a hunt or a captive's outing. */
	private static boolean member(Mob m, int camp) {
		return ofCamp(m, camp) && !HuntingParties.out(m) && !CaptiveOutings.busy(m) && !CampPosts.away(m);
	}

	/** One of camp {@code camp}'s people, wherever they are about it: grown, a person, theirs, not downed or bound. */
	static boolean ofCamp(Mob m, int camp) {
		if (!m.isAlive() || m.isRemoved() || m.isBaby() || m.isNoAi() || Downed.isDowned(m) || Captives.bound(m) || !Temperaments.humanoid(m)) {
			return false;
		}
		Faction f = Factions.get(m.level().getServer(), camp);
		return f != null && (Captors.ofCamp(m, f) || ("f:" + camp).equals(Comrades.side(m)));
	}

	// ---- the night ---------------------------------------------------------------------------------------------------

	private static void sleep(ServerLevel level, Night n, List<Mob> band, @Nullable Mob keeper, Vec3 anchor, BlockPos center, long now, long dayTime,
		boolean drunk) {
		RandomSource random = level.getRandom();
		BlockPos fire = Firesides.findFire(level, center);
		Vec3 hearth = Vec3.atBottomCenterOf(fire != null ? fire : center);
		boolean late = dayTime >= MIDNIGHT || dayTime < DUSK_FROM;
		if (!n.sleeping) {
			n.sleeping = true;
			n.beds = null;
			n.bedOf.clear();
			n.watch = null;
			n.second = late;
			n.toCheck.clear();
			n.checking = null;
			Mob caller = keeper != null ? keeper : band.isEmpty() ? null : band.get(random.nextInt(band.size()));
			if (caller != null) {
				say(level, caller, drunk ? "bed_drunk" : "bed", Speech.WHITE);
			}
		}
		// ((Andy's sleep pick s4, 2026-12-18) a captain who never sleeps takes the watch himself, all night, and lies down for no one)
		Mob sleepless = null;
		for (Mob m : band) {
			if (Captains.has(m, Captains.Trait.NEVER_SLEEPS)) {
				sleepless = m;
				break;
			}
		}
		if (sleepless != null && n.watch != sleepless) {
			if (n.watch != null) {
				Mob off = n.watch;
				release(n, off);
				lieDown(level, n, off, hearth);
			}
			n.watch = sleepless;
			n.second = true;
			up(n, sleepless);
		}
		// the watch: one up, walking the beat; at midnight he wakes another and lies down
		if (n.watch != null && n.watch != sleepless && (!band.contains(n.watch) || n.watch.getTarget() != null)) {
			lieDown(level, n, n.watch, hearth);
			n.watch = null;
		}
		if (late && !n.second) {
			n.second = true;
			Mob old = n.watch;
			n.watch = pickWatch(band, keeper, old, random);
			if (old != null) {
				if (n.watch != null) {
					say(level, old, "handover", Speech.WHITE);
				}
				release(n, old);
				lieDown(level, n, old, hearth);
			}
			if (n.watch != null) {
				up(n, n.watch);
			}
		}
		if (n.watch == null) {
			n.watch = pickWatch(band, keeper, null, random);
			if (n.watch != null) {
				up(n, n.watch);
			}
		}
		// ((Andy, 2026-12-03) a breakout plot told on: the watch doubled, a second one kept up by the captives all night)
		if (now < ALERT.getOrDefault(n.camp, Long.MIN_VALUE)) {
			if (n.guard != null && (!band.contains(n.guard) || n.guard.getTarget() != null || n.guard == n.watch)) {
				release(n, n.guard);
			}
			if (n.guard == null) {
				n.guard = pickWatch(band, keeper, n.watch, random);
				if (n.guard != null) {
					up(n, n.guard);
					say(level, n.guard, "doubled", Speech.WHITE);
				}
			}
		} else if (n.guard != null) {
			Mob off = n.guard;
			release(n, off);
			lieDown(level, n, off, hearth);
		}
		int i = 0;
		for (Mob m : band) {
			i++;
			if (CaptiveConduct.dealing(m) || m.isSleeping()) {
				// (one dealing with a captive gets on with it; one in a tent's bed sleeps there)
				continue;
			}
			if (m == n.watch) {
				beat(level, n, m, anchor, now, drunk && late && m != sleepless, random);
				continue;
			}
			if (m == n.guard) {
				// (stood by the captives, wide awake, eyes on them)
				CLAIMED.add(m);
				if (walk(m, ground(level, anchor.add(-KEEPER_BY, 0.0, KEEPER_BY), anchor.y), now)) {
					net.minecraft.world.entity.player.Player near = level.getNearestPlayer(m, 16.0);
					if (near != null) {
						m.getLookControl().setLookAt(near);
					}
				}
				continue;
			}
			if (m == keeper && drunk) {
				// a drinking night: the keeper nods off sitting by the captives
				CLAIMED.add(m);
				if (!asleep(m)) {
					long since = n.walking.computeIfAbsent(m, k -> now);
					if (walk(m, ground(level, anchor.add(KEEPER_BY, 0.0, 0.0), anchor.y), now) || now - since > BED_WALK) {
						n.walking.remove(m);
						GroundSeats.sitDown(m, anchor);
						lay(m, DOZE);
					}
				}
				continue;
			}
			Long woke = n.woken.get(m);
			if (woke != null) {
				if (now < woke) {
					continue;
				}
				n.woken.remove(m);
			}
			if (asleep(m)) {
				m.getNavigation().stop();
				if (!GroundSeats.sitting(m) && m.onGround() && !m.isPassenger()) {
					GroundSeats.sitDown(m, hearth);
				}
				continue;
			}
			if (Firesides.sitting(m) && GroundSeats.sitting(m)) {
				// asleep where they sat by the fire
				Firesides.release(m);
				lieDown(level, n, m, hearth);
				continue;
			}
			CLAIMED.add(m);
			long since = n.walking.computeIfAbsent(m, k -> now);
			// ((Andy's sleep pick s1, 2026-12-18: "they should go within the tents to sleep") to a place in a tent, the chief in his
			// great tent; one with no room left sleeps at the camp's edge, away from the fire: beds)
			Bed bed = bedFor(level, n, m, center, hearth, i, band.size());
			boolean there = walk(m, bed.walk(), now);
			if (there || now - since > BED_WALK) {
				n.walking.remove(m);
				if (there) {
					m.teleportTo(bed.at().x, bed.at().y, bed.at().z);
				}
				lieDown(level, n, m, bed.face());
			}
		}
	}

	/** Who takes the watch: one of the band up and about, not the keeper on his own work, not {@code not}; the chief last. */
	private static @Nullable Mob pickWatch(List<Mob> band, @Nullable Mob keeper, @Nullable Mob not, RandomSource random) {
		List<Mob> can = new ArrayList<>();
		for (Mob m : band) {
			if (m != keeper && m != not && !m.isSleeping() && !CaptiveConduct.dealing(m) && !BandLeaders.isLeader(m)) {
				can.add(m);
			}
		}
		if (can.isEmpty()) {
			for (Mob m : band) {
				if (m != not && !m.isSleeping()) {
					can.add(m);
				}
			}
		}
		return can.isEmpty() ? null : can.get(random.nextInt(can.size()));
	}

	/** {@code m} gets up (off the ground or their seat) and is the night's to move. */
	private static void up(Night n, Mob m) {
		m.removeAttached(ASLEEP);
		m.removeAttached(Firesides.POSE);
		if (Firesides.sitting(m)) {
			Firesides.release(m);
		}
		GroundSeats.standUp(m);
		CLAIMED.add(m);
	}

	/** {@code m} lies down to sleep where they are (on the ground, facing {@code toward}). */
	private static void lieDown(ServerLevel level, Night n, Mob m, Vec3 toward) {
		m.getNavigation().stop();
		m.setShiftKeyDown(false);
		m.removeAttached(Firesides.POSE);
		if (!GroundSeats.sitting(m)) {
			GroundSeats.sitDown(m, toward);
		}
		lay(m, LIE);
		CLAIMED.add(m);
		n.walking.remove(m);
	}

	/** {@code m} isn't the night's any more: off the beat, out of bed. */
	private static void release(Night n, Mob m) {
		n.walking.remove(m);
		n.woken.remove(m);
		if (n.watch == m) {
			n.watch = null;
		}
		if (n.guard == m) {
			n.guard = null;
		}
		CLAIMED.remove(m);
	}

	/** {@code m} wakes at a noise at {@code at}: up, looking about, for a while. */
	private static void wake(ServerLevel level, Night n, Mob m, Vec3 at, long now) {
		m.removeAttached(ASLEEP);
		GroundSeats.standUp(m);
		m.getLookControl().setLookAt(at.x, at.y + 1.0, at.z);
		n.woken.put(m, now + WOKEN_TICKS);
		if (level.getRandom().nextInt(3) == 0) {
			say(level, m, "woken", Speech.WHITE);
		}
	}

	/** One look at the watch: to the next post, a stop there looking out, and on; on a late drinking night now and then a doze. */
	private static void beat(ServerLevel level, Night n, Mob m, Vec3 anchor, long now, boolean nodding, RandomSource random) {
		CLAIMED.add(m);
		if (now < n.dozeUntil) {
			m.getNavigation().stop();
			if (!asleep(m)) {
				GroundSeats.sitDown(m, anchor);
				lay(m, DOZE);
			}
			return;
		}
		if (asleep(m)) {
			m.removeAttached(ASLEEP);
			GroundSeats.standUp(m);
		}
		double a = Mth.TWO_PI * n.post / BEAT_POINTS;
		Vec3 post = ground(level, anchor.add(Math.cos(a) * BEAT_RADIUS, 0.0, Math.sin(a) * BEAT_RADIUS), anchor.y);
		if (!walk(m, post, now)) {
			return;
		}
		if (n.pauseUntil == 0L) {
			n.pauseUntil = now + PAUSE_LEAST + random.nextInt(PAUSE_MORE);
		}
		// at the post: looking out, then back at the captives
		Vec3 look = (now / 40L) % 2L == 0L ? post.add(post.subtract(anchor)) : anchor;
		m.getLookControl().setLookAt(look.x, look.y + 1.0, look.z, 10.0F, 30.0F);
		if (now >= n.pauseUntil) {
			n.post = (n.post + 1) % BEAT_POINTS;
			n.pauseUntil = 0L;
			if (nodding && random.nextFloat() < DOZE_CHANCE) {
				n.dozeUntil = now + DOZE_TICKS;
			}
		}
	}

	/** Dawn (or mid-morning after a drinking night), or a fight: everyone up; the keeper feels for his key; the captives are searched. */
	private static void dawn(ServerLevel level, Night n, List<ServerPlayer> players, @Nullable Mob keeper, long now, boolean fight) {
		n.sleeping = false;
		boolean drunk = drinking(n.camp, now);
		Mob speaker = null;
		for (Mob m : new ArrayList<>(CLAIMED)) {
			if (m.level() != level || !member(m, n.camp)) {
				continue;
			}
			m.removeAttached(ASLEEP);
			GroundSeats.standUp(m);
			release(n, m);
			if (speaker == null || BandLeaders.isLeader(m)) {
				speaker = m;
			}
		}
		n.watch = null;
		n.guard = null;
		n.dozeUntil = 0L;
		if (fight) {
			return;
		}
		if (speaker != null) {
			say(level, speaker, drunk ? "wake_drunk" : "wake", Speech.WHITE);
		}
		if (keeper != null && !keyOn(keeper)) {
			missing(level, n, keeper, players, now);
		}
		n.toSearch.clear();
		for (ServerPlayer p : players) {
			n.toSearch.add(p.getUUID());
		}
		n.searchSince = now;
	}

	/** The night's over for camp {@code n} (nobody held there any more): all up. */
	private static void end(ServerLevel level, Night n) {
		for (Mob m : new ArrayList<>(CLAIMED)) {
			if (m.level() == level && (m.isRemoved() || member(m, n.camp) || m.hasAttached(ASLEEP))) {
				m.removeAttached(ASLEEP);
				GroundSeats.standUp(m);
				CLAIMED.remove(m);
			}
		}
		CLAIMED.removeIf(m -> m.isRemoved() || !m.isAlive());
		n.sleeping = false;
		n.watch = null;
		n.guard = null;
	}

	/** On a drinking night, before bed: the jug goes round the fire. */
	private static void jug(ServerLevel level, Night n, List<Mob> band, long now) {
		if (now < n.jugAt) {
			return;
		}
		RandomSource random = level.getRandom();
		n.jugAt = now + 120 + random.nextInt(160);
		List<Mob> sat = new ArrayList<>();
		for (Mob m : band) {
			if (Firesides.sitting(m)) {
				sat.add(m);
			}
		}
		if (sat.isEmpty()) {
			return;
		}
		Mob m = sat.get(random.nextInt(sat.size()));
		m.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, m.getX(), m.getEyeY(), m.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.8F, 0.8F + random.nextFloat() * 0.2F);
		if (random.nextInt(2) == 0) {
			say(level, m, "jug", Speech.YELLOW);
		}
	}

	// ---- the keeper --------------------------------------------------------------------------------------------------

	/** Camp {@code n}'s keeper: the one of the band who has the chains; one is given them at dusk if nobody has. */
	private static @Nullable Mob keeper(ServerLevel level, Night n, List<Mob> band, long dayTime, long now) {
		Mob keeper = null;
		for (Mob m : band) {
			if (m.hasAttached(KEEPER) && m.getAttachedOrElse(KEEPER, -1) == n.camp) {
				keeper = m;
				break;
			}
		}
		long day = now / 24000L;
		if (keeper == null && dayTime >= DUSK_FROM && dayTime < DUSK_TO && !band.isEmpty()) {
			// one is given the chains to keep: not the chief, if there's another
			for (Mob m : band) {
				if (!BandLeaders.isLeader(m) && !m.isSleeping()) {
					keeper = m;
					break;
				}
			}
			if (keeper == null) {
				keeper = band.getFirst();
			}
			keeper.setAttached(KEEPER, n.camp);
			keeper.setAttached(KEY_ON, true);
		}
		if (keeper != null && !keyOn(keeper) && dayTime >= DUSK_FROM && dayTime < DUSK_TO) {
			Long lost = keeper.getAttached(KEY_LOST);
			if (lost != null && day > lost) {
				// a spare, by the next dusk
				keeper.setAttached(KEY_ON, true);
				keeper.removeAttached(KEY_LOST);
			}
		}
		return keeper;
	}

	/** Dusk: the keeper sets out round the captives' chains (feeling for his key first). */
	private static void startCheck(ServerLevel level, Night n, Mob keeper, List<ServerPlayer> players, Vec3 anchor, long now) {
		n.checkedDay = now / 24000L;
		if (!keyOn(keeper)) {
			missing(level, n, keeper, players, now);
		}
		n.toCheck.clear();
		n.toCheck.addAll(players);
		n.toCheck.addAll(level.getEntitiesOfClass(Villager.class, new AABB(BlockPos.containing(anchor)).inflate(16.0), Captives::bound));
		n.checking = keeper;
		n.checkSince = now;
		n.checkAt = -1L;
	}

	/** The keeper going round: to each captive, standing over them a while, looking at the chain. */
	private static void check(ServerLevel level, Night n, List<ServerPlayer> players, long now) {
		Mob keeper = n.checking;
		if (keeper == null) {
			return;
		}
		if (!keeper.isAlive() || Downed.isDowned(keeper) || keeper.getTarget() != null || n.toCheck.isEmpty() || n.sleeping) {
			n.checking = null;
			n.toCheck.clear();
			release(n, keeper);
			return;
		}
		CLAIMED.add(keeper);
		LivingEntity captive = n.toCheck.peekFirst();
		if (!captive.isAlive() || captive.isRemoved() || captive instanceof ServerPlayer p && !StoryHard.shackled(p)) {
			n.toCheck.pollFirst();
			n.checkSince = now;
			n.checkAt = -1L;
			return;
		}
		if (n.checkAt < 0L) {
			Vec3 by = captive.position().add(captive.position().subtract(keeper.position()).normalize().scale(-1.2));
			if (!walk(keeper, by, now) && now - n.checkSince < CHECK_WALK) {
				return;
			}
			n.checkAt = now;
			keeper.getNavigation().stop();
			say(level, keeper, "check", Speech.WHITE);
		}
		keeper.getLookControl().setLookAt(captive.getX(), captive.getY() + 0.3, captive.getZ());
		if (now - n.checkAt >= CHECK_TICKS) {
			keeper.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, captive.getX(), captive.getY(), captive.getZ(), SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, 0.7F, 0.9F);
			n.toCheck.pollFirst();
			n.checkSince = now;
			n.checkAt = -1L;
		}
	}

	/**
	 * The keeper finds his key gone: a captive still in chains who has it is found out (it's taken back, and that's acting
	 * up); anyone who got loose, the camp hunts.
	 */
	private static void missing(ServerLevel level, Night n, Mob keeper, List<ServerPlayer> players, long now) {
		if (!keeper.hasAttached(KEY_LOST)) {
			keeper.setAttached(KEY_LOST, now / 24000L);
		}
		say(level, keeper, "key_gone", Speech.RED);
		for (ServerPlayer p : players) {
			for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) {
				if (keyCamp(p.getInventory().getItem(slot)) == n.camp) {
					p.getInventory().setItem(slot, ItemStack.EMPTY);
					keeper.setAttached(KEY_ON, true);
					keeper.removeAttached(KEY_LOST);
					CaptiveConduct.actUp(p, "key");
				}
			}
		}
		StoryHard.missed(level.getServer(), n.camp);
	}

	// ---- searches ----------------------------------------------------------------------------------------------------

	/** A dawn search under way: the searcher goes to each captive in turn and pats them down. */
	private static void search(ServerLevel level, Night n, List<Mob> band, long now) {
		if (n.toSearch.isEmpty() || n.sleeping) {
			if (n.searcher != null) {
				release(n, n.searcher);
				n.searcher = null;
			}
			return;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(n.toSearch.peekFirst());
		if (player == null || !StoryHard.shackled(player) || now - n.searchSince > SEARCH_WALK) {
			n.toSearch.pollFirst();
			n.searchSince = now;
			return;
		}
		Mob s = n.searcher;
		if (s == null || !band.contains(s) || s.getTarget() != null) {
			s = null;
			double best = Double.MAX_VALUE;
			for (Mob m : band) {
				if (!asleep(m) && !m.isSleeping() && !CaptiveConduct.dealing(m) && m.distanceToSqr(player) < best) {
					best = m.distanceToSqr(player);
					s = m;
				}
			}
			n.searcher = s;
			if (s == null) {
				return;
			}
		}
		CLAIMED.add(s);
		if (s.distanceToSqr(player) > SEARCH_REACH * SEARCH_REACH) {
			if (s.getNavigation().isDone() || level.getServer().getTickCount() % 40L == 0L) {
				s.getNavigation().moveTo(player, 0.8);
			}
			return;
		}
		s.getNavigation().stop();
		patDown(level, s, player);
		n.toSearch.pollFirst();
		n.searchSince = now;
	}

	/** {@code searcher} pats {@code player} down and takes what a captive mustn't have ({@link #contraband}). */
	static void patDown(ServerLevel level, Mob searcher, ServerPlayer player) {
		searcher.getLookControl().setLookAt(player);
		searcher.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		List<ItemStack> taken = new ArrayList<>();
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (contraband(stack)) {
				taken.add(stack.copy());
				player.getInventory().setItem(slot, ItemStack.EMPTY);
			}
		}
		Speech.sayTo(level, searcher, player, Dialects.trShared(searcher, "speech.jaymoskingdoms.nights." + (taken.isEmpty() ? "search_clean" : "search_found") + "."
			+ level.getRandom().nextInt(LINES)), Speech.RED);
		if (taken.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.searched_clean").withStyle(ChatFormatting.GRAY));
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.searched", taken.size()).withStyle(ChatFormatting.GRAY));
		// into the searcher's pockets, where there's room (a key goes back to the keeper)
		for (ItemStack stack : taken) {
			int camp = keyCamp(stack);
			if (camp >= 0) {
				for (Mob m : level.getEntitiesOfClass(Mob.class, searcher.getBoundingBox().inflate(BAND), m -> m.getAttachedOrElse(KEEPER, -1) == camp)) {
					m.setAttached(KEY_ON, true);
					m.removeAttached(KEY_LOST);
					break;
				}
				continue;
			}
			if (NpcPockets.has(searcher)) {
				List<ItemStack> pockets = NpcPockets.pockets(level, searcher);
				for (int slot = 0; slot < NpcPockets.SLOTS; slot++) {
					if (slot >= pockets.size() || pockets.get(slot).isEmpty()) {
						NpcPockets.set(searcher, slot, stack);
						break;
					}
				}
			}
		}
	}

	/** What a captive mustn't have on them: a rock, flint or a shard, a blade, a lockpick, a key. */
	static boolean contraband(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(Items.FLINT) || stack.is(Items.SHEARS) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || Lockpicking.isPick(stack)
			|| Locks.KEY != null && stack.is(Locks.KEY)) {
			return true;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		String path = id.getPath();
		return path.endsWith("_rock") || path.contains("flint_shard") || path.contains("knife") || path.contains("dagger") || path.contains("lockpick");
	}

	// ---- the watch beast ---------------------------------------------------------------------------------------------

	/** The camp's beast, tied by its captives: kept there (put there if there's none), turning to look, eating scraps, barking at the loose. */
	private static void beast(ServerLevel level, Night n, List<ServerPlayer> players, Vec3 anchor, long now) {
		Mob b = n.beast;
		if (b == null || !b.isAlive() || b.isRemoved() || b.level() != level) {
			b = null;
			for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(BlockPos.containing(anchor)).inflate(BAND), m -> m.getAttachedOrElse(BEAST, -1) == n.camp)) {
				b = m;
				break;
			}
			if (b == null && now - n.beastTried > BEAST_RETRY) {
				n.beastTried = now;
				b = tieUp(level, n.camp, anchor);
			}
			n.beast = b;
			if (b == null) {
				return;
			}
		}
		RandomSource random = level.getRandom();
		// whom it looks at: a captive near, now and then another
		ServerPlayer near = null;
		for (ServerPlayer p : players) {
			if (near == null || p.distanceToSqr(b) < near.distanceToSqr(b)) {
				near = p;
			}
		}
		if (near != null && random.nextInt(4) != 0) {
			turn(b, near.getEyePosition());
		} else if (random.nextInt(6) == 0) {
			turn(b, b.getEyePosition().add(random.nextGaussian() * 4.0, 0.0, random.nextGaussian() * 4.0));
		}
		// scraps tossed to it
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, b.getBoundingBox().inflate(BEAST_EATS),
			e -> e.isAlive() && e.getItem().has(DataComponents.FOOD) && e.getOwner() instanceof ServerPlayer)) {
			ServerPlayer from = (ServerPlayer) item.getOwner();
			ItemStack one = item.getItem().split(1);
			if (item.getItem().isEmpty()) {
				item.discard();
			}
			turn(b, item.position());
			level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8F, 0.9F);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(one)),
				b.getX(), b.getEyeY(), b.getZ(), 6, 0.15, 0.1, 0.15, 0.05);
			Map<String, Integer> fed = new HashMap<>(b.getAttachedOrElse(FED, Map.of()));
			int had = fed.merge(from.getStringUUID(), 1, Integer::sum);
			b.setAttached(FED, Map.copyOf(fed));
			if (had == TRUST) {
				level.sendParticles(ParticleTypes.HEART, b.getX(), b.getEyeY() + 0.4, b.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
				from.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.beast_trusts", b.getDisplayName()).withStyle(ChatFormatting.GRAY));
			} else if (had < TRUST) {
				from.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.beast_fed", b.getDisplayName()).withStyle(ChatFormatting.GRAY));
			}
			break;
		}
		// one of its camp's captives loose in its sight
		for (UUID id : StoryHard.looseFrom(n.camp)) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p != null && p.level() == level && sees(n, p)) {
				bark(level, n, p);
				StoryHard.missed(p);
			}
		}
	}

	/** Ties up a beast for camp {@code camp} by its captives at {@code anchor}: what kind is the camp's own. Null if it can't. */
	private static @Nullable Mob tieUp(ServerLevel level, int camp, Vec3 anchor) {
		MinecraftServer server = level.getServer();
		BlockPos at = BlockPos.containing(ground(level, anchor.add(BEAST_POST, 0.0, BEAST_POST * 0.5), anchor.y));
		if (!level.isLoaded(at) || !Loaded.made(level, at)) {
			return null;
		}
		String kind = Camps.kind(server, camp);
		EntityType<? extends Mob> type;
		if (Camps.orc(server, camp)) {
			type = EntityTypes.HOGLIN;
		} else if (Camps.goblin(server, camp) && com.jaymoskingdoms.inhabitants.fts.Fts.FROGLIN != null) {
			type = com.jaymoskingdoms.inhabitants.fts.Fts.FROGLIN;
		} else if (Camps.illager(server, camp)) {
			type = EntityTypes.RAVAGER;
		} else if (Camps.pirate(server, camp) || "skycove".equals(kind)) {
			type = EntityTypes.PARROT;
		} else {
			type = EntityTypes.WOLF;
		}
		Mob b = type.create(level, EntitySpawnReason.EVENT);
		if (b == null) {
			return null;
		}
		b.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		b.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		// (tied to its post: it stands there and turns its head, it doesn't hunt or roam)
		b.setNoAi(true);
		b.setPersistenceRequired();
		if (b instanceof Hoglin hoglin) {
			hoglin.setImmuneToZombification(true);
		}
		b.setAttached(BEAST, camp);
		level.addFreshEntity(b);
		return b;
	}

	/** Turns the beast's head and body toward {@code at}. */
	private static void turn(Mob b, Vec3 at) {
		Vec3 to = at.subtract(b.getEyePosition());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		b.setYRot(yaw);
		b.setYHeadRot(yaw);
		b.setYBodyRot(yaw);
	}

	/** The camp's beast sees {@code player} (who hasn't won it over). */
	private static boolean sees(Night n, ServerPlayer player) {
		Mob b = n.beast;
		if (b == null || !b.isAlive() || b.isRemoved() || b.level() != player.level() || b.distanceToSqr(player) > BEAST_SIGHT * BEAST_SIGHT
			|| !b.hasLineOfSight(player)) {
			return false;
		}
		return b.getAttachedOrElse(FED, Map.of()).getOrDefault(player.getStringUUID(), 0) < TRUST;
	}

	/** The beast barks (or squawks, or roars) at {@code player}, now and then: a small noise that wakes those near it. */
	private static void bark(ServerLevel level, Night n, ServerPlayer player) {
		Mob b = n.beast;
		long now = level.getGameTime();
		if (b == null || n.barked.getOrDefault(player.getUUID(), Long.MIN_VALUE) + BARK_GAP > now) {
			return;
		}
		n.barked.put(player.getUUID(), now);
		turn(b, player.getEyePosition());
		b.playAmbientSound();
		level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.5F, 1.2F);
		noise(level, b.position(), false);
	}

	// ---- helpers -----------------------------------------------------------------------------------------------------

	/** Walks {@code m} toward {@code to}; true once they're there. */
	// ---- beds in the tents (Andy's sleep pick s1) -------------------------------------------------------------------------

	/**
	 * A place to lie: where (on the floor, or on a bed), where to walk to reach it, what to lie facing (the hay or the bed's
	 * head, as a pillow), whether it's the chief's, and how readily it's taken (0 first: a bed or a place by the hay; 1 a
	 * spare bed in the chief's tent; 2 a tent's floor).
	 */
	private record Bed(Vec3 at, Vec3 walk, Vec3 face, boolean chief, int rank) {
		Bed(Vec3 at, Vec3 face, boolean chief) {
			this(at, at, face, chief, 0);
		}
	}

	/** How far up and down from the fire a camp's beds are looked for. */
	static final int BEDS_UP = 3;
	/** The chief's great tent: a chest and a skull this near its hay or bed (blocks). */
	static final int CHIEF_TENT = 5;
	/** (Andy's bigger camps pick m2) A tent's floor, for those with no bed: a roof of hide this far over it at most. */
	static final int TENT_ROOF = 6;
	/** A bed lain on: how far over its block's floor its top is. */
	static final double BED_TOP = 0.5625;

	/**
	 * {@code m}'s place to sleep this night: the chief's in his great tent; anyone else the nearest free place (a bed in a tent,
	 * or in our own hide tents a place by the hay), then a spare bed in the chief's tent, then a tent's floor; with none free,
	 * at the camp's edge away from the fire. The hay itself can't be lain on: a hide tent's roof is only a person's height
	 * over the floor, so it's a pillow.
	 */
	private static Bed bedFor(ServerLevel level, Night n, Mob m, BlockPos center, Vec3 hearth, int i, int of) {
		Bed had = n.bedOf.get(m);
		if (had != null) {
			return had;
		}
		if (n.beds == null) {
			n.beds = beds(level, center, CampLayouts.ring(level.getServer(), n.camp) + 2);
		}
		boolean chief = BandLeaders.isLeader(m);
		Bed best = null;
		double bestD = Double.MAX_VALUE;
		for (Bed b : n.beds) {
			if (b.chief() != chief || n.bedOf.containsValue(b)) {
				continue;
			}
			double d = m.position().distanceToSqr(b.at()) + b.rank() * 1.0E6;
			if (d < bestD) {
				best = b;
				bestD = d;
			}
		}
		if (best == null && chief) {
			// (a chief with no great tent of his own takes a place in a tent like the rest)
			for (Bed b : n.beds) {
				if (!b.chief() && !n.bedOf.containsValue(b) && (best == null || b.rank() < best.rank())) {
					best = b;
				}
			}
		}
		if (best == null) {
			// no room in the tents: at the camp's edge, on the side away from the fire they're on
			Vec3 out = m.position().subtract(hearth);
			double a = out.horizontalDistanceSqr() > 1.0 ? Math.atan2(out.z, out.x) : Mth.TWO_PI * i / Math.max(1, of);
			double r = CampLayouts.inner(level.getServer(), n.camp);
			Vec3 at = ground(level, hearth.add(Math.cos(a) * r, 0.0, Math.sin(a) * r), hearth.y);
			best = new Bed(at, hearth, false);
		}
		n.bedOf.put(m, best);
		return best;
	}

	/**
	 * The places to sleep in the camp's tents within {@code out} of {@code fire}, found from the tents themselves: (Andy's bigger
	 * camps pick m2) every bed (the chief's the one by a chest and a skull, the rest of his tent's spare), a place or two on each
	 * tent's floor beside its beds; and in our own hide tents, places by the hay under a hide roof.
	 */
	private static List<Bed> beds(ServerLevel level, BlockPos fire, int out) {
		List<BlockPos> hay = new ArrayList<>(), heads = new ArrayList<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -out; dx <= out; dx++) {
			for (int dz = -out; dz <= out; dz++) {
				for (int dy = -BEDS_UP; dy <= BEDS_UP; dy++) {
					p.set(fire.getX() + dx, fire.getY() + dy, fire.getZ() + dz);
					if (!level.isLoaded(p)) {
						continue;
					}
					net.minecraft.world.level.block.state.BlockState state = level.getBlockState(p);
					if (state.is(net.minecraft.world.level.block.Blocks.HAY_BLOCK) && roofed(level, p.above(), 2)) {
						hay.add(p.immutable());
					} else if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock
						&& state.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) {
						heads.add(p.immutable());
					}
				}
			}
		}
		List<Bed> beds = new ArrayList<>();
		List<BlockPos> taken = new ArrayList<>();
		// the beds: lain on from the foot, the head the pillow
		boolean chiefHad = false;
		heads.sort(java.util.Comparator.comparingInt(h -> h.getY()));
		for (BlockPos h : heads) {
			net.minecraft.core.Direction toHead = level.getBlockState(h).getValue(net.minecraft.world.level.block.BedBlock.FACING);
			BlockPos foot = h.relative(toHead.getOpposite());
			Vec3 at = new Vec3(foot.getX() + 0.5, foot.getY() + BED_TOP, foot.getZ() + 0.5);
			// (an upper bunk is reached from the floor under it)
			BlockPos stand = foot;
			while (stand.getY() > fire.getY() - BEDS_UP && !level.getBlockState(stand.below()).isFaceSturdy(level, stand.below(), net.minecraft.core.Direction.UP)
				&& !(level.getBlockState(stand.below()).getBlock() instanceof net.minecraft.world.level.block.BedBlock)) {
				stand = stand.below();
			}
			Vec3 walk = level.getBlockState(stand.below()).getBlock() instanceof net.minecraft.world.level.block.BedBlock ? Vec3.atBottomCenterOf(stand.below())
				: Vec3.atBottomCenterOf(stand);
			boolean chiefs = near(level, h, net.minecraft.world.level.block.Blocks.CHEST) && near(level, h, net.minecraft.world.level.block.Blocks.SKELETON_SKULL);
			boolean his = chiefs && !chiefHad;
			chiefHad |= his;
			beds.add(new Bed(at, walk, Vec3.atCenterOf(h), his, chiefs && !his ? 1 : 0));
			taken.add(foot);
			taken.add(h);
		}
		// a tent's floor beside its beds: one place for every two beds
		int floors = heads.size() / 2;
		for (BlockPos h : heads) {
			if (floors <= 0) {
				break;
			}
			BlockPos spot = null;
			for (int dx = -2; dx <= 2 && spot == null; dx++) {
				for (int dz = -2; dz <= 2 && spot == null; dz++) {
					for (int dy = -2; dy <= 0 && spot == null; dy++) {
						BlockPos c = h.offset(dx, dy, dz);
						if (tentFloor(level, c) && apart(taken, c)) {
							spot = c;
						}
					}
				}
			}
			if (spot != null) {
				taken.add(spot);
				beds.add(new Bed(Vec3.atBottomCenterOf(spot), Vec3.atBottomCenterOf(spot), Vec3.atCenterOf(h), false, 2));
				floors--;
			}
		}
		for (BlockPos h : hay) {
			boolean chief = near(level, h, net.minecraft.world.level.block.Blocks.CHEST) && near(level, h, net.minecraft.world.level.block.Blocks.SKELETON_SKULL);
			Vec3 pillow = Vec3.atCenterOf(h);
			// against the hay
			BlockPos by = null;
			for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				BlockPos c = h.relative(d);
				if (floor(level, c) && apart(taken, c)) {
					by = c;
					break;
				}
			}
			if (by == null) {
				continue;
			}
			taken.add(by);
			beds.add(new Bed(Vec3.atBottomCenterOf(by), pillow, chief));
			if (chief) {
				// (the chief sleeps alone in his)
				continue;
			}
			// and one nearer the door
			BlockPos door = null;
			for (int dx = -3; dx <= 3 && door == null; dx++) {
				for (int dz = -3; dz <= 3 && door == null; dz++) {
					BlockPos c = h.offset(dx, 0, dz);
					if (Math.max(Math.abs(dx), Math.abs(dz)) >= 2 && floor(level, c) && apart(taken, c)) {
						door = c;
					}
				}
			}
			if (door != null) {
				taken.add(door);
				beds.add(new Bed(Vec3.atBottomCenterOf(door), pillow, false));
			}
		}
		return beds;
	}

	/** Room to lie on a tent's floor at {@code c}: clear there and above, firm ground under (not a bed), a hide roof over it. */
	private static boolean tentFloor(ServerLevel level, BlockPos c) {
		return level.isLoaded(c) && clear(level, c) && clear(level, c.above())
			&& level.getBlockState(c.below()).isFaceSturdy(level, c.below(), net.minecraft.core.Direction.UP)
			&& !(level.getBlockState(c.below()).getBlock() instanceof net.minecraft.world.level.block.BedBlock) && roofed(level, c.above(), TENT_ROOF);
	}

	/** Room to lie at {@code c}: clear there and above, firm ground under (not the hay), under a hide roof. */
	private static boolean floor(ServerLevel level, BlockPos c) {
		return level.isLoaded(c) && clear(level, c) && clear(level, c.above())
			&& level.getBlockState(c.below()).isFaceSturdy(level, c.below(), net.minecraft.core.Direction.UP)
			&& !level.getBlockState(c.below()).is(net.minecraft.world.level.block.Blocks.HAY_BLOCK) && roofed(level, c.above(), 3);
	}

	private static boolean clear(ServerLevel level, BlockPos c) {
		return level.getBlockState(c).getCollisionShape(level, c).isEmpty() && level.getFluidState(c).isEmpty();
	}

	/** Wool (a tent's hide) within {@code most} blocks over {@code from}, nothing solid between. */
	private static boolean roofed(ServerLevel level, BlockPos from, int most) {
		for (int k = 1; k <= most; k++) {
			BlockPos up = from.above(k);
			if (level.getBlockState(up).is(net.minecraft.tags.BlockTags.WOOL)) {
				return true;
			}
			if (!clear(level, up)) {
				return false;
			}
		}
		return false;
	}

	private static boolean apart(List<BlockPos> taken, BlockPos c) {
		for (BlockPos t : taken) {
			if (Math.max(Math.abs(t.getX() - c.getX()), Math.abs(t.getZ() - c.getZ())) < 2 && Math.abs(t.getY() - c.getY()) <= 1) {
				return false;
			}
		}
		return true;
	}

	private static boolean near(ServerLevel level, BlockPos at, net.minecraft.world.level.block.Block block) {
		for (BlockPos c : BlockPos.betweenClosed(at.offset(-CHIEF_TENT, -1, -CHIEF_TENT), at.offset(CHIEF_TENT, 3, CHIEF_TENT))) {
			if (level.getBlockState(c).is(block)) {
				return true;
			}
		}
		return false;
	}

	private static boolean walk(Mob m, Vec3 to, long now) {
		if (m.position().distanceToSqr(to) <= ARRIVE * ARRIVE) {
			m.getNavigation().stop();
			return true;
		}
		if (GroundSeats.sitting(m)) {
			GroundSeats.standUp(m);
		}
		if (m.getNavigation().isDone() || m.level().getServer().getTickCount() % 40L == 0L) {
			m.getNavigation().moveTo(to.x, to.y, to.z, 0.6);
		}
		return false;
	}

	/** {@code at} brought down (or up) to the ground there, near height {@code y}. */
	private static Vec3 ground(ServerLevel level, Vec3 at, double y) {
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		if (!Loaded.made(level, new BlockPos(x, (int) y, z))) {
			return new Vec3(at.x, y, at.z);
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return new Vec3(at.x, Math.abs(top - y) <= 4.0 ? top : y, at.z);
	}

	private static void say(ServerLevel level, Mob speaker, String kind, int color) {
		// (in the camp's tongue: an orc's and a goblin's in their own way)
		Speech.say(level, speaker, Dialects.trShared(speaker, "speech.jaymoskingdoms.nights." + kind + "." + level.getRandom().nextInt(LINES)), color, SPEECH);
	}
}
