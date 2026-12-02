package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;

/**
 * Villagers going for a haircut (Andy's hair salon pick C3). Once a villager's hair has grown past the length they like
 * (the length of their style, long and neat for a noble, kept tied for the north, the blossom lands and the sea), they
 * walk to the nearest tailor, stand still while it's trimmed, pay and walk home trimmed. The vain go as
 * soon as it's past (flirty, extroverted, confident, sensitive folk), slobs let it go a long way first and seldom bother
 * (relaxed, odd, playful, lazy), everyone else somewhere between. Guards' and monks' hair never grows past theirs
 * ({@link HairGrowth}). With no tailor near, a trim is what they want: a player they don't dislike may give one
 * ({@link HairStyling}). What's cut goes in the tailor's basket ({@link HairBasket}). They pay the tailor's cut price out
 * of the purse at their hip into the tailor's ({@link NpcPockets#pay}); with an empty purse they don't go.
 */
final class HairErrands {
	/** How far a villager walks for a tailor (blocks), how close they must come, and how long they try (ticks). */
	static final double TAILOR_REACH = 48.0, AT_CHAIR = 2.5;
	static final int GIVE_UP_TICKS = 20 * 90, TRIM_TICKS = 60, STEP = 10;
	/** Rows past their liked length the vain, most folk and slobs let it grow, and their odds (one in) of going each look. */
	static final float VAIN_ROWS = 1.0F, MOST_ROWS = 3.0F, SLOB_ROWS = 6.0F;
	static final int VAIN_ODDS = 3, MOST_ODDS = 6, SLOB_ODDS = 12;
	/** How long the noble like it, and a tied head. */
	static final float NOBLE_LENGTH = 9.0F, TIED_LENGTH = 9.0F;
	static final Set<String> VAIN = Set.of("flirty", "extroverted", "confident", "sensitive");
	static final Set<String> SLOBS = Set.of("relaxed", "odd", "playful", "lazy");

	/** One villager's errand: the tailor, when they set off, and when the trim began (0: not yet). */
	private record Errand(Villager who, Villager tailor, long started, long trimming) {
	}

	private static final Map<UUID, Errand> ERRANDS = new HashMap<>();
	/** Villagers who gave up for want of a tailor, and until when they won't try again. */
	private static final Map<UUID, Long> RESTING = new HashMap<>();

