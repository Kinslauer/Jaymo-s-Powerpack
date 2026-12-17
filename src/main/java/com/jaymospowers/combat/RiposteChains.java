package com.jaymospowers.combat;

import com.jaymospowers.power.darktide.DarktideState;
import com.jaymospowers.stamina.Feathers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Riposte chains, Mordhau's way (Andy, 2026-12-17: "we need that just like mordhau"; his picks, all as suggested). A riposte
 * is a true blow now, and parrying one readies your own, so an exchange goes on until someone misses, is hit or runs dry:
 * <ul>
 * <li><b>The parried side</b> ({@link #parriedSide}): no attacking and no dodging or stepping for the stun, but the guard can
 * come up at once (a perfect parry no longer puts the weapon on a cooldown, which held the guard down too).</li>
 * <li><b>The riposte</b>: winds up in {@link Tempo#RIPOSTE_WINDUP} ticks (0.4 s), still quicker than a plain swing, and
 * glints and sounds like any blow ({@link #playerStarted}). Once started it can't be feinted ({@code Fighting#feint}) or
 * turned onto another line (its line is fixed as it starts, {@link GuardStances#aim}); it can still be parried, blocked or
 * dodged.</li>
 * <li><b>The chain</b> ({@link #link}): a parry of a riposte is the next link of the chain between those two. The first
 * parry gives its feathers back as ever; each further one costs {@link #LINK_COST} half-feathers (a feather) more than the
 * last ({@link #pay}), and with none left the guard breaks and the riposte lands, as a block already does. Each parry in a
 * chain rings a little higher ({@link #pitch}). A one-on-one chain's riposte stays x1.5 / x1.25 ({@code Crowds}' growing
 * bonus is only for parrying several attackers).</li>
 * <li><b>People in a chain</b>: Kingdoms' fighters parry a player's riposte by their fight skill ({@code MobParry}), and
 * answer with their own true riposte ({@link #npcRiposte}): the same 0.4 s, the same tell, parryable, so you can chain
 * against them. A spar partner repeating one attack can be asked to riposte each time you parry it ({@link #ANSWERS}).</li>
 * </ul>
 */
public final class RiposteChains {
	/** A chain is broken if nothing is parried in it for this long (ticks). */
	public static final int CHAIN_TICKS = 60;
	/** Each parry in a chain after the first costs this many half-feathers more than the last (the second one feather). */
	public static final int LINK_COST = 2;
	/** Each link rings this much higher, up to {@link #PITCH_MOST} higher. */
	public static final float PITCH_STEP = 0.08F, PITCH_MOST = 0.6F;
	/** A person's riposte: how much harder than its plain blow, how far past its reach it still lands (blocks). */
	public static final float NPC_RIPOSTE = Guard.PARRY_RIPOSTE;
	public static final double NPC_SLACK = 0.5;
	/** A riposte is still "coming" this long past the tick it's meant to land (ticks), for a blow landing a little late. */
	static final int LATE = 3;

	/**
	 * For Kingdoms (by reflection, {@code PowersCompat}): asked when a player parries {@code mob}'s blow; true and the mob
	 * answers with a riposte of its own ({@link #npcRiposte}). A spar partner told to riposte when you parry.
	 */
	public static final List<BiPredicate<LivingEntity, ServerPlayer>> ANSWERS = new CopyOnWriteArrayList<>();

	/** A riposte under way: at whom (null: whoever it meets), and until when it counts as one. */
	private record Coming(@Nullable UUID target, long until) {
	}

	/** A chain between two: how many parries so far, and when the last was. */
	private record Link(int count, long at) {
	}

	/** A person's riposte on its way: who throws it, at whom, when it lands. */
	private record Pending(Mob mob, UUID target, long at) {
	}

	private static final Map<UUID, Coming> COMING = new HashMap<>();
	private static final Map<String, Link> CHAINS = new HashMap<>();
	private static final List<Pending> PENDING = new ArrayList<>();
	/** Players held by {@link #parriedSide}: until when (game time). */
	private static final Map<UUID, Long> HELD = new HashMap<>();

	private static final Holder<SoundEvent> PARRY_SOUND = Holder.direct(SoundEvent.createVariableRangeEvent(
		com.jaymospowers.JaymosPowers.id("guard.parry")));

	private RiposteChains() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(RiposteChains::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			COMING.clear();
			CHAINS.clear();
			PENDING.clear();
			HELD.clear();
		});
	}

	// ---- the riposte under way -----------------------------------------------------------------------------------------

	/**
	 * ({@code Fighting#swingRate}) {@code player} starts a riposte landing in {@code windup} ticks: it's marked as one, its
	 * line fixed, and it glints and sounds like any blow.
	 */
	public static void playerStarted(ServerPlayer player, int windup) {
		ServerLevel level = player.level();
		long landsAt = level.getGameTime() + windup;
		UUID owed = Guard.owedTo(player);
		LivingEntity target = owed != null && level.getEntity(owed) instanceof LivingEntity living ? living : com.jaymospowers.core.LockOn.target(player);
		COMING.put(player.getUUID(), new Coming(target != null ? target.getUUID() : null, landsAt + LATE));
		if (target != null) {
			// (Andy's r3) it can't be turned onto another line once started: the line it starts on is the line it lands on
			GuardStances.aim(player, GuardStances.playerLine(player, target), landsAt + LATE);
		}
		AttackTells.tell(level, player, false, windup);
	}

	/** Whether {@code attacker}'s blow landing on {@code target} now is a riposte. */
	public static boolean riposting(LivingEntity attacker, LivingEntity target) {
		if (COMING.isEmpty()) {
			return false;
		}
		Coming coming = COMING.get(attacker.getUUID());
		return coming != null && attacker.level().getGameTime() <= coming.until()
			&& (coming.target() == null || coming.target().equals(target.getUUID()));
	}

	/** Whether {@code player} is winding up or throwing a riposte just now ({@code Fighting#feint}: it can't be feinted). */
	public static boolean riposting(Player player) {
		Coming coming = COMING.isEmpty() ? null : COMING.get(player.getUUID());
		return coming != null && player.level().getGameTime() <= coming.until();
	}

	// ---- the chain ---------------------------------------------------------------------------------------------------

	private static String key(LivingEntity a, LivingEntity b) {
		String x = a.getUUID().toString(), y = b.getUUID().toString();
		return x.compareTo(y) < 0 ? x + y : y + x;
	}

	/** The link a parry by {@code parrier} of {@code attacker}'s blow now would be: 1 for a new chain. */
	public static int next(LivingEntity parrier, @Nullable LivingEntity attacker) {
		if (attacker == null || !riposting(attacker, parrier)) {
			return 1;
		}
		Link was = CHAINS.get(key(parrier, attacker));
		return was != null && parrier.level().getGameTime() - was.at() <= CHAIN_TICKS ? was.count() + 1 : 2;
	}

	/** The half-feathers a parry that is link {@code link} of its chain costs (none for the first). */
	public static int cost(int link) {
		return link <= 1 ? 0 : LINK_COST * (link - 1);
	}

	/** How much higher than its own the ring of link {@code link} is. */
	public static float pitch(int link) {
		return Math.min(PITCH_MOST, PITCH_STEP * Math.max(0, link - 1));
	}

	/**
	 * Before a parry by {@code player} of {@code attacker}'s blow is granted: it pays its link's cost. False when their
	 * feathers ran dry: the caller breaks the guard and lets the blow land.
	 */
	public static boolean pay(ServerPlayer player, @Nullable LivingEntity attacker) {
		int cost = cost(next(player, attacker));
		return cost <= 0 || Feathers.spend(player, cost);
	}

	/**
	 * A parry by {@code parrier} of {@code attacker}'s blow happened: the link it makes in their chain (1: the first, which
	 * starts a chain whether the blow was a riposte or not). The riposte parried is spent; a parrier held by being parried
	 * (they were the riposte's mark) is let go, so they can answer with their own.
	 */
	public static int link(LivingEntity parrier, @Nullable LivingEntity attacker) {
		int link = next(parrier, attacker);
		if (attacker == null) {
			return link;
		}
		long now = parrier.level().getGameTime();
		CHAINS.put(key(parrier, attacker), new Link(link, now));
		COMING.remove(attacker.getUUID());
		if (link > 1) {
			if (parrier instanceof ServerPlayer player) {
				letGo(player);
			} else if (parrier.getAttached(DarktideState.STUN) != null) {
				// (a person who parried our riposte answers at once: its stun from our own parry is over)
				parrier.removeAttached(DarktideState.STUN);
			}
		}
		return link;
	}

	// ---- the parried side ----------------------------------------------------------------------------------------------

	/**
	 * (Andy's r1) {@code player} was parried and reels {@code ticks}: no attacking and no dodging or stepping for as long
	 * (and slowed), but the guard is free to come up at once.
	 */
	public static void parriedSide(ServerPlayer player, int ticks) {
		if (ticks <= 0) {
			return;
		}
		Fighting.daze(player, ticks);
		Tempo.lockDodge(player, ticks);
		Tempo.freeGuard(player);
		if (!com.jaymospowers.combat.CombatStance.on(player)) {
			// (a plain swing out of the combat stance isn't the string's: it's weakened instead, as a daze does)
			player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, false));
		}
		HELD.put(player.getUUID(), player.level().getGameTime() + ticks);
	}

	/** {@code player}, held by being parried, parried the riposte that followed: free to answer at once. */
	private static void letGo(ServerPlayer player) {
		Long until = HELD.remove(player.getUUID());
		if (until == null || player.level().getGameTime() >= until) {
			return;
		}
		Fighting.undaze(player);
		Tempo.free(player);
		// (only the reel's own slowing and weakening, never a potion's longer one)
		int left = (int) (until - player.level().getGameTime()) + 1;
		for (var effect : List.of(MobEffects.SLOWNESS, MobEffects.WEAKNESS)) {
			MobEffectInstance on = player.getEffect(effect);
			if (on != null && on.getDuration() <= left) {
				player.removeEffect(effect);
			}
		}
		player.removeAttached(DarktideState.STUN);
	}

	// ---- a person's riposte ------------------------------------------------------------------------------------------

	/**
	 * (For Kingdoms, by reflection) {@code mob} parried {@code player}'s riposte ({@code parriedRiposte}: true; the chain's
	 * next link, its ring a little higher), or was asked to answer {@code player}'s parry: either way it throws a true
	 * riposte back at them, landing in {@link Tempo#RIPOSTE_WINDUP} ticks with a tell, parryable.
	 */
	public static void npcRiposte(Mob mob, ServerPlayer player, boolean parriedRiposte) {
		if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive()) {
			return;
		}
		if (parriedRiposte) {
			int link = link(mob, player);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), PARRY_SOUND, SoundSource.HOSTILE, 0.9F, 1.0F + pitch(link));
		}
		mob.removeAttached(DarktideState.STUN);
		long now = level.getGameTime();
		long landsAt = now + Tempo.RIPOSTE_WINDUP;
		int line = GuardStances.pick(mob, player);
		GuardStances.aim(mob, line, landsAt + LATE);
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		AttackTells.tellLine(level, mob, player, line, false, Tempo.RIPOSTE_WINDUP);
		COMING.put(mob.getUUID(), new Coming(player.getUUID(), landsAt + LATE));
		PENDING.removeIf(p -> p.mob() == mob);
		PENDING.add(new Pending(mob, player.getUUID(), landsAt));
	}

	private static void tick(MinecraftServer server) {
		if (!COMING.isEmpty() || !CHAINS.isEmpty() || !HELD.isEmpty()) {
			if (server.getTickCount() % 20 == 0) {
				long now = server.overworld().getGameTime();
				COMING.values().removeIf(c -> now > c.until());
				CHAINS.values().removeIf(l -> now - l.at() > CHAIN_TICKS);
				HELD.values().removeIf(until -> now > until);
			}
		}
		if (PENDING.isEmpty()) {
			return;
		}
		for (Pending p : new ArrayList<>(PENDING)) {
			Mob mob = p.mob();
			if (!(mob.level() instanceof ServerLevel level)) {
				PENDING.remove(p);
				continue;
			}
			if (level.getGameTime() < p.at()) {
				if (!mob.isAlive() || com.jaymospowers.core.wounds.Downed.isDowned(mob)) {
					PENDING.remove(p);
					COMING.remove(mob.getUUID());
				}
				continue;
			}
			PENDING.remove(p);
			ServerPlayer player = server.getPlayerList().getPlayer(p.target());
			mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			if (player == null || !player.isAlive() || player.level() != level || !mob.isAlive()
				|| !AttackTells.withinReach(mob, player, NPC_SLACK) || !mob.hasLineOfSight(player)) {
				// (stepped out of it or rolled away: it whiffs)
				COMING.remove(mob.getUUID());
				GuardStances.landed(mob);
				continue;
			}
			double base = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 3.0;
			player.setInvulnerableTime(0);
			Vec3 at = player.getBoundingBox().getCenter();
			if (player.hurtServer(level, level.damageSources().mobAttack(mob), (float) base * NPC_RIPOSTE) && riposting(mob, player)) {
				// (it landed: not parried, not blocked whole)
				CritCue.cue(level, at, null);
			}
			COMING.remove(mob.getUUID());
			GuardStances.landed(mob);
		}
	}
}
