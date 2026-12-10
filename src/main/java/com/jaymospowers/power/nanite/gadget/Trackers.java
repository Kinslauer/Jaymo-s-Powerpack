package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Nanite trackers: a creature (or a player) tagged with a Tracker Dart or a Tracker Arrow shows through walls, with a
 * cyan outline, to whoever tagged it, for a few minutes; one with a Nanite Tag on it shows to its owner for good. Only
 * on the tagger's own screen: nobody else sees it. Who tagged a creature, and until when, is kept on the creature.
 */
public final class Trackers {
	private Trackers() {
	}

	/** How long a dart's or an arrow's tag lasts (ticks): three minutes. */
	public static final long TIMED = 3600L;
	/** A Nanite Tag's: for good. */
	public static final long FOREVER = Long.MAX_VALUE;

	/** On a tagged creature: who tagged it, and until when (game time; FOREVER for a Nanite Tag). Synced to everyone. */
	public static final AttachmentType<Map<UUID, Long>> TAGS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "trackers"),
		builder -> builder
			.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG))
			.syncWith(ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.VAR_LONG), AttachmentSyncPredicate.all())
	);

	/**
	 * On a hunted creature: whose quarry it is (a hunt leader's marked beast, a Ranger's tracked favoured foe), and until
	 * when. The same outline as a tag, in hunter's amber, on the hunter's screen only (Kingdoms marks it: HunterPack,
	 * Rangers). Not saved: marks are forgotten on a reload, as they always were. Synced to everyone.
	 */
	public static final AttachmentType<Map<UUID, Long>> QUARRY = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "quarry"),
		builder -> builder
			.syncWith(ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.VAR_LONG), AttachmentSyncPredicate.all())
	);

	public static void init() {
		// a Nanite Tag comes back off its creature: crouch and right-click it with an empty hand
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()
				|| until(entity, player.getUUID()) != FOREVER) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				untag(entity, player.getUUID());
				player.getInventory().placeItemBackInInventory(new ItemStack(Gadgets.NANITE_TAG), net.minecraft.util.Prediction.SERVER_ONLY);
				server.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.4F);
				player.sendOverlayMessage(Txt.t("trackers.took_your_nanite_tag_back", "Took your Nanite Tag back off"));
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** Until when this player's tag on it lasts (0 if they haven't tagged it). */
	public static long until(final Entity entity, final UUID owner) {
		final Map<UUID, Long> tags = entity.getAttached(TAGS);
		final Long until = tags == null ? null : tags.get(owner);
		return until == null ? 0L : until;
	}

	/** Is it tagged by this player now? */
	public static boolean taggedBy(final Entity entity, final UUID owner, final long now) {
		return until(entity, owner) > now;
	}

	/** Tags it for this player for this long (ticks, or FOREVER); a longer tag already on it stays. */
	public static void tag(final ServerLevel level, final LivingEntity target, final Player owner, final long ticks) {
		if (target == owner) {
			return;
		}
		final long now = level.getGameTime();
		final Map<UUID, Long> tags = new HashMap<>();
		final Map<UUID, Long> old = target.getAttached(TAGS);
		if (old != null) {
			old.forEach((who, until) -> {
				if (until > now) {
					tags.put(who, until);
				}
			});
		}
		final long until = ticks == FOREVER ? FOREVER : now + ticks;
		tags.merge(owner.getUUID(), until, Math::max);
		target.setAttached(TAGS, tags);
		if (ticks == FOREVER && target instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		SeedServer.effect(level, target.blockPosition(), SeedPayloads.Effect.TRACKED, target.getId());
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.6F);
	}

	/** Is it this player's quarry now (a hunt leader's or a Ranger's mark)? */
	public static boolean quarryOf(final Entity entity, final UUID hunter, final long now) {
		final Map<UUID, Long> marks = entity.getAttached(QUARRY);
		final Long until = marks == null ? null : marks.get(hunter);
		return until != null && until > now;
	}

	/**
	 * Marks it as this hunter's quarry for this long (ticks): it shows through walls to them alone. A longer mark already
	 * on it stays. (Called by Kingdoms in place of the glow everyone could see.)
	 */
	public static void quarry(final LivingEntity target, final Player hunter, final long ticks) {
		if (target == hunter || !(target.level() instanceof ServerLevel level)) {
			return;
		}
		final long now = level.getGameTime();
		final Map<UUID, Long> marks = new HashMap<>();
		final Map<UUID, Long> old = target.getAttached(QUARRY);
		if (old != null) {
			old.forEach((who, until) -> {
				if (until > now) {
					marks.put(who, until);
				}
			});
		}
		marks.merge(hunter.getUUID(), now + ticks, Math::max);
		target.setAttached(QUARRY, marks);
	}

	/** This player's tag comes off it. */
	public static void untag(final Entity entity, final UUID owner) {
		final Map<UUID, Long> old = entity.getAttached(TAGS);
		if (old == null || !old.containsKey(owner)) {
			return;
		}
		final Map<UUID, Long> tags = new HashMap<>(old);
		tags.remove(owner);
		if (tags.isEmpty()) {
			entity.removeAttached(TAGS);
		} else {
			entity.setAttached(TAGS, tags);
		}
	}
}
