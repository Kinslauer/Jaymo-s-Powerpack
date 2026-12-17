package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's Kingdom Come pick m7 (2026-12-17): <b>earned cues</b>, training wheels. "Their green shield showed the
 * perfect-block moment." His answer: "in lessons and the Within only, a brief spark at the perfect-parry moment, fading
 * out as you master each kind of foe; real fights unchanged".
 * <ul>
 * <li>While you're coached ({@link Coaching#coached}: a lesson, a drill, a spar, the Within's dummies and foes), a blow
 * coming at you shows a brief spark, seen by you alone, the moment the perfect-parry window opens: raise your guard then.</li>
 * <li>Each perfect parry against a kind of foe ({@link #kind}: the kind of weapon they hold, or what they are) counts toward
 * mastering it ({@link #MASTERED}); the spark thins as the count grows and is gone at {@link #MASTERY}. Real fights never
 * show it, but their perfect parries count too.</li>
 * </ul>
 */
public final class ParryCue {
	/** Perfect parries against a kind of foe that master it: no spark any more. */
	static final int MASTERY = 12;
	/** The spark's motes, fresh to a kind of foe (thinning to one as you master it). */
	static final int SPARKS = 9;

	/** Per player: perfect parries by kind of foe ({@link #kind}). Saved, kept through death. */
	public static final AttachmentType<Map<String, Integer>> MASTERED = AttachmentRegistry.create(JaymosPowers.id("parry_mastery"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	/** A spark due: for whom, from whom, when, and how strong (1 fresh, near 0 nearly mastered). */
	private record Due(UUID player, LivingEntity attacker, long at, float strength) {
	}

	private static final List<Due> DUE = new ArrayList<>();

	private ParryCue() {
	}

	public static void init() {
		Guard.PARRIED.register((player, attacker, perfect) -> {
			if (perfect && attacker != null) {
				mastered(player, attacker);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(ParryCue::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> DUE.clear());
	}

	/** The kind of foe {@code attacker} is, to master: the kind of weapon in their hand, or else what they are. */
	static String kind(LivingEntity attacker) {
		WeaponKind weapon = WeaponKind.of(attacker.getMainHandItem());
		return weapon != null ? "weapon:" + weapon.name() : "type:" + BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType());
	}

	/** How strong {@code player}'s spark against {@code attacker}'s kind still is: 1 fresh, 0 mastered. */
	static float strength(ServerPlayer player, LivingEntity attacker) {
		int count = player.getAttachedOrElse(MASTERED, Map.of()).getOrDefault(kind(attacker), 0);
		return Math.max(0.0F, 1.0F - count / (float) MASTERY);
	}

	private static void mastered(ServerPlayer player, LivingEntity attacker) {
		Map<String, Integer> all = new HashMap<>(player.getAttachedOrElse(MASTERED, Map.of()));
		String kind = kind(attacker);
		int count = all.getOrDefault(kind, 0);
		if (count >= MASTERY) {
			return;
		}
		all.put(kind, count + 1);
		player.setAttached(MASTERED, all);
	}

	/** ({@link IncomingBlows}) A blow from {@code attacker} lands on {@code player} in {@code ticks}: a spark when the perfect window opens. */
	static void coming(ServerPlayer player, LivingEntity attacker, int ticks) {
		if (!Coaching.coached(player)) {
			return;
		}
		float strength = strength(player, attacker);
		if (strength <= 0.0F) {
			return;
		}
		int perfect = Guard.PERFECT_TICKS[PassiveBlocks.keenTiming(player)];
		DUE.add(new Due(player.getUUID(), attacker, player.level().getGameTime() + Math.max(0, ticks - perfect), strength));
	}

	private static void tick(MinecraftServer server) {
		if (DUE.isEmpty()) {
			return;
		}
		for (Due due : new ArrayList<>(DUE)) {
			ServerPlayer player = server.getPlayerList().getPlayer(due.player());
			if (player == null || !due.attacker().isAlive() || due.attacker().level() != player.level()) {
				DUE.remove(due);
				continue;
			}
			ServerLevel level = player.level();
			if (level.getGameTime() < due.at()) {
				continue;
			}
			DUE.remove(due);
			// (between their weapon and you, a little nearer them: where the blow will meet your guard)
			Vec3 from = due.attacker().getEyePosition().add(0.0, -0.3, 0.0);
			Vec3 at = from.add(player.getEyePosition().subtract(from).scale(0.4));
			int motes = Math.max(1, Math.round(SPARKS * due.strength()));
			level.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, false, at.x, at.y, at.z, motes, 0.08, 0.08, 0.08, 0.15);
		}
	}
}
