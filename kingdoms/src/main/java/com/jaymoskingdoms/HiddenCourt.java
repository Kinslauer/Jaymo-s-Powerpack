package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The hill palace ({@link FarRealms#HILL}), by Andy's pick of 2026-12-24: "it hides; it looks like a rich, friendly kingdom,
 * and only small signs give it away; prove it and the court turns on you, and the town with it".
 * <ul>
 * <li>Its ruler and guards are vampires as the haunted castle's are ({@link CastleCourts}), but nobody there says so. Its
 * people are well fed, well paid and in on it. They hunt nobody inside their walls who hasn't found them out.</li>
 * <li><b>Small signs</b>, let slip by whoever is by, one in a long while: curtains, untouched plates, a portrait too old.</li>
 * <li><b>Proof</b>: one of the court burned by a torch, by silver or by a stake in a player's hand. From then on that player's
 * name there is the worst there is, the guards go for them on sight and the court hunts them at night inside its walls.</li>
 * <li>A vampire player is kin there from the first, as in the haunted castle. Taking the crown is the same as there too.</li>
 * </ul>
 */
public final class HiddenCourt {
	private static final String PROVEN = "proven:";
	private static final int SIGNS = 12, TURNED = 3;
	private static final long SIGN_GAP = 20L * 240;
	private static final double RALLY = 48.0;

	private static final Map<UUID, Long> SIGN = new HashMap<>();

	private HiddenCourt() {
	}

	static void clear() {
		SIGN.clear();
	}

	/** {@code who} has seen this court for what it is. */
	static boolean proven(CastleCourts.Court c, UUID who) {
		return c.deeds().containsKey(PROVEN + who);
	}

	/** (from {@link Vampires}) {@code self} was burned as only a vampire is, by {@code by}'s own hand. */
	public static void burned(LivingEntity self, @Nullable LivingEntity by) {
		if (!(by instanceof ServerPlayer p) || !(self instanceof PathfinderMob mob) || !(self.level() instanceof ServerLevel level) || !mob.hasAttached(CastleCourts.COURTIER)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, mob.getAttachedOrElse(CastleCourts.COURTIER, -1));
		CastleCourts.Court c = CastleCourts.of(server, f);
		if (c == null || c.over() || !c.castle().equals(FarRealms.HILL) || proven(c, p.getUUID())) {
			return;
		}
		CastleCourts.put(server, f.id(), x -> {
			Map<String, Integer> deeds = new HashMap<>(x.deeds());
			deeds.put(PROVEN + p.getStringUUID(), 1);
			return new CastleCourts.Court(x.castle(), x.walls(), x.gift(), x.over(), x.welcomed(), Map.copyOf(deeds));
		});
		Reputation.change(p, f, Reputation.MIN * 2);
		Speech.say(level, mob, Component.translatable("talk.jaymoskingdoms.hill.turned." + level.getRandom().nextInt(TURNED)), Speech.RED, 32.0);
		for (Worker w : Workers.near(level, p.getBoundingBox().inflate(RALLY), w -> w.factionId() == f.id() && w.mob().isAlive()
			&& (w.role() == Folk.GUARD || w.role() == Folk.ARCHER))) {
			Rulers.charge(w.mob(), p);
		}
		// the town with it: whoever is by has a word for them, and nothing to sell
		List<Villager> near = level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(16.0), v -> v != mob && v.isAlive() && !v.isBaby() && !v.isSleeping()
			&& !v.hasAttached(CastleCourts.COURTIER) && !Downed.isDowned(v));
		if (!near.isEmpty()) {
			Speech.say(level, near.getFirst(), Component.translatable("talk.jaymoskingdoms.hill.town." + level.getRandom().nextInt(TURNED)), Speech.RED, 24.0);
		}
		JaymosKingdoms.LOGGER.info("{} has found out the court of {}", p.getScoreboardName(), f.name());
	}

	/** A living player who has found nothing out yet, about the palace: now and then someone says a little too much. */
	static void visit(ServerLevel level, Faction f, CastleCourts.Court c, ServerPlayer p, long now) {
		if (!c.inside(p) || proven(c, p.getUUID()) || now - SIGN.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < SIGN_GAP || level.getRandom().nextInt(20) != 0) {
			return;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(9.0), v -> v.isAlive() && !v.isBaby() && !v.isSleeping()
			&& !Downed.isDowned(v) && !McaCompat.busy(v) && v.hasLineOfSight(p));
		if (!near.isEmpty()) {
			SIGN.put(p.getUUID(), now);
			Speech.sayTo(level, near.get(level.getRandom().nextInt(near.size())), p, Component.translatable("talk.jaymoskingdoms.hill.sign." + level.getRandom().nextInt(SIGNS)),
				Speech.WHITE);
		}
	}
}
