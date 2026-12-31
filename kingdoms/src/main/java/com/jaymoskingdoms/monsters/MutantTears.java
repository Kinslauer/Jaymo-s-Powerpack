package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Orcs;
import com.jaymoskingdoms.VillagerHeritage;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Heads torn off by hand, spine and all, through Jaymo's Powers' executions ({@code MobExecutions}' tear, by reflection:
 * nothing without Powers). Andy, on Limb by Limb's spine tear: "only a low chance, mutant zombies should get an animation
 * tearing a humanoid head off spine attached".
 * <ul>
 * <li>Mutant Monsters' mutant zombie (an unchanged jar: {@link MutantRampage#mutant}), {@link #MUTANT_CHANCE} of the time:
 * a downed person it comes to execute (a player, or a villager, illager or zombie lying downed), and a person its own
 * blow has just killed on their feet ({@link #killed}: kept alive for it). It takes them up in its fists, wrenches at
 * the head twice as they fight it, and tears it off with the spine; everything else it does is as it was.</li>
 * <li>An orc (a camp's, or one of orc blood) executing a downed person, {@link #ORC_CHANCE} of the time, in place of
 * its weapon's move: the NPC side of the orc's tearing execution (a player orc's is Powers' {@code Tears}).</li>
 * </ul>
 * Its own model can't be posed from here (Mutant Monsters draws it), so the lift and the struggle are drawn on the one
 * held up (Powers' {@code VictimPose}, {@code DownedPose}).
 */
public final class MutantTears {
	/** How often a mutant zombie tears the head off a person it kills or executes, instead of its usual. */
	static final float MUTANT_CHANCE = 0.12F;
	/** How often an orc executing a downed person tears the head off with its hands instead. */
	static final float ORC_CHANCE = 0.25F;

	/** Powers' {@code MobExecutions.tearFrom(Mob, LivingEntity)}: a person just killed on their feet taken up and torn. */
	private static @Nullable MethodHandle tearFrom;

	private MutantTears() {
	}

	@SuppressWarnings("unchecked")
	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> executions = Class.forName("com.jaymospowers.core.wounds.MobExecutions");
			tearFrom = MethodHandles.publicLookup().findStatic(executions, "tearFrom", MethodType.methodType(boolean.class, Mob.class,
				LivingEntity.class));
			((List<BiPredicate<Mob, LivingEntity>>) executions.getField("TEARS").get(null)).add(MutantTears::tears);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no heads torn off in executions (older Powers?)", e);
			return;
		}
		ServerLivingEntityEvents.ALLOW_DEATH.register(MutantTears::killed);
	}

	/** Asked once as {@code mob} sets on executing {@code victim} (already one it could tear): whether it tears this time. */
	private static boolean tears(Mob mob, LivingEntity victim) {
		if (MutantRampage.mutant(mob)) {
			return mob.getRandom().nextFloat() < MUTANT_CHANCE;
		}
		if (Orcs.isOrc(mob) || VillagerHeritage.of(mob) == Heritage.Kind.ORC) {
			return mob.getRandom().nextFloat() < ORC_CHANCE;
		}
		return false;
	}

	/**
	 * A death about to happen (before Powers' downing, which comes last; never one Powers is letting come, an execution's
	 * own): one a mutant zombie's own blow dealt to a person on their feet, never a player (theirs goes down and is executed as any downed player is), {@link #MUTANT_CHANCE} of the
	 * time is held off and the mutant takes them up and tears the head off instead. False keeps them alive for it.
	 */
	private static boolean killed(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (entity instanceof Player || tearFrom == null || !(source.getDirectEntity() instanceof Mob mutant) || source.getEntity() != mutant
			|| !MutantRampage.mutant(mutant) || Downed.isDowned(entity) || entity.entityTags().contains(Downed.FINISHING_TAG)
			|| entity.getRandom().nextFloat() >= MUTANT_CHANCE) {
			return true;
		}
		float was = entity.getHealth();
		// (up again for the scene: what's held up must be alive to be torn)
		entity.setHealth(Math.min(1.0F, entity.getMaxHealth()));
		try {
			if ((boolean) tearFrom.invokeExact(mutant, entity)) {
				return false;
			}
		} catch (Throwable e) {
			// (nothing taken: it dies as it would have)
		}
		entity.setHealth(was);
		return true;
	}
}
