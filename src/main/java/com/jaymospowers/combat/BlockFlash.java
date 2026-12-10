package com.jaymospowers.combat;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The block flash (after the Avatar Addon's block indicator, GlitchyTurtle, GPL-3.0: the idea only; Andy's pick, 2026-12-09:
 * "Blocking power and spell hits"): a guard or a parry that stops a power's or a spell's hit throws up a crisp geometric
 * flash in the element's colour, a standing circle of marks with a ring round it, between the guard and the blow. A
 * weapon's blow met keeps the sparks it always had ({@link ClashFx}).
 */
public final class BlockFlash {
	/** One flash per body at most this often (ticks). */
	static final int GAP = 4;
	/** Spell Engine's schools (by the damage type's path) and their colours; and any other magic's. */
	static final Map<String, Integer> SCHOOLS = Map.of("fire", 0xFF7A2B, "frost", 0x9FE3FF, "lightning", 0xFFE45A, "arcane", 0xC08CFF,
		"healing", 0xFFE9A0, "soul", 0x6BE0D4, "water", 0x3C8CE0, "earth", 0x8F867A, "air", 0xD8F0F4, "nature", 0x5FBF3A);
	static final int MAGIC = 0xB48CFF;

	private static final Map<LivingEntity, Long> LAST = new WeakHashMap<>();

	private BlockFlash() {
	}

	/** {@code victim}'s guard or parry stopped (some of) {@code source}: the flash, if it was a power's or a spell's. */
	public static void blocked(LivingEntity victim, DamageSource source) {
		if (!(victim.level() instanceof ServerLevel level)) {
			return;
		}
		int color = colour(source);
		if (color < 0) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST.get(victim);
		if (last != null && now - last < GAP && now >= last) {
			return;
		}
		LAST.put(victim, now);
		Vec3 eye = victim.getEyePosition().add(0.0, -0.25, 0.0);
		Vec3 from = source.getSourcePosition();
		Vec3 toward = from == null || from.distanceToSqr(eye) < 1.0E-4 ? victim.getLookAngle() : from.subtract(eye).normalize();
		Vec3 at = eye.add(toward.scale(0.75));
		MagicFx.sigil(level, at, toward, 0.55F, color, 7);
		MagicFx.ring(level, at, toward, 0.95F, color, 6);
		MagicFx.blast(level, at, 0.3F, color, 4);
	}

	/** The element's colour of a power's or a spell's hit; -1 for anything else (a weapon's, a beast's, a fall). */
	static int colour(DamageSource source) {
		Identifier type = source.typeHolder().unwrapKey().map(k -> k.identifier()).orElse(null);
		if (type != null && (type.getNamespace().equals("spell_power") || type.getNamespace().equals("spell_engine"))) {
			return SCHOOLS.getOrDefault(type.getPath(), MAGIC);
		}
		Entity by = source.getEntity();
		// a power's own code dealing the blow ({@link Powers#actor}): its colour
		ServerPlayer actor = Powers.actor();
		if (actor != null && by == actor) {
			Power power = Powers.of(actor);
			if (power != null) {
				return power.color();
			}
		}
		if (source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC)) {
			return MAGIC;
		}
		return -1;
	}
}
