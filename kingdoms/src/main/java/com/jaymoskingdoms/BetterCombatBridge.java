package com.jaymoskingdoms;

import com.google.common.collect.MapMaker;
import com.jaymoskingdoms.fight.combat.Charm;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.fight.combat.Nets;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.CreedTactics;
import com.jaymoskingdoms.fight.tactics.FightStances;
import com.jaymoskingdoms.fight.tactics.FighterPosture;
import com.jaymoskingdoms.fight.tactics.Grapples;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.NpcDodge;
import com.jaymoskingdoms.fight.tactics.ShieldSense;
import com.jaymoskingdoms.fight.tactics.Turns;
import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.forms.FriendlyBouts;
import com.jaymoskingdoms.forms.GuardDrills;
import com.jaymoskingdoms.player.faith.Cordon;
import com.jaymoskingdoms.player.faith.CordonFolk;
import com.jaymoskingdoms.player.faith.CordonMen;
import com.jaymoskingdoms.player.training.TrainingPartners;
import com.jaymoskingdoms.player.training.WithinOpponents;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Optional Powers melee and weapon queries. The old combo readers stay inert so they cannot start a second attack. */
public final class BetterCombatBridge {
	private BetterCombatBridge() {
	}

	/** Powers' {@code ArmedHumanoids}, looked up once as this class is first used (all null without Powers, or with one too old). */
	private static final class Core {
		static final @Nullable MethodHandle ENABLED, ENABLED_FOR, FIGHT, NEARBY, RESTED, STYLED, TWO_HANDED, HEAVY, REACH, RELEASE;

