package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.gifted.GiftKit;
import com.jaymospowers.core.gifted.Gifted;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The stranger's gift (Andy's pick D7, q62, after inFAMOUS 2's two voices). Once your power is fully mastered
 * ({@link #mastered}), Jaymo's Kingdoms sends two gifted strangers to you, a gentle one and a ruthless one, each with three
 * steps of work of their kind; the one whose work you finish gives your power a new move in their flavour ({@link #grant}),
 * drawn in their own power's colour, and the other hunts you. It's on the ] wheel's Skills slice:
 * <ul>
 * <li><b>Ward</b> (the gentle stranger's): a ring of their colour round you; everyone near on your side gets a shield and
 * a little mending, and foes close in are pushed back. Every {@value #WARD_COOLDOWN} ticks.</li>
 * <li><b>Ruin</b> (the ruthless stranger's): a blast of their colour where you look (up to {@value #RUIN_REACH} blocks)
 * that burns and withers whoever's in it. Every {@value #RUIN_COOLDOWN} ticks.</li>
 * </ul>
 * Kingdoms reaches {@link #mastered}, {@link #grant}, {@link #colourOf} and {@link #corruptGift} by reflection.
 */
public final class StrangerGift {
	public static final String WARD = "ward", RUIN = "ruin";
	static final int WARD_COOLDOWN = 20 * 60, RUIN_COOLDOWN = 20 * 45;
	static final double WARD_REACH = 6.0, RUIN_REACH = 16.0, RUIN_RADIUS = 3.0;
	static final float RUIN_DAMAGE = 8.0F;

	/** The gift: which move, the stranger's colour, and their name. */
	public record Held(String kind, int colour, String from) {
		public static final Codec<Held> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Held::kind),
			Codec.INT.fieldOf("colour").forGetter(Held::colour),
			Codec.STRING.fieldOf("from").forGetter(Held::from)).apply(i, Held::new));
		public static final StreamCodec<ByteBuf, Held> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Held::kind, ByteBufCodecs.VAR_INT, Held::colour, ByteBufCodecs.STRING_UTF8, Held::from, Held::new);
	}

	public static final AttachmentType<Held> GIFT = AttachmentRegistry.create(JaymosPowers.id("stranger_gift"),
		builder -> builder.persistent(Held.CODEC).copyOnDeath().syncWith(Held.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** The wheel's press: use the gift. */
	public record Use() implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosPowers.id("stranger_gift_use"));
		public static final StreamCodec<ByteBuf, Use> CODEC = StreamCodec.unit(new Use());

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Long> READY_AT = new HashMap<>();

	private StrangerGift() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> use(context.player()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> READY_AT.clear());
	}

	/** Whether {@code player} holds a stranger's gift (both sides: synced to its holder). */
	public static boolean has(Player player) {
		return player.hasAttached(GIFT);
	}

	public static @Nullable Held of(Player player) {
		return player.getAttached(GIFT);
	}

	/** Whether {@code player}'s power is fully mastered: every ability open. */
	public static boolean mastered(Player player) {
		return Powers.of(player) != null && Mastery.unlocked(player) >= Mastery.ALL;
	}

	/** {@code player} is given the stranger {@code from}'s move ({@link #WARD} or {@link #RUIN}) in their colour. */
	public static void grant(ServerPlayer player, String kind, int colour, String from) {
		player.setAttached(GIFT, new Held(kind.equals(RUIN) ? RUIN : WARD, colour, from));
		MagicFx.orb(player.level(), player.position().add(0.0, 1.0, 0.0), 0.8F, colour, 30);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.stranger_gift.given." + kind, from));
	}

	/** The colour of the gifted power {@code power} ("wind"...), for a stranger who holds it. */
	public static int colourOf(String power) {
		GiftKit kit = Gifted.kit(power.contains(":") ? Identifier.parse(power) : JaymosPowers.id(power));
		return kit == null ? 0xDDE8F0 : kit.color();
	}

	/** A stranger's gift turned dark (the ruthless rival's). */
	public static boolean corruptGift(Entity entity) {
		return Gifted.corrupt(entity);
	}

	static void use(ServerPlayer player) {
		Held held = of(player);
		if (held == null || !player.isAlive() || player.isSpectator()) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now < READY_AT.getOrDefault(player.getUUID(), 0L)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.stranger_gift.not_ready",
				(READY_AT.get(player.getUUID()) - now + 19) / 20));
			return;
		}
		if (held.kind().equals(RUIN)) {
			ruin(level, player, held.colour());
			READY_AT.put(player.getUUID(), now + RUIN_COOLDOWN);
		} else {
			ward(level, player, held.colour());
			READY_AT.put(player.getUUID(), now + WARD_COOLDOWN);
		}
	}

	private static void ward(ServerLevel level, ServerPlayer player, int colour) {
		Vec3 at = player.position().add(0.0, 0.1, 0.0);
		MagicFx.ring(level, at, (float) WARD_REACH, colour);
		MagicFx.orb(level, player.position().add(0.0, 1.0, 0.0), 0.6F, colour, 20);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.3F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(WARD_REACH), LivingEntity::isAlive)) {
			if (e == player || allied(player, e)) {
				e.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 20 * 15, 1));
				e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20 * 5, 0));
			} else if (e instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == player || e instanceof net.minecraft.world.entity.monster.Enemy) {
				Vec3 push = e.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				if (push.lengthSqr() > 1.0E-4) {
					push = push.normalize().scale(1.2);
					e.push(push.x, 0.35, push.z);
					e.needsSync = true;
				}
			}
		}
	}

	private static void ruin(ServerLevel level, ServerPlayer player, int colour) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RUIN_REACH));
		HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(RUIN_REACH),
			e -> e != player && e.isAlive() && e.getBoundingBox().inflate(0.4).clip(eye, end).isPresent())) {
			// (the first body along the look takes it, not the wall behind)
			if (e.distanceToSqr(eye) < at.distanceToSqr(eye)) {
				at = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
			}
		}
		MagicFx.stroke(level, eye.add(player.getLookAngle().scale(0.6)), at, 0.25F, colour);
		MagicFx.blast(level, at, (float) RUIN_RADIUS, colour);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.8F, 0.9F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(RUIN_RADIUS),
			e -> e != player && e.isAlive() && !allied(player, e))) {
			e.hurtServer(level, level.damageSources().indirectMagic(player, player), RUIN_DAMAGE);
			e.igniteForSeconds(3.0F);
			e.addEffect(new MobEffectInstance(MobEffects.WITHER, 20 * 4, 0), player);
		}
	}

	/** On {@code player}'s side: a teammate or party member, or a pet of theirs. */
	private static boolean allied(ServerPlayer player, LivingEntity e) {
		if (e instanceof ServerPlayer other) {
			return TeamTime.allied(player, other);
		}
		return player.isAlliedTo(e) || e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwner() == player;
	}
}
