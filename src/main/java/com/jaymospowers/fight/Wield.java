package com.jaymospowers.fight;

import static com.jaymospowers.fight.anim.BodyClips.*;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Lash;
import com.jaymospowers.armory.Toolbelt;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.gear.WeaponKind;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jspecify.annotations.Nullable;

/**
 * How a player's hands share their weapons, on the core.
 * <ul>
 * <li><b>The other grip</b> (Andy, 2026-12-08: "a slower swinging, harder hitting two handed stance for all one handed weapons
 * (sword, axe etc) and similar one handed for high strength / might builds"), switched on the ] wheel and kept: a one-handed
 * weapon, but a dagger, in both hands with the off hand empty; a great weapon or a polearm in one with twice the Might it asks.</li>
 * <li><b>A pair</b> (Andy, 2026-12-12: "you should also be able to dual wield any one handed weapon except flails"): the hands
 * strike in turn, the third blow is both blades crossing, and the last both sweeping. A steered blow, or one picked at the
 * Within rack, is one hand's.</li>
 * </ul>
 * Armed people and monsters who fight on the core hold theirs so too ({@link #settle(Mob, int)}, {@link Fencer#hands}).
 * The strokes are the weapon's own clips, the off hand's mirrored ({@link #split}), so the blade that cuts is the one you see.
 */
public final class Wield {
	/** Two hands on a one-hander: how much longer its strokes take, how much harder they land (times); and one hand on a great weapon. */
	public static final float TWO_PACE = 1.25F, TWO_DAMAGE = 1.25F, ONE_PACE = 0.85F, ONE_DAMAGE = 0.85F;
	/** An off-hand blow's share of the same weapon's in the main hand, and the least and most it comes to for unlike ones. */
	static final float OFF_SHARE = 0.8F, OFF_LEAST = 0.35F, OFF_MOST = 1.0F;
	/** Each blade's share of a blow with both, against one main-hand blow. */
	static final float BOTH_EACH = 0.6F;
	/** How much of a clip's turn and lean to the side the body keeps while both hands do the same. */
	private static final float LEVEL = 0.25F;
	/** How often (ticks) the grip a player has is brought up to date with what's in hand. */
	private static final int CHECK_EVERY = 5;

	/** Which hands a stroke is. */
	public static final byte MAIN = 0, OFF = 1, BOTH = 2;
	/** No hand asked for: a pair's take turns. */
	public static final byte ANY = -1;
	/** The grip a weapon is in: its own, two hands on a one-hander, one on a great weapon. */
	static final int OWN = 0, TWO = 1, ONE = 2;