	private HairErrands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!ERRANDS.isEmpty() && server.getTickCount() % STEP == 0) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ERRANDS.clear();
			RESTING.clear();
		});
	}

	/** How long {@code v} likes their hair (rows). */
	private static float liked(Villager v, HairGrowth.State s) {
		if (HairGrowth.NOBLE.equals(s.look())) {
			return NOBLE_LENGTH;
		}
		return Math.max(HairGrowth.reach(s.styled().toArray(String[]::new)), s.tie() != HairGrowth.UNTIED ? TIED_LENGTH : 1.0F);
	}

	/** How far past it {@code v} lets it grow. */
	private static float slack(Villager v, HairGrowth.State s) {
		String nature = McaCompat.personality(v);
		return HairGrowth.NOBLE.equals(s.look()) || VAIN.contains(nature) ? VAIN_ROWS : SLOBS.contains(nature) ? SLOB_ROWS : MOST_ROWS;
	}

	/** Whether {@code v}'s hair has grown past how they like it. */
	static boolean wantsTrim(ServerLevel level, Villager v) {
		if (!McaCompat.LOADED || !McaHair.has(v) || v.isBaby()) {
			return false;
		}
		HairGrowth.State s = HairGrowth.state(level, v);
		return s.length() > liked(v, s) + slack(v, s);
	}

	/** {@code v}'s hair was trimmed (by a player): no errand. */
	static void done(Villager v) {
		ERRANDS.remove(v.getUUID());
	}

	/** {@code v}'s hair was just looked at ({@link HairGrowth#step}): past how they like it, they may set off for the tailor. */
	static void consider(ServerLevel level, Villager v, HairGrowth.State s) {
		if (ERRANDS.containsKey(v.getUUID()) || v.isBaby() || Tailors.is(v) || !level.isBrightOutside() || s.length() <= liked(v, s) + slack(v, s)) {
			return;
		}
		Long rest = RESTING.get(v.getUUID());
		if (rest != null && rest > level.getGameTime()) {
			return;
		}
		String nature = McaCompat.personality(v);
		int odds = VAIN.contains(nature) ? VAIN_ODDS : SLOBS.contains(nature) ? SLOB_ODDS : MOST_ODDS;
		// (no coin, no haircut: their purse is at their hip, NpcPockets)
		if (level.getRandom().nextInt(odds) != 0 || !Bearers.freeVillager(v) || Downed.isDowned(v) || !NpcPockets.wearsPurse(level, v)) {
			return;
		}
		Villager tailor = null;
		for (Villager t : level.getEntitiesOfClass(Villager.class, new AABB(v.blockPosition()).inflate(TAILOR_REACH, 12.0, TAILOR_REACH),
			t -> t != v && t.isAlive() && Tailors.is(t) && !Downed.isDowned(t))) {
			if (tailor == null || t.distanceToSqr(v) < tailor.distanceToSqr(v)) {
				tailor = t;
			}
		}
		if (tailor == null) {
			// none near: they'll take a trim from whoever offers (HairStyling), and look again tomorrow
			RESTING.put(v.getUUID(), level.getGameTime() + HairBasket.DAY);
			return;
		}
		ERRANDS.put(v.getUUID(), new Errand(v, tailor, level.getGameTime(), 0L));
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Errand>> it = ERRANDS.entrySet().iterator(); it.hasNext();) {
			Errand e = it.next().getValue();
			Villager v = e.who(), tailor = e.tailor();
			if (v.isRemoved() || tailor.isRemoved() || !v.isAlive() || !tailor.isAlive() || Downed.isDowned(v) || Downed.isDowned(tailor)
				|| !(v.level() instanceof ServerLevel level) || tailor.level() != level) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (e.trimming() == 0L) {
				if (now - e.started() > GIVE_UP_TICKS || !Bearers.freeVillager(v)) {
					it.remove();
					RESTING.put(v.getUUID(), now + HairBasket.DAY / 2);
					continue;
				}
				if (v.distanceTo(tailor) > AT_CHAIR) {
					v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(tailor, 0.6F, 1));
					continue;
				}
				e = new Errand(v, tailor, e.started(), now);
				ERRANDS.put(v.getUUID(), e);
			}
			// the trim: both stand still, the tailor snipping
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			tailor.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
			tailor.getNavigation().stop();
			tailor.getLookControl().setLookAt(v.getX(), v.getEyeY(), v.getZ());
			v.getLookControl().setLookAt(tailor.getX(), tailor.getEyeY(), tailor.getZ());
			level.playSound(null, v.getX(), v.getEyeY(), v.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.4F, 1.5F + level.getRandom().nextFloat() * 0.3F);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Hair.LOCK), v.getX(), v.getEyeY() + 0.1, v.getZ(), 2, 0.2, 0.1, 0.2, 0.01);
			if (now - e.trimming() < TRIM_TICKS) {
				continue;
			}
			it.remove();
			HairGrowth.State s = HairGrowth.state(level, v);
			float before = s.length();
			if (HairGrowth.cutTo(level, v, liked(v, s))) {
				HairBasket.add(level, tailor.getUUID(), v.getUUID(), v.getName().getString(), before - liked(v, s));
			}
			// paid out of their own purse into the tailor's, with a clink of coin
			NpcPockets.pay(level, v, tailor, com.jaymoskingdoms.money.Money.worth(HairSalon.CUT_BASE));
			level.playSound(null, tailor.getX(), tailor.getY(), tailor.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 0.5F, 1.8F);
		}
	}
}
