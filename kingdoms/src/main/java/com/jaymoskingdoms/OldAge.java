package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.RisenSelves;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * (0.5.54) People grow old and die: every MCA villager, and the folk of every realm (its king or lord, guards, archers).
 * Their age is counted from the day they came of age ({@link CourtWizards#grownDays}). Grown {@link CourtWizards#ELDER_DAYS}
 * days they're elders: their hair goes grey (MCA's), and they walk slower; near their end their hair is white and they're
 * slower still. Grown {@link #lifespan} days (each their own, {@link #OLD_AGE_DAYS} to {@link #OLD_AGE_DAYS} +
 * {@link #LIFESPAN_SPREAD}), they die in their sleep, in bed; one who doesn't lie down dies at home that night, once
 * {@link #GRACE_DAYS} past their time. A peaceful death: no scream, a corpse (Jaymo's Kitchen), and with MCA their
 * family mourns at their grave as for any death. A ruler who dies so is succeeded ({@link KingdomEvents#folkDied}); a
 * court wizard's office goes to the next eldest. MCA's couples have children to fill the beds the dead leave.
 * <p>Andy (2026-12-19), after 45 of Ardenstead's people died within ten seconds of him arriving ("why are there so many dead
 * here?"), with his picks a2 and a3: a life is three times as long as it was, and a settlement loses at most one of its
 * people to old age a night ({@link #turn}), the eldest first. A town's first generation (given ages over a whole life,
 * {@link CourtWizards#age}) no longer all comes due together, and a town nobody was near while its people came due no
 * longer loses them all the moment someone comes back: the rest wait their turn, however overdue.
 */
public final class OldAge {
	/** Days grown before they die of old age: this many, plus up to {@link #LIFESPAN_SPREAD} more (their own, by their UUID). */
	static final int OLD_AGE_DAYS = 72, LIFESPAN_SPREAD = 36;
	/** Days past their time before they die at night wherever they are, if they never lie down in a bed. */
	static final int GRACE_DAYS = 2;
	/** Their last days (before their lifespan): white hair, slower still. */
	static final int FRAIL_DAYS = 18;
	/**
	 * One death a night in a settlement: whoever is ready is put in line for the night, and the most overdue in line goes once
	 * the line has stood this long (ticks), so the eldest of those about goes first.
	 */
	static final int LINE_TICKS = 20 * 10;
	/** Away from any realm's land, people this near one another (blocks, a square cell) count as one settlement. */
	static final int CELL = 128;
	/** How much slower an elder walks (and a frail one). */
	static final double ELDER_SLOW = -0.10, FRAIL_SLOW = -0.20;
	/** Not while they're fighting, or this soon after they were hurt (ticks). */
	static final int HURT_TICKS = 200;
	static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosKingdoms.id("old_age"));
	private static final Identifier SLOW = JaymosKingdoms.id("old_age");

	/** Whose turn it is in a settlement tonight: the night, the one in line, how overdue (ticks), when the line was drawn up. */
	private record Line(long night, UUID who, long overdue, long since) {
	}

	/** Settlement → the night its last death of old age was in. */
	private static final Map<String, Long> LAST_NIGHT = new HashMap<>();
	/** Settlement → tonight's line. */
	private static final Map<String, Line> LINES = new HashMap<>();

	private OldAge() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST_NIGHT.clear();
			LINES.clear();
		});
	}

	/** A realm's folk ages (from {@link Folk}'s step, once a second); true if they died of it just now. */
	static boolean folk(ServerLevel level, Folk folk) {
		Faction f = Factions.get(level.getServer(), folk.factionId());
		if (f == null || !f.type().isRealm()) {
			// (camps' barbarians, orcs and goblins live hard and die young)
			return false;
		}
		CourtWizards.age(level, folk);
		return step(level, folk);
	}

	/** {@code a}'s age shows, and if their time has come (and they're in bed), they die; true if they did. */
	static boolean step(ServerLevel level, Aging a) {
		if (RisenSelves.is(a.mob())) {
			// (the Reaper's risen don't age)
			return false;
		}
		long days = CourtWizards.grownDays(level, a);
		if (days < 0) {
			return false;
		}
		int lifespan = lifespan(a);
		look(a.mob(), days, lifespan);
		if (days < lifespan || !ready(level, a.mob(), days >= lifespan + GRACE_DAYS) || !turn(level, a, lifespan)) {
			return false;
		}
		die(level, a);
		return true;
	}

	/**
	 * (Andy's pick a3) Whether it's {@code a}'s turn: nobody of their settlement has died of old age tonight, and of those
	 * ready to go they're the most overdue once the line has stood {@link #LINE_TICKS}. True takes tonight's turn.
	 */
	private static boolean turn(ServerLevel level, Aging a, int lifespan) {
		PathfinderMob mob = a.mob();
		String place = settlement(level, mob.blockPosition());
		long night = Math.floorDiv(level.getOverworldClockTime(), CourtWizards.DAY_TICKS);
		Long last = LAST_NIGHT.get(place);
		if (last != null && last == night) {
			return false;
		}
		long now = level.getGameTime();
		long overdue = now - a.grownSince() - (long)lifespan * CourtWizards.DAY_TICKS;
		Line line = LINES.get(place);
		if (line == null || line.night() != night) {
			LINES.put(place, new Line(night, mob.getUUID(), overdue, now));
			return false;
		}
		if (!line.who().equals(mob.getUUID())) {
			// (the one in line is gone, or this one is older: they take the place, the line's time stands)
			boolean gone = !(level.getEntity(line.who()) instanceof PathfinderMob first) || !first.isAlive();
			if (gone || overdue > line.overdue()) {
				LINES.put(place, new Line(night, mob.getUUID(), overdue, line.since()));
			}
			return false;
		}
		if (now - line.since() < LINE_TICKS) {
			return false;
		}
		LAST_NIGHT.put(place, night);
		LINES.remove(place);
		return true;
	}

	/** The settlement {@code pos} belongs to: the realm whose land it is, else a {@link #CELL} square of the wilds. */
	private static String settlement(ServerLevel level, BlockPos pos) {
		Faction f = Theft.lawAt(level, pos);
		if (f != null) {
			return "f" + f.id();
		}
		return level.dimension().identifier() + "/" + Math.floorDiv(pos.getX(), CELL) + "/" + Math.floorDiv(pos.getZ(), CELL);
	}

	/** Days {@code a} lives grown: their own, the same every time it's asked. */
	static int lifespan(Aging a) {
		long bits = a.mob().getUUID().getLeastSignificantBits() ^ a.mob().getUUID().getMostSignificantBits();
		return OLD_AGE_DAYS + (int)Math.floorMod(bits, (long)(LIFESPAN_SPREAD + 1));
	}

	/** Whether {@code s} is a death of old age. */
	static boolean is(DamageSource s) {
		return s.is(DAMAGE);
	}

	/** Whether {@code mob} is old: an elder's slower step is on it ({@link #look}). */
	public static boolean elder(net.minecraft.world.entity.Mob mob) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		return speed != null && speed.getModifier(SLOW) != null;
	}

	/** Grey hair and a slower step for an elder; white hair and slower still near the end. */
	private static void look(PathfinderMob mob, long days, int lifespan) {
		boolean elder = days >= CourtWizards.ELDER_DAYS;
		boolean frail = days >= lifespan - FRAIL_DAYS;
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			double slow = frail ? FRAIL_SLOW : elder ? ELDER_SLOW : 0.0;
			AttributeModifier now = speed.getModifier(SLOW);
			if (slow == 0.0) {
				if (now != null) {
					speed.removeModifier(SLOW);
				}
			} else if (now == null || now.amount() != slow) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		if (elder) {
			McaCompat.greyHair(mob, frail);
		}
	}

	/** Asleep in bed; or {@code overdue} and it's night, not fighting, riding, hurt or talking to someone. */
	private static boolean ready(ServerLevel level, PathfinderMob mob, boolean overdue) {
		if (!mob.isAlive() || mob.isPassenger() || mob.isVehicle() || mob.getTarget() != null
			|| mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < HURT_TICKS || McaCompat.busy(mob)) {
			return false;
		}
		return mob.isSleeping() || overdue && Homes.bedtime(level);
	}

	/** They die peacefully (vanilla gets them up out of bed to do it): a little light rising from them, a soft chime, and their corpse. */
	private static void die(ServerLevel level, Aging a) {
		PathfinderMob mob = a.mob();
		// (raised again from their grave with MCA's staff, they come back an elder with years in them)
		a.setGrownSince(level.getGameTime() - (long)CourtWizards.ELDER_DAYS * CourtWizards.DAY_TICKS);
		DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE));
		Panics.peaceful(mob);
		Vigils.peaceful(mob);
		mob.getCombatTracker().recordDamage(source, mob.getHealth());
		mob.setHealth(0.0F);
		mob.die(source);
		level.sendParticles(ParticleTypes.END_ROD, mob.getX(), mob.getY() + 0.6, mob.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
		level.playSound(null, mob.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.8F, 0.6F);
		JaymosKingdoms.LOGGER.debug("{} died of old age", mob.getName().getString());
	}
}
