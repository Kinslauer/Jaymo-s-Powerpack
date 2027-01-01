package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.PowersCompat;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * The parry strike (Andy's pick, 2026-12-17, after his clips: parry, the foe staggers, then the spirit's finishing blow). A
 * keeper whose spirit is out and may strike ({@link SpiritStance#mayStrike}) parries a blow, with a power's own guard
 * ({@link PowersCompat#onParry}) or by Grimsby's parry as the spirit guard comes up ({@link SpiritStance#defend}): the one
 * parried staggers for {@link #STAGGER} ticks, and if the keeper strikes it back within {@link #WINDOW} ticks, their spirit steps out of them whole and strikes it too, for {@link #damage} and no mana.
 * The blow is shown as the spirit's weapon pose ({@link #pose}), so viewers see it step out (client
 * {@code SpiritStepOut}); it lands {@link #LANDS} ticks later, with the blow's wind-up.
 */
public final class SpiritParryStrike {
	/** Ticks the parried foe staggers, and how long after the parry the keeper's own blow calls the spirit's. */
	static final int STAGGER = 25, WINDOW = 30;
	/** Ticks from the spirit's blow being shown to it landing (its quick wind-up and snap). */
	static final int LANDS = 5;
	/** Its damage: a base, and more by spirit level, up to a cap. */
	static final float BASE = 6.0F, PER_LEVEL = 0.25F, CAP = 12.0F;

	/** Who each keeper parried, when, and until when the strike is open (game time). */
	private record Open(int foe, long at, long until) {
	}

	/** A spirit's blow on its way: the foe, and when it lands. */
	private record Pending(ServerPlayer keeper, int foe, long at) {
	}

	private static final Map<UUID, Open> OPEN = new HashMap<>();
	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private SpiritParryStrike() {
	}

	static void register() {
		PowersCompat.onParry(SpiritParryStrike::parried);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer keeper && !level.isClientSide()) {
				struck(keeper, entity);
			}
			return InteractionResult.PASS;
		});
		// (a stroke of Powers' combat mode never goes through the callback above, only the hurt it does; the spirit's own
		// blows are magic, so none of them calls for another)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!OPEN.isEmpty() && source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer keeper) {
				struck(keeper, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(SpiritParryStrike::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			OPEN.remove(handler.player.getUUID());
			PENDING.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OPEN.clear();
			PENDING.clear();
		});
	}

	/** Whether {@code keeper}'s spirit is out and may strike now. */
	private static boolean ready(ServerPlayer keeper) {
		SpiritState state = Spirits.state(keeper);
		return state != null && state.out() && !Grue.born(state) && SpiritStance.mayStrike(keeper, state);
	}

	/** {@code keeper} parried {@code foe}'s blow: it staggers, and the strike is open. */
	static void parried(ServerPlayer keeper, LivingEntity foe) {
		if (foe == null || !foe.isAlive() || !ready(keeper) || !(keeper.level() instanceof ServerLevel level)) {
			return;
		}
		Staggered.stagger(keeper, foe, STAGGER);
		long now = level.getGameTime();
		OPEN.put(keeper.getUUID(), new Open(foe.getId(), now, now + WINDOW));
		level.playSound(null, foe.getX(), foe.getY() + foe.getBbHeight() * 0.5, foe.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F,
			0.7F);
	}

	private static void struck(ServerPlayer keeper, Entity target) {
		Open open = OPEN.get(keeper.getUUID());
		if (open == null || open.foe() != target.getId()) {
			return;
		}
		long now = keeper.level().getGameTime();
		if (now == open.at()) {
			return; // (the hurt a power's parry does by itself, not a blow in answer)
		}
		OPEN.remove(keeper.getUUID());
		if (now > open.until() || !ready(keeper)) {
			return;
		}
		SpiritState state = Spirits.state(keeper);
		Spirits.show(keeper, pose(state.kind()), 0.0, now, false);
		PENDING.put(keeper.getUUID(), new Pending(keeper, target.getId(), now + LANDS));
	}

	private static void tick(MinecraftServer server) {
		if (PENDING.isEmpty() && OPEN.isEmpty()) {
			return;
		}
		for (Iterator<Pending> it = PENDING.values().iterator(); it.hasNext();) {
			Pending p = it.next();
			ServerPlayer keeper = p.keeper();
			if (keeper.isRemoved() || !(keeper.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			if (level.getGameTime() < p.at()) {
				continue;
			}
			it.remove();
			SpiritState state = Spirits.state(keeper);
			if (state != null && state.out() && level.getEntity(p.foe()) instanceof LivingEntity foe && foe.isAlive()
				&& foe.distanceToSqr(keeper) < 6.0 * 6.0) {
				SpiritFoes.strike(level, keeper, foe, damage(state));
			}
		}
		OPEN.values().removeIf(o -> server.overworld().getGameTime() > o.until() + 20L);
	}

	/** The spirit's blow for {@code state}: {@link #BASE} and {@link #PER_LEVEL} a level, at most {@link #CAP}. */
	static float damage(SpiritState state) {
		return Math.min(CAP, BASE + PER_LEVEL * state.level());
	}

	/** The weapon each spirit strikes with: Grimsby's and Thessaly's blade, Varro's spear, Ambrose's hammer, the Quiet One's silent blow. */
	static int pose(int kind) {
		return switch (kind) {
			case Spirits.VARRO -> Poses.SPEAR;
			case Spirits.AMBROSE -> Poses.HAMMER;
			case Spirits.QUIET -> Poses.SILENT;
			default -> Poses.SWORD;
		};
	}
}
