package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Echoes;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client's side of the echoes ({@link Echoes}): the soul fire lantern's flicker near one, the crouch-and-hold that
 * calls it up, and the echo itself, played for this player alone. Its figures are made here and never known to the
 * server, like the nightmare's visions ({@link NightmareClient}): each comes up out of nothing, grey and see-through
 * ({@code mixin.tweaks.EchoLookMixin}), does what it did, and thins away again.
 */
public final class EchoesClient {
	// ================================================================================================================
	// Tuning
	/** How long use is held (ticks, crouched, the lantern in hand) before the echo plays: about three seconds. */
	static final int HOLD_TICKS = 60;
	/** How far (blocks) the lantern feels an echo; the flicker is strongest on it and fades out to this. */
	static final double FEEL = 16.0;
	/** A figure comes up over this many ticks, and thins away over this many. */
	static final int RISE = 15, THIN = 20;
	/** The figures' tint (a cold grey), and the most they show (0 to 1). */
	static final int GREY = 0xB8C0CC;
	static final float MOST_SHOWN = 0.62F;
	/** Figures' entity ids, counting down from here so they meet neither the server's nor the nightmare's. */
	static final int FIRST_ID = -50_000_000;
	// ================================================================================================================

	/** On a figure's render state: how much of it shows (0 to 1); absent on anything else. */
	public static final RenderStateDataKey<Float> SHOWN = RenderStateDataKey.create(() -> "jaymoskingdoms:echo_shown");

	private static List<Echoes.Spot> near = List.of();
	private static int held, nextId = FIRST_ID;
	/** Use must be let go before the next echo is called up. */
	private static boolean spent;

	/** A figure on the stage: what it is, and what it's doing. */
	private static final class Figure {
		final LivingEntity body;
		Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
		int walkFrom = -1, walkTo = -1, fellAt = -1, thinAt = -1;

		Figure(LivingEntity body) {
			this.body = body;
		}
	}

	/** A flame, smoke or light left burning a while (ticks) at a spot. */
	private record Mark(String kind, Vec3 at, int until) {
	}

	private static Echoes.@Nullable Scene playing;
	private static int tick;
	private static final List<@Nullable Figure> CAST = new ArrayList<>();
	private static final List<Mark> MARKS = new ArrayList<>();
	private static final Map<Integer, Figure> BY_ID = new HashMap<>();