	/** On a player who has switched to the other grip. Saved. */
	public static final AttachmentType<Boolean> SWAPPED = AttachmentRegistry.create(JaymosPowers.id("grip_swapped"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/** What that comes to for the weapon in hand ({@link #TWO} or {@link #ONE}), told to everyone who draws them. */
	private static final AttachmentType<Integer> NOW = AttachmentRegistry.create(JaymosPowers.id("grip_now"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** The tool belt slot (numbered as in {@link Toolbelt#all}) a pair's second weapon was drawn from; none if the inventory. Saved. */
	private static final AttachmentType<Integer> FROM = AttachmentRegistry.create(JaymosPowers.id("dual_from"), builder -> builder.persistent(Codec.INT));

	/** Client to server: switch grip (the ] wheel's Grip slot). */
	public record Switch() implements CustomPacketPayload {
		public static final Type<Switch> TYPE = new Type<>(JaymosPowers.id("grip_switch"));
		public static final StreamCodec<ByteBuf, Switch> CODEC = StreamCodec.unit(new Switch());

		@Override
		public Type<Switch> type() {
			return TYPE;
		}
	}

	/** Client to server: have the other grip, or the weapon's own, whatever is in hand (the Within editor's button). */
	public record Choose(boolean other) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosPowers.id("grip_choose"));
		public static final StreamCodec<ByteBuf, Choose> CODEC = ByteBufCodecs.BOOL.map(Choose::new, Choose::other);

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	private Wield() {
	}

	static void init() {
		if (!FightModules.GRIPS) {
			return;
		}
		KatanaSheath.init();
		BowStance.init();
		PayloadTypeRegistry.serverboundPlay().register(Switch.TYPE, Switch.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Switch.TYPE, (payload, context) -> toggle(context.player()));
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, context) -> choose(context.player(), payload.other()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					settle(player);
				}
			}
		});
	}

	// ---------------------------------------------------------------- the other grip

	/** Whether {@code player} has chosen the other grip. */
	public static boolean swapped(Player player) {
		return Boolean.TRUE.equals(player.getAttached(SWAPPED));
	}

	/** {@code player} has chosen the {@code other} grip or not, kept for every weapon that has one. */
	static void choose(ServerPlayer player, boolean other) {
		Swing.cancelRecovery(player);
		if (!player.isAlive() || player.isSpectator() || Swing.busy(player)) {
			return;
		}
		KatanaSheath.out(player);
		if (other) {
			player.setAttached(SWAPPED, true);
		} else {
			player.removeAttached(SWAPPED);
		}
		settle(player);
	}

	/** Brings {@link #NOW} in line with what {@code player} holds. */
	static void settle(ServerPlayer player) {
		now(player, !swapped(player) ? OWN : canTwoHand(player) ? TWO : canOneHand(player) ? ONE : OWN);
	}

	/**
	 * The grip {@code mob}, a fighter of {@code step} ({@link Fencer}), takes: half of those from trained up have a one-hander in
	 * both hands when the off hand is free, and a master with the Might for it a great weapon in one, all with something in the
	 * other hand and half of the rest. Whose half it's in is its own for good. One in a school of the east holds its weapon as
	 * that does.
	 */
	static void settle(Mob mob, int step) {
		if (!FightModules.GRIPS) {
			return;
		}
		Style style = Style.of(mob.getMainHandItem());
		boolean half = testHalf != null ? testHalf : (mob.getUUID().getLeastSignificantBits() & 1L) == 0L;
		now(mob, style == null || School.arm(mob) != null ? OWN
			: step >= Fencer.TRAINED && half && canTwoHand(mob) ? TWO
			: step >= Fencer.MASTER && style.grip.both() && (half || !mob.getOffhandItem().isEmpty()) && KingdomsCompat.canOneHand(mob, mob.getMainHandItem()) ? ONE : OWN);
	}

	/** (Tests) whether an NPC is of the half that takes the other grip. */
	static @Nullable Boolean testHalf;

	private static void now(LivingEntity body, int now) {
		if (body.getAttachedOrElse(NOW, OWN) != now) {
			if (now == OWN) {
				body.removeAttached(NOW);
			} else {
				body.setAttached(NOW, now);
			}
		}
	}

	private static boolean canTwoHand(LivingEntity body) {
		Style style = Style.of(body.getMainHandItem());
		return style != null && style.grip == Grip.ONE && style != Style.DAGGER && body.getOffhandItem().isEmpty();
	}

	private static boolean canOneHand(Player player) {
		Style style = Style.of(player.getMainHandItem());
		return style != null && style.grip.both() && (player.isCreative() || KingdomsCompat.canOneHand(player, player.getMainHandItem()));
	}

	/** The grip {@code body} has a weapon of {@code style} in: {@link #OWN}, {@link #TWO} or {@link #ONE}. Both sides. */
	static int grip(LivingEntity body, Style style) {
		if (!FightModules.GRIPS) {
			return OWN;
		}
		int now = body.getAttachedOrElse(NOW, OWN);
		return now == TWO && style.grip == Grip.ONE && style != Style.DAGGER && body.getOffhandItem().isEmpty() || now == ONE && style.grip.both() ? now : OWN;
	}

	/** How {@code body}'s hands are on a weapon of {@code style}. */
	static Grip hold(LivingEntity body, Style style) {
		return switch (grip(body, style)) {
			case TWO -> Grip.HILT;
			case ONE -> Grip.ONE;
			default -> style.grip;
		};
	}

	/** The world's ticks {@code move} takes in the grip it's in, or 0 for its own. */
	static int ticks(int grip, Style style, Move move) {
		return grip == OWN || move == style.plunge ? 0 : Math.round(move.duration() * (grip == TWO ? TWO_PACE : ONE_PACE));
	}

	/** What {@code swing}'s grip and hands make of its blow. */
	static float force(Swing swing) {
		float share = swing.hands == OFF ? offShare(swing.owner) : swing.hands == BOTH ? BOTH_EACH * (1.0F + offShare(swing.owner)) : 1.0F;
		return share * (swing.grip == TWO ? TWO_DAMAGE : swing.grip == ONE ? ONE_DAMAGE : 1.0F);
	}

	/** How {@code swing}'s weapon weighs in a clash. */
	static WeaponKind.@Nullable Carry carry(Swing swing) {
		return swing.grip == TWO ? WeaponKind.Carry.TWO_HAND : swing.grip == ONE ? WeaponKind.Carry.ONE_HAND : WeaponKind.carry(swing.weapon);
	}

	// ---------------------------------------------------------------- a pair

	/** Whether {@code stack} can be one of a pair: a one-handed weapon, not a flail. */
	static boolean pairs(ItemStack stack) {
		Style style = Style.of(stack);
		return style != null && style.grip == Grip.ONE && !Lash.isFlail(stack);
	}

	/** Whether {@code body} fights with a weapon in each hand. Both sides. */
	public static boolean pair(LivingEntity body) {
		return FightModules.GRIPS && !body.getOffhandItem().isEmpty() && pairs(body.getMainHandItem()) && pairs(body.getOffhandItem());
	}

	/**
	 * Whether each of {@code body}'s hands has a weapon that strikes by itself (Andy, 2026-12-31: "make left click fire the left
	 * weapon, and right click fire the right, across all dual wield including melee"): a pair, or a fist weapon on each hand.
	 */
	public static boolean eachHand(LivingEntity body) {
		return pair(body) || Fists.pair(body);
	}

	/** How hard an off-hand blow of {@code body}'s pair lands against the main hand's. */
	static float offShare(LivingEntity body) {
		// (1: what a bare hand adds, so the ratio never divides by nothing)
		double ratio = (1.0 + damage(body.getOffhandItem())) / (1.0 + damage(body.getMainHandItem()));
		return (float) Math.clamp(ratio * OFF_SHARE, OFF_LEAST, OFF_MOST);
	}

	private static double damage(ItemStack stack) {
		double total = 0.0;
		for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
			if (entry.attribute().is(Attributes.ATTACK_DAMAGE) && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) {
				total += entry.modifier().amount();
			}
		}
		return total;
	}

