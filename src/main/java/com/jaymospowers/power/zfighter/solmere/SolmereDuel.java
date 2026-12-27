package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The duel that earns a visitor the right to stay on Solmere (Andy, 2026-12-23: "beat one of their warriors in a fair duel").
 * Asked for in talk ({@link SolmereTalk}), a warrior goes ahead to open ground, waits for the visitor there, and after a count
 * of three they fight. The warrior yields at a fifth of their health; a visitor brought to a fifth of theirs has lost, is let
 * live and may ask again the next day. It is fair or it is lost: anyone else hurting the warrior, or the visitor leaving the
 * ground, ends it, and helpers are set upon. Nobody dies of it. One who has come to test a player's arms ({@link SolmereTesters})
 * fights them the same way, for the arms and not for leave to stay.
 */
final class SolmereDuel {
	/** Either yields at this share of their health. */
	static final float YIELDS = 0.2F;
	/** The ground: how far off it may be, how even it must be (blocks) this far round, and how far off it a fighter may go. */
	static final int GROUND_SEEK = 56, GROUND_ROUND = 9, GROUND_EVEN = 3;
	static final double GROUND_LEAVE = 56.0, GROUND_THERE = 7.0;
	/** A visitor who doesn't come to the ground in this long isn't waited for; the count; the wait after losing (ticks). */
	static final int WAITS = 2400, COUNT = 60;
	static final long AGAIN = 24000L;

