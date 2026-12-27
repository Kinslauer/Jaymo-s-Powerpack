package com.jaymospowers.client.power.chrono;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fight.SwingPose;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.chrono.ChronoRush;
import com.jaymospowers.power.chrono.ChronoRush.Action;
import com.jaymospowers.power.chrono.ChronoSpeed;
import com.jaymospowers.power.chrono.SpeedPrism;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A single first-person copy outruns the camera, plants beside the foe and fades back into the runner. */
final class ChronoRushClient {
	static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymospowers:chrono_rush");
	private static @Nullable ChronoRushClient current;
	private static int cooldown;

	private final LocalPlayer owner;
	private final @Nullable Entity foe;
	private final Vec3 direction;
	private @Nullable Vec3 contact;
	private @Nullable Action action;
	private ItemStack weapon = ItemStack.EMPTY;
	private int age, beat, life;

	private ChronoRushClient(LocalPlayer owner, @Nullable Entity foe, Vec3 direction) {
		this.owner = owner;
		this.foe = foe;
		this.direction = direction;
		life = 9;
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ChronoRush.TYPE, (cue, context) ->
			context.client().execute(() -> strike(context.client(), cue)));
		ClientTickEvents.END_CLIENT_TICK.register(ChronoRushClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(ChronoRushClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			current = null;
			cooldown = 0;
		});
	}

	private static boolean visible(Minecraft mc, LocalPlayer player) {
		return mc.getCameraEntity() == player && mc.options.getCameraType().isFirstPerson()
			&& player.isAlive() && !player.isSpectator() && !player.isInvisible() && !player.isPassenger()
			&& !player.isSwimming() && !player.isFallFlying() && !ChronoSpeed.velocity(player);
	}

	private static void strike(Minecraft mc, ChronoRush cue) {
		LocalPlayer player = mc.player;
		if (player == null || !visible(mc, player)) return;
		Entity target = player.level().getEntity(cue.target());
		if (target == null) return;
		ChronoRushClient rush = current;
		if (rush == null || rush.owner != player || rush.foe != target
			|| cue.action() == Action.DASH || cue.action() == Action.KICK || cue.action() == Action.LUNGE
			|| cue.action() == Action.BARRAGE || !cue.weapon().isEmpty()) {
			rush = new ChronoRushClient(player, target, Vec3.ZERO);
			current = rush;
		}
		// A disarming jab sends both cues. Give the snatch enough time to read.
		if (rush.action == Action.DISARM && (!rush.weapon.isEmpty() || rush.age - rush.beat < 4)) return;
		rush.action = cue.action();
		rush.weapon = cue.weapon();
		// Stay planted as the uppercut sends its victim flying.
		rush.contact = cue.action() == Action.UPPERCUT ? target.position() : null;
		rush.beat = rush.age;
		rush.life = rush.age + switch (cue.action()) {
			case BARRAGE -> ChronoFlow.BARRAGE_PUNCHES * ChronoFlow.BARRAGE_EVERY;
			case DASH -> 10;
			case KICK -> ChronoFlow.DURATION[ChronoFlow.KICK];
			case LUNGE -> ChronoFlow.DURATION[ChronoFlow.LUNGE];
			case DISARM -> 11;
			case UPPERCUT -> 8;
			default -> 6;
		};
	}

	private static void tick(Minecraft mc) {
		if (mc.isPaused()) return;
		LocalPlayer player = mc.player;
		if (player == null || !visible(mc, player)) {
			current = null;
			cooldown = 0;
			return;
		}
		if (cooldown > 0) cooldown--;
		if (current != null && (current.owner != player || ++current.age >= current.life)) current = null;
		if (current != null && current.foe != null) return;
		if (!ChronoSpeed.flashing(player) || player.isShiftKeyDown() || player.hasAttached(ChronoSpeed.WALL_RUN)) {
			current = null;
			return;
		}
		Vec3 step = player.position().subtract(player.xo, player.yo, player.zo).horizontal();
		double speed = step.length();
		if (speed < 0.38 || speed > ChronoStreak.VIEW_DISTANCE) {
			current = null;
			cooldown = 0;
			return;
		}
		if (current == null && cooldown == 0) {
			Vec3 lead = step.normalize().scale(Math.min(4.5, 2.0 + speed * 2.0));
			current = new ChronoRushClient(player, null, lead);
			cooldown = LowEndMode.on() ? 36 : 22;
		}
		if (current != null && (current.direction.dot(step) < 0.7 * current.direction.length() * speed
			|| !player.level().noBlockCollision(player, player.getBoundingBox().expandTowards(current.direction)))) {
			current = null;
		}
	}

	private static void render(LevelRenderContext context) {
		ChronoRushClient rush = current;
		Minecraft mc = Minecraft.getInstance();
		if (rush == null || rush.owner != mc.player || !visible(mc, rush.owner)) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float t = rush.age + partial;
		float beat = t - rush.beat;
		boolean carrying = !rush.weapon.isEmpty() && beat >= 3;
		float back = carrying ? Mth.clamp((beat - 5) / 6, 0, 1) : 0;
		float fade = Mth.clamp((rush.life - t) / 2.5F, 0.0F, 1.0F);
		float travel = Mth.clamp(t / 2.5F, 0.0F, 1.0F);
		float reach = 1.0F - (1.0F - travel) * (1.0F - travel);
		Vec3 from = rush.owner.getPosition(partial);
		Vec3 at, facing;
		if (rush.foe == null) {
			facing = rush.direction;
			at = from.add(facing.scale(reach * fade));
		} else {
			Vec3 target = rush.contact != null ? rush.contact : rush.foe.getPosition(partial);
			Vec3 delta = target.subtract(from).horizontal();
			if (delta.lengthSqr() < 0.01 || target.distanceToSqr(from) > 144.0) return;
			// Come in off the crosshair. At point blank, circle farther round the shoulder.
			Vec3 forward = delta.normalize();
			Vec3 side = new Vec3(forward.z, 0.0, -forward.x);
			double radius = rush.foe.getBbWidth() * 0.5 + 0.68;
			double angle = Mth.clamp(2.45 - delta.length() * 0.65, 0.65, 2.2);
			if (rush.action == Action.DASH) {
				angle += Mth.TWO_PI * beat / rush.life;
			}
			Vec3 plant = target.add(side.scale(radius * Math.sin(angle))).subtract(forward.scale(radius * Math.cos(angle)));
			at = from.lerp(plant, reach);
			if (rush.action == Action.KICK) {
				at = at.add(0, 0.62 * Math.sin(Math.PI * t / rush.life), 0);
			}
			facing = target.subtract(at);
			if (back > 0) {
				at = at.lerp(from, back * back);
				facing = facing.normalize().lerp(from.subtract(at).normalize(), Math.min(1, back * 3));
			}
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		double distance = at.subtract(camera).horizontalDistance();
		float alpha = fade * (float)Mth.clamp((distance - 0.72) / 0.65, 0.0, 1.0);
		if (alpha < 0.03F) return;
		var dispatcher = mc.getEntityRenderDispatcher();
		// A fresh state keeps these angles out of the player's hands, inventory and ordinary streak.
		if (!(dispatcher.extractEntity(rush.owner, partial) instanceof AvatarRenderState state)) return;
		float yaw = (float)Math.toDegrees(Math.atan2(-facing.x, facing.z));
		state.bodyRot = yaw;
		state.yRot = state.xRot = 0.0F;
		state.setData(ChronoFlowPose.KEY, null);
		// (the weapon's stance is laid last, and would draw the runner's own blade over what the copy carries)
		state.setData(SwingPose.KEY, null);
		float run = rush.foe == null ? 1.0F : 1.0F - travel;
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		if (!rush.weapon.isEmpty()) {
			// The inventory may already have updated. Reveal the stolen item only on contact.
			ItemStack held = carrying ? rush.weapon : ItemStack.EMPTY;
			if (right) state.rightHandItemStack = held;
			else state.leftHandItemStack = held;
			mc.getItemModelResolver().updateForLiving(state.getMainHandItemState(), held,
				right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, rush.owner);
			run = Math.max(run, Math.min(1, back * 3));
		}
		state.setData(KEY, new Pose(rush.action, beat, run, right));
		int colour = SpeedPrism.colour(rush.owner, ChronoDecoyClient.SKIP_TINT);
		int tint = ARGB.color(Math.round(205 * alpha), SpeedPrism.whiten(colour, 0.55F));
		ChronoDecoyClient.draw(dispatcher.getRenderer(state), state, context.poseStack(), context.submitNodeCollector(),
			camera, at, yaw, ChronoRunPose.LEAN_DEGREES * run, tint);
	}

	record Pose(@Nullable Action action, float t, float run, boolean right) {
		void apply(HumanoidModel<?> h) {
			float stride = Mth.sin(t * ChronoRunPose.CADENCE);
			float legs = stride * ChronoRunPose.LEG_SWING;
			float arms = stride * ChronoRunPose.ARM_SWING;
			boolean lead = switch (action) {
				case LEFT -> false;
				case RIGHT -> true;
				case BARRAGE, DASH -> ((int)(t / ChronoFlow.BARRAGE_EVERY) & 1) == 0;
				case KICK -> true;
				case null, default -> right;
			};
			float side = lead ? 1.0F : -1.0F;
			float punch = Mth.sin((t % ChronoFlow.BARRAGE_EVERY) * Mth.PI / ChronoFlow.BARRAGE_EVERY);
			float swing = switch (action) {
				case DISARM -> -1.35F + 0.95F * Mth.clamp((t - 3) / 3, 0, 1);
				case KICK -> 0.65F;
				case LUNGE -> -0.4F - 1.3F * Mth.clamp(1 - Math.abs(t - ChronoFlow.HIT_AT[ChronoFlow.LUNGE]) / 3, 0, 1);
				case UPPERCUT -> 0.3F - 3.0F * Mth.clamp((t - 1) / 2, 0, 1);
				case WEAPON -> -2.8F + 1.9F * Mth.clamp((t - 1) / 2, 0, 1);
				case null -> 0.0F;
				default -> -0.55F - 1.12F * punch;
			};
			float twist = -side * 0.38F * (1 - run);
			h.body.yRot = twist;
			h.head.yRot = -twist;
			h.head.xRot = -run * ChronoRunPose.LEAN_DEGREES * Mth.DEG_TO_RAD;
			h.rightLeg.setRotation(Mth.lerp(run, 0.43F * side, legs), 0, 0);
			h.leftLeg.setRotation(-h.rightLeg.xRot, 0, 0);
			if (action == Action.KICK) {
				float extension = Mth.clamp(1 - Math.abs(t - ChronoFlow.HIT_AT[ChronoFlow.KICK]) / 4, 0, 1);
				h.rightLeg.xRot -= 2.15F * extension;
				h.leftLeg.xRot += 1.1F * extension;
			}
			h.rightArm.setRotation(Mth.lerp(run, lead ? swing : -1.1F, -arms - 0.25F), 0, 0.12F);
			h.leftArm.setRotation(Mth.lerp(run, lead ? -1.1F : swing, arms - 0.25F), 0, -0.12F);
		}
	}
}
