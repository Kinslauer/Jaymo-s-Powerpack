package com.jaymospowers.gear;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Wrestle;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.xenoform.GreatFoes;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The last shot (Andy's pick, 2026-12-29: "A last shot hidden on you. It fires once, even after a jailer has taken everything
 * else"): a tinker's barrel no longer than a thumb. Using it tucks it out of sight on you, one at a time. From then on it is
 * nowhere in your pack or your slots ({@link #HIDDEN}), so a search, a jailer or a captor finds nothing, and it is still there
 * when you wake in their chains. Last shot on the ] wheel (Utility) fires it where you look: one hard hit up close, and whoever
 * it hits is left reeling. With nobody in the way it goes for what holds you: Jaymo's Kingdoms breaks a shackle or a cell's
 * lock with it ({@link #LOCKS}). It is as loud as any gun.
 */
public final class LastShot {
	/** How far it carries (blocks), what it does, how hard it throws them back and how long they reel (ticks). */
	public static final double REACH = 10.0, PUSH = 1.1;
	public static final float HARM = 16.0F;
	public static final int REEL_TICKS = 60;
	private static final int FLASH = 0xFFD27A;

	public static Item ITEM;

	/** On a player: one is hidden on them (saved, kept through death as a captor's chains need, told to them alone). */
	public static final AttachmentType<Boolean> HIDDEN = AttachmentRegistry.create(JaymosPowers.id("last_shot"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/**
	 * What it can break when nobody is in the way: asked with whoever fired and the block it struck (null for none) and true
	 * for the first that gave. Jaymo's Kingdoms adds its shackles and cells.
	 */
	public static final List<BiPredicate<ServerPlayer, @Nullable BlockPos>> LOCKS = new ArrayList<>();

	/** The ] wheel's Last shot. */
	public record Fire() implements CustomPacketPayload {
		public static final Type<Fire> TYPE = new Type<>(JaymosPowers.id("last_shot"));
		public static final StreamCodec<ByteBuf, Fire> CODEC = StreamCodec.unit(new Fire());

		@Override
		public Type<Fire> type() {
			return TYPE;
		}
	}

	private LastShot() {
	}

	public static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("last_shot"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new Barrel(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(ITEM));
		PayloadTypeRegistry.serverboundPlay().register(Fire.TYPE, Fire.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Fire.TYPE, (payload, context) -> fire(context.player()));
	}

	/** Whether {@code player} has one hidden on them (the server, and their own client). */
	public static boolean hidden(Player player) {
		return player.getAttachedOrElse(HIDDEN, false);
	}

	/** Fires it, if there's one hidden on {@code player} and they've a hand to do it with. Whether it went off. */
	public static boolean fire(ServerPlayer player) {
		if (!hidden(player) || !player.isAlive() || player.isSpectator() || Downed.isDowned(player)) {
			return false;
		}
		player.removeAttached(HIDDEN);
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		BlockHitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		LivingEntity struck = struck(player, eye, wall.getLocation());
		Vec3 from = eye.add(look.scale(0.6)).add(0.0, -0.25, 0.0);
		Vec3 to = struck != null ? struck.getBoundingBox().getCenter() : wall.getLocation();
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		MagicFx.stroke(level, from, to, 0.05F, FLASH);
		MagicFx.blast(level, from, 0.4F, FLASH, 4);
		level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 8, 0.08, 0.08, 0.08, 0.02);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 2.0F, 0.6F);
		level.gameEvent(player, GameEvent.EXPLODE, from);
		Shakes.send(player, 0.5F);
		if (struck != null) {
			struck.hurtServer(level, level.damageSources().playerAttack(player), HARM);
			if (!GreatFoes.is(struck)) {
				struck.push(look.x * PUSH, 0.25, look.z * PUSH);
				struck.syncVelocity = true;
				if (struck instanceof Mob mob && mob.isAlive()) {
					Wrestle.stun(mob, REEL_TICKS);
				}
			}
			return true;
		}
		BlockPos at = wall.getType() == HitResult.Type.BLOCK ? wall.getBlockPos() : null;
		for (BiPredicate<ServerPlayer, @Nullable BlockPos> lock : LOCKS) {
			if (lock.test(player, at)) {
				return true;
			}
		}
		if (at != null) {
			MagicFx.blast(level, to, 0.3F, FLASH, 4);
		}
		return true;
	}

	/** The nearest body on the line from {@code eye} to {@code end}, their own mount and side passed over; or null. */
	private static @Nullable LivingEntity struck(ServerPlayer player, Vec3 eye, Vec3 end) {
		LivingEntity best = null;
		double nearest = Double.MAX_VALUE;
		for (LivingEntity body : player.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.0),
			e -> e != player && e.isAlive() && e.isPickable() && !(e instanceof ArmorStand) && e.getRootVehicle() != player.getRootVehicle() && !player.isAlliedTo(e)
				&& !(e instanceof Player other && (other.isCreative() || !player.canHarmPlayer(other))))) {
			Vec3 at = body.getBoundingBox().inflate(0.2).clip(eye, end).orElse(null);
			if (at != null && at.distanceToSqr(eye) < nearest) {
				nearest = at.distanceToSqr(eye);
				best = body;
			}
		}
		return best;
	}

	/** The barrel in the hand: using it hides it on you. */
	static final class Barrel extends Item {
		Barrel(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer who)) {
				return InteractionResult.SUCCESS;
			}
			if (hidden(who)) {
				who.sendOverlayMessage(Component.translatable("message.jaymospowers.last_shot.one").withStyle(ChatFormatting.GRAY));
				return InteractionResult.FAIL;
			}
			who.getItemInHand(hand).shrink(1);
			who.setAttached(HIDDEN, true);
			who.level().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
			who.sendOverlayMessage(Component.translatable("message.jaymospowers.last_shot.hidden").withStyle(ChatFormatting.YELLOW));
			return InteractionResult.SUCCESS_SERVER;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymospowers.last_shot").withStyle(ChatFormatting.GOLD));
			super.appendHoverText(stack, context, display, builder, flag);
		}
	}
}
