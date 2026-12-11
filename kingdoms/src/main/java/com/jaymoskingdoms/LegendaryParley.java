package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Talking to a downed legendary Warrior-born, one let out of the Mad Tinkerer's tubes ({@link TinkererLab#LEGENDARY_TAG}).
 * Andy (2026-12-03): "you can down them, talk to them when they're downed, and depending on temperament they will react",
 * and his yes to the table (2026-12-03). "Speak with them" on the downed body's menu; they answer, get up, and then:
 * <ul>
 * <li><b>Kindhearted, cheerful, devout</b>: join you as a companion ({@link Followers}).</li>
 * <li><b>Dutiful</b>: swear a debt, set off for the nearest town to live ({@link Emigrants#sendTo}), and come to get you up
 * whenever you're downed near them ({@link #owes}, read by {@link Temperaments#helpsPlayer}).</li>
 * <li><b>Brave, proud</b>: promise a rematch and walk away.</li>
 * <li><b>Hotheaded, spiteful</b>: fight you again once they're up.</li>
 * <li><b>Timid</b>: beg, then run.</li>
 * <li><b>Greedy</b>: buy you off with a little coin, and go.</li>
 * <li><b>Suspicious, gloomy</b>: say nothing, and walk off into the caves.</li>
 * </ul>
 * Those who go are gone once nobody is near.
 */
public final class LegendaryParley {
	/** What a downed legend does once up. */
	enum Way {
		JOIN, SETTLE, REMATCH, FIGHT, FLEE, COIN, SILENT;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		static Way of(Temperaments.@Nullable Temperament t) {
			if (t == null) {
				return REMATCH;
			}
			return switch (t) {
				case KINDHEARTED, CHEERFUL, DEVOUT -> JOIN;
				case DUTIFUL -> SETTLE;
				case BRAVE, PROUD -> REMATCH;
				case HOTHEADED, SPITEFUL -> FIGHT;
				case TIMID -> FLEE;
				case GREEDY -> COIN;
				case SUSPICIOUS, GLOOMY -> SILENT;
			};
		}
	}

	/** Their answer: to whom, which way, and when they acted on it (0: not yet, they're still down). */
	public record Parley(String player, String way, long acted) {
		static final Codec<Parley> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("player").forGetter(Parley::player),
			Codec.STRING.fieldOf("way").forGetter(Parley::way),
			Codec.LONG.optionalFieldOf("acted", 0L).forGetter(Parley::acted)).apply(i, Parley::new));

		Parley acting(long now) {
			return new Parley(player, way, now);
		}
	}

	public static final AttachmentType<Parley> PARLEY = AttachmentRegistry.create(JaymosKingdoms.id("legendary_parley"),
		builder -> builder.persistent(Parley.CODEC));
	/** On a dutiful legend: the player they owe. */
	public static final AttachmentType<String> OWES = AttachmentRegistry.create(JaymosKingdoms.id("legendary_owes"),
		builder -> builder.persistent(Codec.STRING));

	static final int EVERY = 10;
	/** How long a hotheaded one keeps after you once up. */
	static final long FIGHT_FOR = 600L;
	/** Those who go: how far off they make for, and they're gone once nobody is within {@link #GONE}, or after {@link #GIVE_UP}. */
	static final double AWAY = 40.0, GONE = 40.0;
	static final long GIVE_UP = 2400L;
	static final double WALK = 0.7, RUN = 1.2;
	/** A greedy one's purse, in emeralds' worth. */
	static final long BRIBE = 5L;
	/** Lines a way has. */
	static final int LINES = 2;
	/** Where they say they came from, on the road. */
	static final String FROM = "the green caves";

	private static final List<Mob> TRACKED = new ArrayList<>();

	private LegendaryParley() {
	}

	static void register() {
		PowersCompat.bodyOption("legend_talk", 20, (player, body) -> body instanceof Mob m && legend(m) && Downed.isDowned(m) && !m.hasAttached(PARLEY),
			(player, body) -> {
				talk(player, (Mob) body);
				return false;
			});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m && m.hasAttached(PARLEY) && !TRACKED.contains(m)) {
				TRACKED.add(m);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> TRACKED.remove(entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TRACKED.clear());
		ServerTickEvents.END_SERVER_TICK.register(LegendaryParley::tick);
	}

	static boolean legend(Entity e) {
		return e.entityTags().contains(TinkererLab.LEGENDARY_TAG);
	}

	/** Whether {@code helper} swore a debt to {@code player} (comes to get them up when downed near). */
	static boolean owes(LivingEntity helper, ServerPlayer player) {
		return player.getStringUUID().equals(helper.getAttached(OWES));
	}

	/** {@code player} speaks with downed {@code m}: their answer, by temperament, and they get up to act on it. */
	private static void talk(ServerPlayer player, Mob m) {
		ServerLevel level = player.level();
		Way way = Way.of(Temperaments.of(m));
		m.setAttached(PARLEY, new Parley(player.getStringUUID(), way.key(), 0L));
		if (!TRACKED.contains(m)) {
			TRACKED.add(m);
		}
		m.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (way == Way.SILENT) {
			player.sendOverlayMessage(Component.translatable("legendary.jaymoskingdoms.silent", m.getDisplayName()).withStyle(ChatFormatting.GRAY));
		} else {
			Speech.sayTo(level, m, player, Component.translatable("legendary.jaymoskingdoms." + way.key() + "." + level.getRandom().nextInt(LINES)),
				way == Way.FIGHT ? Speech.RED : Speech.WHITE);
		}
		if (way == Way.COIN) {
			Money.pay(player, Money.worth(BRIBE));
		}
		// (they get up, as if tended: Powers' Downed answers the tag)
		m.addTag(Downed.REVIVE_TAG);
		m.addTag(Downed.BANDAGED_TAG);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		// walk a copy: m.discard() below fires ENTITY_UNLOAD, whose handler takes m out of TRACKED mid-walk
		for (Mob m : new ArrayList<>(TRACKED)) {
			if (!TRACKED.contains(m)) {
				continue;
			}
			Parley p = m.getAttached(PARLEY);
			if (!m.isAlive() || m.isRemoved() || p == null || !(m.level() instanceof ServerLevel level)) {
				TRACKED.remove(m);
				continue;
			}
			if (Downed.isDowned(m)) {
				continue;
			}
			long now = level.getGameTime();
			Way way = way(p);
			ServerPlayer player = p.player().isEmpty() ? null : level.getServer().getPlayerList().getPlayer(UUID.fromString(p.player()));
			if (p.acted() == 0L) {
				m.setAttached(PARLEY, p.acting(now));
				if (!act(level, m, way, player)) {
					TRACKED.remove(m);
				}
				continue;
			}
			if (way == Way.FIGHT) {
				if (now - p.acted() > FIGHT_FOR || player == null || !player.isAlive() || player.level() != level || Downed.isDowned(player)) {
					calm(m);
					m.removeAttached(PARLEY);
					TRACKED.remove(m);
				} else {
					target(m, player);
				}
				continue;
			}
			// the rest go
			if (level.getNearestPlayer(m, GONE) == null || now - p.acted() > GIVE_UP && level.getNearestPlayer(m, 16.0) == null) {
				m.discard();
				TRACKED.remove(m);
				continue;
			}
			calm(m);
			away(level, m, player, way == Way.FLEE ? RUN : WALK);
		}
	}

	private static Way way(Parley p) {
		try {
			return Way.valueOf(p.way().toUpperCase(java.util.Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return Way.REMATCH;
		}
	}

	/** Up again: they do as they said. True while there's more to do here (a fight, or going). */
	private static boolean act(ServerLevel level, Mob m, Way way, @Nullable ServerPlayer player) {
		if (way == Way.FIGHT) {
			if (player != null) {
				target(m, player);
			}
			return true;
		}
		calm(m);
		if (way == Way.JOIN && player != null && m instanceof Villager v) {
			Followers.take(v, player, Followers.FOLLOW);
			m.removeAttached(PARLEY);
			return false;
		}
		if (way == Way.SETTLE && player != null && m instanceof Villager v) {
			m.setAttached(OWES, player.getStringUUID());
			Faction town = Tales.nearest(level.getServer(), m.blockPosition(), null, false);
			if (town != null) {
				Emigrants.sendTo(level, v, town, FROM);
				m.removeAttached(PARLEY);
				return false;
			}
		}
		// (no town to go to, the one they'd follow gone, or the rest: they leave)
		if (way == Way.JOIN || way == Way.SETTLE) {
			Parley p = m.getAttached(PARLEY);
			m.setAttached(PARLEY, new Parley(p == null ? "" : p.player(), Way.REMATCH.key(), level.getGameTime()));
		}
		return true;
	}

	/** Nobody is their foe now: no target, and the one who hurt them forgotten (so a gift doesn't strike back). */
	private static void calm(Mob m) {
		m.setTarget(null);
		if (m.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
		m.setLastHurtByMob(null);
	}

	private static void target(Mob m, Player player) {
		m.setTarget(player);
		if (m.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
			m.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, player);
		}
	}

	/** Off, away from {@code from} (or anyone near). */
	private static void away(ServerLevel level, Mob m, @Nullable Player from, double speed) {
		Player near = from != null && from.level() == level ? from : level.getNearestPlayer(m, GONE);
		if (near == null || !m.getNavigation().isDone()) {
			return;
		}
		Vec3 dir = m.position().subtract(near.position()).multiply(1.0, 0.0, 1.0);
		if (dir.lengthSqr() < 0.01) {
			dir = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 to = m.position().add(dir.normalize().scale(AWAY));
		int y = m.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(to.x), (int) Math.floor(to.z));
		// (underground, keep to their own depth: the caves' floors, not the land above)
		double ty = Math.min(y, m.getY() + 6.0);
		m.getNavigation().moveTo(to.x, ty, to.z, speed);
	}
}
