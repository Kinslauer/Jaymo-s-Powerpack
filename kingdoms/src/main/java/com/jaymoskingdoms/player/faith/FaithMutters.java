package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.night.vampires.Accusations;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-12): "commandments should be taught, add them to common village speak even among the agnostic or less devout,
 * that mutter lines sowing doubt but remembering. in lore most were truth followers before the many took its place."
 *
 * <p>Now and then one of the folk near a player says a commandment aloud, in a bubble, to no one in particular:
 * <ul>
 * <li>the devout say one of their own patron's ten as a thing they live by;</li>
 * <li>the rest of the seven's folk mostly mutter one of The Truth's, the faith their grandparents kept before the seven took
 * its place, half remembered and half doubted; otherwise one of their own patron's, with a shrug;</li>
 * <li>The Truth's own less devout folk say its commandments with a doubt in their voice.</li>
 * </ul>
 * Clerics are left out (they have their sermons: {@link Sermons}), and so are folk who hold no faith (the Unseeing).
 */
public final class FaithMutters {
	// ---- tuning ----
	/** How often (ticks) each player's surroundings are looked at, and the chance a line is said then (about one every five minutes). */
	static final int EVERY = 100;
	static final float CHANCE = 0.03F;
	/** Who can say one: this near the player; the line is heard this far. */
	static final double NEAR = 12.0, HEARD = 14.0;
	/** The same one says no other for this long (ticks): ten minutes. */
	static final long QUIET_TICKS = 20L * 600;
	/** Of the seven's less devout, this share remember The Truth's commandments rather than their own patron's. */
	static final float OLD_TRUTH_SHARE = 0.6F;
	/** Lines of each kind (lang {@code speech.jaymoskingdoms.commandment_talk.<kind>.N}). */
	static final int DEVOUT_LINES = 4, OLD_TRUTH_LINES = 5, DOUBT_LINES = 4, TRUTH_DOUBT_LINES = 4;

	private static final Map<UUID, Long> QUIET = new HashMap<>();

	private FaithMutters() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FaithMutters::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> QUIET.clear());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		QUIET.values().removeIf(until -> until < now);
		RandomSource random = level.getRandom();
		for (ServerPlayer sp : level.players()) {
			if (!sp.isAlive() || sp.isSpectator() || random.nextFloat() >= CHANCE) {
				continue;
			}
			List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(NEAR), e -> speaks(e, now));
			if (near.isEmpty()) {
				continue;
			}
			LivingEntity who = near.get(random.nextInt(near.size()));
			Component line = line(who, random);
			if (line == null) {
				continue;
			}
			QUIET.put(who.getUUID(), now + QUIET_TICKS);
			Speech.say(level, who, line, Speech.WHITE, HEARD);
		}
	}

	/** {@code e} could mutter a commandment now: one of the faithful, grown, awake, not a cleric, not in a fight or down. */
	private static boolean speaks(LivingEntity e, long now) {
		return e.isAlive() && !e.isBaby() && !e.isSleeping() && Faiths.holds(e) && !Accusations.priest(e) && !Downed.isDowned(e)
			&& !(e instanceof Mob m && m.getTarget() != null) && now >= QUIET.getOrDefault(e.getUUID(), 0L);
	}

	/** What {@code who} says, or null if they hold no faith. */
	private static @Nullable Component line(LivingEntity who, RandomSource random) {
		Patron mine = Faiths.of(who);
		if (mine == null) {
			return null;
		}
		String base = "speech.jaymoskingdoms.commandment_talk.";
		if (CastOut.devout(who)) {
			return Component.translatable(base + "devout." + random.nextInt(DEVOUT_LINES), law(mine, random), Patrons.coloured(mine));
		}
		if (mine == Patron.TRUTH) {
			return Component.translatable(base + "truth_doubt." + random.nextInt(TRUTH_DOUBT_LINES), law(Patron.TRUTH, random));
		}
		if (random.nextFloat() < OLD_TRUTH_SHARE) {
			return Component.translatable(base + "old_truth." + random.nextInt(OLD_TRUTH_LINES), law(Patron.TRUTH, random), Patrons.coloured(mine));
		}
		return Component.translatable(base + "doubt." + random.nextInt(DOUBT_LINES), law(mine, random), Patrons.coloured(mine));
	}

	private static Component law(Patron p, RandomSource random) {
		return Commandments.text(p, random.nextInt(Commandments.COUNT));
	}
}