	/** The stroke both of {@code body}'s blades make at {@code step} of the string (1 to 4): crossing on the third, sweeping on the last; null for a stroke of one hand's. */
	static @Nullable Move together(LivingEntity body, Style style, int step, boolean own) {
		return own || step < 3 || !pair(body) ? null : style.moves[step == 3 ? 0 : 1];
	}

	/**
	 * Lays {@code clip}'s frame on the two hands of a pair: {@code body} gets the torso, the legs and the main hand, {@code other}
	 * the off hand, mirrored. A hand not in the stroke is carried as {@code rest} has it.
	 */
	public static void split(float[] clip, int hands, float[] rest, float[] body, float[] other) {
		boolean off = hands == OFF;
		float turn = off ? -1.0F : hands == BOTH ? LEVEL : 1.0F;
		System.arraycopy(clip, 0, body, 0, CHANNELS);
		body[TWIST] = clip[TWIST] * turn;
		body[BANK] = clip[BANK] * turn;
		body[HEAD_YAW] = clip[HEAD_YAW] * turn;
		body[STRIDE] = clip[STRIDE] * (off ? -1.0F : 1.0F);
		System.arraycopy(hands == MAIN ? rest : clip, 0, other, 0, CHANNELS);
		if (off) {
			for (int channel : ARM) {
				body[channel] = rest[channel];
			}
		}
	}

	private static final int[] ARM = {REACH_YAW, REACH_LIFT, REACH, BLADE_YAW, BLADE_LIFT, ROLL, BRACE};

	/** How {@code style}'s weapon is carried by a hand that isn't striking. */
	public static float[] rest(Style style, float[] into) {
		Clip idle = style.clips.get(Motion.IDLE);
		if (idle != null) {
			idle.sample(0.0F, into);
		}
		return into;
	}

	// ---------------------------------------------------------------- the switch

