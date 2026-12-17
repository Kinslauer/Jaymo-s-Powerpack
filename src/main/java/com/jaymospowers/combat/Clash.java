package com.jaymospowers.combat;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Fiery Combat by fieryabyss: reciprocal melee clashes, ported with permission (licenses/fiery-combat).
 * Players, humanoid NPCs and beasts all use the direct melee path. Impact and remaining poise decide the winner. */
public final class Clash {
	public static final int WINDOW = 2, COOLDOWN = 40;
	public static final float DRAW_DIFFERENCE = 1.0F;
	public static final double PUSH = 0.6, DRAW_PUSH = 0.75, LIFT = 0.1;
	private static final double FACING = 0.25;

	private record Blow(@Nullable UUID target, long at) {
	}

	private static final Map<UUID, Blow> SWINGS = new HashMap<>();
	private static final Map<UUID, Long> RESTING = new HashMap<>();

	private Clash() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Clash::allowDamage);
		ServerTickEvents.END_SERVER_TICK.register(Clash::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SWINGS.clear();
			RESTING.clear();
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SWINGS.remove(handler.player.getUUID());
			RESTING.remove(handler.player.getUUID());
		});
	}

	/** A committed swing starts. Grounded calls this for players and Kingdoms' fighters; the Mob hook covers beasts. */
	public static void swing(LivingEntity body) {
		if (!body.level().isClientSide()) {
			SWINGS.put(body.getUUID(), new Blow(null, body.level().getGameTime()));
		}
	}

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (amount <= 0.0F || !(victim.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity attacker)
			|| source.getDirectEntity() != attacker || attacker == victim || attacker.isAlliedTo(victim) || source.isCreativePlayer()
			|| !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK))) {
			return true;
		}
		long now = level.getGameTime();
		Blow theirs = SWINGS.get(victim.getUUID());
		SWINGS.put(attacker.getUUID(), new Blow(victim.getUUID(), now));
		// Only a blow that actually targeted this attacker answers its hit; an unrelated ongoing swing never qualifies.
		boolean answering = theirs != null && attacker.getUUID().equals(theirs.target())
			&& now - theirs.at() >= 0L && now - theirs.at() <= WINDOW;
		if (!answering || now < RESTING.getOrDefault(attacker.getUUID(), 0L)
			|| now < RESTING.getOrDefault(victim.getUUID(), 0L) || !facing(attacker, victim) || !facing(victim, attacker)) {
			return true;
		}
		meet(level, attacker, victim, now);
		return false;
	}

	private static void meet(ServerLevel level, LivingEntity attacker, LivingEntity victim, long now) {
		SWINGS.remove(attacker.getUUID());
		SWINGS.remove(victim.getUUID());
		RESTING.put(attacker.getUUID(), now + COOLDOWN);
		RESTING.put(victim.getUUID(), now + COOLDOWN);
		for (LivingEntity body : new LivingEntity[] {attacker, victim}) {
			Grounded.end(body);
			if (body instanceof ServerPlayer player) {
				com.jaymospowers.combat.Fighting.giveWay(player);
			} else if (body instanceof Mob mob) {
				Tempo.spoil(mob);
			}
		}
		Vec3 mid = attacker.getEyePosition().add(victim.getEyePosition()).scale(0.5).add(0.0, -0.3, 0.0);
		ClashFx.sparks(level, mid, victim.position().subtract(attacker.position()), ClashFx.CLASH_SPARKS, ClashFx.CLASH_SCALE);
		BladeSounds.clash(level, mid, 0.8F, 1.0F);
		// (Andy's Kingdom Come pick m3) two real weapons face to face bind instead of trading
		if (BladeBind.begin(level, attacker, victim)) {
			return;
		}
		float lead = score(attacker) - score(victim);
		if (Math.abs(lead) <= DRAW_DIFFERENCE) {
			FieryCombat.event(attacker, "clash_draw", 6);
			FieryCombat.event(victim, "clash_draw", 6);
			push(attacker, victim, DRAW_PUSH);
			push(victim, attacker, DRAW_PUSH);
			return;
		}
		LivingEntity winner = lead > 0.0F ? attacker : victim;
		LivingEntity loser = winner == attacker ? victim : attacker;
		FieryCombat.event(winner, "clash_win", 3);
		FieryCombat.stun(loser, 12);
		FieryCombat.event(loser, "recoil", 14);
		Stagger.stagger(level, loser, winner, winner.position(), 1.0F, 0);
		push(loser, winner, PUSH);
	}

	private static float score(LivingEntity body) {
		return Guard.blowWeight(body) + Poise.remaining(body);
	}

	private static boolean facing(LivingEntity who, LivingEntity other) {
		Vec3 to = other.position().subtract(who.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() < 1.0E-4 || Vec3.directionFromRotation(0.0F, who.getYHeadRot()).dot(to.normalize()) >= FACING;
	}

	private static void push(LivingEntity who, LivingEntity from, double force) {
		Vec3 away = who.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, who.getYRot() + 180.0F) : away.normalize();
		double resist = 1.0 - who.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		who.push(away.x * force * resist, LIFT * resist, away.z * force * resist);
		who.syncVelocity = true;
		who.needsSync = true;
		WallBang.knocked(who, from);
	}

	private static void tick(net.minecraft.server.MinecraftServer server) {
		long now = server.overworld().getGameTime();
		Iterator<Map.Entry<UUID, Blow>> it = SWINGS.entrySet().iterator();
		while (it.hasNext()) {
			if (now - it.next().getValue().at() > WINDOW) {
				it.remove();
			}
		}
		RESTING.entrySet().removeIf(entry -> now >= entry.getValue());
	}
}
