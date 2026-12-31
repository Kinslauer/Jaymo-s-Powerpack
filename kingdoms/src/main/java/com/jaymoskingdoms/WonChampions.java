package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.bosses.Duellists;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Winning over a beaten champion (Andy's pick from Integrated Superheroes, our own code: "beat an enemy champion, then win
 * them over for a while; spoken to once beaten, they fight beside you for a few days"). A leader of their side (a king,
 * lord, chief or raid captain, {@link Duellists#leader}) or a quest's champion ({@link QuestFoes#champion}) lying downed by
 * you can be spoken to from the body's menu: "Fight for me". Whether they will is their temperament's (the hotheaded and
 * the spiteful never), and what's said can't be said again to them.
 *
 * <p>Won over, they get up and keep at your side for {@link #DAYS} days, going for whatever hurts you, whatever you strike
 * and any hostile thing near, and finding you again if left far behind. Strike them and it's over. When their days are
 * up they say their piece and go their way, gone once nobody is near.
 */
public final class WonChampions {
	/** How long they stay (days), and how likely they are to be won (by their temperament's yielding, {@link Foes#yielding}). */
	static final int DAYS = 3;
	static final float CHANCE = 0.55F, MOST = 0.9F;
	/** How far they look for trouble round you (blocks), how near they keep, and past how far they find you again. */
	static final double GUARD = 16.0, NEAR = 5.0, FAR = 48.0;
	/** Gone: they're gone once nobody's this near (blocks), or past this long (ticks) with no one close. */
	static final double GONE = 40.0;
	static final long GIVE_UP = 2400L;
	static final int LINES = 3;

	/** Won over: by whom, until when (game time), and when they started to go (0: they haven't). */
	public record Won(String player, long until, long going) {
		static final Codec<Won> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("player").forGetter(Won::player),
			Codec.LONG.fieldOf("until").forGetter(Won::until),
			Codec.LONG.optionalFieldOf("going", 0L).forGetter(Won::going)).apply(i, Won::new));
	}

	public static final AttachmentType<Won> WON = AttachmentRegistry.create(JaymosKingdoms.id("won_champion"),
		builder -> builder.persistent(Won.CODEC));
	/** Asked once: a champion who turned you down doesn't hear it again. */
	public static final AttachmentType<Boolean> ASKED = AttachmentRegistry.create(JaymosKingdoms.id("won_champion_asked"),
		builder -> builder.persistent(Codec.BOOL));

	private static final List<Mob> TRACKED = new ArrayList<>();

	private WonChampions() {
	}

	static void register() {
		PowersCompat.bodyOption("champion_win_over", 21,
			(player, body) -> body instanceof Mob m && champion(m) && Downed.isDowned(m) && !m.hasAttached(WON) && !m.hasAttached(ASKED),
			(player, body) -> {
				ask(player, (Mob) body);
				return false;
			});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m && m.hasAttached(WON) && !TRACKED.contains(m)) {
				TRACKED.add(m);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> TRACKED.remove(entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TRACKED.clear());
		ServerTickEvents.END_SERVER_TICK.register(WonChampions::tick);
		// struck by the one they serve: it's over
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob m && source.getEntity() instanceof ServerPlayer player && serves(m, player) && m.level() instanceof ServerLevel level) {
				Speech.sayTo(level, m, player, Component.translatable("champion.jaymoskingdoms.struck." + level.getRandom().nextInt(LINES)), Speech.RED);
				m.removeAttached(WON);
				TRACKED.remove(m);
			}
		});
	}

	/** One who could be won over once beaten: a leader of their side, or a quest's champion; one of the people. */
	static boolean champion(Mob m) {
		return Temperaments.humanoid(m) && !m.isBaby() && !LegendaryParley.legend(m) && (Duellists.leader(m) || QuestFoes.champion(m));
	}

	/** {@code m} is won over by {@code player} and still at their side. */
	public static boolean serves(LivingEntity m, Player player) {
		Won w = m.getAttached(WON);
		return w != null && w.going() == 0L && w.player().equals(player.getStringUUID());
	}

	/** {@code player} asks downed {@code m} to fight for them: they will, or they won't. */
	private static void ask(ServerPlayer player, Mob m) {
		ServerLevel level = player.level();
		m.setAttached(ASKED, true);
		m.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Temperament temper = Temperaments.of(m);
		boolean never = temper == Temperament.HOTHEADED || temper == Temperament.SPITEFUL;
		float chance = Math.min(MOST, CHANCE * Foes.yielding(temper));
		if (never || level.getRandom().nextFloat() >= chance) {
			Speech.sayTo(level, m, player, Component.translatable("champion.jaymoskingdoms.no." + level.getRandom().nextInt(LINES)), Speech.RED);
			return;
		}
		m.setAttached(WON, new Won(player.getStringUUID(), level.getGameTime() + DAYS * 24000L, 0L));
		m.setPersistenceRequired();
		if (!TRACKED.contains(m)) {
			TRACKED.add(m);
		}
		Speech.sayTo(level, m, player, Component.translatable("champion.jaymoskingdoms.yes." + level.getRandom().nextInt(LINES), DAYS), Speech.GOLD);
		Retaliation.letGo(player, level, m);
		Hails.settle(m, player);
		// (they get up, as if tended: Powers' Downed answers the tags)
		m.addTag(Downed.REVIVE_TAG);
		m.addTag(Downed.BANDAGED_TAG);
	}

	private static void tick(MinecraftServer server) {
		if (TRACKED.isEmpty()) {
			return;
		}
		// walk a copy: m.discard() below fires ENTITY_UNLOAD, whose handler takes m out of TRACKED mid-walk
		for (Mob m : new ArrayList<>(TRACKED)) {
			Won w = m.getAttached(WON);
			if (!m.isAlive() || m.isRemoved() || w == null || !(m.level() instanceof ServerLevel level)) {
				TRACKED.remove(m);
				continue;
			}
			if (Downed.isDowned(m)) {
				continue;
			}
			long now = level.getGameTime();
			ServerPlayer player = server.getPlayerList().getPlayer(UUID.fromString(w.player()));
			if (w.going() != 0L) {
				go(level, m, player, w, now);
				continue;
			}
			if (now >= w.until()) {
				m.setAttached(WON, new Won(w.player(), w.until(), now));
				calm(m);
				if (player != null && player.level() == level) {
					Speech.sayTo(level, m, player, Component.translatable("champion.jaymoskingdoms.done." + level.getRandom().nextInt(LINES)), Speech.WHITE);
					Hails.settle(m, player);
				}
				continue;
			}
			if (player == null || player.level() != level || !player.isAlive()) {
				// (they wait where they are for you to come back)
				calm(m);
				m.getNavigation().stop();
				continue;
			}
			LivingEntity target = m.getTarget();
			if (target == player || target != null && serves(target, player)) {
				calm(m);
			}
			if (server.getTickCount() % 10 != m.getId() % 10) {
				continue;
			}
			LivingEntity foe = trouble(level, player, m);
			if (foe != null) {
				m.setTarget(foe);
				if (m.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
					m.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, foe);
				}
				continue;
			}
			double far = m.distanceTo(player);
			if (far > FAR) {
				m.snapTo(player.getX(), player.getY(), player.getZ(), m.getYRot(), 0.0F);
				m.getNavigation().stop();
			} else if (far > NEAR) {
				m.getNavigation().moveTo(player, 1.1);
			}
		}
	}

	/** What they go for: what hurt you lately, what you struck lately, or a hostile thing come near; null if none. */
	private static @Nullable LivingEntity trouble(ServerLevel level, ServerPlayer player, Mob m) {
		LivingEntity hurtBy = player.getLastHurtByMob();
		if (hurtBy != null && hurtBy != m && hurtBy.isAlive() && !Downed.isDowned(hurtBy) && hurtBy.distanceTo(player) <= GUARD * 2.0
			&& !serves(hurtBy, player)) {
			return hurtBy;
		}
		LivingEntity struck = player.getLastHurtMob();
		if (struck != null && struck != m && struck.isAlive() && !Downed.isDowned(struck) && struck.distanceTo(player) <= GUARD * 2.0
			&& player.tickCount - player.getLastHurtMobTimestamp() < 200 && !serves(struck, player)) {
			return struck;
		}
		return level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(GUARD),
				e -> e != m && e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive() && !Downed.isDowned(e) && !serves(e, player))
			.stream().min(java.util.Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
	}

	/** Their days are up: off, away from you, and gone once nobody is near. */
	private static void go(ServerLevel level, Mob m, @Nullable ServerPlayer player, Won w, long now) {
		if (level.getNearestPlayer(m, GONE) == null || now - w.going() > GIVE_UP && level.getNearestPlayer(m, 16.0) == null) {
			m.discard();
			TRACKED.remove(m);
			return;
		}
		calm(m);
		if (!m.getNavigation().isDone()) {
			return;
		}
		Player from = player != null && player.level() == level ? player : level.getNearestPlayer(m, GONE);
		if (from == null) {
			return;
		}
		Vec3 dir = m.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		dir = dir.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
		Vec3 to = m.position().add(dir.scale(GONE));
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int)Math.floor(to.x), (int)Math.floor(to.z));
		m.getNavigation().moveTo(to.x, Math.min(y, m.getY() + 6.0), to.z, 0.8);
	}

	private static void calm(Mob m) {
		m.setTarget(null);
		if (m.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
		m.setLastHurtByMob(null);
	}
}