		static {
			Class<?> core = null;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					core = Class.forName("com.jaymospowers.fight.ArmedHumanoids");
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no armed people", e);
				}
			}
			ENABLED = find(core, "peopleEnabled", MethodType.methodType(boolean.class));
			ENABLED_FOR = find(core, "peopleEnabled", MethodType.methodType(boolean.class, Mob.class));
			FIGHT = find(core, "person", MethodType.methodType(boolean.class, Mob.class, LivingEntity.class, boolean.class, BiPredicate.class));
			NEARBY = find(core, "peopleNearby", MethodType.methodType(boolean.class, Mob.class));
			RESTED = find(core, "rested", MethodType.methodType(boolean.class, Mob.class));
			STYLED = find(core, "weaponStyled", MethodType.methodType(boolean.class, ItemStack.class));
			TWO_HANDED = find(core, "weaponTwoHanded", MethodType.methodType(boolean.class, ItemStack.class));
			HEAVY = find(core, "weaponHeavy", MethodType.methodType(boolean.class, ItemStack.class));
			RELEASE = find(core, "release", MethodType.methodType(void.class, Mob.class));
			REACH = find(core, "weaponReach", MethodType.methodType(double.class, ItemStack.class));
		}

		private static @Nullable MethodHandle find(@Nullable Class<?> core, String name, MethodType type) {
			if (core == null) {
				return null;
			}
			try {
				return MethodHandles.publicLookup().findStatic(core, name, type);
			} catch (ReflectiveOperationException | LinkageError ignored) {
				return null;
			}
		}
	}

	/** Tells Powers which move a monster of ours is making, so its blow comes along the limb that move throws. */
	static void register() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.util.function.Function<LivingEntity, @Nullable String> moves = body -> body instanceof com.jaymoskingdoms.beasts.ActingMonster monster ? monster.blow() : null;
		try {
			Class.forName("com.jaymospowers.fight.BlowLines").getMethod("moves", java.util.function.Function.class).invoke(null, moves);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers doesn't ask which blow a monster throws", e);
		}
	}

	/** What a blow in a bout does, set as its stroke begins: the bout's own harm, whatever the weapon. */
	private record Harm(java.lang.ref.WeakReference<LivingEntity> foe, float amount) {
	}

	private static final Map<Mob, Harm> HARM = new MapMaker().weakKeys().makeMap();
	/** How far off a player in a bout with someone may be for them to keep their weapon out (blocks). */
	private static final double BOUT_RANGE = 16.0;
	/** How far under a body the ground may lie for a fighter to take the last step in (blocks), and how far ahead it looks. */
	private static final double STEP_DROP = 1.25, STEP_AHEAD = 0.6;
	/** The share of a weapon's reach its blade covers from any side, as Powers' own brain fighters walk in to. */
	private static final double SURE = 0.6;
	private static boolean failed;

	/** Whether Powers' switch for armed people is on. */
	private static boolean peopleOn() {
		if (Core.ENABLED == null) {
			return false;
		}
		try {
			return (boolean) Core.ENABLED.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code mob} fights on the core: with the switch on, or marked to always ({@link #ALWAYS}). */
	private static boolean peopleOn(Mob mob) {
		if (Core.ENABLED_FOR == null) {
			return peopleOn();
		}
		try {
			return (boolean) Core.ENABLED_FOR.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' mark on one who fights on its core whatever the people's switch says. */
	static final String ALWAYS = "jaymospowers.core_fighter";

	/** Whether {@code mob} is one of the people who fight with Powers' strokes just now (armed, and a player near). */
	public static boolean nearby(Mob mob) {
		if (!peopleOn(mob) || Core.NEARBY == null || !FightStances.person(mob) || WithinOpponents.figure(mob)) {
			return false;
		}
		try {
			return (boolean) Core.NEARBY.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	/** {@code mob} lets down the guard {@link #fight} had it raise. */
	public static void standDown(Mob mob) {
		if (Core.RELEASE != null) {
			try {
				Core.RELEASE.invokeExact(mob);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers couldn't let {}'s guard down", mob, e);
			}
		}
	}

	/** Whether {@code mob} could begin a stroke now: none under way, and rested from the last. */
	public static boolean rested(Mob mob) {
		if (Core.RESTED == null) {
			return true;
		}
		try {
			return (boolean) Core.RESTED.invokeExact(mob);
		} catch (Throwable e) {
			return true;
		}
	}

	/**
	 * {@code mob} fights {@code foe} with Powers' strokes this tick: strikes if {@code ready} (at the core's own pace), else
	 * guards. False if it has to fight as it always did: the switch is off, no player is near, no weapon the core knows, or
	 * Kingdoms' own rules keep the two apart (the caller's own rules stand then).
	 */
	public static boolean fight(Mob mob, LivingEntity foe, boolean ready) {
		return fight(mob, foe, ready, Float.NaN, true);
	}

	/** {@link #fight(Mob, LivingEntity, boolean)} for a bout whose blows do {@code harm}, whatever the weapon. */
	public static boolean fight(Mob mob, LivingEntity foe, boolean ready, float harm) {
		return fight(mob, foe, ready, harm, true);
	}

	/** Whether {@code mob}, weapon in hand, is in a fight or a bout on Powers' strokes: its hands are taken. */
	public static boolean fencing(Mob mob) {
		if (!nearby(mob)) {
			return false;
		}
		if (mob.isAggressive()) {
			return true;
		}
		for (var player : mob.level().players()) {
			if (player.distanceToSqr(mob) <= BOUT_RANGE * BOUT_RANGE && (FriendlyBouts.between(mob, player) || GuardDrills.fighting(mob, player))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether {@code villager}'s weapon is theirs to keep in hand: in a fight on Powers' strokes, or a guard or one of an
	 * encounter's people standing by with a weapon out.
	 */
	public static boolean keepsWeapon(Villager villager) {
		return fencing(villager) || (McaCompat.isGuard(villager) || FrontierCast.is(villager)) && Ranks.weapon(villager.getMainHandItem());
	}

	/** {@code mob} holds its guard up before {@code foe}: it strikes nobody, and takes no step nearer. */
	static void stance(Mob mob, LivingEntity foe) {
		fight(mob, foe, false, Float.NaN, false);
	}

	/** {@link #fight(Mob, LivingEntity, boolean)} for one who keeps their footing (a ship's crew): only at a foe in reach. */
	static boolean fightStanding(Mob mob, LivingEntity foe) {
		double reach = reach(mob, mob.getMainHandItem());
		if (!PowersCompat.striking(mob) && mob.distanceToSqr(foe) > reach * reach) {
			return false;
		}
		var brain = mob.getBrain();
		boolean walks = brain.checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED);
		WalkTarget to = walks ? brain.getMemory(MemoryModuleType.WALK_TARGET).orElse(null) : null;
		boolean fought = fight(mob, foe, true, Float.NaN, false);
		if (fought && walks) {
			// (wherever the core would have them step in to, they go on where they were going)
			if (to == null) {
				brain.eraseMemory(MemoryModuleType.WALK_TARGET);
			} else {
				brain.setMemory(MemoryModuleType.WALK_TARGET, to);
			}
		}
		return fought;
	}

	private static boolean fight(Mob mob, LivingEntity foe, boolean ready, float harm, boolean stepIn) {
		if (failed || !peopleOn(mob) || Core.FIGHT == null || !FightStances.person(mob) || WithinOpponents.figure(mob)) {
			return false;
		}
		boolean striking = PowersCompat.striking(mob);
		boolean bout = FriendlyBouts.between(mob, foe) || GuardDrills.fighting(mob, foe);
		if (!striking) {
			if (!bout && !foes(mob, foe)) {
				return false;
			}
			if (Float.isNaN(harm)) {
				HARM.remove(mob);
			} else {
				HARM.put(mob, new Harm(new java.lang.ref.WeakReference<>(foe), harm));
			}
		}
		BiPredicate<Mob, LivingEntity> allowed = bout ? BetterCombatBridge::bout
			: Comrades.target(mob) == foe ? BetterCombatBridge::targeted : BetterCombatBridge::ordinary;
		try {
			boolean fought = (boolean) Core.FIGHT.invokeExact(mob, foe, ready, allowed);
			if (fought && stepIn && !PowersCompat.striking(mob)) {
				stepIn(mob, foe, allowed);
			}
			return fought;
		} catch (Throwable e) {
			// (once: every fighter goes back to the blows they had)
			failed = true;
			JaymosKingdoms.LOGGER.error("Powers' strokes failed for {}: people fight as they did without them", mob, e);
			return false;
		}
	}

	/**
	 * A caller that stands its fighter still at arm's length leaves a short blade out of reach: it takes the last step itself,
	 * unless there's no ground there. One with a path to walk is left to it.
	 */
	private static void stepIn(Mob mob, LivingEntity foe, BiPredicate<Mob, LivingEntity> allowed) {
		double sure = reach(mob, mob.getMainHandItem()) * SURE;
		if (!mob.getNavigation().isDone() || mob.isPassenger() || !mob.onGround() || mob.distanceToSqr(foe) <= sure * sure
			|| !allowed.test(mob, foe)) {
			return;
		}
		Vec3 to = foe.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 way = to.normalize(), step = way.scale(STEP_AHEAD);
		if (mob.level().noCollision(mob, mob.getBoundingBox().move(step).expandTowards(0.0, -STEP_DROP, 0.0))) {
			return;
		}
		// (to where the blade reaches from, not onto the foe)
		Vec3 spot = foe.position().subtract(way.scale(sure * 0.9));
		mob.getMoveControl().setWantedPosition(spot.x, foe.getY(), spot.z, 1.0);
	}

	/** (from Powers, as a person's stroke lands) What it does: a bout's own harm, else {@code damage} through Kingdoms' blow. */
	public static float damage(Mob mob, LivingEntity foe, float damage) {
		float dealt = Blows.dealt(mob, damage);
		Harm harm = HARM.get(mob);
		return harm != null && harm.foe().get() == foe ? harm.amount() : dealt;
	}

	static boolean bout(Mob mob, LivingEntity foe) {
		return (Duels.dueling(mob, foe) || ValorFolk.sparring(mob, foe) || GuardDrills.fighting(mob, foe)
			|| TrainingPartners.active(mob, foe)) && safe(mob, foe);
	}

	private static boolean targeted(Mob mob, LivingEntity foe) {
		return Comrades.target(mob) == foe && ordinary(mob, foe);
	}

	/** Whether {@code mob} may strike {@code foe} in an ordinary fight: both free to, and not of one side. */
	public static boolean ordinary(Mob mob, LivingEntity foe) {
		return safe(mob, foe) && foes(mob, foe);
	}

	/** Whether Kingdoms' rules let {@code mob} hurt {@code foe} at all: not of one side, band, hire or peace. */
	private static boolean foes(Mob mob, LivingEntity foe) {
		return !(mob instanceof Folk a && foe instanceof Folk b && a.sameSide(b))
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

	/** Whether both are free to fight just now: neither bound, down or held, and {@code mob} not staggered, waiting or busy. */
	private static boolean safe(Mob mob, LivingEntity foe) {
		return !(mob instanceof CordonFolk c && c.rank() == Cordon.Rank.ARBITER && c.staggered())
			&& !mob.hasAttached(Captives.CAPTIVE) && !foe.hasAttached(Captives.CAPTIVE)
			&& !FieldRansoms.heldForRansom(mob) && !FieldRansoms.heldForRansom(foe)
			&& !Captives.bound(mob) && !Captives.bound(foe) && !Downed.isDowned(mob) && !Downed.isDowned(foe)
			&& !CordonMen.staggered(mob) && !FighterPosture.reeling(mob) && !FightStances.breathing(mob)
			&& !HeldFast.locked(mob) && !Nets.netted(mob) && !Charm.charmed(mob)
			&& !Arrests.busy(mob) && !FieldMedics.busy(mob) && !Downed.helping(mob)
			&& !Grapples.busy(mob) && !Grapples.held(mob)
			&& !NpcDodge.dodging(foe, mob) && !MobShields.guarding(mob)
			&& !Turns.brainStep(mob) && !ShieldSense.staggered(mob) && !CreedTactics.holdsBack(mob, foe)
			&& !TakenAlive.spares(mob, foe) && mob.canAttack(foe);
	}

	public static void landed(Mob mob, LivingEntity foe) {
		if (mob instanceof CordonFolk cordon && mob.level() instanceof ServerLevel level) {
			cordon.landed(level, foe);
		}
	}

	// ---- what the core knows of a weapon: nothing while people don't fight on it, so every rule stays as it was -------------

	/** Whether people fight on Powers' core and it has strokes for {@code weapon}. */
	public static boolean styled(ItemStack weapon) {
		return ask(Core.STYLED, weapon);
	}

	/** Whether the core holds {@code weapon} in both hands, or null when it isn't asked ({@link #styled}). */
	public static @Nullable Boolean twoHanded(ItemStack weapon) {
		return styled(weapon) ? ask(Core.TWO_HANDED, weapon) : null;
	}

	/** Whether {@code weapon} is a heavy one to the core, or null when it isn't asked ({@link #styled}). */
	public static @Nullable Boolean heavy(ItemStack weapon) {
		return styled(weapon) ? ask(Core.HEAVY, weapon) : null;
	}

	private static boolean ask(@Nullable MethodHandle question, ItemStack weapon) {
		if (question == null || weapon.isEmpty() || !peopleOn()) {
			return false;
		}
		try {
			return (boolean) question.invokeExact(weapon);
		} catch (Throwable e) {
			return false;
		}
	}

	/** How near (blocks) the core begins a stroke with {@code weapon}, or 0 when it isn't asked ({@link #styled}). */
	static double reach(ItemStack weapon) {
		return peopleOn() ? measured(weapon) : 0.0;
	}

	/** {@link #reach(ItemStack)} in {@code mob}'s hands: one who is always on the core has its reach whatever the switch says. */
	public static double reach(Mob mob, ItemStack weapon) {
		return peopleOn(mob) ? measured(weapon) : 0.0;
	}

	private static double measured(ItemStack weapon) {
		if (Core.REACH == null || weapon.isEmpty()) {
			return 0.0;
		}
		try {
			return (double) Core.REACH.invokeExact(weapon);
		} catch (Throwable e) {
			return 0.0;
		}
	}

	/** The weapon's moves: none while legacy Better Combat stays disabled. */
	public static MobCombat.@Nullable Moves moves(ItemStack weapon) {
		return null;
	}

	/** Weapon subtype by name: "scythe" or "katana". */
	public static @Nullable String category(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		return path.contains("scythe") ? "scythe" : path.contains("katana") ? "katana" : null;
	}

	/** The pose a two-handed weapon is held in: none while legacy Better Combat stays disabled. */
	public static @Nullable String holdPose(ItemStack weapon) {
		return null;
	}
}