	/** On a player: when they may ask for a duel again (game time). */
	static final AttachmentType<Long> NEXT = AttachmentRegistry.create(JaymosPowers.id("solmere_duel_next"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	private static final class Duel {
		final ServerLevel level;
		final PathfinderMob warrior;
		final BlockPos ground;
		final long asked;
		/** When the blows start (0: still on the way to the ground). */
		long begins;
		int said = 4;
		/** Not for leave to stay: the warrior came to test them. */
		final boolean test;

		Duel(ServerLevel level, PathfinderMob warrior, BlockPos ground, long asked, boolean test) {
			this.test = test;
			this.level = level;
			this.warrior = warrior;
			this.ground = ground;
			this.asked = asked;
		}
	}

	private static final Map<UUID, Duel> DUELS = new HashMap<>();

	private SolmereDuel() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereDuel::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DUELS.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SolmereDuel::allowDamage);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !stays(entity));
	}

	// ---- asked ----------------------------------------------------------------------------------------------------------

	/** Whether {@code player} may ask {@code warrior} for a duel now. */
	static boolean mayAsk(ServerPlayer player, LivingEntity warrior) {
		return Solmeri.standing(warrior) == Solmeri.WARRIOR && !Solmeri.sails(warrior) && !SolmereVisitors.of(player).earned() && !SolmereThrone.holds(player) && !SolmereVisitors.crossed(player)
			&& !DUELS.containsKey(player.getUUID()) && !dueling(warrior) && player.level().getGameTime() >= player.getAttachedOrElse(NEXT, 0L);
	}

	static void begin(ServerPlayer player, PathfinderMob warrior) {
		if (mayAsk(player, warrior)) {
			ServerLevel level = player.level();
			DUELS.put(player.getUUID(), new Duel(level, warrior, ground(level, warrior.blockPosition()), level.getGameTime(), false));
		}
	}

	/** {@code player} takes up {@code warrior}, who came to test them; false if either is in a duel already. */
	static boolean test(ServerPlayer player, PathfinderMob warrior) {
		if (DUELS.containsKey(player.getUUID()) || dueling(warrior)) {
			return false;
		}
		ServerLevel level = player.level();
		DUELS.put(player.getUUID(), new Duel(level, warrior, ground(level, warrior.blockPosition()), level.getGameTime(), true));
		return true;
	}

	/** Open, even ground under the sky near {@code from}, or where they stand if there is none. */
	private static BlockPos ground(ServerLevel level, BlockPos from) {
		BlockPos best = from;
		double bestD = Double.MAX_VALUE;
		for (int dx = -GROUND_SEEK; dx <= GROUND_SEEK; dx += 8) {
			for (int dz = -GROUND_SEEK; dz <= GROUND_SEEK; dz += 8) {
				int x = from.getX() + dx, z = from.getZ() + dz;
				double d = dx * dx + dz * dz;
				if (d >= bestD || SolmereVisitors.inCastle(new BlockPos(x, 100, z)) || !level.hasChunk(x >> 4, z >> 4)) {
					continue;
				}
				int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
				boolean dry = true;
				for (int i = -GROUND_ROUND; i <= GROUND_ROUND && dry; i += 3) {
					for (int k = -GROUND_ROUND; k <= GROUND_ROUND && dry; k += 3) {
						if (!level.hasChunk(x + i >> 4, z + k >> 4)) {
							dry = false;
							break;
						}
						int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + i, z + k);
						low = Math.min(low, h);
						high = Math.max(high, h);
						dry = high - low <= GROUND_EVEN && level.getFluidState(new BlockPos(x + i, h - 1, z + k)).isEmpty();
					}
				}
				if (dry) {
					bestD = d;
					best = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				}
			}
		}
		return best;
	}

	// ---- the duel ---------------------------------------------------------------------------------------------------------

	static boolean dueling(Entity mob) {
		for (Duel d : DUELS.values()) {
			if (d.warrior == mob) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable UUID opponent(Entity mob) {
		for (Map.Entry<UUID, Duel> e : DUELS.entrySet()) {
			if (e.getValue().warrior == mob) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Whether {@code player} may strike {@code victim}: the warrior they duel, once it has begun. */
	static boolean allowed(ServerPlayer player, LivingEntity victim) {
		Duel d = DUELS.get(player.getUUID());
		return d != null && d.warrior == victim;
	}

	/** The one {@code warrior} duels, once the count is done. */
	static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob warrior) {
		UUID id = opponent(warrior);
		Duel d = id == null ? null : DUELS.get(id);
		return d != null && d.begins > 0L && level.getGameTime() >= d.begins ? level.getPlayerByUUID(id) : null;
	}

	/** Whether {@code warrior} is on the way to the ground, or waiting there. */
	static boolean leads(ServerLevel level, PathfinderMob warrior, long now) {
		UUID id = opponent(warrior);
		Duel d = id == null ? null : DUELS.get(id);
		if (d == null) {
			return false;
		}
		Vec3 at = Vec3.atBottomCenterOf(d.ground);
		if (warrior.distanceToSqr(at) > 9.0) {
			if (!warrior.getNavigation().moveTo(at.x, at.y, at.z, 0.9) || now - d.asked > 200L) {
				Brawl.flyOver(warrior, at, Solmeri.STEP + 4);
			}
		} else if (level.getPlayerByUUID(id) instanceof ServerPlayer player) {
			warrior.getNavigation().stop();
			warrior.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (DUELS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Duel> e : new ArrayList<>(DUELS.entrySet())) {
			Duel d = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			long now = d.level.getGameTime();
			if (player == null || !player.isAlive() || player.level() != d.level || d.warrior.isRemoved() || !d.warrior.isAlive()) {
				over(e.getKey(), d);
				if (player != null && d.begins > 0L && !d.test) {
					player.setAttached(NEXT, now + AGAIN);
				}
				continue;
			}
			Vec3 at = Vec3.atBottomCenterOf(d.ground);
			if (d.begins == 0L) {
				if (now - d.asked > WAITS) {
					over(e.getKey(), d);
					if (d.test) {
						SolmereTesters.after(player, SolmereTesters.AWAY);
					}
					Solmeri.say(d.warrior, Solmeri.line(d.warrior, "duel.tired", 2));
				} else if (d.warrior.distanceToSqr(at) < 16.0 && player.distanceTo(d.warrior) < GROUND_THERE) {
					d.begins = now + COUNT;
					Solmeri.say(d.warrior, Solmeri.line(d.warrior, "duel.ready", 2));
				}
				continue;
			}
			if (now < d.begins) {
				int left = (int)((d.begins - now + 19) / 20);
				if (left < d.said) {
					d.said = left;
					player.sendOverlayMessage(Component.literal(Integer.toString(left)));
					d.level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
				}
				continue;
			}
			if (player.position().multiply(1.0, 0.0, 1.0).distanceTo(at.multiply(1.0, 0.0, 1.0)) > GROUND_LEAVE) {
				lost(player, d, "duel.left");
			} else if (d.warrior.getHealth() <= d.warrior.getMaxHealth() * YIELDS) {
				won(player, d);
			} else if (player.getHealth() <= player.getMaxHealth() * YIELDS) {
				lost(player, d, "duel.lost");
			}
		}
	}

	/** Out of a duel: neither is after the other for it. */
	private static void over(UUID player, Duel d) {
		DUELS.remove(player);
		d.warrior.setTarget(null);
		d.warrior.setLastHurtByMob(null);
		ZFighterStrings.release(d.warrior);
		if (d.test) {
			SolmereTesters.over(d.warrior);
		}
	}

	private static void won(ServerPlayer player, Duel d) {
		over(player.getUUID(), d);
		if (d.test) {
			SolmereArms.won(player, d.warrior);
			Solmeri.say(d.warrior, SolmereTesters.ends(d.warrior, true, SolmereTesters.after(player, SolmereTesters.WON)));
			return;
		}
		SolmereVisitors.earn(player);
		SolmereArms.won(player, d.warrior);
		Solmeri.say(d.warrior, Solmeri.line(d.warrior, "duel.won", 2));
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.earned"));
		d.level.playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F, 0.9F);
	}

	private static void lost(ServerPlayer player, Duel d, String line) {
		over(player.getUUID(), d);
		if (d.test) {
			if (!line.equals("duel.foul")) {
				SolmereArms.setBack(player);
				SolmereArms.glint(d.warrior);
			}
			int bouts = SolmereTesters.after(player, line.equals("duel.lost") ? SolmereTesters.LOST : line.equals("duel.foul") ? SolmereTesters.FOUL : SolmereTesters.LEFT_IT);
			Solmeri.say(d.warrior, line.equals("duel.lost") ? SolmereTesters.ends(d.warrior, false, bouts) : Solmeri.line(d.warrior, line, 2));
			return;
		}
		player.setAttached(NEXT, d.level.getGameTime() + AGAIN);
		Solmeri.say(d.warrior, Solmeri.line(d.warrior, line, 2));
		if (line.equals("duel.lost")) {
			SolmereArms.glint(d.warrior);
		}
	}

	/** {@code player} crossed the Solmeri some other way: no duel any more. */
	static void broken(ServerPlayer player) {
		Duel d = DUELS.get(player.getUUID());
		if (d != null) {
			over(player.getUUID(), d);
			if (!d.test) {
				player.setAttached(NEXT, d.level.getGameTime() + AGAIN);
			}
		}
	}

	// ---- fair -------------------------------------------------------------------------------------------------------------

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (DUELS.isEmpty() || amount <= 0.0F) {
			return true;
		}
		Entity by = source.getEntity();
		UUID id = opponent(victim);
		if (id != null) {
			Duel d = DUELS.get(id);
			if (by == null) {
				return true;
			}
			if (d.test && !by.getUUID().equals(id) && !(by instanceof ServerPlayer)) {
				// (out in the wide world anything may blunder in: it does no harm, and costs nobody the duel)
				return false;
			}
			if (!by.getUUID().equals(id)) {
				// a helper: it isn't fair any more, and it is the helper they go for
				ServerPlayer player = d.level.getServer().getPlayerList().getPlayer(id);
				if (player != null) {
					lost(player, d, "duel.foul");
				}
				if (by instanceof ServerPlayer helper) {
					SolmereVisitors.cross(helper, "struck");
				}
				return true;
			}
			// (no blows before the count is done)
			return d.begins > 0L && d.level.getGameTime() >= d.begins;
		}
		// the visitor in it: only the warrior's blows, and the world's
		Duel d = victim instanceof ServerPlayer ? DUELS.get(victim.getUUID()) : null;
		return d == null || !Solmeri.is(by) || by == d.warrior;
	}

	/** One in a duel about to die of it: held at a yield instead (the tick ends the duel). */
	private static boolean stays(LivingEntity entity) {
		UUID id = opponent(entity);
		Duel d = id != null ? DUELS.get(id) : entity instanceof ServerPlayer ? DUELS.get(entity.getUUID()) : null;
		if (d == null || d.begins == 0L) {
			return false;
		}
		entity.setHealth(Math.max(1.0F, entity.getMaxHealth() * YIELDS));
		return true;
	}
}
