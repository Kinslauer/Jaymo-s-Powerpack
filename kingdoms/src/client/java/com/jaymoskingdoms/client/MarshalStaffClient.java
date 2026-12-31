package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.MarshalStaff;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The marshal's staff on the holder's own screen ({@link MarshalStaff}): those picked are outlined, in a muted gold, only
 * while the staff is in hand (MinecraftGlowMixin, StoneSenseColorMixin); while an order is held down, a ghost of where
 * each will stand (a faint square on the ground at each spot, a short bar on it the way they'll face). Nobody else sees
 * either. The ghost is worked out every {@link #EVERY} ticks for at most {@link #MOST} spots and drawn as flat quads, no
 * particles.
 */
public final class MarshalStaffClient {
	/** The outline's colour (RGB) and the ghost's (ARGB: the square's fill, its facing bar). */
	static final int OUTLINE = 0xC8B070, FILL = 0x50E0B850, BAR = 0xD0F0C860;
	/** How often the ghost is worked out (ticks), the most spots drawn, a spot's half width and a facing bar's length and thickness (blocks). */
	static final int EVERY = 2, MOST = 48;
	static final float HALF = 0.32F, BAR_LEN = 0.45F, BAR_T = 0.07F, LIFT = 0.03F;

	private static final Identifier WHITE = JaymosKingdoms.id("textures/astronomy/white.png");
	private static final Set<Integer> PICKED = new HashSet<>();
	private static int shape = -1;
	private static boolean holding;
	/** The ghost: each spot's feet, and the way they'll face. */
	private static List<Vec3> ghost = List.of();
	private static Vec3 ghostFacing = Vec3.ZERO;

	private MarshalStaffClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(MarshalStaff.Picked.TYPE, (payload, context) -> {
			PICKED.clear();
			PICKED.addAll(payload.ids());
			shape = payload.shape();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			PICKED.clear();
			ghost = List.of();
			holding = false;
			MarshalStaff.clientPress = null;
		});
		ClientTickEvents.END_CLIENT_TICK.register(MarshalStaffClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(MarshalStaffClient::render);
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (MarshalStaff.STAFF != null && stack.is(MarshalStaff.STAFF)) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.marshal_staff.pick").withStyle(ChatFormatting.GRAY));
				lines.add(Component.translatable("tooltip.jaymoskingdoms.marshal_staff.send").withStyle(ChatFormatting.GRAY));
				lines.add(Component.translatable("tooltip.jaymoskingdoms.marshal_staff.attack").withStyle(ChatFormatting.GRAY));
			}
		});
	}

	/** Whether {@code entity} is outlined on this screen as one picked with the staff (only while it's held). */
	public static boolean glows(Entity entity) {
		return holding && PICKED.contains(entity.getId());
	}

	/** The outline colour for {@code entity} (RGB), or -1 if it isn't one picked. */
	public static int colour(Entity entity) {
		return glows(entity) ? OUTLINE : -1;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean held = player != null && MarshalStaff.STAFF != null
			&& (player.getMainHandItem().is(MarshalStaff.STAFF) || player.getOffhandItem().is(MarshalStaff.STAFF));
		holding = held;
		boolean using = held && player.isUsingItem() && player.getUseItem().is(MarshalStaff.STAFF);
		if (!using) {
			ghost = List.of();
			if (player != null && !player.isUsingItem()) {
				MarshalStaff.clientPress = null;
			}
			return;
		}
		if (player.tickCount % EVERY != 0) {
			return;
		}
		MarshalStaff.Press press = MarshalStaff.clientPress;
		ClientLevel level = minecraft.level;
		if (press == null || level == null || PICKED.isEmpty()) {
			ghost = List.of();
			return;
		}
		float yaw = press.yaw();
		HitResult hit = player.pick(MarshalStaff.REACH, 1.0F, false);
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			Vec3 to = MarshalStaff.spot(block);
			if (to.subtract(press.at()).horizontalDistanceSqr() > MarshalStaff.FACE_DRAG * MarshalStaff.FACE_DRAG) {
				yaw = Formations.yawTo(press.at(), to);
			}
		}
		List<Mob> members = new ArrayList<>();
		for (int id : PICKED) {
			if (level.getEntity(id) instanceof Mob m && members.size() < MOST) {
				members.add(m);
			}
		}
		if (members.isEmpty()) {
			ghost = List.of();
			return;
		}
		List<Vec3> spots = new ArrayList<>();
		for (Vec3 at : Formations.slots(members, shape, press.at(), yaw)) {
			spots.add(ground(level, at));
		}
		ghost = spots;
		ghostFacing = Formations.facing(yaw);
	}

	/** Where a body would stand near {@code at}: ground with room above it within a few blocks of its height, else {@code at}. */
	private static Vec3 ground(ClientLevel level, Vec3 at) {
		BlockPos base = BlockPos.containing(at);
		if (!Loaded.made(level, base)) {
			return at;
		}
		for (int dy : new int[] {0, -1, 1, -2, 2, -3}) {
			BlockPos feet = base.above(dy);
			if (!level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()
				&& level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) {
				return new Vec3(at.x, feet.getY(), at.z);
			}
		}
		return at;
	}

	private static void render(LevelRenderContext context) {
		List<Vec3> spots = ghost;
		if (spots.isEmpty() || !holding) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Vec3 face = ghostFacing;
		float fx = (float)face.x, fz = (float)face.z;
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(WHITE), (pose, buffer) -> {
			for (Vec3 at : spots) {
				float x = (float)(at.x - camera.x), y = (float)(at.y - camera.y) + LIFT, z = (float)(at.z - camera.z);
				quad(buffer, pose, x - HALF, y, z - HALF, x + HALF, y, z - HALF, x + HALF, y, z + HALF, x - HALF, y, z + HALF, FILL);
				// the way they'll face: a bar from the middle toward the front edge
				float bx = x + fx * BAR_LEN, bz = z + fz * BAR_LEN, sx = -fz * BAR_T, sz = fx * BAR_T, by = y + 0.005F;
				quad(buffer, pose, x + sx, by, z + sz, bx + sx, by, bz + sz, bx - sx, by, bz - sz, x - sx, by, z - sz, BAR);
			}
		});
		poseStack.popPose();
	}

	/** One quad, drawn both ways round so it shows from either side. */
	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1,
		float x2, float y2, float z2, float x3, float y3, float z3, int colour) {
		vertex(buffer, pose, x0, y0, z0, colour);
		vertex(buffer, pose, x1, y1, z1, colour);
		vertex(buffer, pose, x2, y2, z2, colour);
		vertex(buffer, pose, x3, y3, z3, colour);
		vertex(buffer, pose, x3, y3, z3, colour);
		vertex(buffer, pose, x2, y2, z2, colour);
		vertex(buffer, pose, x1, y1, z1, colour);
		vertex(buffer, pose, x0, y0, z0, colour);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int colour) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(0.5F, 0.5F)
			.setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}
}
