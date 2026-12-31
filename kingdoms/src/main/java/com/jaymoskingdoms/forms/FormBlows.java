package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.forms.Forms.Family;
import com.jaymoskingdoms.forms.Forms.Form;
import com.jaymoskingdoms.forms.Forms.Kind;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the blunt, axe and scythe forms ({@link BluntForms}, {@link AxeForms}, {@link ScytheForms}) share: they keep to the fight's rules.
 * <ul>
 * <li>Their wind-ups are seen coming ({@link #windingUp}): the attack tell's glint, and a player in front gets Powers'
 * incoming-blow cue, so they can be parried (a parry beats every one of them, Guardbreaker and Shield Hook too) or
 * dodged. A dash cancels a form's wind-up ({@code Forms.tick}, every family).</li>
 * <li>A blow is struck through {@link #strike}, which says how it was met ({@link Met}): only a blow that landed does
 * what the form does beyond its damage.</li>
 * <li>A guard knocked down stays down for a while ({@link #guardDown}): a player's guard item cools down, and a fighter
 * that raises its shield again lowers it.</li>
 * </ul>
 */
final class FormBlows {
	/** How a form's blow was met. */
	enum Met {
		/** It landed. */
		LANDED,
		/** A guard or shield took it, or it didn't land at all (an ally, out of the lock). */
		BLOCKED,
		/** It was parried. */
		PARRIED
	}

	/** How far in front a player is told of a blunt or axe form winding up at them (blocks), and how straight ahead (cosine). */
	static final double TELL_RANGE = 5.0, TELL_FACING = 0.4;

	/** The blow being struck now: by whom, on whom, and what happened to it. */
	private static @Nullable ServerPlayer striker;
	private static @Nullable LivingEntity struck;
	private static boolean hurt, guarded, parried;

	/** Fighters (not players) whose guard is down, and until when (game time). */
	private static final Map<LivingEntity, Long> GUARDS_DOWN = new WeakHashMap<>();

	private FormBlows() {
	}

	/** Called from {@link Forms#register}. */
	static void register() {
		PowersCompat.onParry((player, attacker) -> {
			if (attacker != null && attacker == striker) {
				parried = true;
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity == struck) {
				hurt = true;
				guarded |= blocked;
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FormBlows::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GUARDS_DOWN.clear());
	}

	/** Whether {@code form} is one of the families this class serves. */
	static boolean heavy(Form form) {
		return form.family() == Family.BLUNT || form.family() == Family.AXE || form.family() == Family.SCYTHE;
	}

	/**
	 * A blunt or axe form's wind-up has begun: the glint at the weapon and, for each player in front, Powers' cue of a blow
	 * coming in {@code form.windUp()} ticks. A masterstroke (on a fallen foe, who can't answer) shows nothing.
	 */
	static void windingUp(ServerLevel level, ServerPlayer player, Form form) {
		if (form.kind() == Kind.MASTERSTROKE) {
			return;
		}
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.8)).add(0.0, 0.4, 0.0);
		if (!PowersCompat.tellGlint(level, at, false, form.windUp())) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.05);
		}
		Vec3 look = player.getLookAngle();
		for (Player other : level.getEntitiesOfClass(Player.class, player.getBoundingBox().inflate(TELL_RANGE), e -> e != player && e.isAlive())) {
			Vec3 to = other.getBoundingBox().getCenter().subtract(player.getEyePosition());
			double d = to.length();
			if (d > 1.0E-3 && d <= TELL_RANGE && to.scale(1.0 / d).dot(look) > TELL_FACING) {
				PowersCompat.tellIncoming(player, other, form.windUp(), false);
			}
		}
	}

	/** The nearest of {@code player}'s foes within {@code reach} and inside {@code facing} (cosine) of the look, or null. */
	static @Nullable LivingEntity ahead(ServerLevel level, ServerPlayer player, double reach, double facing) {
		Vec3 look = player.getLookAngle();
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity foe : Forms.targets(level, player, player.getBoundingBox().inflate(reach))) {
			Vec3 to = foe.getBoundingBox().getCenter().subtract(player.getEyePosition());
			double d = to.length();
			if (d > 1.0E-3 && d <= reach + foe.getBbWidth() / 2.0 && to.scale(1.0 / d).dot(look) > facing && d < bestDistance) {
				best = foe;
				bestDistance = d;
			}
		}
		return best;
	}

	/**
	 * {@code player} strikes {@code foe} for {@code amount} ({@link CombatArts#strike}) and learns how it was met.
	 * {@code unblockable}: the yellow tier (Powers' {@code Guard.UNBLOCKABLE_TAG}): a raised guard or shield is knocked aside
	 * and the blow lands, but a parry still parries it.
	 */
	static Met strike(ServerLevel level, ServerPlayer player, LivingEntity foe, float amount, boolean unblockable) {
		striker = player;
		struck = foe;
		hurt = false;
		guarded = false;
		parried = false;
		boolean tagged = unblockable && player.addTag(PowersCompat.UNBLOCKABLE_TAG);
		try {
			CombatArts.strike(level, player, foe, amount);
		} finally {
			if (tagged) {
				player.removeTag(PowersCompat.UNBLOCKABLE_TAG);
			}
			striker = null;
			struck = null;
		}
		return parried ? Met.PARRIED : hurt && !guarded ? Met.LANDED : Met.BLOCKED;
	}

	/** What {@code foe} guards with: the guard or shield it has raised, else a shield in its off hand; null for none. */
	static @Nullable ItemStack guardOf(LivingEntity foe) {
		ItemStack raised = foe.isBlocking() ? foe.getItemBlockingWith() : null;
		if (raised != null && !raised.isEmpty()) {
			return raised;
		}
		ItemStack off = foe.getOffhandItem();
		return off.has(DataComponents.BLOCKS_ATTACKS) && !off.has(DataComponents.WEAPON) ? off : null;
	}

	/**
	 * {@code foe}'s guard is down for {@code ticks}: lowered now, a player's {@code guard} item cooling down (and their guard
	 * key raising nothing) for as long, and a fighter lowering its shield again if it raises it.
	 */
	static void guardDown(ServerLevel level, LivingEntity foe, @Nullable ItemStack guard, int ticks) {
		if (foe instanceof ServerPlayer p) {
			if (guard != null && !guard.isEmpty()) {
				BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
				if (blocks != null) {
					blocks.disable(level, p, ticks / 20.0F, guard);
				} else {
					p.getCooldowns().addCooldown(guard, ticks);
				}
			}
			PowersCompat.lockGuard(p, ticks);
		} else {
			GUARDS_DOWN.merge(foe, level.getGameTime() + ticks, Math::max);
		}
		foe.stopUsingItem();
	}

	private static void tick(MinecraftServer server) {
		if (GUARDS_DOWN.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Long>> it = GUARDS_DOWN.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Long> entry = it.next();
			LivingEntity foe = entry.getKey();
			if (!foe.isAlive() || foe.isRemoved() || foe.level().getGameTime() >= entry.getValue()) {
				it.remove();
			} else if (foe.isBlocking()) {
				foe.stopUsingItem();
			}
		}
	}

	/** Whether {@code foe} is Stoneborn (Kingdoms' heritage tag): no blow bursts one or takes its head. */
	static boolean stoneborn(LivingEntity foe) {
		return foe.entityTags().contains(com.jaymoskingdoms.Heritage.TAG + "stoneborn");
	}
}
