package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The grip (Andy, 2026-12-08, after Deepwoken's stance change: "a slower swinging, harder hitting two handed stance for
 * all one handed weapons (sword, axe etc) and similar one handed for high strength / might builds"). A player chooses it
 * from the ] wheel's Grip slot; the choice is kept and takes hold whenever what's in hand allows it.
 * <ul>
 * <li><b>Two hands on a one-handed weapon</b> (any but a dagger, a claw or fists, with the off hand empty): swings take
 * {@link #TWO_PACE} as long and land {@link #TWO_DAMAGE} harder, the guard is hit by it as by a two-handed weapon
 * ({@link Guard#blowWeight}), and its riposte is a great weapon's (a stagger).</li>
 * <li><b>One hand on a great weapon or a polearm</b>, with twice the Might the weapon asks (Kingdoms' weapon requirements,
 * {@code GearDemands#canOneHand}): swings take
 * {@link #ONE_PACE} as long and land at {@link #ONE_DAMAGE}, and it weighs on a guard as a one-hander does.</li>
 * </ul>
 * Swing pace is the weapon's attack speed (vanilla's and Better Combat's swings) and the string's wind-up
 * ({@link #pace}, {@code Fighting#swingRate}).
 */
public final class Grip {
	/** Two hands on a one-hander: how much longer its swings take, how much harder they land (times). */
	public static final float TWO_PACE = 1.25F, TWO_DAMAGE = 1.25F;
	/** One hand on a great weapon: how much shorter its swings take, how hard they land (times). */
	public static final float ONE_PACE = 0.85F, ONE_DAMAGE = 0.85F;
	/** How often (ticks) the grip's attribute changes are brought up to date with what's in hand. */
	static final int CHECK_EVERY = 5;

	/** On a player who has switched to the other grip. Saved, and told to everyone (poses read it). */
	public static final AttachmentType<Boolean> SWAPPED = AttachmentRegistry.create(JaymosPowers.id("grip_swapped"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private static final Identifier SPEED_ID = JaymosPowers.id("grip_speed"), DAMAGE_ID = JaymosPowers.id("grip_damage");

	/** Client to server: switch grip (the ] wheel's Grip slot). */
	public record Switch() implements CustomPacketPayload {
		public static final Type<Switch> TYPE = new Type<>(JaymosPowers.id("grip_switch"));
		public static final StreamCodec<ByteBuf, Switch> CODEC = StreamCodec.unit(new Switch());

		@Override
		public Type<Switch> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: hold weapons in the other grip ({@code other}) or their own, chosen in the Within's editor (Andy,
	 * 2026-12-17: "there should also be a button to toggle the grip on the within combo screen"). Unlike the wheel's
	 * {@link Switch}, nothing need be in hand: the choice is kept and takes hold whenever what's in hand allows it.
	 */
	public record Choose(boolean other) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosPowers.id("grip_choose"));
		public static final StreamCodec<ByteBuf, Choose> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Choose::other, Choose::new);

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	private Grip() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Switch.TYPE, Switch.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Switch.TYPE, (payload, ctx) -> toggle(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, ctx) -> choose(ctx.player(), payload.other()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				apply(player);
			}
		});
	}

	/** Whether {@code body} has chosen the other grip (both sides). */
	public static boolean swapped(LivingEntity body) {
		return Boolean.TRUE.equals(body.getAttached(SWAPPED));
	}

	/** A one-handed weapon {@code body} could take in both hands just now: not a dagger, claw or fists, the off hand empty. */
	static boolean canTwoHand(LivingEntity body) {
		ItemStack main = body.getMainHandItem();
		if (Armed.kind(main) != Armed.Kind.ONE_HAND || !body.getOffhandItem().isEmpty()) {
			return false;
		}
		WeaponKind kind = WeaponKind.of(main);
		return kind != WeaponKind.DAGGER && kind != WeaponKind.CLAW && kind != WeaponKind.FIST;
	}

	/** A one-handed weapon too light to take in both hands (a dagger, a claw, fists), with the off hand empty: it pairs instead. */
	static boolean light(LivingEntity body) {
		ItemStack main = body.getMainHandItem();
		WeaponKind kind = WeaponKind.of(main);
		return DualWield.pairs(main) && body.getOffhandItem().isEmpty()
			&& (kind == WeaponKind.DAGGER || kind == WeaponKind.CLAW || kind == WeaponKind.FIST);
	}

	/**
	 * A great weapon or polearm {@code body} is strong enough to swing in one hand: a player with the Might for it, or an NPC
	 * that switched grip (only Kingdoms' masters do: {@code NpcGrip}).
	 */
	static boolean canOneHand(LivingEntity body) {
		Armed.Kind kind = Armed.kind(body.getMainHandItem());
		if (kind != Armed.Kind.TWO_HAND && kind != Armed.Kind.POLE) {
			return false;
		}
		// (a katana held in one hand is the Iai stance, there for anyone who knows the forms: KatanaForms)
		// (Andy's weapon requirements, 2026-12-17, r-one) twice the weapon's own Might need (Kingdoms' GearDemands)
		return body instanceof Player player ? player.isCreative() || KingdomsCompat.canOneHand(player, body.getMainHandItem())
			|| KatanaForms.isKatana(body.getMainHandItem()) : swapped(body);
	}

	/** The grip {@code body}'s main hand weapon is held in just now, or null for no weapon. */
	public static Armed.@Nullable Kind kind(LivingEntity body) {
		Armed.Kind kind = Armed.kind(body.getMainHandItem());
		if (kind == null || !swapped(body)) {
			return kind;
		}
		if (kind == Armed.Kind.ONE_HAND && canTwoHand(body)) {
			return Armed.Kind.TWO_HAND;
		}
		return kind != Armed.Kind.ONE_HAND && canOneHand(body) ? Armed.Kind.ONE_HAND : kind;
	}

	/** Whether {@code body} swings its weapon in both hands just now (a great weapon, a polearm, or a one-hander so gripped). */
	public static boolean twoHanded(LivingEntity body) {
		Armed.Kind kind = kind(body);
		return kind == Armed.Kind.TWO_HAND || kind == Armed.Kind.POLE;
	}

	/** How long {@code player}'s swings take, times their weapon's own (1 in its own grip). */
	public static float pace(Player player) {
		Armed.Kind own = Armed.kind(player.getMainHandItem());
		Armed.Kind held = kind(player);
		if (own == held || own == null) {
			return 1.0F;
		}
		return held == Armed.Kind.TWO_HAND && own == Armed.Kind.ONE_HAND ? TWO_PACE : ONE_PACE;
	}

	/**
	 * The ] wheel's Grip: switch to the other grip, saying what it is now (or why it can't be). With a pair in hand it puts
	 * the off-hand weapon away; with a weapon too light for both hands and the off hand empty, it draws a partner for it
	 * ({@link DualWield}).
	 */
	static void toggle(ServerPlayer player) {
		// (2026-12-17) a drawn Iai katana goes home first (KatanaForms#sheathe)
		if (KatanaForms.sheathe(player)) {
			return;
		}
		// (Andy's bow picks s1) a bow takes up or leaves the aimed stance (BowSet)
		if (BowSet.toggle(player)) {
			return;
		}
		if (DualWield.pair(player)) {
			boolean stowed = DualWield.stow(player);
			player.sendOverlayMessage(Component.translatable(stowed ? "message.jaymospowers.grip.stow" : "message.jaymospowers.grip.full"));
			if (stowed) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, 1.2F);
			}
			return;
		}
		if (!swapped(player) && light(player)) {
			boolean drawn = DualWield.draw(player);
			player.sendOverlayMessage(drawn ? Component.translatable("message.jaymospowers.grip.pair", player.getOffhandItem().getHoverName())
				: Component.translatable(DualWield.shortOfAll ? "message.jaymospowers.grip.pair_short" : "message.jaymospowers.grip.light"));
			if (drawn) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
			}
			return;
		}
		boolean now = !swapped(player);
		if (now && !canTwoHand(player) && !canOneHand(player)) {
			Armed.Kind kind = Armed.kind(player.getMainHandItem());
			String why = kind == null ? "none" : kind == Armed.Kind.ONE_HAND ? (player.getOffhandItem().isEmpty() ? "light" : "offhand")
				: "might";
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.grip." + why, KingdomsCompat.oneHandMight(player.getMainHandItem())));
			return;
		}
		if (now) {
			player.setAttached(SWAPPED, true);
		} else {
			player.removeAttached(SWAPPED);
		}
		apply(player);
		Armed.Kind kind = kind(player);
		player.sendOverlayMessage(Component.translatable(!now ? "message.jaymospowers.grip.own"
			: kind == Armed.Kind.TWO_HAND ? "message.jaymospowers.grip.two" : "message.jaymospowers.grip.one"));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	/**
	 * The editor's grip button ({@link Choose}): {@code player} holds weapons in the other grip from now on, or their own,
	 * whatever is in hand just now. Says what it means for what's in hand, if anything is.
	 */
	static void choose(ServerPlayer player, boolean other) {
		if (other == swapped(player)) {
			return;
		}
		if (other) {
			player.setAttached(SWAPPED, true);
		} else {
			player.removeAttached(SWAPPED);
		}
		apply(player);
		Armed.Kind own = Armed.kind(player.getMainHandItem()), held = kind(player);
		String line = !other ? "own" : own != null && held != own ? held == Armed.Kind.TWO_HAND ? "two" : "one" : "chosen";
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.grip." + line));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	/** Brings {@code player}'s swing speed and damage in line with the grip they hold just now. */
	static void apply(ServerPlayer player) {
		float pace = pace(player);
		float damage = pace == 1.0F ? 1.0F : pace > 1.0F ? TWO_DAMAGE : ONE_DAMAGE;
		modify(player.getAttribute(Attributes.ATTACK_SPEED), SPEED_ID, 1.0F / pace);
		modify(player.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID, damage);
	}

	private static void modify(@Nullable AttributeInstance attribute, Identifier id, float times) {
		if (attribute == null) {
			return;
		}
		AttributeModifier had = attribute.getModifier(id);
		double amount = times - 1.0F;
		if (had != null && Math.abs(had.amount() - amount) < 1.0E-4) {
			return;
		}
		attribute.removeModifier(id);
		if (Math.abs(amount) > 1.0E-4) {
			attribute.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