	private EchoesClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Echoes.Near.TYPE, (payload, context) -> {
			near = payload.spots();
			Echoes.clientNear = !near.isEmpty();
		});
		ClientPlayNetworking.registerGlobalReceiver(Echoes.Scene.TYPE, (payload, context) -> begin(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			stop();
			near = List.of();
			Echoes.clientNear = false;
			held = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(EchoesClient::tick);
		// there's nothing there to strike or speak to
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> world.isClientSide() && is(entity) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> world.isClientSide() && is(entity) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	/** Whether {@code e} is one of this client's echo figures. */
	public static boolean is(@Nullable Entity e) {
		return e != null && BY_ID.get(e.getId()) != null && BY_ID.get(e.getId()).body == e;
	}

	/** How much of {@code e} shows if it's an echo figure (0 to 1), or null if it isn't one. */
	public static @Nullable Float shown(Entity e) {
		Figure f = BY_ID.get(e.getId());
		if (f == null || f.body != e) {
			return null;
		}
		float rise = Math.min(1.0F, tick / (float)RISE);
		float thin = f.thinAt < 0 ? 1.0F : 1.0F - Math.min(1.0F, (tick - f.thinAt) / (float)THIN);
		// (a slow waver, each its own)
		float waver = 0.88F + 0.12F * Mth.sin(tick * 0.21F + e.getId() * 1.7F);
		return Mth.clamp(rise * thin * waver, 0.0F, 1.0F) * MOST_SHOWN;
	}

	/** How much shows of the figure a render state is of (0 to 1), or -1 if it isn't one ({@code state}: any render state). */
	public static float shownOn(@Nullable Object state) {
		if (state instanceof net.minecraft.client.renderer.entity.state.EntityRenderState s) {
			Float f = s.getData(SHOWN);
			return f == null ? -1.0F : f;
		}
		return -1.0F;
	}

	/** {@code color} as drawn on a figure showing {@code shown}: the cold grey, see-through. */
	public static int tinted(int color, float shown) {
		return ARGB.multiply(color, tint(shown));
	}

	/** A figure's tint at {@code shown}: the cold grey, see-through. */
	public static int tint(float shown) {
		return ARGB.color(Mth.clamp((int)(shown * 255.0F), 0, 255), GREY);
	}

	// ---- the lantern ---------------------------------------------------------------------------------------------------

	private static void tick(Minecraft minecraft) {
		LocalPlayer self = minecraft.player;
		ClientLevel level = minecraft.level;
		if (self == null || level == null) {
			stop();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		lantern(minecraft, self, level);
		if (playing != null) {
			play(level);
		}
	}

	private static void lantern(Minecraft minecraft, LocalPlayer self, ClientLevel level) {
		boolean holding = Echoes.holding(self);
		if (!holding || near.isEmpty()) {
			held = 0;
			spent = spent && minecraft.options.keyUse.isDown();
			return;
		}
		Echoes.Spot closest = null;
		double best = Double.MAX_VALUE;
		for (Echoes.Spot s : near) {
			double d = s.id().startsWith("l:") && !s.id().startsWith("l:field") && !s.id().startsWith("l:barrow") && !s.id().startsWith("l:ford") ? 0.0
				: Math.sqrt(s.pos().distToCenterSqr(self.position()));
			if (d < best) {
				best = d;
				closest = s;
			}
		}
		float stir = (float)Mth.clamp(1.0 - best / FEEL, 0.15, 1.0);
		RandomSource random = level.getRandom();
		Vec3 hand = hand(self);
		// its flame flickers: a soul flame now and then, more the nearer it is
		if (random.nextFloat() < stir * 0.45F) {
			level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, hand.x + random.nextGaussian() * 0.05, hand.y + random.nextGaussian() * 0.05,
				hand.z + random.nextGaussian() * 0.05, 0.0, 0.01 + random.nextFloat() * 0.02, 0.0);
		}
		boolean calling = self.isShiftKeyDown() && minecraft.options.keyUse.isDown() && minecraft.gui.screen() == null && playing == null && !spent;
		if (!minecraft.options.keyUse.isDown()) {
			spent = false;
		}
		if (!calling || closest == null) {
			held = 0;
			return;
		}
		held++;
		// held up and steady: the flame climbs, and souls gather round it
		float k = held / (float)HOLD_TICKS;
		for (int i = 0; i < 1 + (int)(k * 3.0F); i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = 0.3 + (1.0 - k) * 1.2;
			level.addParticle(ParticleTypes.SOUL, hand.x + Math.cos(a) * r, hand.y - 0.2 + random.nextDouble() * 0.5, hand.z + Math.sin(a) * r,
				-Math.cos(a) * 0.04, 0.01, -Math.sin(a) * 0.04);
		}
		if (held % 20 == 1) {
			level.playLocalSound(self.getX(), self.getEyeY(), self.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.25F + k * 0.3F, 0.7F + k * 0.3F,
				false);
		}
		if (held >= HOLD_TICKS) {
			held = 0;
			spent = true;
			ClientPlayNetworking.send(new Echoes.Play(closest.id()));
		}
	}

	/** Where the lantern hangs: at the hand that holds it. */
	private static Vec3 hand(LocalPlayer self) {
		boolean main = Echoes.lantern(self.getMainHandItem());
		float yaw = self.getYRot() * Mth.DEG_TO_RAD;
		double side = (main ? 1.0 : -1.0) * (self.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1.0 : -1.0) * 0.38;
		Vec3 look = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		Vec3 right = new Vec3(-look.z, 0.0, look.x);
		return self.position().add(0.0, self.getEyeHeight() - 0.75, 0.0).add(look.scale(0.45)).add(right.scale(side));
	}

	// ---- the echo ------------------------------------------------------------------------------------------------------

	private static void begin(Echoes.Scene scene) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		stop();
		playing = scene;
		tick = 0;
		for (Echoes.Actor a : scene.actors()) {
			LivingEntity body = make(level, a);
			Figure f = body == null ? null : new Figure(body);
			CAST.add(f);
			if (f != null) {
				BY_ID.put(body.getId(), f);
				level.addEntity(body);
				for (int i = 0; i < 6; i++) {
					level.addParticle(ParticleTypes.SOUL, body.getX() + level.getRandom().nextGaussian() * 0.3, body.getY() + level.getRandom().nextDouble() * 1.6,
						body.getZ() + level.getRandom().nextGaussian() * 0.3, 0.0, 0.02, 0.0);
				}
			}
		}
		if (minecraft.player != null) {
			LocalPlayer self = minecraft.player;
			level.playLocalSound(self.getX(), self.getEyeY(), self.getZ(), SoundEvents.AMBIENT_SOUL_SAND_VALLEY_MOOD.value(), SoundSource.AMBIENT, 0.6F, 1.1F, false);
		}
	}

	/** A figure, made here and never known to the server: its kind and look, what it wore, empty-handed, where it stood. */
	private static @Nullable LivingEntity make(ClientLevel level, Echoes.Actor a) {
		LivingEntity body;
		if (a.type().equals("minecraft:player")) {
			UUID id;
			try {
				id = UUID.fromString(a.uuid());
			} catch (IllegalArgumentException e) {
				id = UUID.randomUUID();
			}
			String name = a.name().isBlank() ? "echo" : a.name().length() > 16 ? a.name().substring(0, 16) : a.name();
			body = new RemotePlayer(level, new GameProfile(id, name));
		} else {
			Identifier key = Identifier.tryParse(a.type());
			EntityType<?> type = key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
			Entity made = type == null ? null : type.create(level, EntitySpawnReason.LOAD);
			if (!(made instanceof LivingEntity living)) {
				return null;
			}
			body = living;
			if (!a.look().isEmpty()) {
				try {
					body.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), a.look().copy()));
				} catch (RuntimeException e) {
					// (another mod's part of the look that won't load here: the figure keeps what was read before it)
				}
			}
			body.setUUID(UUID.randomUUID());
		}
		EquipmentSlot[] worn = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (int i = 0; i < worn.length; i++) {
			body.setItemSlot(worn[i], i < a.gear().size() ? a.gear().get(i).copy() : ItemStack.EMPTY);
		}
		body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		body.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		body.setId(nextId--);
		if (nextId < FIRST_ID - 1_000_000) {
			nextId = FIRST_ID;
		}
		body.noPhysics = true;
		body.setNoGravity(true);
		body.setSilent(true);
		body.setCustomNameVisible(false);
		if (body instanceof Mob mob) {
			mob.setNoAi(true);
		}
		Vec3 at = new Vec3(a.at().x, ground(level, a.at()), a.at().z);
		body.snapTo(at.x, at.y, at.z, a.yaw(), 0.0F);
		body.setYHeadRot(a.yaw());
		body.setYBodyRot(a.yaw());
		body.setOldPosAndRot();
		return body;
	}

	/** The ground under {@code at}, near its height: the nearest place a body could stand, or its own height if none. */
	private static double ground(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at.x, at.y + 0.2, at.z);
		for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3, -4}) {
			BlockPos q = p.above(dy);
			BlockState under = level.getBlockState(q.below());
			var shape = under.getCollisionShape(level, q.below());
			if (!shape.isEmpty() && level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()) {
				return q.below().getY() + shape.max(Direction.Axis.Y);
			}
		}
		return at.y;
	}

	private static void play(ClientLevel level) {
		Echoes.Scene scene = playing;
		if (scene == null) {
			return;
		}
		tick++;
		for (Echoes.Beat b : scene.beats()) {
			if (b.at() == tick) {
				act(level, b);
			}
		}
		RandomSource random = level.getRandom();
		for (Figure f : CAST) {
			if (f == null) {
				continue;
			}
			LivingEntity body = f.body;
			if (f.walkTo > 0 && tick <= f.walkTo) {
				double t = (tick - f.walkFrom) / (double)Math.max(1, f.walkTo - f.walkFrom);
				Vec3 p = f.from.lerp(f.to, Mth.clamp(t, 0.0, 1.0));
				double y = ground(level, new Vec3(p.x, body.getY(), p.z));
				Vec3 step = new Vec3(p.x - body.getX(), 0.0, p.z - body.getZ());
				body.setPos(p.x, y, p.z);
				if (step.lengthSqr() > 1.0E-5) {
					float yaw = (float)(Mth.atan2(step.z, step.x) * Mth.RAD_TO_DEG) - 90.0F;
					body.setYRot(yaw);
					body.setYHeadRot(yaw);
					body.setYBodyRot(yaw);
				}
				body.calculateEntityAnimation(false);
			}
			if (f.fellAt >= 0) {
				body.deathTime = Math.min(20, tick - f.fellAt);
			}
			if (random.nextInt(14) == 0) {
				level.addParticle(ParticleTypes.SOUL, body.getX() + random.nextGaussian() * 0.25, body.getY() + random.nextDouble() * body.getBbHeight(),
					body.getZ() + random.nextGaussian() * 0.25, 0.0, 0.015, 0.0);
			}
			if (f.thinAt >= 0 && tick - f.thinAt >= THIN) {
				gone(level, f);
			}
		}
		for (int i = MARKS.size() - 1; i >= 0; i--) {
			Mark m = MARKS.get(i);
			if (tick > m.until()) {
				MARKS.remove(i);
				continue;
			}
			if (random.nextInt(3) == 0) {
				var kind = switch (m.kind()) {
					case "flame" -> ParticleTypes.FLAME;
					case "smoke" -> ParticleTypes.LARGE_SMOKE;
					default -> ParticleTypes.SOUL_FIRE_FLAME;
				};
				level.addParticle(kind, m.at().x + random.nextGaussian() * 0.15, m.at().y + 0.2 + random.nextDouble() * 0.4, m.at().z + random.nextGaussian() * 0.15, 0.0,
					0.02, 0.0);
			}
		}
		if (tick >= scene.length()) {
			// whatever is still there thins away, and the echo is over when the last has
			boolean left = false;
			for (Figure f : CAST) {
				if (f != null && BY_ID.containsKey(f.body.getId())) {
					if (f.thinAt < 0) {
						f.thinAt = tick;
					}
					left = true;
				}
			}
			if (!left || tick > scene.length() + THIN + 5) {
				stop();
			}
		}
	}

	private static void act(ClientLevel level, Echoes.Beat b) {
		if (b.who() < 0) {
			MARKS.add(new Mark(b.op(), new Vec3(b.to().x, ground(level, b.to()), b.to().z), tick + Math.max(1, b.n())));
			if (b.op().equals("flame")) {
				level.playLocalSound(b.to().x, b.to().y, b.to().z, SoundEvents.FIRECHARGE_USE, SoundSource.AMBIENT, 0.3F, 0.7F, false);
			}
			return;
		}
		Figure f = b.who() < CAST.size() ? CAST.get(b.who()) : null;
		if (f == null || !BY_ID.containsKey(f.body.getId())) {
			return;
		}
		LivingEntity body = f.body;
		switch (b.op()) {
			case "walk" -> {
				f.from = body.position();
				f.to = b.to();
				f.walkFrom = tick;
				f.walkTo = tick + Math.max(1, b.n());
			}
			case "face" -> {
				float yaw = (float)(Mth.atan2(b.to().z - body.getZ(), b.to().x - body.getX()) * Mth.RAD_TO_DEG) - 90.0F;
				body.setYRot(yaw);
				body.setYHeadRot(yaw);
				body.setYBodyRot(yaw);
			}
			case "swing" -> body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			case "crouch" -> {
				body.setShiftKeyDown(b.n() != 0);
				body.setPose(b.n() != 0 ? Pose.CROUCHING : Pose.STANDING);
			}
			case "fall" -> f.fellAt = tick;
			case "fade" -> {
				if (f.thinAt < 0) {
					f.thinAt = tick;
				}
			}
			default -> {
			}
		}
	}

	private static void gone(ClientLevel level, Figure f) {
		LivingEntity body = f.body;
		RandomSource random = level.getRandom();
		for (int i = 0; i < 5; i++) {
			level.addParticle(ParticleTypes.SOUL, body.getX() + random.nextGaussian() * 0.3, body.getY() + random.nextDouble() * body.getBbHeight(),
				body.getZ() + random.nextGaussian() * 0.3, 0.0, 0.03, 0.0);
		}
		BY_ID.remove(body.getId());
		level.removeEntity(body.getId(), Entity.RemovalReason.DISCARDED);
	}

	/** Ends the echo playing, if one is: every figure is gone. */
	private static void stop() {
		Minecraft minecraft = Minecraft.getInstance();
		for (Figure f : CAST) {
			if (f != null && minecraft.level != null && BY_ID.containsKey(f.body.getId())) {
				minecraft.level.removeEntity(f.body.getId(), Entity.RemovalReason.DISCARDED);
			}
		}
		CAST.clear();
		BY_ID.clear();
		MARKS.clear();
		playing = null;
		tick = 0;
	}
}
