package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.wounds.Bleeding;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The Helm's blood sense (Black Panther port, row A2): switched on from the Rig menu (Helm and Core), every creature within
 * {@link #RANGE} blocks that is hurt and has blood to spill ({@link BladeBlood#bleeds}), or is bleeding ({@link Bleeding}),
 * pulses through walls on the wearer's screen (the client's {@code RigScanClient}), until the wound closes. It follows blood,
 * not sound, so it isn't the blind's devout sight. It draws a little charge while it's on, like night vision.
 */
public final class RigSenses {
	/** The sense is on (synced to the wearer, for the menu). */
	public static final AttachmentType<Boolean> BLOOD = AttachmentRegistry.create(JaymosPowers.id("rig_blood_sense"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** How far it follows blood (blocks), how often it looks (ticks), the most it marks. */
	static final double RANGE = 24.0;
	static final int EVERY = 10, MAX = 48;
	/** Its draw: this much charge every {@link #DRAIN_EVERY} ticks. */
	static final int COST = 1, DRAIN_EVERY = 20;

	private RigSenses() {
	}

	public static boolean blood(Player player) {
		return Boolean.TRUE.equals(player.getAttached(BLOOD));
	}

	/** The menu's Blood Sense: on or off. */
	static void toggle(ServerPlayer player) {
		if (!Rig.wears(player, Rig.Piece.HELM) || Rig.core(player).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.night_needs"));
			return;
		}
		boolean on = !blood(player);
		if (on) {
			player.setAttached(BLOOD, true);
		} else {
			off(player);
		}
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.4F,
			on ? 1.5F : 1.0F);
	}

	private static void off(ServerPlayer player) {
		player.removeAttached(BLOOD);
		if (ServerPlayNetworking.canSend(player, RigNet.Bleeders.TYPE)) {
			ServerPlayNetworking.send(player, new RigNet.Bleeders(List.of()));
		}
	}

	/** Every tick, for everyone. */
	static void tick(ServerPlayer player) {
		if (!blood(player)) {
			return;
		}
		if (!Rig.wears(player, Rig.Piece.HELM) || Rig.core(player).isEmpty() || player.isSpectator()) {
			off(player);
			return;
		}
		if (player.tickCount % DRAIN_EVERY == 0 && !Rig.spend(player, COST)) {
			off(player);
			RigMind.empty(player);
			return;
		}
		if (player.tickCount % EVERY != 0) {
			return;
		}
		List<LivingEntity> found = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
			e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= RANGE * RANGE && !own(player, e)
				&& BladeBlood.bleeds(e) && (Bleeding.bleeding(e) > 0 || e.getHealth() < e.getMaxHealth()));
		found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		List<Integer> ids = new ArrayList<>();
		for (int i = 0; i < found.size() && i < MAX; i++) {
			ids.add(found.get(i).getId());
		}
		if (ServerPlayNetworking.canSend(player, RigNet.Bleeders.TYPE)) {
			ServerPlayNetworking.send(player, new RigNet.Bleeders(ids));
		}
	}

	/** The wearer's own beasts aren't followed. */
	private static boolean own(ServerPlayer player, LivingEntity e) {
		return e instanceof OwnableEntity pet && pet.getOwner() == player;
	}
}
