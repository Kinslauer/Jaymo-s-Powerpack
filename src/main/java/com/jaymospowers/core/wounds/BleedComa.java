package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.blood.BleedOut;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-23): "a player who bleeds out suffers a death, they can be brought back from the brink but will be
 * unconcious until they recover, and will have to be put in bed and given food and drink. an effective 5m coma".
 * <ul>
 * <li><b>The brink.</b> A downed player whose blood runs out ({@link BleedOut#dry}) is out cold, with no mashing awake, for
 * {@link #BRINK_TICKS}. Nobody comes and it's their death, by bleeding, rolled on as any death ({@link Mortality}: left for
 * dead, or final). They may still give up (hold sneak), as anyone passed out can.</li>
 * <li><b>Brought back.</b> Within that time a friend does the usual revive (sneak, kneel, hold use: {@link Downed}) and
 * binds every open cut ({@link Bleeding}: no cut left bleeding), in either order. Both done, the death is stopped and the
 * coma starts.</li>
 * <li><b>The coma.</b> Out cold, no bleeding out, no mashing awake and no giving up. A friend gives them food and a drink:
 * the item used on the body ({@link #feed}), eaten or drunk by them as their own (its food, Kitchen's thirst, its
 * effects), what's left of it (a bowl, a bottle, a waterskin with a sip less) back in the giver's hand. A carrier using a
 * bed lays them in it ({@link #layInBed}). Fed, watered and in a bed, they wake when they choose: a hold of sneak
 * ({@link #WAKE_TICKS}), as rising. Their blood comes back as anyone's on their feet ({@link BleedOut}).</li>
 * </ul>
 * A bed or a fire doesn't keep the bled-dry: {@link DownedStruggle}'s rest and {@link Resting}'s fire both leave them to this.
 */
public final class BleedComa {
	/** How long a friend has to bring them back, from the moment they run dry (ticks: a minute). */
	public static final int BRINK_TICKS = 1200;
	/** How long sneak is held to wake from the coma once they're ready (ticks), as a rise. */
	public static final int WAKE_TICKS = 60;
	/** How often the brink's bar and the coma's line are sent (ticks). */
	static final int HINT_TICKS = 10, COMA_HINT_TICKS = 40;
	/**
	 * The coma's needs, as bits; and {@link #CARED}: Kingdoms' villagers (or field medics) saw to them where they lie, which
	 * stands for the bed ({@link #tended}).
	 */
	static final int FED = 1, WATERED = 2, CARED = 4;

	/** On a player on the brink: the game time they ran dry, shifted up one; the low bit set once they've been revived. Saved. */
	public static final AttachmentType<Long> BRINK = AttachmentRegistry.create(JaymosPowers.id("bleed_brink"),
		builder -> builder.persistent(Codec.LONG));
	/** On a player in the coma: what they've been given ({@link #FED}, {@link #WATERED}). Saved. */
	public static final AttachmentType<Integer> COMA = AttachmentRegistry.create(JaymosPowers.id("bleed_coma"),
		builder -> builder.persistent(Codec.INT));

	/** Player → ticks of sneak held toward waking. Not saved: a relog starts it again. */
	private static final Map<UUID, Integer> WAKING = new HashMap<>();

	private BleedComa() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer carrier)
				|| !(level instanceof ServerLevel server)) {
				return InteractionResult.PASS;
			}
			BlockState state = level.getBlockState(hit.getBlockPos());
			if (!(state.getBlock() instanceof AbstractBedBlock)) {
				return InteractionResult.PASS;
			}
			Carry.Carrying carrying = carrier.getAttached(Carry.CARRYING);
			if (carrying == null || !(level.getEntity(carrying.target()) instanceof ServerPlayer patient) || !inComa(patient)) {
				return InteractionResult.PASS;
			}
			layInBed(server, carrier, patient, hit.getBlockPos(), state);
			return InteractionResult.SUCCESS_SERVER;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAKING.clear());
	}

	// ---- state ------------------------------------------------------------------------------------------------------------

	/** Whether {@code entity} has bled dry and lies on the brink (revived or not yet). */
	public static boolean onBrink(Entity entity) {
		return entity.hasAttached(BRINK);
	}

	/** Whether {@code entity} lies in the coma of one brought back from bleeding out. */
	public static boolean inComa(Entity entity) {
		return entity.hasAttached(COMA);
	}

	/** On the brink or in the coma: nothing but this class brings them round. */
	public static boolean holds(Entity entity) {
		return onBrink(entity) || inComa(entity);
	}

	/** Whether one on the brink has had the revive already (their cuts are what's left). */
	static boolean revived(Entity entity) {
		Long brink = entity.getAttached(BRINK);
		return brink != null && (brink & 1L) != 0L;
	}

	/**
	 * Blood put back into {@code body} (at least {@code share} of it) by something that can (a bonded symbiote filling
	 * what's missing): no longer on the brink or in the coma, so it can be got up.
	 */
	public static void bloodBack(LivingEntity body, float share) {
		com.jaymospowers.core.blood.BleedOut.atLeast(body, share);
		forget(body);
	}

	/** Up, dead or gone: no brink, no coma. From {@link Downed}'s forget. */
	static void forget(LivingEntity entity) {
		if (entity.hasAttached(BRINK)) {
			entity.removeAttached(BRINK);
		}
		if (entity.hasAttached(COMA)) {
			entity.removeAttached(COMA);
		}
		WAKING.remove(entity.getUUID());
	}

	// ---- every tick of a downed player ----------------------------------------------------------------------------------

	/**
	 * {@link Downed}'s tick for a downed player, before rests and fires: runs dry onto the brink, the brink's clock and its
	 * end, the coma and the waking. True while they lie in the coma (no giving up, no rising: only {@link #WAKE_TICKS}
	 * of sneak once they're ready). The brink's end can kill them: the caller checks they're still alive and down.
	 */
	static boolean tick(ServerLevel level, ServerPlayer player, long now) {
		Integer coma = player.getAttached(COMA);
		if (coma != null) {
			outCold(player);
			comaTick(level, player, now, coma);
			return true;
		}
		Long brink = player.getAttached(BRINK);
		if (brink == null) {
			// (not under a knock-out: one left for dead, Mortality's, lies out a scene of its own and comes round up)
			if (BleedOut.dry(player) && !player.hasAttached(Downed.KNOCKED)) {
				toBrink(level, player, now);
			}
			return false;
		}
		outCold(player);
		boolean revived = (brink & 1L) != 0L;
		if (revived && Bleeding.bleeding(player) == 0) {
			toComa(level, player);
			return true;
		}
		long left = (brink >> 1) + BRINK_TICKS - now;
		if (left <= 0L) {
			player.removeAttached(BRINK);
			Downed.bledOut(level, player);
			return false;
		}
		if (now % HINT_TICKS == 0) {
			HudBar.hold(player, "bleed_brink", left / (float) BRINK_TICKS, HudBar.DARK_RED,
				Component.translatable(revived ? "bar.jaymospowers.bleed_coma.brink_bind" : "bar.jaymospowers.bleed_coma.brink"), true);
		}
		return false;
	}

	/** Out cold, and kept so (a relog, or anything that tried to bring them round, finds them out again). */
	private static void outCold(ServerPlayer player) {
		if (!Downed.passedOut(player)) {
			player.setAttached(Downed.OUT, true);
		}
	}

	private static void toBrink(ServerLevel level, ServerPlayer player, long now) {
		player.setAttached(BRINK, now << 1);
		outCold(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.6F, 0.4F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.brink").withStyle(ChatFormatting.DARK_RED));
	}

	/**
	 * A friend's revive (or Kingdoms' villagers tending them) reached one on the brink: they breathe again, and once no
	 * cut bleeds the coma starts. {@code by} null: not a player's hands.
	 */
	static void revive(ServerLevel level, @Nullable ServerPlayer by, LivingEntity body) {
		Long brink = body.getAttached(BRINK);
		if (brink == null) {
			return;
		}
		body.setAttached(BRINK, brink | 1L);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.8F, 0.8F);
		boolean bound = Bleeding.bleeding(body) == 0;
		if (by != null) {
			by.sendOverlayMessage(Component.translatable(bound ? "message.jaymospowers.bleed_coma.revived_bound" : "message.jaymospowers.bleed_coma.revived",
				body.getDisplayName()).withStyle(bound ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
		}
		if (bound && body instanceof ServerPlayer patient) {
			toComa(level, patient);
		}
	}

	/**
	 * Dege (2026-12-12): "Npcs should be able to get anyone affected by these conditions back in healthy condition".
	 * Kingdoms' villagers (or field medics) finished tending one in the coma: fed, given a drink and settled where they lie,
	 * as a friend's food, drink and bed would; they wake when they choose (a hold of sneak).
	 */
	static void tended(ServerLevel level, ServerPlayer player) {
		Integer given = player.getAttached(COMA);
		if (given == null) {
			return;
		}
		player.setAttached(COMA, given | FED | WATERED | CARED);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.6F, 0.9F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.tended").withStyle(ChatFormatting.GREEN));
	}

	private static void toComa(ServerLevel level, ServerPlayer player) {
		player.removeAttached(BRINK);
		player.setAttached(COMA, 0);
		outCold(player);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.coma").withStyle(ChatFormatting.DARK_PURPLE));
	}

	private static void comaTick(ServerLevel level, ServerPlayer player, long now, int given) {
		boolean ready = (given & (FED | WATERED)) == (FED | WATERED) && ((given & CARED) != 0 || inBed(level, player));
		if (!ready || !player.isShiftKeyDown() || Carry.isCarried(player)) {
			Integer was = WAKING.remove(player.getUUID());
			if (was != null && was > 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.wake_stopped").withStyle(ChatFormatting.GRAY));
			}
			if (now % COMA_HINT_TICKS == 0) {
				player.sendOverlayMessage(comaLine(given, ready).withStyle(ChatFormatting.DARK_PURPLE));
			}
			return;
		}
		int held = WAKING.merge(player.getUUID(), 1, Integer::sum);
		if (held < WAKE_TICKS) {
			if (held % 2 == 0) {
				HudBar.hold(player, "bleed_coma_wake", held / (float) WAKE_TICKS, HudBar.YELLOW,
					Component.translatable("bar.jaymospowers.bleed_coma.waking"), true);
			}
			return;
		}
		WAKING.remove(player.getUUID());
		player.removeAttached(COMA);
		Downed.getUp(level, player);
		if (!Downed.isDowned(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.woke").withStyle(ChatFormatting.GREEN));
			WakeUp.woke(player);
		}
	}

	/** What the comatose are told: what they still need, or that they can wake. */
	private static net.minecraft.network.chat.MutableComponent comaLine(int given, boolean ready) {
		if (ready) {
			return Component.translatable("message.jaymospowers.bleed_coma.ready");
		}
		boolean fed = (given & FED) != 0, watered = (given & WATERED) != 0;
		String key = !fed && !watered ? "message.jaymospowers.bleed_coma.needs_both"
			: !fed ? "message.jaymospowers.bleed_coma.needs_food"
			: !watered ? "message.jaymospowers.bleed_coma.needs_drink"
			: "message.jaymospowers.bleed_coma.needs_bed";
		return Component.translatable(key);
	}

	/** Whether {@code player} lies on a bed: laid there, hauled there, or set down on it. */
	static boolean inBed(ServerLevel level, ServerPlayer player) {
		if (DownedStruggle.resting(player)) {
			return true;
		}
		BlockPos at = player.blockPosition();
		return level.getBlockState(at).getBlock() instanceof AbstractBedBlock
			|| level.getBlockState(BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ())).getBlock() instanceof AbstractBedBlock;
	}

	/** A carrier uses a bed with one in the coma in their arms: laid in it, at the middle of both halves. */
	private static void layInBed(ServerLevel level, ServerPlayer carrier, ServerPlayer patient, BlockPos pos, BlockState state) {
		Vec3 spot = DownedStruggle.bedSpot(pos, state);
		Carry.slip(carrier);
		patient.teleportTo(level, spot.x, spot.y, spot.z, java.util.Set.of(), state.getValue(AbstractBedBlock.FACING).toYRot(), patient.getXRot(), false);
		level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8F, 0.8F);
		carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.laid_in_bed", patient.getDisplayName()).withStyle(ChatFormatting.GRAY));
	}

	// ---- food and drink -----------------------------------------------------------------------------------------------------

	/**
	 * {@code giver} uses what's in {@code hand} on {@code body}: if it's one in the coma and it's food or a drink, they have
	 * it (eaten or drunk as their own) and the giver keeps what's left of it. Null when it isn't this (not in a coma, not
	 * food or drink): the click goes on as usual.
	 */
	static @Nullable InteractionResult feed(ServerPlayer giver, InteractionHand hand, Entity body) {
		if (!(body instanceof ServerPlayer patient) || !inComa(patient) || !(giver.level() instanceof ServerLevel level)) {
			return null;
		}
		ItemStack held = giver.getItemInHand(hand);
		boolean drink = !held.isEmpty() && held.getUseAnimation() == ItemUseAnimation.DRINK;
		boolean food = !held.isEmpty() && held.has(DataComponents.FOOD);
		if (!drink && !food) {
			return null;
		}
		int given = patient.getAttachedOrElse(COMA, 0);
		int gives = (food ? FED : 0) | (drink ? WATERED : 0);
		if ((given & gives) == gives) {
			giver.sendOverlayMessage(Component.translatable(drink ? "message.jaymospowers.bleed_coma.had_drink" : "message.jaymospowers.bleed_coma.had_food",
				patient.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS_SERVER;
		}
		ItemStack one = held.copyWithCount(1);
		ItemStack before = one.copy();
		ItemStack back = one.finishUsingItem(level, patient);
		if (back.getCount() == before.getCount() && ItemStack.isSameItemSameComponents(back, before)) {
			// (nothing went down: an empty waterskin)
			giver.sendOverlayMessage(Component.translatable("message.jaymospowers.bleed_coma.empty", held.getHoverName()).withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!giver.getAbilities().instabuild) {
			if (held.getCount() == 1) {
				giver.setItemInHand(hand, back);
			} else {
				held.shrink(1);
				if (!back.isEmpty() && !giver.getInventory().add(back)) {
					giver.spawnAtLocation(level, back);
				}
			}
			giver.getInventory().setChanged();
		}
		patient.setAttached(COMA, given | gives);
		level.playSound(null, patient.getX(), patient.getY(), patient.getZ(), drink ? SoundEvents.GENERIC_DRINK.value() : SoundEvents.GENERIC_EAT.value(),
			SoundSource.PLAYERS, 0.6F, 0.9F);
		giver.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		giver.sendOverlayMessage(Component.translatable(drink ? "message.jaymospowers.bleed_coma.gave_drink" : "message.jaymospowers.bleed_coma.gave_food",
			patient.getDisplayName(), before.getHoverName()).withStyle(ChatFormatting.GREEN));
		return InteractionResult.SUCCESS_SERVER;
	}
}
