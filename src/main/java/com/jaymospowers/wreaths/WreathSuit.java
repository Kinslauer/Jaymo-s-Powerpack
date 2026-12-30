package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The energy suit a sigil wreath turns into: called and put away from the skill bar ({@link #MOVE}). It forms over
 * {@link #UP_TICKS}, protects its wearer once it has closed ({@link #ARMOR}, less beside a power of their own), and drains the wreath
 * while it's up. It goes back into the wreath when the charge runs out, the wreath comes off, or its wearer sleeps, is downed or dies.
 * It comes by itself as the wreath is put on, if there's charge for it. It covers the body and limbs, and wears a mask ({@code
 * client/wreaths/WreathMask}, one to each wreath) that comes off and goes on again with the suit's own key, crouching ({@link #BARE}).
 *
 * <p>What everyone sees is worked out from {@link #STATE} and the world's clock ({@code client/wreaths/WreathLayer}), so somebody who
 * comes into view part way sees it part way.
 */
public final class WreathSuit {
	/** The suit on the skill bar, whichever wreath is worn. */
	public static final String MOVE = "wreath_suit";

	// ---- tuning (the wait is the bar's: data/jaymoskingdoms/spell/move_wreath_suit.json) ----
	/** How long the suit takes to form and to go back (ticks). */
	public static final int UP_TICKS = 48, DOWN_TICKS = 20;
	/** The charge it takes to call it, and what it drains every {@link #DRAIN_EVERY} ticks: about eight minutes from full. */
	static final int CALL_COST = 20, DRAIN = 2, DRAIN_EVERY = 20;
	/** What the closed suit adds for somebody without a power of their own. */
	static final double ARMOR = 8.0, TOUGHNESS = 4.0;

	private static final Identifier MODIFIER = JaymosPowers.id("wreath_suit");
	private static final List<Holder<Attribute>> GIVES = List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS);

	/** A suit forming or up ({@code on}), or going back; {@code wreath} the {@link SigilWreath}'s ordinal, {@code at} the game time it began. */
	public record State(int wreath, long at, boolean on) {
		static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, State::wreath,
			ByteBufCodecs.VAR_LONG, State::at, ByteBufCodecs.BOOL, State::on, State::new);

		/** How far formed it is at {@code time} (game ticks): 0 not at all, 1 closed. */
		public float formed(double time) {
			double since = Math.max(0.0, time - this.at);
			return (float) Math.clamp(this.on ? since / UP_TICKS : 1.0 - since / DOWN_TICKS, 0.0, 1.0);
		}
	}

	/** On a player (or one of the Farwatch, {@link WreathKeepers}), sent to everyone who sees them: their suit; none when it's put away. Not saved: a suit doesn't outlast a session. */
	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("wreath_suit"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));

	/** On a player, sent to everyone who sees them: they go without the mask. Kept. */
	public static final AttachmentType<Boolean> BARE = AttachmentRegistry.create(JaymosPowers.id("wreath_bare"),
		builder -> builder.persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Whether {@code player}'s face is behind their suit's mask (either side). */
	public static boolean masked(Player player) {
		return on(player) && !player.getAttachedOrElse(BARE, false);
	}

	/** The suit comes with the wreath: just put on, it forms, if there's charge enough that it isn't the last of it. */
	static void puts(ServerPlayer player, SigilWreath wreath, ItemStack stack) {
		if (!on(player) && (player.isCreative() || SigilWreaths.charge(stack) >= CALL_COST * 2)) {
			toggle(player, wreath, stack);
		}
	}

	private WreathSuit() {
	}

	/** Whether {@code player}'s suit is up or forming (either side). */
	public static boolean on(Player player) {
		State state = player.getAttached(STATE);
		return state != null && state.on;
	}

	/** Calls the suit out of the worn {@code stack}, or sends it back. False if the wreath has too little left. */
	static boolean toggle(ServerPlayer player, SigilWreath wreath, ItemStack stack) {
		if (on(player) && player.isShiftKeyDown()) {
			boolean bare = !player.getAttachedOrElse(BARE, false);
			player.setAttached(BARE, bare);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath." + (bare ? "bare" : "masked")).withColor(wreath.color));
			WreathWork.sound(player.level(), player.getEyePosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, bare ? 0.8F : 1.3F);
			return true;
		}
		if (on(player)) {
			putAway(player);
			return true;
		}
		if (!player.isCreative()) {
			if (SigilWreaths.charge(stack) < CALL_COST) {
				SigilWreaths.tooLow(player, stack);
				return false;
			}
			SigilWreaths.addCharge(stack, -CALL_COST);
		}
		call(player, wreath);
		return true;
	}

	/** The suit of {@code wreath} forms over {@code player}, or anybody else who wears one ({@link WreathKeepers}); nothing if it's on. */
	static void call(LivingEntity player, SigilWreath wreath) {
		State was = player.getAttached(STATE);
		if (was != null && was.on || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		// (one still going back turns round from where it had got to)
		long at = was == null || was.wreath != wreath.ordinal() ? now : now - Math.round(was.formed(now) * UP_TICKS);
		player.setAttached(STATE, new State(wreath.ordinal(), at, true));
		WreathFx.called(level, player, wreath);
	}

	/** Sends the suit back into the wreath from wherever it had got to; nothing if it isn't up. */
	static void putAway(LivingEntity player) {
		State was = player.getAttached(STATE);
		if (was == null || !was.on || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		player.setAttached(STATE, new State(was.wreath, now - Math.round((1.0F - was.formed(now)) * DOWN_TICKS), false));
		protect(player, 0.0F);
		WreathFx.gone(level, player, wreath(was));
	}

	/** Every tick for somebody who isn't a player and has one up: it forms, closes and goes back as a player's does, and drains nothing. */
	static void follow(LivingEntity wearer) {
		State state = wearer.getAttached(STATE);
		if (state == null || !(wearer.level() instanceof ServerLevel level)) {
			return;
		}
		long since = level.getGameTime() - state.at;
		if (!state.on) {
			if (since >= DOWN_TICKS) {
				wearer.removeAttached(STATE);
			}
		} else if (since < UP_TICKS) {
			WreathFx.forming(level, wearer, wreath(state), (int) since);
		} else if (since == UP_TICKS) {
			protect(wearer, 1.0F);
			WreathFx.closed(level, wearer, wreath(state));
		}
	}

	private static SigilWreath wreath(State state) {
		return SigilWreath.values()[state.wreath];
	}

	/** Every tick for each player: nothing at all while they've no suit. */
	static void tick(ServerPlayer player) {
		State state = player.getAttached(STATE);
		if (state == null) {
			return;
		}
		long since = player.level().getGameTime() - state.at;
		if (!state.on) {
			if (since >= DOWN_TICKS) {
				player.removeAttached(STATE);
			}
			return;
		}
		SigilWreath wreath = wreath(state);
		ItemStack stack = SigilWreaths.worn(player, wreath);
		if (stack.isEmpty() || !player.isAlive() || player.isSleeping() || Downed.isDowned(player)) {
			putAway(player);
			return;
		}
		if (since < UP_TICKS) {
			WreathFx.forming(player.level(), player, wreath, (int) since);
			return;
		}
		if (since == UP_TICKS) {
			protect(player, SigilWreaths.share(player));
			WreathFx.closed(player.level(), player, wreath);
		}
		if (since % DRAIN_EVERY != 0) {
			return;
		}
		// (looked at again now and then, as a power gained or lost changes how much it gives)
		protect(player, SigilWreaths.share(player));
		if (!player.isCreative()) {
			SigilWreaths.addCharge(stack, -DRAIN);
			if (SigilWreaths.charge(stack) == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.spent", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
				putAway(player);
			}
		}
	}

	/** Puts {@code strength} of the suit's protection on {@code player}, or takes it off (0). */
	private static void protect(LivingEntity player, float strength) {
		for (Holder<Attribute> attribute : GIVES) {
			@Nullable AttributeInstance has = player.getAttribute(attribute);
			if (has == null) {
				continue;
			}
			if (strength <= 0.0F) {
				has.removeModifier(MODIFIER);
			} else {
				has.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, (attribute == Attributes.ARMOR ? ARMOR : TOUGHNESS) * strength,
					AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}
}
