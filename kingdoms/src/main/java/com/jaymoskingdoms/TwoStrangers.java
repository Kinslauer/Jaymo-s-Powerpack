package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.world.animals.Encounters;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The two strangers (Andy's pick D7, q62, after inFAMOUS 2's two voices pulling Cole two ways; on the suggested answer:
 * "Once your power is fully mastered, two gifted villagers come to you over a few days, each with a three-step task of their
 * kind. Side with one and your power gets a new move in their flavour; the other becomes a gifted rival who hunts you").
 * <ol>
 * <li>Once your power is fully mastered (Powers' {@code StrangerGift.mastered}), the next time you're in a town the
 * <b>gentle stranger</b> walks up to you: gifted (a power not yours), they say what they want of you, and go. A day later
 * the <b>ruthless stranger</b> does the same.</li>
 * <li>Each has three steps, done in order, and both run at once until one is finished:
 * <ul>
 * <li>The gentle one's: get two downed people back on their feet with your power ({@link PowerTouch} mend, or a hurt
 * traveller got up: {@link Moments}); choose right in a moment; then drive off the raiders who come for a town while you're
 * in it ({@value #RAIDERS} of them, sent once you're ready).</li>
 * <li>The ruthless one's: drain someone ({@link PowerTouch}); choose for yourself in a moment; then kill the guard they
 * mark for you (a guard in the town you're in, glowing).</li>
 * </ul></li>
 * <li>The first finished is the side you took: that stranger's move is your power's (Powers' {@code StrangerGift.grant}:
 * the gentle one's Ward, the ruthless one's Ruin, in their power's colour), with light or malice to match. The other
 * comes hunting you every few days ({@value #HUNT_DAYS}+), out of town, gifted and (the ruthless one) corrupted, until
 * you kill them.</li>
 * </ol>
 * What each step asks shows over the hotbar as it opens.
 */
public final class TwoStrangers {
	// ---- tuning ----
	/** Stages: none come yet, the gentle one came, both came, sided gentle, sided ruthless, the rival dead. */
	static final int NONE = 0, GENTLE_CAME = 1, BOTH_CAME = 2, SIDED_GENTLE = 3, SIDED_RUTHLESS = 4, RIVAL_DEAD = 5;
	/** The ruthless one comes this long after the gentle one (ticks). */
	static final long SECOND_AFTER = 24000L;
	/** The rival hunts you this many days apart, and up to a day more. */
	static final long HUNT_DAYS = 2L;
	/** Mends for the gentle one's first step; raiders for their third. */
	static final int MENDS = 2, RAIDERS = 4;
	/** How long a rival hunts before going (ticks), and how long sent raiders hunt. */
	static final int RIVAL_TICKS = 20 * 60 * 3, RAID_TICKS = 20 * 60 * 3;
	/** A stranger says their piece within this (blocks), a line every this many ticks; gone after this long (ticks). */
	static final double SPEAK = 5.0;
	static final int LINE_TICKS = 70, ARRIVE_TICKS = 20 * 90;
	static final int LINES = 3;
	static final float SIDED_KARMA = 4.0F;
	static final String SPAWN_TAG = "jaymoskingdoms_stranger", MARK_TAG = "jaymoskingdoms_stranger_mark";

	/** Where a player is with the two strangers. */
	record Pact(int stage, int gentle, int ruthless, int mends, long next, String gentlePower, String ruthlessPower, String gentleName,
		String ruthlessName, boolean gentleWoman, boolean ruthlessWoman) {
		static final Pact EMPTY = new Pact(NONE, 0, 0, 0, 0L, "", "", "", "", false, false);
		static final Codec<Pact> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("stage").forGetter(Pact::stage),
			Codec.INT.fieldOf("gentle").forGetter(Pact::gentle),
			Codec.INT.fieldOf("ruthless").forGetter(Pact::ruthless),
			Codec.INT.optionalFieldOf("mends", 0).forGetter(Pact::mends),
			Codec.LONG.fieldOf("next").forGetter(Pact::next),
			Codec.STRING.fieldOf("gentle_power").forGetter(Pact::gentlePower),
			Codec.STRING.fieldOf("ruthless_power").forGetter(Pact::ruthlessPower),
			Codec.STRING.fieldOf("gentle_name").forGetter(Pact::gentleName),
			Codec.STRING.fieldOf("ruthless_name").forGetter(Pact::ruthlessName),
			Codec.BOOL.optionalFieldOf("gentle_woman", false).forGetter(Pact::gentleWoman),
			Codec.BOOL.optionalFieldOf("ruthless_woman", false).forGetter(Pact::ruthlessWoman)).apply(i, Pact::new));

		Pact stage(int s, long when) {
			return new Pact(s, gentle, ruthless, mends, when, gentlePower, ruthlessPower, gentleName, ruthlessName, gentleWoman, ruthlessWoman);
		}

		Pact steps(int g, int r, int m) {
			return new Pact(stage, g, r, m, next, gentlePower, ruthlessPower, gentleName, ruthlessName, gentleWoman, ruthlessWoman);
		}

		boolean sided() {
			return stage >= SIDED_GENTLE;
		}
	}

	public static final AttachmentType<Pact> PACT = AttachmentRegistry.create(JaymosKingdoms.id("two_strangers"),
		builder -> builder.persistent(Pact.CODEC).copyOnDeath());

	/** A stranger walking up to say their piece: who, which one, lines said, when they go. */
	private record Arriving(UUID who, boolean gentle, int said, long until) {
	}

	private static final Map<UUID, Arriving> ARRIVING = new HashMap<>();
	/** The raiders sent for the gentle one's third step. */
	private static final Map<UUID, List<UUID>> RAIDS = new HashMap<>();
	/** The guard marked for the ruthless one's third step. */
	private static final Map<UUID, UUID> MARKED = new HashMap<>();
	/** A rival on the hunt, and when they give it up. */
	private record Hunt(UUID who, long until) {
	}

	private static final Map<UUID, Hunt> HUNTS = new HashMap<>();

	private TwoStrangers() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerLevel level : server.getAllLevels()) {
				for (Arriving a : ARRIVING.values()) {
					discard(level, a.who());
				}
				for (Hunt h : HUNTS.values()) {
					discard(level, h.who());
				}
			}
			ARRIVING.clear();
			RAIDS.clear();
			MARKED.clear();
			HUNTS.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(SPAWN_TAG) && !tracked(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(source.getEntity() instanceof ServerPlayer player)) {
				return;
			}
			if (entity.entityTags().contains(MARK_TAG) && entity.getUUID().equals(MARKED.get(player.getUUID()))) {
				MARKED.remove(player.getUUID());
				step(player, false, 3);
			}
			Hunt h = HUNTS.get(player.getUUID());
			if (h != null && h.who().equals(entity.getUUID())) {
				HUNTS.remove(player.getUUID());
				Pact p = pact(player);
				player.setAttached(PACT, p.stage(RIVAL_DEAD, 0L));
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.two_strangers.rival_dead", rivalName(p)).withStyle(ChatFormatting.GRAY));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TwoStrangers::tick);
	}

	private static boolean tracked(UUID id) {
		for (Arriving a : ARRIVING.values()) {
			if (a.who().equals(id)) {
				return true;
			}
		}
		for (Hunt h : HUNTS.values()) {
			if (h.who().equals(id)) {
				return true;
			}
		}
		return staging != null && staging.equals(id);
	}

	/** The one being spawned just now (before it's tracked). */
	private static @Nullable UUID staging;

	static Pact pact(ServerPlayer player) {
		return player.getAttachedOrElse(PACT, Pact.EMPTY);
	}

	// ---- the hooks ------------------------------------------------------------------------------------------------------------

	/** (PowerTouch) {@code player} mended someone downed with their power. */
	static void mended(ServerPlayer player) {
		Pact p = pact(player);
		if (p.sided() || p.stage() < GENTLE_CAME || p.gentle() != 0) {
			return;
		}
		int m = p.mends() + 1;
		player.setAttached(PACT, p.steps(p.gentle(), p.ruthless(), m));
		if (m >= MENDS) {
			step(player, true, 1);
		}
	}

	/** (PowerTouch) {@code player} drained someone. */
	static void drained(ServerPlayer player) {
		Pact p = pact(player);
		if (!p.sided() && p.stage() >= BOTH_CAME && p.ruthless() == 0) {
			step(player, false, 1);
		}
	}

	/** (Moments) {@code player} chose right ({@code right}) or for themselves in a moment. */
	static void moment(ServerPlayer player, boolean right) {
		Pact p = pact(player);
		if (p.sided()) {
			return;
		}
		if (right && p.stage() >= GENTLE_CAME && p.gentle() == 1) {
			step(player, true, 2);
		} else if (!right && p.stage() >= BOTH_CAME && p.ruthless() == 1) {
			step(player, false, 2);
		}
	}

	/** {@code player} has done step {@code n} of the gentle ({@code gentle}) or the ruthless stranger's work. */
	private static void step(ServerPlayer player, boolean gentle, int n) {
		Pact p = pact(player);
		if (p.sided() || (gentle ? p.gentle() : p.ruthless()) != n - 1) {
			return;
		}
		p = gentle ? p.steps(n, p.ruthless(), p.mends()) : p.steps(p.gentle(), n, p.mends());
		player.setAttached(PACT, p);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F,
			gentle ? 1.3F : 0.7F);
		if (n < 3) {
			tellStep(player, p, gentle, n + 1);
			return;
		}
		sided(player, p, gentle);
	}

	private static void tellStep(ServerPlayer player, Pact p, boolean gentle, int n) {
		String side = gentle ? "gentle" : "ruthless";
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.two_strangers." + side + ".step." + n, gentle ? p.gentleName() : p.ruthlessName())
			.withStyle(gentle ? ChatFormatting.AQUA : ChatFormatting.RED));
	}

	/** The side taken: the stranger's move given, light or malice, and the other one's hunt set. */
	private static void sided(ServerPlayer player, Pact p, boolean gentle) {
		ServerLevel level = player.level();
		String power = gentle ? p.gentlePower() : p.ruthlessPower();
		String name = gentle ? p.gentleName() : p.ruthlessName();
		PowersCompat.strangerGrant(player, gentle ? "ward" : "ruin", PowersCompat.strangerColour(power), name);
		if (gentle) {
			Karma.light(player, SIDED_KARMA, "stranger_gentle");
		} else {
			Karma.malice(player, SIDED_KARMA, "stranger_ruthless");
		}
		RAIDS.remove(player.getUUID());
		UUID mark = MARKED.remove(player.getUUID());
		if (mark != null && level.getEntity(mark) instanceof LivingEntity m) {
			m.removeTag(MARK_TAG);
			m.removeEffect(MobEffects.GLOWING);
		}
		player.setAttached(PACT, p.stage(gentle ? SIDED_GENTLE : SIDED_RUTHLESS, level.getGameTime() + HUNT_DAYS * 24000L));
	}

	// ---- the timer ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			ServerLevel level = player.level();
			Arriving a = ARRIVING.get(player.getUUID());
			if (a != null) {
				arriving(level, player, a);
				continue;
			}
			Pact p = pact(player);
			long now = level.getGameTime();
			boolean slow = server.getTickCount() % 200 == 0;
			switch (p.stage()) {
				case NONE -> {
					if (slow && PowersCompat.strangerMastered(player) && inTown(level, player) && !busy(player)) {
						come(level, player, true);
					}
				}
				case GENTLE_CAME, BOTH_CAME -> {
					if (p.stage() == GENTLE_CAME && slow && now >= p.next() && inTown(level, player) && !busy(player)) {
						come(level, player, false);
					}
					raid(level, player, p);
					mark(level, player, p);
				}
				case SIDED_GENTLE, SIDED_RUTHLESS -> hunt(level, player, p, slow);
				default -> {
				}
			}
		}
	}

	private static boolean busy(ServerPlayer player) {
		return StoryScenes.playing(player) || Crowd.fighting(player) || Downed.isDowned(player) || player.isSleeping();
	}

	private static boolean inTown(ServerLevel level, ServerPlayer player) {
		return level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(32.0), v -> v.isAlive() && !v.isBaby()).size() >= 3;
	}

	/** A stranger sets out to find {@code player}: the gentle one ({@code gentle}), or the ruthless one. */
	private static void come(ServerLevel level, ServerPlayer player, boolean gentle) {
		RandomSource random = level.getRandom();
		Pact p = pact(player);
		if (gentle) {
			List<String> can = new ArrayList<>(PowersCompat.giftable());
			String mine = PowersCompat.power(player);
			can.remove(mine);
			if (can.size() < 2) {
				return;
			}
			java.util.Collections.shuffle(can, new java.util.Random(random.nextLong()));
			boolean gw = random.nextBoolean(), rw = random.nextBoolean();
			List<String> gn = gw ? BoardWork.WOMEN : BoardWork.MEN, rn = rw ? BoardWork.WOMEN : BoardWork.MEN;
			String g = gn.get(random.nextInt(gn.size())), r = rn.get(random.nextInt(rn.size()));
			if (r.equals(g)) {
				r = rn.get((rn.indexOf(r) + 1) % rn.size());
			}
			p = new Pact(NONE, 0, 0, 0, 0L, can.get(0), can.get(1), g, r, gw, rw);
		}
		Villager v = spawn(level, player, gentle ? p.gentlePower() : p.ruthlessPower(), gentle ? p.gentleName() : p.ruthlessName(),
			gentle ? p.gentleWoman() : p.ruthlessWoman(), false, 18, 28);
		if (v == null) {
			return;
		}
		player.setAttached(PACT, p);
		ARRIVING.put(player.getUUID(), new Arriving(v.getUUID(), gentle, 0, level.getGameTime() + ARRIVE_TICKS));
	}

	/** A stranger walks up and says their piece, a line at a time; then the work is set and they go. */
	private static void arriving(ServerLevel level, ServerPlayer player, Arriving a) {
		Entity e = level.getEntity(a.who());
		long now = level.getGameTime();
		if (!(e instanceof Villager v) || !v.isAlive() || now > a.until()) {
			ARRIVING.remove(player.getUUID());
			discard(level, a.who());
			if (a.said() >= LINES) {
				return;
			}
			// (never reached you: they come again another time)
			if (!a.gentle()) {
				player.setAttached(PACT, pact(player).stage(GENTLE_CAME, now + 20 * 60 * 5));
			} else {
				player.setAttached(PACT, pact(player).stage(NONE, 0L));
			}
			return;
		}
		String side = a.gentle() ? "gentle" : "ruthless";
		if (a.said() >= LINES) {
			return;
		}
		if (v.distanceTo(player) > SPEAK) {
			TaleScenes.walkTo(v, player.position(), 0.6F);
			return;
		}
		v.getNavigation().stop();
		v.getBrain().setMemoryWithExpiry(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET,
			new net.minecraft.world.entity.ai.behavior.EntityTracker(player, true), 80L);
		if (now % LINE_TICKS >= 20) {
			return;
		}
		Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.two_strangers." + side + ".pitch." + a.said(), CharacterNames.nameOf(player)),
			a.gentle() ? Speech.GOLD : Speech.RED);
		int said = a.said() + 1;
		if (said < LINES) {
			ARRIVING.put(player.getUUID(), new Arriving(a.who(), a.gentle(), said, a.until()));
			return;
		}
		// (their piece said: the work is set, and they go their way)
		Pact p = pact(player);
		player.setAttached(PACT, p.stage(a.gentle() ? GENTLE_CAME : BOTH_CAME, now + SECOND_AFTER));
		tellStep(player, pact(player), a.gentle(), 1);
		ARRIVING.put(player.getUUID(), new Arriving(a.who(), a.gentle(), said, now + 20 * 20));
		Vec3 away = v.position().subtract(player.position()).normalize().scale(30.0);
		TaleScenes.walkTo(v, v.position().add(away.x, 0.0, away.z), 0.6F);
	}

	/** The gentle one's third step: raiders come for the town you're in. */
	private static void raid(ServerLevel level, ServerPlayer player, Pact p) {
		if (p.gentle() != 2) {
			return;
		}
		List<UUID> sent = RAIDS.get(player.getUUID());
		if (sent == null) {
			if (!inTown(level, player) || busy(player) || level.getRandom().nextInt(15) != 0) {
				return;
			}
			List<Mob> band = Encounters.send(level, player, EntityTypes.PILLAGER, RAIDERS, RAID_TICKS);
			if (band.isEmpty()) {
				return;
			}
			List<UUID> ids = new ArrayList<>();
			for (Mob m : band) {
				ids.add(m.getUUID());
			}
			RAIDS.put(player.getUUID(), ids);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.two_strangers.gentle.raid", p.gentleName()).withStyle(ChatFormatting.AQUA));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.8F, 1.0F);
			return;
		}
		int left = 0;
		for (UUID id : sent) {
			if (level.getEntity(id) instanceof LivingEntity m && m.isAlive() && !Downed.isDowned(m)) {
				left++;
			}
		}
		if (left == 0) {
			RAIDS.remove(player.getUUID());
			step(player, true, 3);
		}
	}

	/** The ruthless one's third step: a guard in the town you're in is marked for you. */
	private static void mark(ServerLevel level, ServerPlayer player, Pact p) {
		if (p.ruthless() != 2) {
			return;
		}
		UUID marked = MARKED.get(player.getUUID());
		if (marked != null) {
			if (level.getEntity(marked) instanceof LivingEntity m && m.isAlive()) {
				if (!m.hasEffect(MobEffects.GLOWING)) {
					m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20 * 60 * 10, 0, false, false));
				}
				return;
			}
			// (unloaded, or gone some other way: another mark next time in a town)
			MARKED.remove(player.getUUID());
			return;
		}
		if (!inTown(level, player) || busy(player) || level.getRandom().nextInt(10) != 0) {
			return;
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(48.0),
			m -> m.isAlive() && Downed.isGuard(m) && !Downed.isDowned(m) && !Moments.busy(m))) {
			m.addTag(MARK_TAG);
			m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20 * 60 * 10, 0, false, false));
			MARKED.put(player.getUUID(), m.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.two_strangers.ruthless.marked", p.ruthlessName(), m.getName())
				.withStyle(ChatFormatting.RED));
			return;
		}
	}

	/** The side not taken comes hunting, out of town, every few days, until they're dead. */
	private static void hunt(ServerLevel level, ServerPlayer player, Pact p, boolean slow) {
		long now = level.getGameTime();
		Hunt h = HUNTS.get(player.getUUID());
		boolean gentleRival = p.stage() == SIDED_RUTHLESS;
		if (h != null) {
			Entity e = level.getEntity(h.who());
			if (!(e instanceof Mob rival) || !rival.isAlive() || now > h.until()) {
				HUNTS.remove(player.getUUID());
				if (e instanceof Mob rival && rival.isAlive() && !Downed.isDowned(rival)) {
					Speech.say(level, rival, Component.translatable("speech.jaymoskingdoms.two_strangers.rival.leave." + level.getRandom().nextInt(LINES)),
						Speech.WHITE, 24.0);
				}
				discard(level, h.who());
				return;
			}
			if (Downed.isDowned(rival)) {
				// (beaten: they'll be back when they come to)
				if (slow) {
					Speech.say(level, rival, Component.translatable("speech.jaymoskingdoms.two_strangers.rival.downed." + level.getRandom().nextInt(LINES)),
						Speech.WHITE, 16.0);
				}
				return;
			}
			if (Comrades.target(rival) != player && rival.distanceTo(player) < 48.0F) {
				Comrades.aim(rival, player);
			}
			return;
		}
		if (!slow || now < p.next() || inTown(level, player) || busy(player)) {
			return;
		}
		String power = gentleRival ? p.gentlePower() : p.ruthlessPower();
		String name = gentleRival ? p.gentleName() : p.ruthlessName();
		Villager rival = spawn(level, player, power, name, gentleRival ? p.gentleWoman() : p.ruthlessWoman(), !gentleRival, 16, 24);
		player.setAttached(PACT, p.stage(p.stage(), now + HUNT_DAYS * 24000L + level.getRandom().nextInt(24000)));
		if (rival == null) {
			return;
		}
		HUNTS.put(player.getUUID(), new Hunt(rival.getUUID(), now + RIVAL_TICKS));
		Comrades.aim(rival, player);
		Speech.say(level, rival, Component.translatable("speech.jaymoskingdoms.two_strangers.rival." + (gentleRival ? "gentle" : "ruthless") + "."
			+ level.getRandom().nextInt(LINES), CharacterNames.nameOf(player)), Speech.RED, 32.0);
	}

	private static String rivalName(Pact p) {
		return p.stage() == SIDED_RUTHLESS ? p.gentleName() : p.ruthlessName();
	}

	// ---- helpers ------------------------------------------------------------------------------------------------------------

	/** A gifted stranger a little way off {@code player}: named, gifted {@code power} (corrupted with {@code dark}). */
	private static @Nullable Villager spawn(ServerLevel level, ServerPlayer player, String power, String name, boolean woman, boolean dark, int min, int max) {
		BlockPos at = Moments.open(level, player.blockPosition(), min, max, 0);
		if (at == null || power.isEmpty()) {
			return null;
		}
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), null, woman, name, false);
		if (v == null) {
			return null;
		}
		staging = v.getUUID();
		try {
			v.setPersistenceRequired();
			v.addTag(SPAWN_TAG);
			if (!PowersCompat.give(v, power, PowersCompat.BOLD, true, true)) {
				v.discard();
				return null;
			}
			if (dark) {
				PowersCompat.strangerCorrupt(v);
			}
		} finally {
			staging = null;
		}
		Fx.orb(level, v.position().add(0.0, 1.0, 0.0), 0.5F, PowersCompat.strangerColour(power), 20);
		return v;
	}

	private static void discard(ServerLevel level, UUID id) {
		Entity e = level.getEntity(id);
		if (e != null && e.entityTags().contains(SPAWN_TAG)) {
			e.discard();
		}
	}
}
