package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol's lift, for whoever can't fly (Andy's pick: they "carry some of the other empowered in their pods"). As a falling
 * world closes in a pod stands by the {@link StarGun gun} on the world under it. Get in and it puts you down on the edge of the
 * falling world's city; one waits for you there to take you back where you got in. When it's over they bring back whoever they
 * took.
 */
final class Lifts {
	// ---- tuning ----
	/** It stands this far from the gun (blocks). */
	private static final double LEAST = 5.0, MOST = 12.0;
	/** Up there, a pod comes down for you unless one is this near, this far from you. */
	private static final double THERE = 128.0, BESIDE = 6.0;
	/** The dark of the ride (ticks). */
	private static final int DARK = 50;

	private static final String LIFT = "jaymospowers_incursion_lift";

	/** Where somebody got in. */
	record Way(ResourceKey<Level> level, BlockPos at) {
		static final Codec<Way> CODEC = RecordCodecBuilder.create(i -> i.group(
			Level.RESOURCE_KEY_CODEC.fieldOf("level").forGetter(Way::level),
			BlockPos.CODEC.fieldOf("at").forGetter(Way::at)).apply(i, Way::new));
	}

	/** On a player who was taken up: the way back. */
	static final AttachmentType<Way> WAY = AttachmentRegistry.create(JaymosPowers.id("incursion_lift_way"), b -> b.persistent(Way.CODEC));

	private Lifts() {
	}

	static void init() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer rider) || !(entity instanceof PodEntity pod) || !pod.entityTags().contains(LIFT)
				|| pod.entityTags().contains(ZFighterPatrol.FLYING_TAG)) {
				return InteractionResult.PASS;
			}
			if (Landing.on(rider.level())) {
				back(rider);
			} else {
				go(rider);
			}
			return InteractionResult.SUCCESS_SERVER;
		});
	}

	static void tick(MinecraftServer server, Incursion.State state) {
		if (server.getTickCount() % 100 != 0 || !state.closing()) {
			return;
		}
		ServerLevel under = Incursion.level(server, state.target());
		StarGun.Gun gun = StarGun.of(server, state.target());
		if (under != null && gun != null && under.isLoaded(gun.at()) && under.getNearestPlayer(gun.at().getX(), gun.at().getY(), gun.at().getZ(), 96.0, false) != null
			&& under.getEntitiesOfClass(PodEntity.class, new AABB(gun.at()).inflate(MOST * 2.0), p -> p.entityTags().contains(LIFT)).isEmpty()) {
			call(under, gun.at(), LEAST, MOST);
		}
		ServerLevel there = Landing.level(server, state);
		if (there != null) {
			for (ServerPlayer player : Landing.there(there, state)) {
				if (player.hasAttached(WAY) && player.onGround()
					&& there.getEntitiesOfClass(PodEntity.class, player.getBoundingBox().inflate(THERE), p -> p.entityTags().contains(LIFT)).isEmpty()) {
					call(there, player.blockPosition(), BESIDE, BESIDE * 2.0);
				}
			}
		}
	}

	/** A pod to ride comes down near {@code by}. */
	private static void call(ServerLevel level, BlockPos by, double least, double most) {
		for (int i = 0; i < 12; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = Mth.lerp(level.getRandom().nextDouble(), least, most);
			BlockPos ground = ZFighterSpace.surface(level, Mth.floor(by.getX() + Math.cos(a) * r), Mth.floor(by.getZ() + Math.sin(a) * r));
			if (ground != null && level.canSeeSky(ground)) {
				PodEntity pod = ZFighterPatrol.dropPod(level, ground, down -> {
				});
				pod.addTag(LIFT);
				if (Landing.on(level)) {
					// (cleared away with everything else there)
					pod.addTag(Landing.TAG);
				}
				return;
			}
		}
	}

	private static void go(ServerPlayer rider) {
		Way way = new Way(rider.level().dimension(), rider.blockPosition());
		rider.level().playSound(null, rider.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 3.0F, 0.5F);
		if (Landing.drop(rider, Incursion.on(rider.level()))) {
			rider.setAttached(WAY, way);
			dark(rider);
		} else {
			rider.sendOverlayMessage(Component.translatable("message.jaymospowers.star_gun.quiet"));
		}
	}

	/** {@code player} has fallen up across the {@link Crossing line}: in the other world's air, with a pod to come for them on the ground there. */
	static void across(ServerPlayer player) {
		ServerLevel level = player.level();
		int x = player.getBlockX(), z = player.getBlockZ();
		Way way = new Way(level.dimension(), new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), z));
		if (Landing.drop(player, Incursion.on(level))) {
			player.setAttached(WAY, way);
			player.resetFallDistance();
			dark(player);
		}
	}

	/** Takes {@code rider} back where they got in; false if they weren't taken up. */
	static boolean back(ServerPlayer rider) {
		Way way = rider.removeAttached(WAY);
		@Nullable ServerLevel level = way == null ? null : rider.level().getServer().getLevel(way.level());
		if (level == null) {
			return false;
		}
		rider.stopRiding();
		rider.teleportTo(level, way.at().getX() + 0.5, way.at().getY(), way.at().getZ() + 0.5, Set.of(), rider.getYRot(), rider.getXRot(), true);
		rider.resetFallDistance();
		dark(rider);
		return true;
	}

	/** It's over: the pods standing by the gun go home. */
	static void leave(ServerLevel level, BlockPos gun) {
		for (PodEntity pod : level.getEntitiesOfClass(PodEntity.class, new AABB(gun).inflate(MOST * 2.0), p -> p.entityTags().contains(LIFT))) {
			ZFighterPatrol.liftOff(level, pod);
		}
	}

	private static void dark(ServerPlayer rider) {
		rider.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DARK, 0, false, false, false));
	}
}
