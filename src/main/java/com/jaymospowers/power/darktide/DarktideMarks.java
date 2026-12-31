package com.jaymospowers.power.darktide;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.Swing;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Ink marks and the cuts that land late (stylish combat patch 5, picks {@code dt-late-cuts} and {@code dt-three-arms}):
 * <ul>
 * <li><b>Marks</b>: each blow of a Darktide user's string with a katana (the string's blows, not the keyed moves) leaves
 * a thin dark line on the foe, up to {@link #MOST} on one, each holding {@link #SHARE} of that blow. They fade
 * {@link #FADE_TICKS} after the last one is cut. The Maelstrom's trident leaves them too ({@link #mark}).</li>
 * <li><b>Sheathing</b>: raising the guard ({@code DarktideGuard#setGuard}) opens every mark you left on foes within
 * {@link #SHEATHE_REACH} (any blade, or the Maelstrom's trident), one after another ({@link #OPEN_EVERY} ticks apart), each a cut for what it holds and a burst of
 * ink.</li>
 * <li><b>Murky bursts</b> (Andy: "Gedan deepens ink bursts causing explosions of murky water if an enemy has marks and is
 * caught in Stillwater"): a marked foe that Gedan's Stillwater cuts bursts in murky water, hurting it and everyone within
 * {@link #BURST_RADIUS} for {@link #BURST_FACTOR} times what its marks held ({@link #burst}).</li>
 * <li><b>The tide fists</b> (Tide Arms' third set): the string's fourth blow with them throws the foe up into an air
 * combo ({@code AirCombo#launcher}).</li>
 * </ul>
 */
final class DarktideMarks {
	// ===== the knobs ================================================================================================
	static final int MOST = 6;
	static final float SHARE = 0.35F;
	static final int FADE_TICKS = 80;
	static final double SHEATHE_REACH = 16.0;
	static final int OPEN_EVERY = 2;
	static final double BURST_RADIUS = 2.5;
	static final float BURST_FACTOR = 1.5F;
	/** Murky water: green-brown, darker than the tide's own. */
	static final int MURK = 0x23312A;
	// ================================================================================================================

	/** The marks on one foe: whose, how much each holds, and when the last was cut. */
	private static final class Marked {
		final UUID owner;
		final ServerLevel level;
		final List<Float> shares = new ArrayList<>();
		long last;

		Marked(UUID owner, ServerLevel level) {
			this.owner = owner;
			this.level = level;
		}
	}

	/** A mark opening: whose, on which foe, for how much, and when. */
	private record Opening(UUID owner, ServerLevel level, int foe, float share, long at) {
	}

	private static final Map<LivingEntity, Marked> MARKS = new HashMap<>();
	private static final ArrayDeque<Opening> OPENINGS = new ArrayDeque<>();
	/** While a mark opens or bursts: its own cut leaves no mark. */
	private static boolean opening;

	private DarktideMarks() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(DarktideMarks::afterDamage);
		ServerTickEvents.END_SERVER_TICK.register(DarktideMarks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MARKS.clear();
			OPENINGS.clear();
		});
	}

	private static void afterDamage(LivingEntity entity, DamageSource source, float base, float taken, boolean blocked) {
		// Maelstrom mode: the trident's hits, in hand or thrown, mark and keep the mode going
		if (!opening && taken > 0.0F && source.getEntity() instanceof ServerPlayer wielder && entity != wielder && DarktideMaelstrom.inMode(wielder)
			&& (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.ThrownTrident
				|| source.getDirectEntity() == wielder && wielder.getMainHandItem().is(net.minecraft.world.item.Items.TRIDENT))) {
			mark(wielder, entity, taken * SHARE);
			DarktideMaelstrom.extend(wielder);
			return;
		}
		if (opening || taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player
			|| !source.is(DamageTypes.PLAYER_ATTACK) || entity == player || !DarktidePower.has(player) || DarktideMove.current(player) != null) {
			return;
		}
		if (DarktideWeapons.isKatana(player.getMainHandItem())) {
			mark(player, entity, taken * SHARE);
		} else if (DarktidePower.live(player).arms == DarktideState.ARMS_FISTS && Swing.beat(player) >= 4
			&& entity.isAlive()) {
			AirFight.launchFromHit(player, entity);
			DarktideLooks.ink(player.level(), entity.position().add(0.0, 0.4, 0.0), 12, 0.35);
			player.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 1.3F);
		}
	}

	/** {@code player} leaves an ink mark on {@code foe} holding {@code share} damage (up to {@link #MOST} on one foe). */
	static void mark(ServerPlayer player, LivingEntity foe, float share) {
		if (!(player.level() instanceof ServerLevel level) || !foe.isAlive()) {
			return;
		}
		Marked marked = MARKS.get(foe);
		if (marked == null || !marked.owner.equals(player.getUUID())) {
			marked = new Marked(player.getUUID(), level);
			MARKS.put(foe, marked);
		}
		marked.last = level.getGameTime();
		if (marked.shares.size() >= MOST) {
			return;
		}
		marked.shares.add(share * DarktideStillness.markFactor(player));
		// a thin dark line across it
		Vec3 at = foe.position().add(0.0, foe.getBbHeight() * (0.35 + 0.1 * marked.shares.size()), 0.0);
		DarktideLooks.cut(level, player.position(), at, foe.getBbWidth() + 0.6, 0.06F, DarktideLooks.INK);
	}

	/** Whether {@code foe} carries marks of {@code player}'s. */
	static boolean marked(ServerPlayer player, LivingEntity foe) {
		Marked marked = MARKS.get(foe);
		return marked != null && marked.owner.equals(player.getUUID()) && !marked.shares.isEmpty();
	}

	/** {@code player} raised the guard: every mark they left nearby opens, one after another. */
	static void sheathe(ServerPlayer player) {
		long at = player.level().getGameTime() + 1;
		AABB near = player.getBoundingBox().inflate(SHEATHE_REACH);
		for (Iterator<Map.Entry<LivingEntity, Marked>> it = MARKS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<LivingEntity, Marked> entry = it.next();
			Marked marked = entry.getValue();
			LivingEntity foe = entry.getKey();
			if (!marked.owner.equals(player.getUUID()) || marked.level != player.level() || !near.intersects(foe.getBoundingBox())) {
				continue;
			}
			it.remove();
			for (float share : marked.shares) {
				OPENINGS.add(new Opening(marked.owner, marked.level, foe.getId(), share, at));
				at += OPEN_EVERY;
			}
		}
		if (!OPENINGS.isEmpty()) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.9F, 1.4F);
		}
	}

	/**
	 * Gedan cut {@code target} in Stillwater: if it bears {@code player}'s marks they burst in murky water, on it and
	 * everyone near, for {@link #BURST_FACTOR} times what they held. True when it burst.
	 */
	static boolean burst(ServerPlayer player, LivingEntity target) {
		Marked marked = MARKS.get(target);
		if (marked == null || !marked.owner.equals(player.getUUID()) || marked.shares.isEmpty()) {
			return false;
		}
		MARKS.remove(target);
		float held = 0.0F;
		for (float share : marked.shares) {
			held += share;
		}
		ServerLevel level = player.level();
		Vec3 at = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
		MagicFx.blast(level, at, (float)BURST_RADIUS, MURK);
		DarktideLooks.ink(level, at, 24, BURST_RADIUS * 0.4);
		level.sendParticles(MagicFx.mote(DarktideLooks.DROP, 0.9F), at.x, at.y, at.z, 18, 0.6, 0.5, 0.6, 0.2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.2F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
		opening = true;
		try {
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BURST_RADIUS),
				e -> e.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(player, e) && e.position().distanceTo(target.position()) <= BURST_RADIUS)) {
				DarktideMoves.hit(player, near, held * BURST_FACTOR);
			}
		} finally {
			opening = false;
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!MARKS.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, Marked>> it = MARKS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<LivingEntity, Marked> entry = it.next();
				LivingEntity foe = entry.getKey();
				Marked marked = entry.getValue();
				long now = marked.level.getGameTime();
				if (!foe.isAlive() || foe.isRemoved() || now - marked.last > FADE_TICKS) {
					it.remove();
					continue;
				}
				if (now % 10 == 0) {
					// the lines weep ink while they last
					DarktideLooks.ink(marked.level, foe.position().add(0.0, foe.getBbHeight() * 0.55, 0.0), marked.shares.size(), foe.getBbWidth() * 0.3);
				}
			}
		}
		while (!OPENINGS.isEmpty()) {
			Opening next = OPENINGS.peekFirst();
			if (next.level.getGameTime() < next.at) {
				break;
			}
			OPENINGS.pollFirst();
			open(server, next);
		}
	}

	private static void open(MinecraftServer server, Opening opening) {
		ServerPlayer player = server.getPlayerList().getPlayer(opening.owner);
		if (player == null || player.level() != opening.level || !(opening.level.getEntity(opening.foe) instanceof LivingEntity foe) || !foe.isAlive()) {
			return;
		}
		Vec3 at = foe.position().add(0.0, foe.getBbHeight() * 0.55, 0.0);
		DarktideMarks.opening = true;
		try {
			DarktideMoves.hit(player, foe, opening.share);
		} finally {
			DarktideMarks.opening = false;
		}
		DarktideLooks.cut(opening.level, player.position(), at, foe.getBbWidth() + 1.2, DarktideLooks.KNIFE_STROKE, DarktideLooks.PALE);
		DarktideLooks.ink(opening.level, at, 10, 0.3);
		opening.level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.3F + opening.level.getRandom().nextFloat() * 0.3F);
	}
}
