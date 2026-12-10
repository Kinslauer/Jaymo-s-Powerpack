package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Taking a painting off a realm's wall (picks s-crime, s-mark, s-famous, s-takedown). A painting hung where a realm's law
 * holds, that the player didn't hang themselves, is the realm's: a punch no longer knocks it down. Sneak and hold use on
 * it to lift it down, {@link #TICKS_PER_BLOCK} for every block it covers (Andy's answer: a 2x2 takes 4 seconds); let go
 * and the bar keeps how far it got. Lifting it is theft ({@link Theft.Crime#PAINTING}), as bad as the work is good: a
 * plain painting or a sketch light, a fine work medium, a masterwork heavy (outlawry). What is taken carries the realm's
 * stolen mark ({@link StolenGoods}), and a stolen masterwork is cried in every realm and known to every merchant and noble
 * until a fence cleans it. Shot or knocked down by other means, it is the same theft at once ({@link Artworks#dropped}).
 */
public final class PaintingTheft {
	/** Andy's answer: a second for every block it covers. */
	static final int TICKS_PER_BLOCK = 20;
	/** Let go of use this long and the lift stops. */
	static final int HOLD_GRACE = 8;
	/** How far off the painting a lift goes on. */
	static final double REACH = 4.5;

	/** Players lifting a painting down. */
	private static final Map<UUID, Lift> LIFTING = new HashMap<>();
	/** Painting → how far a stopped lift got (ticks), kept for the next try (Andy: a held bar keeps its progress). */
	private static final Map<UUID, Long> KEPT = new HashMap<>();

	private static final class Lift {
		final Painting painting;
		final long need;
		long done;
		long held;

		Lift(Painting painting, long need, long done, long now) {
			this.painting = painting;
			this.need = need;
			this.done = done;
			this.held = now;
		}
	}

	private PaintingTheft() {
	}

	static void register() {
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level) || !(entity instanceof Painting painting)
				|| owner(level, painting, sp) == null) {
				return InteractionResult.PASS;
			}
			// (no knocking a realm's painting off its nail: it is lifted down, slowly, or not at all)
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painting.lift_hint").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !(entity instanceof Painting painting) || !sp.isShiftKeyDown() || sp.isSpectator()) {
				return InteractionResult.PASS;
			}
			long now = level.getGameTime();
			Lift lift = LIFTING.get(sp.getUUID());
			if (lift != null && lift.painting == painting) {
				lift.held = now;
				return InteractionResult.SUCCESS;
			}
			if (lift != null || owner(level, painting, sp) == null) {
				return InteractionResult.PASS;
			}
			long need = (long)TICKS_PER_BLOCK * Math.max(1, painting.getVariant().value().width()) * Math.max(1, painting.getVariant().value().height());
			LIFTING.put(sp.getUUID(), new Lift(painting, need, Math.min(need - 1, KEPT.getOrDefault(painting.getUUID(), 0L)), now));
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(PaintingTheft::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIFTING.clear();
			KEPT.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (LIFTING.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Lift>> it = LIFTING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Lift> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Lift lift = e.getValue();
			Painting painting = lift.painting;
			if (player == null || !player.isAlive() || painting.isRemoved() || painting.level() != player.level()
				|| !(player.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (now - lift.held > HOLD_GRACE || !player.isShiftKeyDown() || player.distanceTo(painting) > REACH) {
				it.remove();
				KEPT.put(painting.getUUID(), lift.done);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painting.let_go").withStyle(ChatFormatting.GRAY));
				continue;
			}
			lift.done++;
			if (lift.done < lift.need) {
				if (lift.done % 2 == 0) {
					HudBars.hold(player, "painting_lift", lift.done / (float)lift.need, HudBars.GREY,
						Component.translatable("bar.jaymoskingdoms.painting_lift", Artworks.title(painting)), true);
				}
				continue;
			}
			it.remove();
			KEPT.remove(painting.getUUID());
			lifted(level, player, painting);
		}
	}

	/** {@code player} has it off the wall: theirs now, and a theft. */
	private static void lifted(ServerLevel level, ServerPlayer player, Painting painting) {
		Artworks.Work work = Artworks.work(painting);
		ItemStack stack = work != null ? Artworks.stack(painting.getVariant(), work) : new ItemStack(Items.PAINTING);
		if (painting.getCustomName() != null) {
			stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, painting.getCustomName());
		}
		torn(level, player, painting, stack);
		level.playSound(null, painting.blockPosition(), SoundEvents.PAINTING_BREAK, SoundSource.PLAYERS, 0.6F, 0.8F);
		painting.discard();
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/**
	 * The realm whose wall {@code painting} hangs on, if {@code player} taking it would be theft: where a realm's law
	 * holds, not hung by a player, and {@code player} not one who may take the realm's things. Null otherwise.
	 */
	static @Nullable Faction owner(ServerLevel level, Painting painting, ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return null;
		}
		Artworks.Hang h = painting.getAttached(Artworks.HANG);
		if (h != null && h.hungBy().isPresent()) {
			// (a player's own, or another player's: not the realm's to cry over)
			return null;
		}
		Faction f = h != null && h.realm() >= 0 ? Factions.get(level.getServer(), h.realm()) : null;
		if (f == null || f.fallen()) {
			f = Theft.lawAt(level, painting.blockPosition());
		}
		return f == null || Theft.exempt(player, f) ? null : f;
	}

	/** {@code player} took {@code painting} (now {@code stack}) off {@code owner(...)}'s wall: the theft, the mark, the news. */
	static void torn(ServerLevel level, ServerPlayer player, Painting painting, ItemStack stack) {
		Faction f = owner(level, painting, player);
		if (f == null) {
			return;
		}
		Artworks.Work work = Artworks.work(stack);
		Theft.Weight weight = work == null ? Theft.Weight.LIGHT : switch (work.gradeOf()) {
			case SKETCH -> Theft.Weight.LIGHT;
			case FINE -> Theft.Weight.MEDIUM;
			case MASTER -> Theft.Weight.HEAVY;
		};
		StolenGoods.mark(level, stack, f);
		Theft.commit(player, level, f, Theft.Crime.PAINTING, painting.blockPosition(), weight, true);
		if (work != null && work.gradeOf() == Artworks.Grade.MASTER) {
			// (a masterwork gone is news everywhere: every crier tells of it, and every merchant and noble knows it on sight)
			for (Faction any : Factions.all(level.getServer())) {
				if (!any.fallen() && any.type().isRealm()) {
					TownCrier.town(level, any, "masterwork_stolen", Artworks.title(painting), Artworks.painterName(work), Component.literal(f.name()));
				}
			}
		}
	}
}
