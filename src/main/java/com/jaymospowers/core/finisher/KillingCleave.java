package com.jaymospowers.core.finisher;

import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.WeaponKind;
import com.jaymospowers.combat.HeavyHold;
import com.jaymospowers.combat.Poise;
import com.jaymospowers.combat.Fighting;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Tripped;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.phys.Vec3;

/**
 * Killing Cleave, learned separately for each weapon family in Kingdoms.
 * Any held heavy of a player who has it (the string's, {@code combat.Fighting}; not the launcher) becomes the cleave:
 * <ul>
 * <li>armoured: nothing they're hit by flinches them or spoils it while it's wound up and swung ({@link #armoured},
 * asked from {@code combat.HyperArmor});</li>
 * <li>it cuts through any guard (a held heavy already goes through block and parry whole), breaks the guard it meets
 * (a shield or a weapon's guard knocked aside for {@link Guard#BREAK_SECONDS}, bare hands' block knocked down), and
 * takes a heavy blow's posture again on top of the blow's own;</li>
 * <li>it floors them: thrown down limp, or on their back;</li>
 * <li>held for a full charge, two seconds ({@link #fullyWound}), or swung while the Brute's rage is on
 * ({@link #enraged}), it hits twice: the first blow holds them where they stand, the second ({@link #AGAIN_TICKS} later)
 * floors them;</li>
 * <li>a blow of it that kills carries straight on into an execution ({@link Finishers#cleave}): the foe is laid out where
 * it falls, and the move for the weapon's family plays on it at once, no one else able to touch either of them till it's
 * done.</li>
 * </ul>
 * Executing on a kill is its own switch ({@link #executesOnKill}, {@link #executeOnKill}), so another move can be given
 * it later; today only the cleave has it. The stance isn't touched: it's swung from whatever footing you're in.
 */
public final class KillingCleave {
	// Strength keeps the original save key.
	private static final String STRENGTH = "killing_cleave", STEALTH = "killing_cleave_stealth",
		SURVIVAL = "killing_cleave_survival", SORCERY = "killing_cleave_sorcery";
	private static final float EXECUTE_SHARE = 0.2F;
	// ---- tuning ----
	/** Ticks between the two blows of a double: long enough to read as two, short enough to be one swing's. */
	static final int AGAIN_TICKS = 7;
	/** The second blow's damage, as a share of the first's. */
	static final float AGAIN_SHARE = 0.8F;
	/** How far off the foe may be for the second blow still to reach it (blocks). */
	static final double AGAIN_REACH = 4.5;
	/** How long a player it floors lies on their back (and can't swing), in ticks. */
	static final int FLOOR_TICKS = 40;
	/** How long one laid out for its execution lies still (the move kills it long before). */
	static final int LAY_TICKS = 20 * 5;
	/** How long the claim on one about to be executed may wait for the move to begin (ticks), as a safety net. */
	static final int CLAIM_TICKS = 20 * 6;
	/** The shake of a blow of the cleave, for the striker and those near (degrees), and how far it's felt. */
	static final float SHAKE = 3.0F, SHAKE_NEAR = 1.2F;
	static final double SHAKE_RANGE = 10.0;

	/** What a blow of the cleave did ({@link #landed}): not the cleave's, floored, held for its second blow, or executed. */
	public static final int PLAIN = 0, FLOOR = 1, AGAIN = 2, EXECUTED = 3;

	/** The death event's phase this decides in: after every mod's own saves, before {@code Downed} downs it. */
	private static final Identifier PHASE = com.jaymospowers.JaymosPowers.id("killing_cleave");

	/** A foe the blow landing on it now executes if it kills it: whose blow, and on what tick (game time). */
	private record Mark(UUID by, long at, boolean vulnerable) {
	}

	/** A second blow to come: whose, on whom, how hard, and when (game time). */
	private record Again(ServerPlayer player, LivingEntity target, float damage, long at, String perk) {
	}

	/** One being executed by the cleave, and since when: no one but its executioner may touch it, nor anyone touch them. */
	private record Claim(ServerPlayer player, LivingEntity body, long since) {
	}

