package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.nightforms.NightForms;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The bat cloud. Andy (2026-12-02): "vamp dodge roll, should be a bat cloud once unlocked, the dash remains." A full vampire
 * who has learned a bat gift (the Bat shape or the Batstep, {@link BloodPage.Gift}) no longer tumbles when the Dodge key is
 * held into a roll (Powers' {@code Dodge}): they burst into bats where they stood, are carried along the roll's way as a
 * cloud of them (a blow that finds the cloud still lands), and come together again at its end. The tap's dash is untouched.
 * <p>Powers asks {@link #roll} (by reflection) as the roll starts and keeps its own movement and timing; here is only the
 * body: it's hidden for every client while {@link #CLOUD} lasts (the client's {@code NightFormsClient#shaped}), bats burst out
 * where it went and where it comes back ({@link NightForms#burst}), and a red-black haze with bat wings in it trails along.
 */
public final class BatCloud {
	/** The game time the cloud lasts until, on a player in one: told to everyone, not saved. */
	public static final AttachmentType<Long> CLOUD = AttachmentRegistry.create(JaymosKingdoms.id("bat_cloud"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** The haze's colour (the mist's red-black). */
	static final int HAZE = 0x2A0A12;

	/** Who is a cloud now, and until when (server). */
	private static final Map<UUID, Long> ACTIVE = new HashMap<>();

	private BatCloud() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BatCloud::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE.clear());
	}

	/** Whether {@code player}'s held dodge is a bat cloud: a full vampire with the Bat shape or the Batstep learned, in no shape now. */
	public static boolean unlocked(Player player) {
		if (!VampireBlood.full(player) || !NightForms.form(player).isEmpty()) {
			return false;
		}
		BloodPage.Blood b = BloodPage.of(player);
		return b != null && (b.knows(BloodPage.Gift.BAT) || b.knows(BloodPage.Gift.BATSTEP));
	}

	/** Whether {@code e} is a cloud of bats now (either side). */
	public static boolean clouded(Entity e) {
		Long until = e.getAttached(CLOUD);
		return until != null && e.level().getGameTime() < until;
	}

	/**
	 * Powers' roll is starting for {@code player}, lasting {@code ticks}: if their roll is a bat cloud, it becomes one now and
	 * this answers true (Powers then keeps blows off them for all of it); false, and nothing done, for anyone else.
	 */
	public static boolean roll(ServerPlayer player, int ticks) {
		if (!unlocked(player) || PowersCompat.snuffed(player) || player.isPassenger()) {
			return false;
		}
		ServerLevel level = player.level();
		long until = level.getGameTime() + ticks;
		ACTIVE.put(player.getUUID(), until);
		player.setAttached(CLOUD, until);
		Vec3 at = player.position().add(0.0, 1.0, 0.0);
		NightForms.burst(level, player, at);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BAT_TAKEOFF, SoundSource.PLAYERS, 1.2F, 1.1F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Long> e : new java.util.ArrayList<>(ACTIVE.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				ACTIVE.remove(e.getKey());
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			Vec3 at = player.position().add(0.0, 0.9, 0.0);
			if (now >= e.getValue() || !player.isAlive()) {
				ACTIVE.remove(e.getKey());
				player.removeAttached(CLOUD);
				if (player.isAlive()) {
					// together again: the last of the bats break off where they settle
					NightForms.burst(level, player, at);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.BAT_AMBIENT, SoundSource.PLAYERS, 0.8F, 0.9F);
				}
				continue;
			}
			// the cloud on its way: a haze, wingbeats in it
			level.sendParticles(Fx.miasma(HAZE, 1.3F), at.x, at.y, at.z, 6, 0.35, 0.5, 0.35, 0.02);
			level.sendParticles(Fx.mote(NightForms.BLOOD, 0.6F), at.x, at.y, at.z, 2, 0.3, 0.4, 0.3, 0.01);
			if (now % 4 == 0) {
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BAT_AMBIENT, SoundSource.PLAYERS, 0.35F, 1.3F);
			}
		}
	}
}
