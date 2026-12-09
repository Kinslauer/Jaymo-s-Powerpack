package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.Txt;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SizeRules;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;

/**
 * Giant and tiny, world side: the game's own size setting (everything about your box, eyes and camera follows it),
 * changed over a little over half a second, plus what a giant can do (longer strides, a block-high step, a higher jump,
 * farther reach, bigger safe falls, harder hits) and what a tiny you can't (it's slower). Nothing extra is saved: the
 * size you chose is (see NanoAttachments.SIZE), and all of this follows from it.
 */
public final class SizePower {
	private SizePower() {
	}

	/** The scale each changing (or changed) player is at right now. */
	private static final Map<UUID, Float> NOW = new HashMap<>();

	private static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, path);
	}

	private static final Identifier SCALE = id("size_scale");
	private static final Identifier SPEED = id("size_speed");
	private static final Identifier STEP = id("size_step");
	private static final Identifier JUMP = id("size_jump");
	private static final Identifier BLOCK_REACH = id("size_block_reach");
	private static final Identifier ENTITY_REACH = id("size_entity_reach");
	private static final Identifier SAFE_FALL = id("size_safe_fall");
	private static final Identifier DAMAGE = id("size_damage");
	private static final Identifier KNOCKBACK = id("size_knockback");

	/** The size key: tiny, or back to your own size. */
	public static void toggle(final ServerPlayer player) {
		toggle(player, true);
	}

	/** Giant (or tiny), or back to your own size if you're either. */
	public static void toggle(final ServerPlayer player, final boolean tiny) {
		final NanoState state = NanoAttachments.get(player);
		final int current = SizeRules.size(player);
		// back to your own size works in any form; growing or shrinking, in the forms that keep your size
		if (!state.feature(NanoFeatures.SIZE) && current == SizeRules.NORMAL || !state.absorbed() || player.isSpectator()
			|| current == SizeRules.NORMAL && !SizeRules.keepsSize(state.form())) {
			return;
		}
		// (no giant: the swarm makes no more of itself than the body's own mass, Andy's nanite pick Q5; tiny stays)
		final int next = current != SizeRules.NORMAL ? SizeRules.NORMAL : SizeRules.TINY;
		if (!roomFor(player, next)) {
			player.sendOverlayMessage((next == SizeRules.NORMAL ? Txt.t("size.no_room_back", "No room to grow back here") : Txt.t("size.no_room", "No room to grow here")));
			return;
		}
		// growing into a giant or shrinking to tiny takes energy (where powers cost it); back to your own size is free
		final float cost = next == SizeRules.GIANT ? com.jaymospowers.power.nanite.form.EnergyRules.GIANT_START
			: next == SizeRules.TINY ? com.jaymospowers.power.nanite.form.EnergyRules.TINY_START : 0.0F;
		if (!NanoServer.spend(player, cost)) {
			return;
		}
		player.setAttached(NanoAttachments.SIZE, next);
		NOW.putIfAbsent(player.getUUID(), Math.max(0.05F, player.getScale())); // changes from where you are (not straight there)
		final boolean growing = SizeRules.scale(next) > SizeRules.scale(current);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), growing ? NanoSounds.SIZE_GROW : NanoSounds.SIZE_SHRINK,
			SoundSource.PLAYERS, 1.0F, 1.0F);
		NaniteBody.event("[nanotech] {} changed size: {} -> {}", player.getName().getString(), SizeRules.name(current), SizeRules.name(next));
	}

	/** Is there room where you stand for this size (a smaller size always fits)? */
	private static boolean roomFor(final ServerPlayer player, final int size) {
		final float scale = SizeRules.scale(size);
		if (scale <= player.getScale() + 1.0E-3F) {
			return true;
		}
		final Pose pose = player.isCrouching() ? Pose.CROUCHING : Pose.STANDING;
		final EntityDimensions box = player.getType().getDimensions().scale(1.0F, pose == Pose.CROUCHING ? 1.5F / 1.8F : 1.0F).scale(scale);
		final AABB space = box.makeBoundingBox(player.position()).deflate(1.0E-3);
		return player.level().noCollision(player, space);
	}

	/** Every tick: each player grows or shrinks toward the size they chose (only in their own body shape). */
	public static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			final NanoState state = NanoAttachments.get(player);
			int size = SizeRules.size(player);
			if (size != SizeRules.NORMAL && (!SizeRules.keepsSize(state.form()) || !state.feature(NanoFeatures.SIZE) || player.isSpectator())) {
				size = SizeRules.NORMAL;
				player.setAttached(NanoAttachments.SIZE, size);
			}
			final float target = SizeRules.scale(size);
			final Float was = NOW.get(player.getUUID());
			if (was == null) {
				if (target == 1.0F) {
					continue;
				}
				// just joined as a giant (or tiny): straight to that size
				NOW.put(player.getUUID(), target);
				apply(player, target);
				continue;
			}
			// the same pace growing or shrinking: a constant rate in how many times bigger
			final float most = (float) Math.log(2.5) / SizeRules.CHANGE_TICKS;
			final float logNow = (float) Math.log(was);
			final float logTarget = (float) Math.log(target);
			final float now = (float) Math.exp(logNow + Mth.clamp(logTarget - logNow, -most, most));
			final float settled = Math.abs(now - target) < 1.0E-3F ? target : now;
			apply(player, settled);
			if (settled == 1.0F) {
				NOW.remove(player.getUUID());
			} else {
				NOW.put(player.getUUID(), settled);
			}
		}
	}

	/** Changing into another form: back to your own size at once (the form's box mustn't come out giant). */
	public static void resetNow(final ServerPlayer player) {
		if (SizeRules.size(player) != SizeRules.NORMAL) {
			player.setAttached(NanoAttachments.SIZE, SizeRules.NORMAL);
		}
		if (NOW.remove(player.getUUID()) != null) {
			apply(player, 1.0F);
		}
	}

	/** Gone (left, or back after dying as a new body). */
	public static void forget(final ServerPlayer player) {
		NOW.remove(player.getUUID());
	}

	/** Sets everything that follows from being this big. */
	private static void apply(final ServerPlayer player, final float scale) {
		final float grow = scale > 1.0F ? Mth.clamp((scale - 1.0F) / 1.5F, 0.0F, 1.0F) : 0.0F;
		final float shrink = scale < 1.0F ? Mth.clamp((1.0F - scale) / 0.6F, 0.0F, 1.0F) : 0.0F;
		modifier(player, Attributes.SCALE, SCALE, scale - 1.0F, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modifier(player, Attributes.MOVEMENT_SPEED, SPEED, 0.5F * grow - 0.25F * shrink, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modifier(player, Attributes.STEP_HEIGHT, STEP, 0.9F * grow, AttributeModifier.Operation.ADD_VALUE);
		modifier(player, Attributes.JUMP_STRENGTH, JUMP, 0.45F * grow, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modifier(player, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH, 2.0F * grow, AttributeModifier.Operation.ADD_VALUE);
		modifier(player, Attributes.ENTITY_INTERACTION_RANGE, ENTITY_REACH, 2.0F * grow, AttributeModifier.Operation.ADD_VALUE);
		modifier(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL, 5.0F * grow, AttributeModifier.Operation.ADD_VALUE);
		modifier(player, Attributes.ATTACK_DAMAGE, DAMAGE, 0.5F * grow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		modifier(player, Attributes.ATTACK_KNOCKBACK, KNOCKBACK, 1.0F * grow, AttributeModifier.Operation.ADD_VALUE);
	}

	private static void modifier(final ServerPlayer player, final Holder<Attribute> attribute, final Identifier id, final float amount,
		final AttributeModifier.Operation operation) {
		final AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (Math.abs(amount) < 1.0E-4F) {
			instance.removeModifier(id);
		} else {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		}
	}
}
