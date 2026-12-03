package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Octo Core's cables (Andy's picks C1 to C3 from Adventurer's Harness, our own code): an upper arm's claw shot out on
 * its telescoping struts to bite a block, and held there as a line to swing from.
 * <ul>
 * <li><b>Cable swing</b>: with Arm Anchor as the Rig key's active, a tap still zips you to where it bites
 * ({@link RigOcto#ANCHOR}); held, the upper right claw bites a block up to {@link #CABLE_RANGE} away and you swing from
 * it while the key stays down, as a web line swings (client RigOctoCableClient: the web swing's rope and pendulum). Jump
 * reels you in, Sneak pays the cable out, forward on the downswing pumps. Let go of the key and the claw lets go.</li>
 * <li><b>Arm Slingshot</b> ({@link RigOcto#SLING}): both upper claws bite blocks out to either side ahead of you, Sneak
 * held draws the cables taut behind you, and letting Sneak go flings you down your look, harder the longer you drew.</li>
 * </ul>
 * The claws are where the server says (synced {@link #CABLES}, so everyone sees the arms run out to them); the swing and
 * the fling are the wearer's own client's movement, as all player movement is.
 */
public final class RigOctoCable {
	/** How far a cable reaches (blocks), and how far either way a slingshot claw looks for a hold. */
	public static final double CABLE_RANGE = 32.0, SLING_RANGE = 12.0;
	/** Charge: a claw biting, the slingshot's fling at a full draw, and the cable's hold every {@link #HOLD_EVERY} ticks. */
	static final int BITE_COST = 6, SLING_COST = 30, HOLD_COST = 1, HOLD_EVERY = 20;

	/** The upper arms' cables (both sides): which are out ({@code mask}, 1 the right, 2 the left), and where each bit. */
	public record Cables(int mask, Vec3 right, Vec3 left) {
		public static final StreamCodec<io.netty.buffer.ByteBuf, Cables> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Cables::mask,
			Vec3.STREAM_CODEC, Cables::right, Vec3.STREAM_CODEC, Cables::left, Cables::new);

		public boolean has(int arm) {
			return (this.mask & 1 << arm) != 0;
		}

		public Vec3 get(int arm) {
			return arm == 0 ? this.right : this.left;
		}

		Cables with(int arm, Vec3 at) {
			return new Cables(this.mask | 1 << arm, arm == 0 ? at : this.right, arm == 0 ? this.left : at);
		}

		Cables without(int arm) {
			return new Cables(this.mask & ~(1 << arm), this.right, this.left);
		}
	}

	public static final AttachmentType<Cables> CABLES = AttachmentRegistry.create(JaymosPowers.id("rig_octo_cables"),
		builder -> builder.syncWith(Cables.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Client to server: upper arm {@code arm}'s claw bit {@code at} ({@code bite}), or let go. */
	public record Cable(int arm, boolean bite, Vec3 at) implements CustomPacketPayload {
		public static final Type<Cable> TYPE = new Type<>(JaymosPowers.id("rig_octo_cable"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Cable> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Cable::arm,
			ByteBufCodecs.BOOL, Cable::bite, Vec3.STREAM_CODEC, Cable::at, Cable::new);

		@Override
		public Type<Cable> type() {
			return TYPE;
		}
	}

	/** Server to client: that claw didn't bite (out of reach, out of charge, nothing there): let go of it. */
	public record Refused(int arm) implements CustomPacketPayload {
		public static final Type<Refused> TYPE = new Type<>(JaymosPowers.id("rig_octo_cable_refused"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Refused> CODEC = ByteBufCodecs.VAR_INT.map(Refused::new, Refused::arm);

		@Override
		public Type<Refused> type() {
			return TYPE;
		}
	}

	/** Client to server: the slingshot fired at {@code draw} (0 to 1) of a full draw. */
	public record Sling(float draw) implements CustomPacketPayload {
		public static final Type<Sling> TYPE = new Type<>(JaymosPowers.id("rig_octo_sling"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Sling> CODEC = ByteBufCodecs.FLOAT.map(Sling::new, Sling::draw);

		@Override
		public Type<Sling> type() {
			return TYPE;
		}
	}

	private RigOctoCable() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Cable.TYPE, Cable.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Sling.TYPE, Sling.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Refused.TYPE, Refused.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Cable.TYPE, (payload, context) -> cable(context.player(), payload.arm(), payload.bite(), payload.at()));
		ServerPlayNetworking.registerGlobalReceiver(Sling.TYPE, (payload, context) -> sling(context.player(), payload.draw()));
	}

	/** Whether any of {@code player}'s cables is out (both sides). */
	public static boolean cabled(Player player) {
		Cables cables = player.getAttached(CABLES);
		return cables != null && cables.mask() != 0;
	}

	/** Whether there's a block for a claw to bite at {@code at} (it sits on a block's face). */
	public static boolean bites(net.minecraft.world.level.Level level, Vec3 at) {
		for (double dx = -0.05; dx <= 0.05; dx += 0.1) {
			for (double dy = -0.05; dy <= 0.05; dy += 0.1) {
				for (double dz = -0.05; dz <= 0.05; dz += 0.1) {
					BlockPos pos = BlockPos.containing(at.x + dx, at.y + dy, at.z + dz);
					if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static void cable(ServerPlayer player, int arm, boolean bite, Vec3 at) {
		if (arm < 0 || arm > 1) {
			return;
		}
		Cables cables = player.getAttached(CABLES);
		if (!bite) {
			if (cables != null && cables.has(arm)) {
				letGo(player, cables, arm);
			}
			return;
		}
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		boolean fair = RigOcto.out(player) && !RigOcto.busyUpper(player) && Rig.level(player) >= RigOcto.ANCHOR_LEVEL && Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z)
			&& eye.distanceTo(at) <= CABLE_RANGE + 2.0 && bites(level, at);
		if (fair) {
			// in sight: nothing solid between you and it (short of where it bit)
			Vec3 near = at.add(eye.subtract(at).normalize().scale(0.3));
			BlockHitResult hit = level.clip(new ClipContext(eye, near, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			fair = hit.getType() == HitResult.Type.MISS;
		}
		if (!fair || !player.isCreative() && !Rig.spend(player, BITE_COST)) {
			if (fair) {
				RigMind.empty(player);
			}
			ServerPlayNetworking.send(player, new Refused(arm));
			return;
		}
		player.setAttached(CABLES, (cables == null ? new Cables(0, Vec3.ZERO, Vec3.ZERO) : cables).with(arm, at));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F + arm * 0.15F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.6F, 1.3F);
	}

	private static void letGo(ServerPlayer player, Cables cables, int arm) {
		Cables left = cables.without(arm);
		if (left.mask() == 0) {
			player.removeAttached(CABLES);
		} else {
			player.setAttached(CABLES, left);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	private static void sling(ServerPlayer player, float draw) {
		if (!RigOcto.out(player)) {
			return;
		}
		float k = Mth.clamp(draw, 0.0F, 1.0F);
		if (!player.isCreative()) {
			// the fling's charge goes whether or not there's enough left: the cables are already let go
			Rig.spend(player, Math.min(Rig.charge(player), Math.max(1, Math.round(SLING_COST * k))));
		}
		player.resetFallDistance();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.0F, 0.6F + 0.4F * k);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.9F, 0.7F);
	}

	/**
	 * Every tick, from {@link RigOcto#tick}: the cables let go if the arms fold or are busy, or what they bit is gone; while
	 * one holds, no fall to take and a little charge now and then, and with none left they let go.
	 */
	static void tick(ServerPlayer player, long now) {
		Cables cables = player.getAttached(CABLES);
		if (cables == null) {
			return;
		}
		if (!RigOcto.out(player) || !player.isAlive() || RigOcto.busyUpper(player) || player.isSpectator()) {
			player.removeAttached(CABLES);
			return;
		}
		for (int arm = 0; arm < 2; arm++) {
			if (cables.has(arm) && (now % 5 == 0 && !bites(player.level(), cables.get(arm))
				|| player.getEyePosition().distanceTo(cables.get(arm)) > CABLE_RANGE + 8.0)) {
				// what it bit is gone (or you were carried off): it comes loose
				letGo(player, cables, arm);
				ServerPlayNetworking.send(player, new Refused(arm));
				cables = player.getAttached(CABLES);
				if (cables == null) {
					return;
				}
			}
		}
		player.resetFallDistance();
		if (now % HOLD_EVERY == 0 && !player.isCreative() && !Rig.spend(player, HOLD_COST)) {
			RigMind.empty(player);
			player.removeAttached(CABLES);
			for (int arm = 0; arm < 2; arm++) {
				ServerPlayNetworking.send(player, new Refused(arm));
			}
		}
	}

	/** Shown when the slingshot finds no holds (both sides) or a cable finds nothing to bite. */
	public static Component nothing(String key) {
		return Component.translatable("message.jaymospowers.rig_octo." + key).withStyle(ChatFormatting.GRAY);
	}
}
