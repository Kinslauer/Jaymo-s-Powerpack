package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.Arrests;
import com.jaymoskingdoms.Assault;
import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.EarlyGuns;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Goblins;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Muskets;
import com.jaymoskingdoms.Orcs;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.WeaponModJavelins;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.RangedTactics;
import com.jaymoskingdoms.fight.tactics.WeaponSense;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.12) Guards (and barbarians) throw javelins at a foe they can't close with: one up on a wall or a tower, one they
 * have no path to, or a bowman keeping his distance. So an archer on the wall is no longer safe from the men below.
 * (MobAmmo) Each guard carries only a few, and a javelin or trident lies where it lands to be picked up again (by him or
 * anyone). It doesn't hurt the thrower's own side, nor (thrown by defenders) the villagers and golems
 * about them.
 * <p>(0.5.28) What's thrown depends on the thrower's purse ({@link #javelin}): the guards of the wealthiest kingdoms
 * ({@link #elite}) throw tridents; poor kingdoms' guards, barbarians and their chiefs throw rocks; everyone else throws
 * Balkon's WeaponMod javelin ({@link WeaponModJavelins}), or rocks without WeaponMod.
 * <p>A foe up high it can't get at (Andy, 2026-12-01, of guards under a raider in a watchtower: "the melee guards couldnt
 * path up there, so they should either try throwing rocks on the ground nearby or climbing if their armor isnt too
 * heavy"). Those light enough climb up after it (Jaymo's Powers' {@code NpcClimb}: the way to it is then a way). The rest:
 * <ul>
 * <li>throw from as near as {@link #NEAREST_ABOVE} (straight up), not only from {@link #NEAREST} out;</li>
 * <li>stand where they have the whole foe in sight to throw at it, going out to such a spot if they don't
 * ({@link RangedTactics#angleSpot}, {@link RangedTactics.Plan#STAND});</li>
 * <li>with no javelins left (or none ever), go for loose rocks lying near ({@link #GATHER_RANGE}: the rocks on the ground,
 * or rocks and cobblestone dropped there) and pick up to {@link #ROCKS_CARRIED} ({@link MobAmmo.Kind#ROCKS}), then throw
 * them. Each lands as a rock where it falls, to be picked up again. With none about, nothing is conjured.</li>
 * </ul>
 * A realm's MCA guard does the same with rocks only ({@link #rockThrower}): he has no javelins.
 */
public final class Javelins {
	/** It's thrown from this far to this far (blocks). */
	static final double NEAREST = 4.0, FURTHEST = 22.0;
	/** A foe this much higher counts as out of reach (up on a wall). */
	static final double ABOVE = 2.5;
	/** A bowman further than this is thrown at even if he could be reached. */
	static final double BOWMAN = 7.0;
	/** Between throws (ticks), plus up to {@link #JITTER} more. */
	static final int COOLDOWN = 70, JITTER = 30;
	/** How hard it's thrown, and how wide it may stray. */
	static final float SPEED = 1.6F, SPREAD = 5.0F;
	/** How often a path to the foe is checked (ticks). */
	static final int PATH_CHECK = 20;
	/** A foe up high it can't get at is thrown at from this near (blocks), straight up if need be. */
	static final double NEAREST_ABOVE = 1.0;
	/** Where a thrower stands to throw at a foe up high: this far out from it (blocks) at the most. */
	static final double STAND_MOST = 10.0;
	/** Loose rocks are looked for this far round (blocks across) and up or down, this often (ticks) at most; taken from this near (blocks). */
	static final int GATHER_RANGE = 10, GATHER_DEPTH = 3, GATHER_EVERY = 40;
	static final double TAKE_REACH = 2.0;
	/** The most rocks a fighter carries, picked up off the ground. */
	static final int ROCKS_CARRIED = 4;
	/** (0.5.28) Tridents are for the guards of the {@link #ELITE_REALMS} wealthiest kingdoms, with this many emeralds or more. */
	static final int ELITE_REALMS = 2;
	static final long ELITE_TREASURY = 300L;
	/** (0.5.28) A kingdom with fewer emeralds than this is poor: its guards throw rocks. A rock hits for this much. */
	static final long POOR_TREASURY = 50L;
	static final float ROCK_DAMAGE = 3.0F;
	/**
	 * (0.7.558) Andy: "Rocks should deal .5 damage to zombies and pigmen/hornkin". Every zombie (the game's {@code Zombie}
	 * family: husks, drowned, zombie villagers, zombified piglins, and MCA's and Kitchen's zombies) and every Hornkin take
	 * only this much from a rock (Powers' player rocks too: {@code ThrownRocks.shrugsOff}).
	 */
	static final float SHRUGGED_ROCK_DAMAGE = 0.5F;

	/** Balkon's WeaponMod: Legacy, whose javelins they throw. */
	public static final String WEAPONMOD = "weaponmod";
	/** Jaymo's Powers, whose loose rocks lie on the ground. */
	static final String POWERS = "jaymospowers";
	public static final boolean WEAPONMOD_LOADED = FabricLoader.getInstance().isModLoaded(WEAPONMOD);

	private static final Map<PathfinderMob, Long> NEXT = new WeakHashMap<>();
	private static final Map<PathfinderMob, Boolean> UNREACHABLE = new WeakHashMap<>();
	/** When each thrower may next look for loose rocks, and for a spot to throw from. */
	private static final Map<PathfinderMob, Long> NEXT_GATHER = new WeakHashMap<>(), NEXT_STAND = new WeakHashMap<>();
	/** The javelins (and tridents) folk have thrown, so the damage they do is known as theirs. */
	private static final Set<Projectile> THROWN = Collections.newSetFromMap(new WeakHashMap<>());

	private Javelins() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Javelins::allowDamage);
	}

	/** Its role throws: guards, barbarians (with their chiefs), and orc grunts. */
	public static boolean thrower(Folk folk) {
		int role = folk.role();
		return (role == Folk.GUARD || role == Folk.BARBARIAN || role == Folk.CHIEF || role == Orcs.GRUNT || role == Goblins.GOBLIN) && !Muskets.armed(folk)
			&& !EarlyGuns.holds(folk);
	}

	/** (0.7.184) A camp's MCA villager throws too (a raider as its folk did; the pirates with a pistol or dynamite in hand don't). */
	public static boolean thrower(Worker w) {
		// ((0.7.292) and an orc camp's grunts; (0.7.293) and a chief)
		// ((Andy 2026-12-16, w2) and a goblin: its throwing sticks)
		return w.role() == Folk.BARBARIAN || w.role() == Folk.CHIEF || w.role() == Orcs.GRUNT || w.role() == Goblins.GOBLIN;
	}

	/**
	 * A realm's MCA guard (not an archer or a gunman) throws rocks he has picked up at a foe up high he can't get at; he carries
	 * no javelins.
	 */
	public static boolean rockThrower(Worker w) {
		PathfinderMob mob = w.mob();
		return w.role() == Folk.GUARD && mob instanceof Villager && !mob.isBaby() && !EarlyGuns.holds(mob) && !holdsBow(mob);
	}

	/** (0.5.64) A shot of one of the folk's (a musket ball, a cannonball): its damage is known as theirs, and spares their side. */
	public static void mark(Projectile shot) {
		THROWN.add(shot);
	}

	/** From {@link Folk#customServerAiStep}: a throw at its foe, when it can't close with it and the javelin's ready. */
	public static void tick(ServerLevel level, Folk folk) {
		if (thrower(folk)) {
			tick(level, folk, folk.factionId());
		}
	}

	/** (0.7.184) The same throw from a camp's MCA villager ({@code Workers.step}); rocks only from a realm's MCA guard. */
	public static void tick(ServerLevel level, Worker w) {
		if (thrower(w)) {
			tick(level, w.mob(), w.factionId(), false);
		} else if (rockThrower(w)) {
			tick(level, w.mob(), w.factionId(), true);
		}
	}

	private static void tick(ServerLevel level, PathfinderMob folk, int faction) {
		tick(level, folk, faction, false);
	}

	/** {@code rockOnly}: it throws only rocks it has picked up, and only at a foe up high it can't get at. */
	private static void tick(ServerLevel level, PathfinderMob folk, int faction, boolean rockOnly) {
		// ((0.7.292) a villager's foe is its brain's)
		LivingEntity foe = Rulers.target(folk);
		// (nor from a guard making an arrest: Arrests)
		if (foe == null || !foe.isAlive() || Downed.isDowned(foe) || folk.isPassenger() || Downed.isDowned(folk) || Arrests.busy(folk)) {
			return;
		}
		long now = level.getGameTime();
		double d = folk.distanceTo(foe);
		boolean above = foe.getY() - folk.getY() >= ABOVE;
		if (d <= FURTHEST && (above || d > BOWMAN) && (now + folk.getId()) % PATH_CHECK == 0) {
			// (a climber's way counts: one light enough to climb up to it has a way, and goes)
			Path path = folk.getNavigation().createPath(foe, 1);
			UNREACHABLE.put(folk, path == null || !path.canReach());
		}
		boolean stuck = above && UNREACHABLE.getOrDefault(folk, false);
		RangedTactics.Plan plan = RangedTactics.planOf(folk);
		if (!stuck && (plan == RangedTactics.Plan.STAND || plan == RangedTactics.Plan.GATHER)) {
			// (the foe has come down, or there's a way to it now)
			RangedTactics.cancel(folk);
		}
		boolean javelins = !rockOnly && MobAmmo.has(folk, MobAmmo.Kind.JAVELINS);
		int rocks = rocks(folk);
		if (stuck) {
			if (!javelins && rocks <= 0) {
				// nothing to throw at a foe up high it can't get at: the rocks lying about
				gather(level, folk, now);
				return;
			}
			stand(level, folk, foe, now);
		} else if (rockOnly) {
			return;
		}
		if (now < NEXT.getOrDefault(folk, 0L)) {
			return;
		}
		if (d < (above ? NEAREST_ABOVE : NEAREST) || d > FURTHEST || !folk.hasLineOfSight(foe)) {
			return;
		}
		boolean bowman = d > BOWMAN && (holdsBow(foe) || foe instanceof Folk f && f.role() == Folk.ARCHER);
		// (weapon sense: with javelins left, a foe in the throwing band is thrown at before the blade is drawn)
		boolean first = !rockOnly && WeaponSense.throwsFirst(folk, d);
		if (!above && !bowman && !first && !(d > BOWMAN && UNREACHABLE.getOrDefault(folk, false))) {
			return;
		}
		if (MobShields.holdsFire(folk, true)) {
			// (sh-busy) the shield comes down before the throw
			return;
		}
		NEXT.put(folk, now + COOLDOWN + level.getRandom().nextInt(JITTER));
		// (MobAmmo) he carries a few; each thrown one lies where it lands till it's picked up again; with none, the rocks he picked up
		if (!javelins && rocks <= 0) {
			return;
		}
		Projectile thrown = javelins ? javelin(level, folk, faction) : rock(level, folk, looseRock());
		if (thrown == null) {
			return;
		}
		if (javelins) {
			MobAmmo.spend(folk, MobAmmo.Kind.JAVELINS);
		} else {
			MobAmmo.spend(folk, MobAmmo.Kind.ROCKS);
			MobAmmo.leaves(thrown, new ItemStack(looseRock()));
		}
		MobAmmo.canBePickedUp(thrown);
		THROWN.add(thrown);
		ItemStack javelin = thrown instanceof AbstractArrow arrow ? arrow.getPickupItemStackOrigin() : ItemStack.EMPTY;
		double dx = foe.getX() - folk.getX(), dz = foe.getZ() - folk.getZ();
		double dy = foe.getY(0.3333) - thrown.getY();
		double flat = Math.sqrt(dx * dx + dz * dz);
		folk.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		folk.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Projectile.spawnProjectileUsingShoot(thrown, level, javelin, dx, dy + flat * 0.2, dz, SPEED, SPREAD);
		level.playSound(null, folk.getX(), folk.getY(), folk.getZ(), thrown instanceof Snowball ? SoundEvents.SNOWBALL_THROW : SoundEvents.TRIDENT_THROW.value(),
			SoundSource.HOSTILE, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
	}

	/**
	 * What it throws: a trident from an elite kingdom's guard; else (Andy 2026-12-16, w2) its job's thrown weapon (Arsenal#thrown):
	 * a guard's javelin (a knight's war darts), a poor kingdom's guard's throwing sticks, a raider's or an orc's throwing axe, a
	 * goblin's throwing sticks. Each flies as itself (Powers' thrown weapon) and lies where it lands; Balkon's javelin as its own.
	 * A rock without either mod.
	 */
	private static @Nullable Projectile javelin(ServerLevel level, PathfinderMob folk, int faction) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, faction);
		boolean realm = f != null && f.type().isRealm();
		boolean poor = realm && f.treasury() < POOR_TREASURY;
		if (realm && !poor && elite(server, faction)) {
			return new ThrownTrident(level, folk, new ItemStack(Items.TRIDENT));
		}
		ItemStack throwing = Arsenal.thrown(folk, job(folk), poor);
		if (BuiltInRegistries.ITEM.getKey(throwing.getItem()).toString().equals(WEAPONMOD + ":javelin")) {
			Projectile javelin = WEAPONMOD_LOADED ? WeaponModJavelins.javelin(level, folk) : null;
			if (javelin != null) {
				return javelin;
			}
		} else if (!throwing.isEmpty()) {
			Projectile thrown = PowersCompat.thrownWeapon(level, folk, throwing);
			if (thrown != null) {
				return thrown;
			}
		}
		return rock(level, folk);
	}

	/** The job {@code folk} throws as (Arsenal): a raider's, an orc's, a goblin's, else a guard's (a knight's by its plate). */
	private static Arsenal.Job job(PathfinderMob folk) {
		int role = folk instanceof Folk fk ? fk.role() : folk instanceof Worker w ? w.role() : Folk.GUARD;
		if (role == Folk.BARBARIAN || role == Folk.CHIEF) {
			return Arsenal.Job.BARBARIAN;
		}
		if (role == Orcs.GRUNT) {
			return Arsenal.Job.ORC;
		}
		if (role == Goblins.GOBLIN) {
			return Arsenal.Job.GOBLIN;
		}
		return Arsenal.lean(folk) == Arsenal.Lean.PLATE ? Arsenal.Job.KNIGHT : Arsenal.Job.SOLDIER;
	}

	/** A rock: a thrown cobblestone that hits for {@link #ROCK_DAMAGE} ({@link #allowDamage} gives a snowball its weight). */
	private static Projectile rock(ServerLevel level, LivingEntity folk) {
		return rock(level, folk, Items.COBBLESTONE);
	}

	private static Projectile rock(ServerLevel level, LivingEntity folk, Item looks) {
		return new Snowball(level, folk, new ItemStack(looks));
	}

	// ---- a foe up high it can't get at -------------------------------------------------------------------------------------

	/** The rocks {@code mob} has picked up to throw (none, without asking for the stock a captain starts with). */
	static int rocks(PathfinderMob mob) {
		return MobAmmo.carries(mob, MobAmmo.Kind.ROCKS) ? MobAmmo.left(mob, MobAmmo.Kind.ROCKS) : 0;
	}

	/** Jaymo's Powers' loose stone rock (what a thrown one lands as), or cobblestone without it. */
	static Item looseRock() {
		Item rock = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(POWERS, "stone_rock"));
		return rock == Items.AIR ? Items.COBBLESTONE : rock;
	}

	/** Whether {@code stack} is one of Jaymo's Powers' loose rocks ({@code *_rock}). */
	public static boolean looseRock(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getNamespace().equals(POWERS) && id.getPath().endsWith("_rock");
	}

	/** The count of a pile of Jaymo's Powers' loose rocks lying on the ground at {@code state} (its {@code rocks}), or null if it isn't one. */
	private static @Nullable IntegerProperty pile(BlockState state) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		if (!id.getNamespace().equals(POWERS) || !id.getPath().endsWith("_rock")) {
			return null;
		}
		for (Property<?> property : state.getProperties()) {
			if (property instanceof IntegerProperty count && property.getName().equals("rocks")) {
				return count;
			}
		}
		return null;
	}

	/**
	 * A thrower under a foe up high it can't get at, with something to throw: it stands where it has the whole foe in sight,
	 * going out to such a spot if it hasn't ({@link RangedTactics#angleSpot}), and holds it there to throw.
	 */
	private static void stand(ServerLevel level, PathfinderMob mob, LivingEntity foe, long now) {
		if (RangedTactics.active(mob) || now < NEXT_STAND.getOrDefault(mob, 0L)) {
			return;
		}
		NEXT_STAND.put(mob, now + PATH_CHECK);
		Vec3 spot = RangedTactics.badAngle(level, mob, foe) ? RangedTactics.angleSpot(level, mob, foe, NEAREST, STAND_MOST) : mob.position();
		if (spot != null) {
			RangedTactics.go(mob, RangedTactics.Plan.STAND, spot);
		}
	}

	/** A thrower with nothing to throw at a foe up high: picks up the loose rocks within reach, else goes to the nearest ones about. */
	private static void gather(ServerLevel level, PathfinderMob mob, long now) {
		if (RangedTactics.planOf(mob) == RangedTactics.Plan.STAND) {
			RangedTactics.cancel(mob);
		}
		if ((now + mob.getId()) % 5 == 0 && take(level, mob)) {
			return;
		}
		if (RangedTactics.active(mob) || now < NEXT_GATHER.getOrDefault(mob, 0L)) {
			return;
		}
		NEXT_GATHER.put(mob, now + GATHER_EVERY);
		Vec3 at = nearestRocks(level, mob);
		if (at != null) {
			RangedTactics.go(mob, RangedTactics.Plan.GATHER, at);
		}
	}

	/** Picks up the loose rocks (piles on the ground, rocks and cobblestone dropped) within {@link #TAKE_REACH}, up to {@link #ROCKS_CARRIED}. True if it took any. */
	private static boolean take(ServerLevel level, PathfinderMob mob) {
		int room = ROCKS_CARRIED - rocks(mob);
		int took = 0;
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(TAKE_REACH), e -> !e.hasPickUpDelay()
			&& MobAmmo.is(e.getItem(), MobAmmo.Kind.ROCKS))) {
			if (room - took <= 0) {
				break;
			}
			ItemStack stack = item.getItem();
			int n = Math.min(room - took, stack.getCount());
			took += n;
			if (n >= stack.getCount()) {
				item.discard();
			} else {
				ItemStack rest = stack.copy();
				rest.shrink(n);
				item.setItem(rest);
			}
		}
		int reach = Mth.ceil(TAKE_REACH);
		for (BlockPos pos : BlockPos.betweenClosed(mob.blockPosition().offset(-reach, -1, -reach), mob.blockPosition().offset(reach, 1, reach))) {
			if (room - took <= 0) {
				break;
			}
			BlockState state = level.getBlockState(pos);
			IntegerProperty pile = pile(state);
			if (pile == null) {
				continue;
			}
			int count = state.getValue(pile);
			int n = Math.min(room - took, count);
			took += n;
			if (n >= count) {
				level.removeBlock(pos, false);
			} else {
				level.setBlock(pos, state.setValue(pile, count - n), Block.UPDATE_ALL);
			}
		}
		if (took <= 0) {
			return false;
		}
		MobAmmo.pocket(mob, MobAmmo.Kind.ROCKS, took, ROCKS_CARRIED);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.STONE_HIT, SoundSource.HOSTILE, 0.5F, 1.2F);
		if (RangedTactics.planOf(mob) == RangedTactics.Plan.GATHER) {
			RangedTactics.cancel(mob);
		}
		return true;
	}

	/** Where the nearest loose rocks lie within {@link #GATHER_RANGE} that {@code mob} has a way to, or null. */
	private static @Nullable Vec3 nearestRocks(ServerLevel level, PathfinderMob mob) {
		List<Vec3> found = new ArrayList<>();
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(GATHER_RANGE, GATHER_DEPTH, GATHER_RANGE),
			e -> !e.hasPickUpDelay() && MobAmmo.is(e.getItem(), MobAmmo.Kind.ROCKS))) {
			found.add(item.position());
		}
		BlockPos at = mob.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-GATHER_RANGE, -GATHER_DEPTH, -GATHER_RANGE), at.offset(GATHER_RANGE, GATHER_DEPTH, GATHER_RANGE))) {
			if (pile(level.getBlockState(pos)) != null) {
				found.add(Vec3.atBottomCenterOf(pos));
			}
		}
		Vec3 me = mob.position();
		found.sort(Comparator.comparingDouble(me::distanceToSqr));
		for (int i = 0; i < Math.min(3, found.size()); i++) {
			Vec3 p = found.get(i);
			Path path = mob.getNavigation().createPath(BlockPos.containing(p), 1);
			if (path != null && path.canReach()) {
				return p;
			}
		}
		return null;
	}

	/** A kingdom among the {@link #ELITE_REALMS} wealthiest, with at least {@link #ELITE_TREASURY} emeralds. */
	static boolean elite(MinecraftServer server, int faction) {
		return Factions.all(server).stream().filter(f -> f.type().isRealm() && !f.fallen() && f.treasury() >= ELITE_TREASURY)
			.sorted(Comparator.comparingLong(Faction::treasury).reversed()).limit(ELITE_REALMS).anyMatch(f -> f.id() == faction);
	}

	private static boolean holdsBow(LivingEntity e) {
		return e.getMainHandItem().getItem() instanceof BowItem || e.getMainHandItem().getItem() instanceof CrossbowItem
			|| e.getOffhandItem().getItem() instanceof BowItem || e.getOffhandItem().getItem() instanceof CrossbowItem;
	}

	/** Whether a shot of {@code thrower}'s may hurt {@code victim}: never its own side, nor (from a defender) the villagers and golems he guards. */
	public static boolean harms(Folk thrower, LivingEntity victim) {
		if (victim instanceof Folk other) {
			return !thrower.sameSide(other);
		}
		if (victim instanceof Villager || victim instanceof IronGolem) {
			return Assault.attacker(thrower);
		}
		return !(victim instanceof Player p && p.isCreative());
	}

	/**
	 * (0.7.184) The same for a camp's MCA villager as thrower: never its own camp's folk or villagers, nor a creative
	 * player; the villagers and golems the camps hunt are fair game.
	 */
	public static boolean harms(LivingEntity thrower, LivingEntity victim) {
		if (thrower instanceof Folk folk) {
			return harms(folk, victim);
		}
		if (thrower instanceof Worker w && !Barbarians.isCampVillager(thrower)) {
			// (0.7.295) a realm's MCA villager (a gunner at his cannon): never his own side, nor the villagers and golems
			// he guards; others only if they're his foes
			if (victim == thrower || victim instanceof Worker o && o.factionId() == w.factionId() || victim instanceof Villager || victim instanceof IronGolem) {
				return false;
			}
			if (victim instanceof Player p) {
				return !p.isCreative();
			}
			return victim instanceof net.minecraft.world.entity.monster.Enemy || McaCompat.foe(thrower, victim);
		}
		if (victim == thrower || Barbarians.isCampVillager(victim)) {
			return false;
		}
		if (victim instanceof Folk other) {
			return other.style() != FactionType.BARBARIAN;
		}
		return !(victim instanceof Player p && p.isCreative());
	}

	/** While a rock's blow is being dealt again (so it isn't again and again). */
	private static boolean redealing;

	/** A javelin spares the thrower's own side (and, from a defender, the villagers and golems he guards). */
	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (!(source.getDirectEntity() instanceof Projectile javelin) || !THROWN.contains(javelin) || !(source.getEntity() instanceof LivingEntity thrower)) {
			return true;
		}
		boolean allowed = harms(thrower, victim);
		float rock = rockDamage(victim);
		if (allowed && !redealing && javelin instanceof Snowball && amount < rock && victim.level() instanceof ServerLevel level) {
			// a snowball does no harm: the rock's blow, dealt again with its weight (once: some mobs, like MCA's
			// villagers, soften a blow before it gets here)
			redealing = true;
			try {
				victim.hurtServer(level, source, rock);
			} finally {
				redealing = false;
			}
			return false;
		}
		return allowed;
	}

	/** (0.7.558) What a rock hits {@code victim} for: {@link #SHRUGGED_ROCK_DAMAGE} on a zombie or Hornkin, else {@link #ROCK_DAMAGE}. */
	static float rockDamage(LivingEntity victim) {
		return victim instanceof Zombie || victim instanceof com.jaymoskingdoms.nether.Hornkin ? SHRUGGED_ROCK_DAMAGE : ROCK_DAMAGE;
	}
}
