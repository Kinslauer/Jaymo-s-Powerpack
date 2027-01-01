package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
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
	/** A great house's sword is as long coming down as a painting of this many blocks. */
	static final int BLADE_BLOCKS = 4;
	/** Let go of use this long and the lift stops. */
	static final int HOLD_GRACE = 8;
	/** How far off the painting a lift goes on. */
	static final double REACH = 4.5;

	/** A cheap one hung in the gap within this (ticks) of an unseen lift hides it (my pick: long enough to take one out and hang it). */
	static final long SWAP_WINDOW = 200L;
	/** Andy's answer: the swap hides the theft for 3 days. */
	static final long SWAP_DAYS = 3L;

	/** An unseen lift waiting on a swap: whose wall, where, how bad, and the work. */
	private record Pending(int realm, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, net.minecraft.core.BlockPos pos,
		Theft.Weight weight, Artworks.@Nullable Work work, Component title, long until) {
	}

	/** A swap: who, whose wall, when it is noticed, and a masterwork's title and painter (blank for other works). */
	record Swap(UUID player, int realm, long due, String masterwork, String painter) {
		static final Codec<Swap> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("player").forGetter(Swap::player),
			Codec.INT.fieldOf("realm").forGetter(Swap::realm),
			Codec.LONG.fieldOf("due").forGetter(Swap::due),
			Codec.STRING.optionalFieldOf("masterwork", "").forGetter(Swap::masterwork),
			Codec.STRING.optionalFieldOf("painter", "").forGetter(Swap::painter)
		).apply(i, Swap::new));
	}

	/** Swaps not yet noticed. On the overworld. */
	static final AttachmentType<List<Swap>> SWAPS = AttachmentRegistry.create(JaymosKingdoms.id("painting_swaps"),
		b -> b.persistent(Swap.CODEC.listOf()));
	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	/** Players lifting a painting down. */
	private static final Map<UUID, Lift> LIFTING = new HashMap<>();
	/** Painting → how far a stopped lift got (ticks), kept for the next try (Andy: a held bar keeps its progress). */
	private static final Map<UUID, Long> KEPT = new HashMap<>();

	private static final class Lift {
		final HangingEntity painting;
		final long need;
		long done;
		long held;

		Lift(HangingEntity painting, long need, long done, long now) {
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
			if (world.isClientSide() || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level) || !(entity instanceof HangingEntity painting)
				|| !liftable(painting) || owner(level, painting, sp) == null) {
				return InteractionResult.PASS;
			}
			// (no knocking a realm's painting off its nail: it is lifted down, slowly, or not at all)
			sp.sendOverlayMessage(Component.translatable(Artworks.isPicture(painting) ? "message.jaymoskingdoms.painting.lift_hint" : "message.jaymoskingdoms.house_blade.hint").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !(entity instanceof HangingEntity painting) || !liftable(painting) || !sp.isShiftKeyDown() || sp.isSpectator()) {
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
			long need = (long)TICKS_PER_BLOCK * (Artworks.isPicture(painting) ? Artworks.blocks(painting) : BLADE_BLOCKS);
			LIFTING.put(sp.getUUID(), new Lift(painting, need, Math.min(need - 1, KEPT.getOrDefault(painting.getUUID(), 0L)), now));
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(PaintingTheft::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIFTING.clear();
			KEPT.clear();
			PENDING.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		settle(server);
		if (LIFTING.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Lift>> it = LIFTING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Lift> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Lift lift = e.getValue();
			HangingEntity painting = lift.painting;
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
						Component.translatable("bar.jaymoskingdoms.painting_lift", Artworks.isPicture(painting) ? Artworks.title(painting)
							: ((ItemFrame)painting).getItem().getHoverName()), true);
				}
				continue;
			}
			it.remove();
			KEPT.remove(painting.getUUID());
			lifted(level, player, painting);
		}
	}

	/** A picture, or a great house's sword in its frame ({@link HouseBlades}). */
	private static boolean liftable(HangingEntity hung) {
		return Artworks.isPicture(hung) || HouseBlades.hungIn(hung) != null;
	}

	/** {@code player} has it off the wall: theirs now, and a theft. */
	private static void lifted(ServerLevel level, ServerPlayer player, HangingEntity painting) {
		Faction house = HouseBlades.hungIn(painting);
		if (house != null) {
			HouseBlades.lifted(level, player, (ItemFrame)painting, house);
			return;
		}
		if (!Artworks.isPicture(painting)) {
			// (a sword that went from its frame some other way meanwhile)
			return;
		}
		ItemStack stack = Artworks.takenDown(painting);
		Faction f = owner(level, painting, player);
		if (f != null && Theft.crimeWitnesses(level, f, player).isEmpty()) {
			// (nobody saw: the gap on the wall can still be hidden, for a while, by hanging another there: see hungUp)
			Theft.Weight weight = mark(level, player, painting, stack, f);
			PENDING.put(player.getUUID(), new Pending(f.id(), level.dimension(), painting.blockPosition(), weight, Artworks.work(stack),
				Artworks.title(painting), level.getGameTime() + SWAP_WINDOW));
		} else {
			torn(level, player, painting, stack);
		}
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
	static @Nullable Faction owner(ServerLevel level, HangingEntity painting, ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return null;
		}
		if (!Artworks.isPicture(painting)) {
			// (nobody's rank lets them help themselves to a house's sword)
			return HouseBlades.hungIn(painting);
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
	static void torn(ServerLevel level, ServerPlayer player, HangingEntity painting, ItemStack stack) {
		Faction f = owner(level, painting, player);
		if (f == null) {
			return;
		}
		Theft.Weight weight = mark(level, player, painting, stack, f);
		Theft.commit(player, level, f, Theft.Crime.PAINTING, painting.blockPosition(), weight, true);
		cry(level, Artworks.work(stack), Artworks.title(painting), f, "masterwork_stolen");
	}

	/**
	 * {@code player} took a statue (now {@code stack}) from where it stood at {@code pos} in {@code f}'s court or a
	 * sculptor's yard ({@link Statues#breaking}): the same theft, mark and news as a work off a wall.
	 */
	static void takenStatue(ServerLevel level, ServerPlayer player, Faction f, net.minecraft.core.BlockPos pos, ItemStack stack, Component title) {
		Theft.Weight weight = mark(level, player, null, stack, f);
		Theft.commit(player, level, f, Theft.Crime.PAINTING, pos, weight, true);
		cry(level, Artworks.work(stack), title, f, "statue_stolen");
	}

	/** Marks what was taken as {@code f}'s and as stolen for good; how bad a theft it is. */
	private static Theft.Weight mark(ServerLevel level, ServerPlayer player, @Nullable HangingEntity painting, ItemStack stack, Faction f) {
		Artworks.Work work = Artworks.work(stack);
		if (work != null && !work.stolen()) {
			// (its painter will know it for stolen ever after, cleaned or not)
			work = work.asStolen();
			stack.set(Artworks.WORK, work);
		}
		Theft.Weight weight = work == null ? Theft.Weight.LIGHT : switch (work.gradeOf()) {
			case SKETCH -> Theft.Weight.LIGHT;
			case FINE -> Theft.Weight.MEDIUM;
			case MASTER -> Theft.Weight.HEAVY;
		};
		StolenGoods.mark(level, stack, f, player, !Theft.crimeWitnesses(level, f, player).isEmpty());
		return weight;
	}

	/** A masterwork gone is news everywhere: every crier tells of it (and every merchant and noble knows it on sight). */
	private static void cry(ServerLevel level, Artworks.@Nullable Work work, Component title, Faction f, String news) {
		if (work == null || work.gradeOf() != Artworks.Grade.MASTER) {
			return;
		}
		ServerLevel home = Factions.level(level.getServer());
		for (Faction any : Factions.all(level.getServer())) {
			if (!any.fallen() && any.type().isRealm()) {
				TownCrier.town(home, any, news, title, Artworks.painterName(work), Component.literal(f.name()));
			}
		}
	}

	// ---- the swap ----------------------------------------------------------------------------------------------------

	/**
	 * {@code player} hung {@code painting}: if it covers the gap a painting they lifted unseen in the last
	 * {@link #SWAP_WINDOW} left, it hangs there as the realm's own, and nobody notices for {@link #SWAP_DAYS} days
	 * (Andy's answer); then the steward does, and it counts as an unseen theft found out.
	 */
	static void hungUp(HangingEntity painting, ServerPlayer player) {
		Pending p = PENDING.get(player.getUUID());
		if (p == null || !(painting.level() instanceof ServerLevel level) || level.dimension() != p.dimension()
			|| !painting.getBoundingBox().inflate(0.5).contains(net.minecraft.world.phys.Vec3.atCenterOf(p.pos()))) {
			return;
		}
		PENDING.remove(player.getUUID());
		Artworks.Hang h = painting.getAttached(Artworks.HANG);
		painting.setAttached(Artworks.HANG, new Artworks.Hang(h == null ? java.util.Optional.empty() : h.work(), p.realm(), false,
			java.util.Optional.empty(), java.util.Optional.empty()));
		ServerLevel overworld = level.getServer().overworld();
		List<Swap> swaps = new ArrayList<>(overworld.getAttachedOrElse(SWAPS, List.<Swap>of()));
		Artworks.Work w = p.work();
		swaps.add(new Swap(player.getUUID(), p.realm(), level.getGameTime() + SWAP_DAYS * 24000L,
			w != null && w.gradeOf() == Artworks.Grade.MASTER ? p.title().getString() : "", w == null ? "" : w.painterName()));
		overworld.setAttached(SWAPS, List.copyOf(swaps));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painting.swapped").withStyle(ChatFormatting.GRAY));
	}

	/** Lifts unseen whose window ran out with no swap: the theft as usual; swaps whose days are up: found out. */
	private static void settle(MinecraftServer server) {
		long now = Factions.level(server).getGameTime();
		Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Pending> e = it.next();
			Pending p = e.getValue();
			if (p.until() > now) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Faction f = Factions.get(server, p.realm());
			ServerLevel level = server.getLevel(p.dimension());
			if (player != null && f != null && level != null) {
				Theft.commit(player, level, f, Theft.Crime.PAINTING, p.pos(), p.weight(), true);
				cry(level, p.work(), p.title(), f, "masterwork_stolen");
			}
		}
		if (now % 100 != 0) {
			return;
		}
		ServerLevel overworld = server.overworld();
		List<Swap> swaps = overworld.getAttachedOrElse(SWAPS, List.<Swap>of());
		if (swaps.isEmpty()) {
			return;
		}
		List<Swap> left = new ArrayList<>();
		for (Swap s : swaps) {
			ServerPlayer player = server.getPlayerList().getPlayer(s.player());
			Faction f = Factions.get(server, s.realm());
			if (f == null || f.fallen()) {
				continue;
			}
			if (s.due() > now || player == null) {
				left.add(s);
				continue;
			}
			ServerLevel home = Factions.level(server);
			Theft.noticeAlways(player, home, f);
			if (!s.masterwork().isEmpty()) {
				for (Faction any : Factions.all(server)) {
					if (!any.fallen() && any.type().isRealm()) {
						TownCrier.town(home, any, "masterwork_stolen", Component.literal(s.masterwork()),
							s.painter().isBlank() ? Component.translatable("art.jaymoskingdoms.unknown_hand") : Component.literal(s.painter()),
							Component.literal(f.name()));
					}
				}
			}
		}
		if (left.size() != swaps.size()) {
			overworld.setAttached(SWAPS, List.copyOf(left));
		}
	}
}
