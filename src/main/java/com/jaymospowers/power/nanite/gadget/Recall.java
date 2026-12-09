package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The recall vials. A Recall Tonic is drunk once: stand still while the nanites take you apart, and they put you back
 * together at your bed (or wherever you'd wake up). A Recall Vial keeps working: its hub (some of your nanites, left in
 * a block you chose: your bed, a crafting table, a flower...) is where it takes you, at once, and for ten seconds after
 * you can use it again to go back where you were (then it needs a little while before it works again).
 */
public final class Recall {
	private Recall() {
	}

	/** How long you have to go back where you were (ticks): ten seconds. */
	public static final int UNDO = 200;
	/** The wait after going back, before the vial works again (ticks): thirty seconds. */
	public static final int AFTER_UNDO = 600;
	/** How long a Recall Tonic takes (ticks), standing still. */
	public static final int TONIC = 60;

	/** Where you were when a Recall Vial took you to its hub, and until when you can go back (game time). */
	public record Return(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch, long until) {
		public static final Codec<Return> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Return::dimension),
			Codec.DOUBLE.fieldOf("x").forGetter(Return::x),
			Codec.DOUBLE.fieldOf("y").forGetter(Return::y),
			Codec.DOUBLE.fieldOf("z").forGetter(Return::z),
			Codec.FLOAT.fieldOf("yaw").forGetter(Return::yaw),
			Codec.FLOAT.fieldOf("pitch").forGetter(Return::pitch),
			Codec.LONG.fieldOf("until").forGetter(Return::until)
		).apply(instance, Return::new));
		public static final StreamCodec<ByteBuf, Return> STREAM_CODEC = StreamCodec.of((buf, back) -> {
			ResourceKey.streamCodec(Registries.DIMENSION).encode(buf, back.dimension);
			buf.writeDouble(back.x);
			buf.writeDouble(back.y);
			buf.writeDouble(back.z);
			buf.writeFloat(back.yaw);
			buf.writeFloat(back.pitch);
			buf.writeLong(back.until);
		}, buf -> new Return(ResourceKey.streamCodec(Registries.DIMENSION).decode(buf), buf.readDouble(), buf.readDouble(), buf.readDouble(),
			buf.readFloat(), buf.readFloat(), buf.readLong()));
	}

	/** On a Recall Vial: the block its hub is in. */
	public static final DataComponentType<GlobalPos> HUB = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "recall_hub"),
		DataComponentType.<GlobalPos>builder().persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC).build());
	/** On a Recall Vial that just took you to its hub: where you were. */
	public static final DataComponentType<Return> RETURN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "recall_return"),
		DataComponentType.<Return>builder().persistent(Return.CODEC).networkSynchronized(Return.STREAM_CODEC).build());

	public static void init() {
		// the hub goes into a block before the block does its own thing (a bed, a crafting table): the Recall Vial and Hub
		// on any block, the Recall Vial crouching
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			final ItemStack held = player.getItemInHand(hand);
			if (player.isSpectator() || !held.is(Gadgets.RECALL_VIAL_AND_HUB) && !(held.is(Gadgets.RECALL_VIAL) && player.isShiftKeyDown())) {
				return net.minecraft.world.InteractionResult.PASS;
			}
			return RecallVialItem.placeHub(player, level, hand, hit.getBlockPos());
		});
		// while you can still go back: how long you have left, on your screen; once it's over, the vial forgets
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				final long now = player.level().getGameTime();
				for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
					final ItemStack stack = player.getInventory().getItem(slot);
					final Return back = stack.get(RETURN);
					if (back == null) {
						continue;
					}
					if (back.until <= now) {
						stack.remove(RETURN);
					} else if (server.getTickCount() % 20 == 0) {
						player.sendOverlayMessage(Txt.t("recall.go_back_seconds", "Use the Recall Vial again to go back: %s s", (back.until - now + 19) / 20));
					}
				}
			}
		});
	}

	/** Can a player stand here (feet in this block): room for them, nothing hot, something under them (or water)? */
	private static boolean standable(final ServerLevel level, final ServerPlayer player, final BlockPos feet) {
		final AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.atBottomCenterOf(feet));
		if (!level.noCollision(player, box)) {
			return false;
		}
		for (BlockPos at : new BlockPos[] {feet, feet.above()}) {
			if (level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA) || level.getBlockState(at).is(net.minecraft.tags.BlockTags.FIRE)) {
				return false;
			}
		}
		final BlockPos below = feet.below();
		return !level.getBlockState(below).getCollisionShape(level, below).isEmpty() || level.getFluidState(feet).is(net.minecraft.tags.FluidTags.WATER);
	}

	/** The nearest place to stand at a block: on it, beside it, or a little further off (null if it's boxed in). */
	static @Nullable Vec3 standNear(final ServerLevel level, final ServerPlayer player, final BlockPos block) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos at : BlockPos.betweenClosed(block.offset(-2, -1, -2), block.offset(2, 2, 2))) {
			// beside it first, then on top of it, then further off (and below last)
			final double distance = at.distSqr(block) + (at.getY() > block.getY() ? 0.5 : 0.0) + (at.getY() < block.getY() ? 1.0 : 0.0);
			if (distance < bestDistance && standable(level, player, at)) {
				best = at.immutable();
				bestDistance = distance;
			}
		}
		return best == null ? null : Vec3.atBottomCenterOf(best);
	}

	/** Takes a player somewhere (another dimension too), nanites coming apart here and coming together there. */
	static void move(final ServerPlayer player, final ServerLevel to, final Vec3 where, final float yaw, final float pitch) {
		final ServerLevel from = player.level();
		final BlockPos fromPos = player.blockPosition();
		SeedServer.effect(from, fromPos, SeedPayloads.Effect.RECALL_OUT, Math.round(player.getBbHeight() * 100.0F));
		from.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.SCATTER, SoundSource.PLAYERS, 0.9F, 1.1F);
		from.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.5F, 1.4F);
		player.teleport(new TeleportTransition(to, where, Vec3.ZERO, yaw, pitch, TeleportTransition.DO_NOTHING));
		player.resetFallDistance();
		SeedServer.effect(to, BlockPos.containing(where), SeedPayloads.Effect.RECALL_IN, Math.round(player.getBbHeight() * 100.0F));
		to.playSound(null, where.x, where.y, where.z, NanoSounds.GATHER, SoundSource.PLAYERS, 0.9F, 1.1F);
	}
}