	/**
	 * The ] wheel's Grip: the other grip, saying what it is now or why it can't be. A pair has its second weapon put away; a
	 * dagger, too light for both hands, has a partner drawn for it.
	 */
	static void toggle(ServerPlayer player) {
		Swing.cancelRecovery(player);
		if (!player.isAlive() || player.isSpectator() || Swing.busy(player)) {
			return;
		}
		if (BowStance.toggle(player) || KatanaSheath.sheathe(player)) {
			return;
		}
		KatanaSheath.out(player);
		if (pair(player)) {
			boolean stowed = stow(player);
			say(player, stowed ? "stow" : "full", stowed ? 1.2F : 0.0F);
			return;
		}
		Style style = Style.of(player.getMainHandItem());
		if (!swapped(player) && style == Style.DAGGER && player.getOffhandItem().isEmpty()) {
			boolean[] passedOver = {false};
			boolean drawn = draw(player, passedOver);
			say(player, drawn ? "pair" : passedOver[0] ? "pair_short" : "light", drawn ? 1.6F : 0.0F, player.getOffhandItem().getHoverName());
			return;
		}
		boolean now = !swapped(player);
		if (now && !canTwoHand(player) && !canOneHand(player)) {
			say(player, style == null ? "none" : style.grip.both() ? "might" : "offhand", 0.0F, KingdomsCompat.oneHandMight(player.getMainHandItem()));
			return;
		}
		if (now) {
			player.setAttached(SWAPPED, true);
		} else {
			player.removeAttached(SWAPPED);
		}
		settle(player);
		say(player, !now ? "own" : player.getAttachedOrElse(NOW, OWN) == TWO ? "two" : "one", 1.4F);
	}

	private static void say(ServerPlayer player, String what, float pitch, Object... with) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.grip." + what, with));
		if (pitch > 0.0F) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, pitch);
		}
	}

	/**
	 * Takes a partner for {@code player}'s weapon into the empty off hand, from the tool belt or the inventory (Andy, 2026-12-18:
	 * "GRIP switching doesnt account for weapons in the toolbelt"): one of the same kind if there is one, else any that pairs, the
	 * belt's first between two alike. False if there's none; {@code passedOver} says one was left for asking more than they have.
	 */
	private static boolean draw(ServerPlayer player, boolean[] passedOver) {
		ItemStack main = player.getMainHandItem();
		WeaponKind kind = WeaponKind.of(main);
		List<ItemStack> belt = Toolbelt.all(player);
		int hung = best(player, main, kind, belt, -1, passedOver);
		Inventory inventory = player.getInventory();
		List<ItemStack> pack = new ArrayList<>(Inventory.INVENTORY_SIZE);
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			pack.add(inventory.getItem(i));
		}
		int packed = best(player, main, kind, pack, inventory.getSelectedSlot(), passedOver);
		boolean hungAlike = hung >= 0 && WeaponKind.of(belt.get(hung)) == kind, packedAlike = packed >= 0 && WeaponKind.of(pack.get(packed)) == kind;
		if (hung >= 0 && (hungAlike || !packedAlike) && Toolbelt.drawToOffHand(player, hung)) {
			player.setAttached(FROM, hung);
			return true;
		}
		if (packed < 0) {
			return false;
		}
		ItemStack taken = inventory.getItem(packed);
		inventory.setItem(packed, ItemStack.EMPTY);
		player.setItemInHand(InteractionHand.OFF_HAND, taken);
		player.removeAttached(FROM);
		return true;
	}

	private static int best(ServerPlayer player, ItemStack main, @Nullable WeaponKind kind, List<ItemStack> stacks, int skip, boolean[] passedOver) {
		int best = -1;
		for (int i = 0; i < stacks.size(); i++) {
			ItemStack stack = stacks.get(i);
			if (i == skip || !pairs(stack)) {
				continue;
			}
			if (!player.isCreative() && KingdomsCompat.pairShort(player, main, stack)) {
				passedOver[0] = true;
				continue;
			}
			if (WeaponKind.of(stack) == kind) {
				return i;
			}
			if (best < 0) {
				best = i;
			}
		}
		return best;
	}

	/** Puts {@code player}'s second weapon away: on the belt slot it came from, else in an empty inventory slot, else on any belt slot that takes it. */
	private static boolean stow(ServerPlayer player) {
		Integer from = player.removeAttached(FROM);
		if (from != null && Toolbelt.stowOffHand(player, from) >= 0) {
			return true;
		}
		Inventory inventory = player.getInventory();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (i != inventory.getSelectedSlot() && inventory.getItem(i).isEmpty()) {
				inventory.setItem(i, player.getOffhandItem());
				player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				return true;
			}
		}
		return Toolbelt.stowOffHand(player, -1) >= 0;
	}
}
