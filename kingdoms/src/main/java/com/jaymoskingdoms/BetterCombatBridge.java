package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.FriendlyBouts;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Optional Powers melee and weapon queries. The old combo readers stay inert so they cannot start a second attack. */
public final class BetterCombatBridge {
	private BetterCombatBridge() {
	}

	private static boolean looked;
	private static @Nullable MethodHandle peopleEnabled, fightHandle, nearbyHandle, weaponStyled, weaponTwoHanded, weaponHeavy, weaponReach;

	private static void lookup() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			Class<?> core = Class.forName("com.jaymospowers.fight.ArmedHumanoids");
			peopleEnabled = find(lookup, core, "peopleEnabled", MethodType.methodType(boolean.class));
			fightHandle = find(lookup, core, "person", MethodType.methodType(boolean.class, Mob.class, LivingEntity.class, boolean.class, BiPredicate.class));
			nearbyHandle = find(lookup, core, "peopleNearby", MethodType.methodType(boolean.class, Mob.class));
			weaponStyled = find(lookup, core, "weaponStyled", MethodType.methodType(boolean.class, ItemStack.class));
			weaponTwoHanded = find(lookup, core, "weaponTwoHanded", MethodType.methodType(boolean.class, ItemStack.class));
			weaponHeavy = find(lookup, core, "weaponHeavy", MethodType.methodType(boolean.class, ItemStack.class));
			weaponReach = find(lookup, core, "weaponReach", MethodType.methodType(double.class, ItemStack.class));
		} catch (ReflectiveOperationException | LinkageError ignored) {
			// Older Powers keeps the local blow.
		}
	}

	private static @Nullable MethodHandle find(MethodHandles.Lookup lookup, Class<?> cls, String name, MethodType type) {
		try {
			return lookup.findStatic(cls, name, type);
		} catch (ReflectiveOperationException | LinkageError ignored) {
			return null;
		}
	}

	private static boolean peopleOn() {
		lookup();
		if (peopleEnabled == null) {
			return false;
		}
		try {
			return (boolean) peopleEnabled.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	public static boolean nearby(Mob mob) {
		if (!peopleOn() || nearbyHandle == null || !FightStances.person(mob) || WithinOpponents.figure(mob)) {
			return false;
		}
		try {
			return (boolean) nearbyHandle.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	public static boolean fight(Mob mob, LivingEntity foe, boolean ready) {
		if (!peopleOn() || fightHandle == null || !FightStances.person(mob) || WithinOpponents.figure(mob)) {
			return false;
		}
		boolean bout = FriendlyBouts.between(mob, foe) || TrainingPartners.training(mob, foe);
		BiPredicate<Mob, LivingEntity> allowed = bout ? BetterCombatBridge::bout
			: Comrades.target(mob) == foe ? BetterCombatBridge::targeted : BetterCombatBridge::ordinary;
		try {
			return (boolean) fightHandle.invokeExact(mob, foe, ready, allowed);
		} catch (Throwable e) {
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
			&& !employerAllied(mob, foe)
			&& !Loans.sameBand(mob, foe) && !CampBeasts.spares(mob, foe) && !SwornCaptains.spares(mob, foe)
			&& !InBalming.spares(mob, foe) && !OgreHolds.spares(mob, foe) && !Golemworks.atPeace(mob, foe)
			&& !Senses.ignored(mob, foe);
	}

	private static boolean employerAllied(Mob mob, LivingEntity foe) {
		if (!(mob instanceof Villager v)) {
			return false;
		}
		UUID employer = McaCompat.following(v);
		if (employer == null) {
			Followers.Order order = v.getAttached(Followers.ORDER);
			employer = order == null ? null : order.by();
		}
		if (employer == null) {
			return false;
		}
		if (employer.equals(foe.getUUID())) {
			return true;
		}
		if (foe instanceof ServerPlayer other && other.level().getServer() != null) {
			ServerPlayer boss = other.level().getServer().getPlayerList().getPlayer(employer);
			return boss != null && Parties.allied(boss, other);
		}
		return false;
	}

	private static boolean safe(Mob mob, LivingEntity foe) {
		return !(mob instanceof CordonFolk c && c.rank() == Cordon.Rank.ARBITER && c.staggered())
			&& !mob.hasAttached(Captives.CAPTIVE) && !foe.hasAttached(Captives.CAPTIVE)
			&& !FieldRansoms.heldForRansom(mob) && !FieldRansoms.heldForRansom(foe)
			&& !Captives.bound(mob) && !Captives.bound(foe) && !Downed.isDowned(mob) && !Downed.isDowned(foe)
			&& !CordonMen.staggered(mob) && !FighterPosture.reeling(mob) && !FightStances.breathing(mob)
			&& !HeldFast.locked(mob) && !Nets.netted(mob) && !Charm.charmed(mob)
			&& !Arrests.busy(mob) && !FieldMedics.busy(mob) && !Downed.helping(mob)
			&& !Grapples.busy(mob) && !Grapples.held(mob)
			&& !NpcDodge.dodged(foe, mob) && !MobShields.guarding(mob)
			&& !Turns.brainStep(mob) && !ShieldSense.staggered(mob) && !CreedTactics.holdsBack(mob, foe)
			&& !TakenAlive.spares(mob, foe) && mob.canAttack(foe);
	}

	public static void landed(Mob mob, LivingEntity foe) {
		if (mob instanceof CordonFolk cordon && mob.level() instanceof ServerLevel level) {
			cordon.landed(level, foe);
		}
	}

	/** Whether Powers' shared combat core recognizes {@code weapon} as a styled melee weapon. */
	static boolean styled(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return false;
		}
		lookup();
		if (weaponStyled == null) {
			return false;
		}
		try {
			return (boolean) weaponStyled.invokeExact(weapon);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether Powers' core treats {@code weapon} as two-handed, or null when Powers cannot answer. */
	static @Nullable Boolean twoHanded(ItemStack weapon) {
		if (!styled(weapon) || weaponTwoHanded == null) {
			return null;
		}
		try {
			return (boolean) weaponTwoHanded.invokeExact(weapon);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Whether Powers' core treats {@code weapon} as heavy, or null when Powers cannot answer. */
	static @Nullable Boolean heavy(ItemStack weapon) {
		if (!styled(weapon) || weaponHeavy == null) {
			return null;
		}
		try {
			return (boolean) weaponHeavy.invokeExact(weapon);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Powers' core strike reach for {@code weapon} (blocks), or 0 when unknown. */
	static double reach(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return 0.0;
		}
		lookup();
		if (weaponReach == null) {
			return 0.0;
		}
		try {
			return (double) weaponReach.invokeExact(weapon);
		} catch (Throwable e) {
			return 0.0;
		}
	}

	/** The weapon's moves: none while legacy Better Combat stays disabled. */
	static MobCombat.@Nullable Moves moves(ItemStack weapon) {
		return null;
	}

	/** Weapon subtype: "scythe" or "katana" by name, or "heavy_axe" for two-handed axes from Powers' core. */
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
		if ("AXE".equals(PowersCompat.weaponKind(weapon)) && Boolean.TRUE.equals(twoHanded(weapon))) {
			return "heavy_axe";
		}
		return null;
	}

	/** The pose a two-handed weapon is held in: none while legacy Better Combat stays disabled. */
	static @Nullable String holdPose(ItemStack weapon) {
		return null;
	}
}