	private static final Map<LivingEntity, Mark> MARKED = new WeakHashMap<>();
	private static final Map<UUID, Again> AGAINS = new HashMap<>();
	/** By the executioner's UUID. */
	private static final Map<UUID, Claim> CLAIMS = new HashMap<>();
	/** Players downed by a blow of the cleave this tick (Downed's verdict, not ours), to be executed as the tick ends. */
	private static final Map<LivingEntity, ServerPlayer> DOWNED_PLAYERS = new WeakHashMap<>();
	/** Guards to break once the blow that met them is done (bare hands' block comes back up after a held blow). */
	private static final List<LivingEntity> GUARDS = new ArrayList<>();

	private KillingCleave() {
	}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(Event.DEFAULT_PHASE, PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(PHASE, Downed.lastPhase());
		ServerLivingEntityEvents.ALLOW_DEATH.register(PHASE, KillingCleave::allowDeath);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(KillingCleave::allowDamage);
		ServerTickEvents.END_SERVER_TICK.register(KillingCleave::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MARKED.clear();
			AGAINS.clear();
			CLAIMS.clear();
			DOWNED_PLAYERS.clear();
			GUARDS.clear();
		});
	}

	// ---- who has it, and when ----------------------------------------------------------------------------------------------

	/** Empty means this item has no cleave. The editor passes its preview stack, combat passes the striking hand. */
	static String perk(ItemStack stack) {
		if (stack.isEmpty() || com.jaymospowers.boxing.BoxingGear.isGear(stack)) {
			return STEALTH;
		}
		if (Boolean.TRUE.equals(KingdomsCompat.call("SpellParts", "magicWeapon", new Class<?>[] {ItemStack.class}, false, stack))) {
			return SORCERY;
		}
		Finishers.Kind finisher = Finishers.kind(stack);
		if (finisher == Finishers.Kind.GUN) {
			return STEALTH;
		}
		if (finisher == Finishers.Kind.BOW || finisher == Finishers.Kind.CROSSBOW || finisher == Finishers.Kind.SPEAR
			|| stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS)) {
			return SURVIVAL;
		}
		if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
			return "";
		}
		WeaponKind kind = WeaponKind.of(stack);
		if (kind != null) {
			return switch (kind) {
				case DAGGER, FIST, CLAW -> STEALTH;
				case AXE, SPEAR -> SURVIVAL;
				case SWORD, GREATSWORD, RAPIER, MACE, HAMMER, POLEHAMMER, POLEARM -> STRENGTH;
				case STAFF -> "";
			};
		}
		return switch (finisher) {
			case DAGGER -> STEALTH;
			case AXE -> SURVIVAL;
			case SWORD, GREATSWORD, BLUNT, FLAIL, POLEARM -> STRENGTH;
			default -> "";
		};
	}

	public static boolean has(Player player) {
		String key = perk(player.getMainHandItem());
		return !key.isEmpty() && Finishers.perkRank(player, key) > 0;
	}

	/**
	 * Whether {@code player} is enraged, for the cleave's second blow: the Brute's rage (Kingdoms' {@code BruteRage}) is on.
	 * Nothing else counts yet.
	 */
	public static boolean enraged(Player player) {
		return KingdomsCompat.call("BruteRage", "raging", new Class<?>[] {Player.class}, 0, player) instanceof Integer ticks && ticks > 0;
	}

	/** Whether {@code player}'s heavy was held for a full charge (two seconds) before it was let go. */
	public static boolean fullyWound(Player player) {
		return HeavyHold.fullyWound(player);
	}

	/** Whether {@code player}'s blow under way is the cleave: a held heavy (not the launcher), and they have the perk. */
	public static boolean cleaving(ServerPlayer player) {
		return Fighting.heavyUnderWay(player) && has(player);
	}

	/** Asked by {@code combat.HyperArmor}: whether {@code player} swings on through any blow now (the cleave is armoured). */
	public static boolean armoured(ServerPlayer player) {
		return cleaving(player);
	}

	/**
	 * Whether the blow {@code player} is landing now executes the foe it kills. Today that's the cleave's alone; a move
	 * that's given the same flag later answers here too.
	 */
	public static boolean executesOnKill(ServerPlayer player) {
		return Fighting.held(player) && !Fighting.launching(player) && has(player);
	}

	/**
	 * The blow {@code player} is about to land on {@code target} this tick executes it if it kills it: it's laid out where it
	 * falls and {@code player}'s execution for the weapon in hand plays on it. Call it before the damage is dealt.
	 */
	public static void executeOnKill(ServerPlayer player, LivingEntity target) {
		if (target != player) {
			MARKED.put(target, new Mark(player.getUUID(), player.level().getGameTime(),
				Poise.brokenNow(target) || com.jaymospowers.combat.Vulnerable.broken(target)
					|| target.getHealth() <= target.getMaxHealth() * EXECUTE_SHARE));
		}
	}

	/** Whether {@code body} is being executed by the cleave (no one else may touch it till it's over). */
	public static boolean claimed(LivingEntity body) {
		for (Claim claim : CLAIMS.values()) {
			if (claim.body() == body) {
				return true;
			}
		}
		return false;
	}

	// ---- the blow ---------------------------------------------------------------------------------------------------------

	/** From {@code Fighting#hitting}, as a held heavy of {@code player}'s is about to land on {@code target}. */
	public static void striking(ServerPlayer player, LivingEntity target) {
		if (executesOnKill(player)) {
			executeOnKill(player, target);
		}
	}

	/**
	 * From {@code Fighting#landed}: a held heavy of {@code player}'s has landed on {@code target} for {@code damage}.
	 * What it did as the cleave: {@link #PLAIN} (it isn't one), {@link #FLOOR} (throw them down), {@link #AGAIN} (hold them
	 * where they are for the second blow) or {@link #EXECUTED} (they're laid out and their execution has begun: leave them be).
	 */
	public static int landed(ServerPlayer player, LivingEntity target, float damage) {
		if (target == player || Fighting.launching(player) || !has(player) || !(player.level() instanceof ServerLevel level)) {
			return PLAIN;
		}
		Mark mark = MARKED.remove(target);
		if (claimedBy(target, player) || tryExecute(level, player, target, mark)) {
			return EXECUTED;
		}
		if (!target.isAlive() || Downed.isDowned(target)) {
			return PLAIN;
		}
		Poise.hit(target, player, false, true);
		GUARDS.add(target);
		feel(level, player, target, false);
		if (fullyWound(player) || enraged(player)) {
			float second = damage > 0.0F ? damage * AGAIN_SHARE : (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * AGAIN_SHARE;
			AGAINS.put(player.getUUID(), new Again(player, target, second, level.getGameTime() + AGAIN_TICKS, perk(player.getMainHandItem())));
			if (target instanceof ServerPlayer victim) {
				// (held where they are for the second: no swing back between them)
				Fighting.stun(victim, AGAIN_TICKS + 2);
			}
			return AGAIN;
		}
		floorPlayer(target);
		return FLOOR;
	}

	// Snapshot before damage. The cleave itself breaks posture, so checking afterwards would execute every foe.
	private static boolean tryExecute(ServerLevel level, ServerPlayer player, LivingEntity target, Mark mark) {
		if (mark == null || !mark.vulnerable() || mark.at() != level.getGameTime() || !mark.by().equals(player.getUUID())
			|| !target.isAlive() || !free(player, target) || Mortality.boss(target)
			|| target.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || target.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
			|| !Finishers.vowsAllow(player, target)) {
			return false;
		}
		if (!Downed.isDowned(target) && !Downed.knockOut(level, target, LAY_TICKS, true,
			"message.jaymospowers.drop.knocked_down", true, player.position())) {
			return false;
		}
		execute(level, player, target);
		return true;
	}

	/** Whether {@code body} is claimed for {@code player}'s execution. */
	private static boolean claimedBy(LivingEntity body, ServerPlayer player) {
		Claim claim = CLAIMS.get(player.getUUID());
		return claim != null && claim.body() == body;
	}

	/** A player it floors goes on their back, and can't swing till they're up. */
	private static void floorPlayer(LivingEntity target) {
		if (target instanceof ServerPlayer victim && Tripped.knockDown(victim, FLOOR_TICKS)) {
			Fighting.stun(victim, FLOOR_TICKS / 2);
		}
	}

	/** The second blow of a double, swung now if they're still there to be hit. */
	private static void again(ServerLevel level, Again again) {
		ServerPlayer player = again.player();
		LivingEntity target = again.target();
		if (!player.isAlive() || player.level() != level || !again.perk().equals(perk(player.getMainHandItem()))
			|| Finishers.perkRank(player, again.perk()) <= 0 || Downed.isDowned(player) || Finishers.busy(player) || !target.isAlive()
			|| target.isRemoved() || target.level() != level || Downed.isDowned(target) || Finishers.targeted(target)
			|| player.distanceToSqr(target) > AGAIN_REACH * AGAIN_REACH) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		// (it goes through every guard, as the first did)
		boolean block = player.addTag(Guard.UNBLOCKABLE_TAG), parry = player.addTag(Guard.UNPARRYABLE_TAG);
		executeOnKill(player, target);
		try {
			target.setInvulnerableTime(0);
			if (target.hurtServer(level, level.damageSources().playerAttack(player), Math.max(1.0F, again.damage()))) {
				tryExecute(level, player, target, MARKED.get(target));
			}
		} finally {
			if (block) {
				player.removeTag(Guard.UNBLOCKABLE_TAG);
			}
			if (parry) {
				player.removeTag(Guard.UNPARRYABLE_TAG);
			}
			MARKED.remove(target);
		}
		if (claimedBy(target, player) || !target.isAlive() || Downed.isDowned(target)) {
			feel(level, player, target, true);
			return;
		}
		Poise.hit(target, player, false, true);
		breakGuard(level, target);
		feel(level, player, target, true);
		// floored: thrown down limp, or on its back
		Vec3 away = target.position().subtract(player.position());
		away = new Vec3(away.x, 0.0, away.z);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
		com.jaymospowers.combat.WallBang.knocked(target, player);
		if (target instanceof Mob mob) {
			double along = Fighting.HEAVY_ALONG * Fighting.HEAVY_LIMP;
			if (!com.jaymospowers.power.web.KitchenCompat.knockBackLimp(mob, away.x * along, Fighting.HEAVY_UP, away.z * along)
				&& !Tripped.knockDown(mob, FLOOR_TICKS)) {
				com.jaymospowers.combat.Stagger.heavy(level, mob, player, 0);
			}
			return;
		}
		floorPlayer(target);
	}

	/** The weight of a blow of the cleave: the shake, and its sound ({@code last}: the second, or the one that kills). */
	private static void feel(ServerLevel level, ServerPlayer player, LivingEntity target, boolean last) {
		Vec3 at = target.position();
		Shakes.heavy(player, at, SHAKE_RANGE, last ? SHAKE * 1.3F : SHAKE);
		Shakes.around(level, at, SHAKE_RANGE, SHAKE_NEAR);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, last ? 0.55F : 0.7F);
		if (last) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.6F);
		}
	}

	/** Knocks aside a guard {@code target} has up (a shield, a weapon's guard, bare hands' block). True if one was up. */
	private static boolean breakGuard(ServerLevel level, LivingEntity target) {
		boolean was = false;
		if (target.isUsingItem() && target.getUseItem().has(DataComponents.BLOCKS_ATTACKS)) {
			ItemStack guard = target.getUseItem();
			BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
			if (blocks != null) {
				blocks.disable(level, target, Guard.BREAK_SECONDS, guard);
			}
			target.stopUsingItem();
			was = true;
		}
		if (target instanceof ServerPlayer victim && Fighting.breakBlock(victim)) {
			was = true;
		}
		if (was) {
			level.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), SoundEvents.SHIELD_BREAK.value(),
				SoundSource.PLAYERS, 1.0F, 0.8F);
			level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getEyeY() - 0.3, target.getZ(), 10, 0.3, 0.2, 0.3, 0.25);
		}
		return was;
	}

	// ---- the kill, and the execution it flows into ---------------------------------------------------------------------------

	/**
	 * A death: one marked by a blow of the cleave landing this tick is laid out where it falls instead, and its execution
	 * begins at once. A player is left to {@code Downed} (whether they go down is its say), and executed as the tick ends.
	 */
	private static boolean allowDeath(LivingEntity entity, DamageSource source, float amount) {
		Mark mark = MARKED.get(entity);
		if (mark == null || !(entity.level() instanceof ServerLevel level) || mark.at() != level.getGameTime()) {
			return true;
		}
		MARKED.remove(entity);
		if (!(source.getEntity() instanceof ServerPlayer player) || !player.getUUID().equals(mark.by()) || !free(player, entity)) {
			return true;
		}
		if (entity instanceof Player) {
			DOWNED_PLAYERS.put(entity, player);
			return true;
		}
		if (Mortality.boss(entity) || !(Downed.isDowned(entity) || Downed.downable(entity) || Downed.stunnable(entity))
			|| entity.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || entity.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
			return true;
		}
		entity.setHealth(Math.min(Downed.DOWNED_HEALTH, entity.getMaxHealth()));
		if (!Downed.knockOut(level, entity, LAY_TICKS, true, "message.jaymospowers.drop.knocked_down", true, player.position())) {
			return true;
		}
		execute(level, player, entity);
		return false;
	}

	/** Whether {@code player} is free to execute {@code body} now, and it's free to be executed. */
	private static boolean free(ServerPlayer player, LivingEntity body) {
		return player.isAlive() && !player.isSpectator() && !Downed.isDowned(player) && !Finishers.busy(player) && !player.isPassenger()
			&& !Finishers.targeted(body) && !claimed(body) && body.level() == player.level();
	}

	/** {@code player}'s execution for the weapon in hand begins on {@code body}, already laid out. */
	private static void execute(ServerLevel level, ServerPlayer player, LivingEntity body) {
		AGAINS.remove(player.getUUID());
		CLAIMS.put(player.getUUID(), new Claim(player, body, level.getGameTime()));
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 1.0F, 0.7F);
		Finishers.cleave(level, player, body);
	}

	/** While a cleave's execution plays, its executioner can't be hurt, and its body is only theirs to hurt. */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (CLAIMS.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		if (entity instanceof ServerPlayer player && CLAIMS.containsKey(player.getUUID()) && Finishers.busy(player)) {
			return false;
		}
		for (Claim claim : CLAIMS.values()) {
			if (claim.body() == entity) {
				return source.getEntity() == claim.player();
			}
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!AGAINS.isEmpty()) {
			for (Iterator<Again> it = AGAINS.values().iterator(); it.hasNext();) {
				Again again = it.next();
				if (!(again.player().level() instanceof ServerLevel level) || level.getGameTime() < again.at()) {
					continue;
				}
				it.remove();
				again(level, again);
			}
		}
		if (!GUARDS.isEmpty()) {
			for (LivingEntity target : GUARDS) {
				if (target.isAlive() && target.level() instanceof ServerLevel level && !Downed.isDowned(target)) {
					breakGuard(level, target);
				}
			}
			GUARDS.clear();
		}
		if (!DOWNED_PLAYERS.isEmpty()) {
			for (Map.Entry<LivingEntity, ServerPlayer> e : new ArrayList<>(DOWNED_PLAYERS.entrySet())) {
				LivingEntity body = e.getKey();
				ServerPlayer player = e.getValue();
				if (body.isAlive() && Downed.isDowned(body) && body.level() instanceof ServerLevel level && free(player, body)) {
					execute(level, player, body);
				}
			}
			DOWNED_PLAYERS.clear();
		}
		if (!CLAIMS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Claim>> it = CLAIMS.entrySet().iterator(); it.hasNext();) {
				Claim claim = it.next().getValue();
				ServerPlayer player = claim.player();
				boolean online = server.getPlayerList().getPlayer(player.getUUID()) == player;
				// (begun at once: over once the move is, or if it never got going)
				if (!online || !Finishers.busy(player) || player.level().getGameTime() - claim.since() > CLAIM_TICKS && !Finishers.targeted(claim.body())) {
					it.remove();
				}
			}
		}
		if (!MARKED.isEmpty()) {
			// (a mark lasts the tick its blow lands)
			MARKED.entrySet().removeIf(e -> e.getKey().level().getGameTime() != e.getValue().at());
		}
	}
}
