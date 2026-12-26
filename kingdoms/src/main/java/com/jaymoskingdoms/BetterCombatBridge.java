package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.FriendlyBouts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;

/** Optional Powers melee. The old combo readers stay inert so they cannot start a second attack. */
public final class BetterCombatBridge {
	private BetterCombatBridge() {
	}

	private static final java.lang.reflect.Method FIGHT = find();
	private static final java.lang.reflect.Method NEARBY = nearbyMethod();

	private static java.lang.reflect.Method nearbyMethod() {
		try {
			return FIGHT == null ? null : FIGHT.getDeclaringClass().getMethod("peopleNearby", Mob.class);
		} catch (ReflectiveOperationException ignored) {
			return null;
		}
	}

	public static boolean nearby(Mob mob) {
		if (NEARBY == null || !FightStances.person(mob) || WithinOpponents.figure(mob)) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(NEARBY.invoke(null, mob));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	private static java.lang.reflect.Method find() {
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> core = Class.forName("com.jaymospowers.fight.ArmedHumanoids");
				if (Class.forName("com.jaymospowers.fight.FightModules").getField("ARMED_PEOPLE").getBoolean(null)) {
					return core.getMethod("person", Mob.class, LivingEntity.class, boolean.class, java.util.function.BiPredicate.class);
				}
			} catch (ReflectiveOperationException | LinkageError ignored) {
				// Older Powers keeps the local blow.
			}
		}
		return null;
	}

	public static boolean fight(Mob mob, LivingEntity foe, boolean ready) {
		if (FIGHT == null || !FightStances.person(mob) || WithinOpponents.figure(mob)) {
			return false;
		}
		boolean bout = FriendlyBouts.between(mob, foe) || TrainingPartners.training(mob, foe);
		java.util.function.BiPredicate<Mob, LivingEntity> allowed = bout ? BetterCombatBridge::bout
			: Comrades.target(mob) == foe ? BetterCombatBridge::targeted : BetterCombatBridge::ordinary;
		try {
			boolean handled = Boolean.TRUE.equals(FIGHT.invoke(null, mob, foe, ready, allowed));
			if (handled && mob instanceof Villager && mob.distanceToSqr(foe) > 1.6 * 1.6 && allowed.test(mob, foe)
				&& mob.getNavigation().isDone() && !mob.isPassenger()) {
				// The brain may stop at vanilla attack range, outside the first cut.
				mob.getNavigation().moveTo(foe, 1.0);
			}
			return handled;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Powers could not resolve a melee order", e);
		}
	}

	static boolean bout(Mob mob, LivingEntity foe) {
		return (com.jaymoskingdoms.forms.Duels.dueling(mob, foe) || ValorFolk.sparring(mob, foe)
			|| com.jaymoskingdoms.forms.GuardDrills.activeSpar(mob, foe) || TrainingPartners.active(mob, foe)) && safe(mob, foe);
	}

	private static boolean targeted(Mob mob, LivingEntity foe) {
		return Comrades.target(mob) == foe && ordinary(mob, foe);
	}

	static boolean ordinary(Mob mob, LivingEntity foe) {
		return !FriendlyBouts.in(mob.getUUID()) && !FriendlyBouts.in(foe.getUUID()) && safe(mob, foe)
			&& !(mob instanceof Folk a && foe instanceof Folk b && a.sameSide(b))
			&& !Drummers.holdsBack(mob) && !Loans.working(mob) && !Comrades.side(mob).equals(Comrades.side(foe))
			&& !Loans.sameBand(mob, foe) && !CampBeasts.spares(mob, foe) && !SwornCaptains.spares(mob, foe)
			&& !InBalming.spares(mob, foe) && !OgreHolds.spares(mob, foe) && !Golemworks.atPeace(mob, foe)
			&& !Senses.ignored(mob, foe) && !(mob instanceof Villager v && foe.getUUID().equals(McaCompat.following(v)));
	}

	private static boolean safe(Mob mob, LivingEntity foe) {
		return !(mob instanceof CordonFolk c && c.rank() == Cordon.Rank.ARBITER && c.staggered())
			&& !mob.hasAttached(Captives.CAPTIVE) && !foe.hasAttached(Captives.CAPTIVE)
			&& !FieldRansoms.heldForRansom(mob) && !FieldRansoms.heldForRansom(foe)
			&& !Captives.bound(mob) && !Captives.bound(foe) && !Downed.isDowned(mob) && !Downed.isDowned(foe)
			&& !CordonMen.staggered(mob) && !FighterPosture.reeling(mob) && !FightStances.breathing(mob)
			&& !HeldFast.locked(mob) && !Nets.netted(mob) && !Charm.charmed(mob)
			&& !NpcDodge.dodged(foe, mob) && !MobShields.guarding(mob)
			&& !Turns.brainStep(mob) && !ShieldSense.staggered(mob) && !CreedTactics.holdsBack(mob, foe)
			&& !TakenAlive.spares(mob, foe) && mob.canAttack(foe);
	}

	public static void landed(Mob mob, LivingEntity foe) {
		if (mob instanceof CordonFolk cordon && mob.level() instanceof net.minecraft.server.level.ServerLevel level) {
			cordon.landed(level, foe);
		}
	}

	/** The weapon's moves: none while Better Combat is out of the pack. */
	static MobCombat.@Nullable Moves moves(ItemStack weapon) {
		return null;
	}

	/** The weapon's category by its name: "scythe" or "katana", else null. */
	static @Nullable String category(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		if (path.contains("scythe")) {
			return "scythe";
		}
		if (path.contains("katana")) {
			return "katana";
		}
		return null;
	}

	/** The pose a two-handed weapon is held in: none while Better Combat is out of the pack. */
	static @Nullable String holdPose(ItemStack weapon) {
		return null;
	}
}
