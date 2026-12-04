package com.jaymospowers.power.zfighter;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fusing with your master, the story of it (Z Fighter beat sheet M6). The first time a master answers your dance he
 * hesitates and says what it means to him, and the camera goes once round the two of you. While you're one, his voice
 * calls short lines when something's worth calling (a foe behind you, a big blow coming, your health low), no more than
 * one every {@link #CALL_EVERY} ticks. After, he remembers the fight: he says so when he's set down, and greets you
 * with it next time.
 */
public final class ZFighterMasterVoice {
	static final int CALL_EVERY = 20 * 10;
	static final double BEHIND_NEAR = 6.0, BIG_NEAR = 10.0;
	static final float LOW = 0.3F, CLOSE = 0.2F, BIG_FOE = 100.0F;
	static final int VOICE_COLOR = 0x9FE3FF;
	/** How many days the fight stays fresh for his greeting. */
	static final long FRESH_DAYS = 3L;

	/** What the fight held, while it's on. */
	private static final class Fight {
		int kills;
		float biggest;
		@Nullable Component biggestName;
		boolean close;
		long lastCall = -1000L;
		long bigAt = -1000L;
	}

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();

	private ZFighterMasterVoice() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterMasterVoice::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player) {
				Fight f = FIGHTS.get(player.getUUID());
				if (f != null) {
					f.kills++;
					if (entity.getMaxHealth() > f.biggest) {
						f.biggest = entity.getMaxHealth();
						f.biggestName = entity.getDisplayName();
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> FIGHTS.clear());
	}

	/** Whether {@code player} has fused with {@code master} before. */
	static boolean fusedBefore(ServerPlayer player, UUID master) {
		CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
		return tag != null && tag.getBooleanOr("fused." + master, false);
	}

	/** {@code master} answers the dance: the first time, he hesitates, and the camera takes in the two of you. */
	static void answers(ServerPlayer player, LivingEntity master) {
		if (fusedBefore(player, master.getUUID())) {
			return;
		}
		CompoundTag tag = ZFighterMasterWays.ways(player);
		tag.putBoolean("fused." + master.getUUID(), true);
		ZFighterMasterWays.keep(player, tag);
		ZFighterTales.tell(player, master, Component.translatable("voice.jaymospowers.hesitate"));
		Vec3 mid = player.position().add(master.position()).scale(0.5).add(0.0, 1.0, 0.0);
		ZFighterScenes.orbit(player, mid, 5.0F);
	}

	/** The two are one: his voice is with you for the fight. */
	static void fused(ServerPlayer player) {
		FIGHTS.put(player.getUUID(), new Fight());
	}

	/** (From the attack tells) a heavy blow is winding up at {@code at}. */
	public static void heavy(ServerLevel level, Vec3 at) {
		for (ServerPlayer player : level.players()) {
			Fight f = FIGHTS.get(player.getUUID());
			if (f != null && player.position().distanceTo(at) <= BIG_NEAR) {
				f.bigAt = level.getGameTime();
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0 || FIGHTS.isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Fight f = FIGHTS.get(player.getUUID());
			if (f == null) {
				continue;
			}
			ZFighterFusion.Fused fused = ZFighterFusion.of(player);
			if (fused == null || fused.kind != ZFighterFusion.Kind.MASTER) {
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			float share = player.getHealth() / player.getMaxHealth();
			if (share < CLOSE) {
				f.close = true;
			}
			if (now - f.lastCall < CALL_EVERY) {
				continue;
			}
			String line = null;
			if (now - f.bigAt <= 15) {
				line = "big";
			} else if (behind(player)) {
				line = "behind";
			} else if (share < LOW) {
				line = "low";
			}
			if (line != null) {
				f.lastCall = now;
				player.sendOverlayMessage(Component.translatable("voice.jaymospowers.call." + line).withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 0.8F);
			}
		}
	}

	/** A foe after you, close, behind you. */
	private static boolean behind(ServerPlayer player) {
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(BEHIND_NEAR), m -> m.isAlive() && m.getTarget() == player)) {
			Vec3 to = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(look) < -0.4) {
				return true;
			}
		}
		return false;
	}

	/** He's set down after the fusion: he says what he remembers of the fight, and keeps it to greet you with. */
	static void after(ServerPlayer player, LivingEntity master) {
		Fight f = FIGHTS.remove(player.getUUID());
		if (f == null) {
			return;
		}
		String kind;
		Component line;
		if (f.biggestName != null && f.biggest >= BIG_FOE) {
			kind = "big";
			line = Component.translatable("voice.jaymospowers.after.big", f.biggestName);
		} else if (f.close) {
			kind = "close";
			line = Component.translatable("voice.jaymospowers.after.close");
		} else if (f.kills > 0) {
			kind = "kills";
			line = Component.translatable("voice.jaymospowers.after.kills", f.kills);
		} else {
			kind = "quiet";
			line = Component.translatable("voice.jaymospowers.after.quiet");
		}
		ZFighterTales.tell(player, master, line);
		CompoundTag tag = ZFighterMasterWays.ways(player);
		tag.putString("fight." + master.getUUID(), kind);
		tag.putLong("fightDay." + master.getUUID(), ZFighterMasterWays.day(player));
		ZFighterMasterWays.keep(player, tag);
	}

	/** The greeting (a lang key's last part) {@code master} has for the fight you shared, once, while it's fresh; or null. */
	static @Nullable String greeting(ServerPlayer player, LivingEntity master) {
		CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
		String key = "fight." + master.getUUID();
		if (tag == null || !tag.contains(key)) {
			return null;
		}
		String kind = tag.getStringOr(key, "");
		long day = tag.getLongOr("fightDay." + master.getUUID(), 0L);
		CompoundTag kept = ZFighterMasterWays.ways(player);
		kept.remove(key);
		kept.remove("fightDay." + master.getUUID());
		ZFighterMasterWays.keep(player, kept);
		return ZFighterMasterWays.day(player) - day <= FRESH_DAYS ? "greet_fought_" + kind : null;
	}
}
