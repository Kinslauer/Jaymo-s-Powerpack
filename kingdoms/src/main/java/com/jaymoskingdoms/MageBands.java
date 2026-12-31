package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.HeldFast;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The binding bands (Black Panther port, row A16; Andy, 2026-11-27: "yes for mages, because i dont think they have a way to
 * fly"). Ported in idea from the Black Panther Mod's crimson bands ({@code DoctorStrangeAbilities#cyttorak}, Riley, CC0 1.0,
 * {@code licenses/black-panther-mod/}); the name, look and rules are ours.
 * <p>
 * A Mage's spell, learned from a scroll like any other ({@link NewSpells}). Cast at the foe you look at (within
 * {@link #REACH}), rings of crimson light close round it and hold it where it stands ({@link HeldFast}: no moving, no blows,
 * no shots), until they wear thin. It is a hold of the body, not of the mind, so unlike the Hold spell ({@link MindSpells})
 * it takes beasts and monsters as well as people, needs no concentration, and the bigger the body the sooner it breaks
 * ({@link #ticks}). What nothing can hold ({@link HeldFast#immune}), and a great foe's first shrug ({@link Legendary}), it
 * doesn't take. It is a hold, not a shot: nothing flies, and it does no harm of its own.
 */
public final class MageBands {
	/** The spell's id. */
	public static final String SPELL = "binding_bands";
	/** Mana and the wait after a staff cast (ticks). */
	static final float COST = 20.0F;
	static final int COOLDOWN = 20 * 20;
	/** What a court wizard asks a Mage for a scroll of it (emeralds' worth). */
	static final int SCROLL_EMERALDS = 8;
	/** How far the caster can bind (blocks). */
	static final double REACH = 24.0;
	/** How long the bands hold a person-sized body (ticks), before the caster's power scales it. */
	static final int HOLD_TICKS = 20 * 5;
	/** A body's bulk (width x width x height, a person is about 0.65) past which the hold is cut, and the least it holds. */
	static final double BULK_FREE = 1.0;
	static final int LEAST_TICKS = 20;
	/** The bands' crimson, and how often the rings are drawn round a bound body (ticks). */
	static final int CRIMSON = 0xC8202E, CRIMSON_LIGHT = 0xFF5A4A;
	static final int RING_EVERY = 8;

	/** Who is bound now, and until when (game time). */
	private static final Map<LivingEntity, Long> BOUND = new WeakHashMap<>();

	private MageBands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MageBands::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> BOUND.clear());
	}

	/** Casts the bands for {@code player}: true if it took (a foe was in sight). */
	static boolean cast(ServerLevel level, Player player, float power) {
		LivingEntity target = Arcana.sighted(player);
		if (target == null || target == player || target.distanceTo(player) > REACH) {
			return false;
		}
		Vec3 from = player.getEyePosition().add(0.0, -0.3, 0.0);
		Fx.beam(level, from, target.getBoundingBox().getCenter(), 0.1F, CRIMSON, 8);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
		int ticks = ticks(target, power);
		if (HeldFast.immune(target) || !HeldFast.hold(target, ticks)) {
			MindSpells.shrugged(level, target);
			return true;
		}
		BOUND.put(target, level.getGameTime() + ticks);
		rings(level, target, 1.0F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9F, 0.6F);
		return true;
	}

	/** How long the bands hold {@code target}: a little longer for a stronger caster, much shorter for a big body. */
	static int ticks(LivingEntity target, float power) {
		AABB box = target.getBoundingBox();
		double bulk = box.getXsize() * box.getZsize() * box.getYsize();
		double cut = bulk <= BULK_FREE ? 1.0 : Math.max(0.2, BULK_FREE / bulk);
		return Math.max(LEAST_TICKS, (int)Math.round(HOLD_TICKS * power * cut));
	}

	/** Whether {@code who} is held by the bands just now. */
	public static boolean bound(LivingEntity who) {
		Long until = BOUND.get(who);
		return until != null && who.level().getGameTime() < until && HeldFast.locked(who);
	}

	private static void tick(MinecraftServer server) {
		if (BOUND.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<LivingEntity, Long>> it = BOUND.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Long> e = it.next();
			LivingEntity who = e.getKey();
			if (!who.isAlive() || !(who.level() instanceof ServerLevel level) || !bound(who)) {
				if (who.isAlive() && who.level() instanceof ServerLevel level) {
					// the bands snap: a burst of red where they were
					Fx.blast(level, who.getBoundingBox().getCenter(), 0.6F, CRIMSON_LIGHT);
					level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.1F);
				}
				it.remove();
				continue;
			}
			// held where it stands, not floated: it may still fall
			Vec3 v = who.getDeltaMovement();
			who.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
			if ((level.getGameTime() + who.getId()) % RING_EVERY == 0L) {
				rings(level, who, 0.6F);
			}
		}
	}

	/** Three crimson rings round {@code who}: at the knees, the waist and the chest. */
	private static void rings(ServerLevel level, LivingEntity who, float bright) {
		double h = who.getBbHeight();
		float size = (float)Math.max(0.6, who.getBbWidth() * 0.9);
		for (double at : new double[] {0.25, 0.5, 0.75}) {
			Fx.ring(level, who.position().add(0.0, h * at, 0.0), size, bright >= 1.0F ? CRIMSON_LIGHT : CRIMSON);
		}
	}
}
