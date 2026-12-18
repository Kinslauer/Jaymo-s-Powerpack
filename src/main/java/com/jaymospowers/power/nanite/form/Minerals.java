package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.tock.TockMind;
import com.mojang.serialization.Codec;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The nanites eat minerals (Andy's nanite note on I1 and pick Q3, 2026-12-09): nanite energy refills from a store of minerals
 * the host has eaten, not from their food. Right-click with a mineral in hand (at the air, so redstone isn't laid as dust) and
 * the swarm takes it in: redstone is worth 30 energy (the "+30% charge" of the note), glowstone dust the same, amethyst shards
 * and lapis 25, quartz 20, an emerald 60, a diamond a whole pool. The store holds three pools' worth; a new host starts with
 * one pool in it. With the store empty the pool doesn't refill: Tock asks for redstone when it runs low. A Tinkerer who took
 * the nanites in still eats and drinks as before; only the Swarm heritage has no need of food or water (Jaymo's Kingdoms).
 */
public final class Minerals {
	/** What each mineral is worth (energy points). */
	static final Map<Item, Float> WORTH = Map.of(
		Items.REDSTONE, 30.0F,
		Items.GLOWSTONE_DUST, 30.0F,
		Items.AMETHYST_SHARD, 25.0F,
		Items.LAPIS_LAZULI, 25.0F,
		Items.QUARTZ, 20.0F,
		Items.EMERALD, 60.0F,
		Items.DIAMOND, EnergyRules.MAX);
	/** How much the store holds, and what a new host starts with. */
	public static final float MOST = EnergyRules.MAX * 3.0F, START = EnergyRules.MAX;
	/** How soon another mineral can go in (ticks). */
	static final int BITE = 8;

	/** The mineral store (energy points). Kept through death and logging out. */
	public static final AttachmentType<Float> STORE = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "minerals"),
		builder -> builder.initializer(() -> START).persistent(Codec.FLOAT).copyOnDeath());
	static final AttachmentType<Long> LAST_BITE = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "last_mineral"),
		builder -> builder.initializer(() -> 0L));

	private Minerals() {
	}

	public static void init() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			final ItemStack held = player.getItemInHand(hand);
			final Float worth = WORTH.get(held.getItem());
			if (worth == null || player.isSpectator() || !NanoAttachments.get(player).absorbed()) {
				return InteractionResult.PASS;
			}
			if (!(player instanceof ServerPlayer server)) {
				return InteractionResult.SUCCESS;
			}
			return eat(server, held, worth) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}

	public static float store(final Player player) {
		return player.getAttachedOrElse(STORE, START);
	}

	/** A new host: one pool's worth in store. */
	static void fresh(final ServerPlayer player) {
		player.setAttached(STORE, START);
	}

	/** Takes up to {@code wanted} from the store; what it could give. */
	public static float draw(final ServerPlayer player, final float wanted) {
		final float has = store(player);
		final float given = Math.min(has, wanted);
		if (given > 0.0F) {
			player.setAttached(STORE, has - given);
		}
		return given;
	}

	private static boolean eat(final ServerPlayer player, final ItemStack held, final float worth) {
		final long now = player.level().getGameTime();
		final float has = store(player);
		if (has + worth * 0.5F > MOST || now - player.getAttachedOrElse(LAST_BITE, 0L) < BITE && now >= player.getAttachedOrElse(LAST_BITE, 0L)) {
			return false;
		}
		player.setAttached(LAST_BITE, now);
		player.setAttached(STORE, Math.min(MOST, has + worth));
		final ServerLevel level = player.level();
		if (!held.isEmpty()) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, held.getItem()), player.getX(), player.getEyeY() - 0.25, player.getZ(),
				6, 0.12, 0.08, 0.12, 0.04);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.6F, 1.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.5F, 1.6F);
		held.consume(1, player);
		TockMind.ate(player);
		return true;
	}
}
