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
import net.minecraft.server.level.ServerPlayer;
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
 * It covers the body and limbs only, never the head.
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

	/** On a player, sent to everyone who sees them: their suit; none when it's put away. Not saved: a suit doesn't outlast a session. */
	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("wreath_suit"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));

	private WreathSuit() {
	}

	/** Whether {@code player}'s suit is up or forming (either side). */
	public static boolean on(Player player) {
		State state = player.getAttached(STATE);
		return state != null && state.on;
	}

	/** Calls the suit out of the worn {@code stack}, or sends it back. False if the wreath has too little left. */
	static boolean toggle(ServerPlayer player, SigilWreath wreath, ItemStack stack) {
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
		long now = player.level().getGameTime();
		State was = player.getAttached(STATE);
		// (one still going back turns round from where it had got to)
		long at = was == null || was.wreath != wreath.ordinal() ? now : now - Math.round(was.formed(now) * UP_TICKS);
		player.setAttached(STATE, new State(wreath.ordinal(), at, true));
		WreathFx.called(player.level(), player, wreath);
		return true;
	}

	/** Sends the suit back into the wreath from wherever it had got to; nothing if it isn't up. */
	static void putAway(ServerPlayer player) {
		State was = player.getAttached(STATE);
		if (was == null || !was.on) {
			return;
		}
		long now = player.level().getGameTime();
		player.setAttached(STATE, new State(was.wreath, now - Math.round((1.0F - was.formed(now)) * DOWN_TICKS), false));
		protect(player, 0.0F);
		WreathFx.gone(player.level(), player, wreath(was));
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
			protect(player, SigilWreaths.strength(player));
			WreathFx.closed(player.level(), player, wreath);
		}
		if (since % DRAIN_EVERY != 0) {
			return;
		}
		// (looked at again now and then, as a power gained or lost changes how much it gives)
		protect(player, SigilWreaths.strength(player));
		if (!player.isCreative()) {
			SigilWreaths.addCharge(stack, -DRAIN);
			if (SigilWreaths.charge(stack) == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.spent", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
				putAway(player);
			}
		}
	}

	/** Puts {@code strength} of the suit's protection on {@code player}, or takes it off (0). */
	private static void protect(ServerPlayer player, float strength) {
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
