package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * Bathhouses (Andy's Kingdom Come pick w2, as written: "a town building where you pay to wash off grime, blood and stench,
 * have clothes mended and rest your feathers").
 * <ul>
 * <li>The building ({@link #design}): a stone room of 9 by 7 under a gabled roof, three tubs (water cauldrons) along the
 * back wall, a stove keeping the water warm, benches, towels laid out, barrels of soap and linen. Kingdoms raise one from
 * {@link #KINGDOM_SIZE} folk, fiefdoms from {@link #FIEFDOM_SIZE}, villages from {@link #VILLAGE_SIZE}.</li>
 * <li>A bath: use a tub there with an empty hand (not sneaking: a sneak at any water cauldron is the old scrub of one
 * piece) and pay {@link #PRICE}. Jaymo's Powers' {@code Bathing} does the rest: every grime, blood and stench off you and
 * what you wear and hold, worn pieces mended by half their wear, and the whole row of feathers back. One bath at a time
 * ({@link #AGAIN_TICKS}).</li>
 * </ul>
 */
public final class Bathhouses {
	static final String ID = "bathhouse";
	/** A bath's price (emeralds' worth). */
	static final int PRICE = 2;
	/** The settlement sizes a bathhouse is raised at. */
	static final int KINGDOM_SIZE = 20, FIEFDOM_SIZE = 24, VILLAGE_SIZE = 32;
	/** How soon (ticks) another bath may be had. */
	static final int AGAIN_TICKS = 100;

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Bathhouses() {
	}

	/** Into the growth order (from {@code Buildings}). */
	static void registerCatalogue() {
		Buildings.realm(FactionType.KINGDOM, ID, Bathhouses::design, 1, KINGDOM_SIZE);
		Buildings.realm(FactionType.FIEFDOM, ID, Bathhouses::design, 1, FIEFDOM_SIZE);
		Buildings.realm(FactionType.VILLAGE, ID, Bathhouses::design, 1, VILLAGE_SIZE);
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)
				|| player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			if (!level.getBlockState(pos).is(Blocks.WATER_CAULDRON)) {
				return InteractionResult.PASS;
			}
			Faction f = bathhouseAt(server, pos);
			return f == null ? InteractionResult.PASS : bathe(server, sp, f, pos);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	/** The settlement whose built bathhouse {@code pos} is in, or null. */
	static @Nullable Faction bathhouseAt(ServerLevel level, BlockPos pos) {
		Faction f = Factions.at(level.getServer(), level, pos);
		if (f == null || f.fallen()) {
			return null;
		}
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (ID.equals(b.entry()) && pos.getX() >= b.min().getX() && pos.getX() <= b.max().getX() && pos.getY() >= b.min().getY()
				&& pos.getY() <= b.max().getY() && pos.getZ() >= b.min().getZ() && pos.getZ() <= b.max().getZ()) {
				return f;
			}
		}
		return null;
	}

	private static InteractionResult bathe(ServerLevel level, ServerPlayer player, Faction f, BlockPos tub) {
		long now = level.getGameTime();
		if (now - LAST.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < AGAIN_TICKS) {
			return InteractionResult.SUCCESS;
		}
		if (Reputation.get(player, f.id()) <= Reputation.HOSTILE) {
			player.sendOverlayMessage(Component.translatable("bath.jaymoskingdoms.unwelcome"));
			return InteractionResult.SUCCESS;
		}
		long price = Money.worth(PRICE);
		if (!Money.charge(player, f, price)) {
			player.sendOverlayMessage(Component.translatable("bath.jaymoskingdoms.broke", Money.text(f, price)));
			return InteractionResult.SUCCESS;
		}
		LAST.put(player.getUUID(), now);
		PowersCompat.bathe(player);
		level.playSound(null, tub, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8F, 1.0F);
		level.sendParticles(ParticleTypes.SPLASH, tub.getX() + 0.5, tub.getY() + 1.0, tub.getZ() + 0.5, 30, 0.4, 0.2, 0.4, 0.1);
		level.sendParticles(ParticleTypes.CLOUD, tub.getX() + 0.5, tub.getY() + 1.2, tub.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.01);
		player.sendOverlayMessage(Component.translatable("bath.jaymoskingdoms.bathed", Money.text(f, price)));
		return InteractionResult.SUCCESS;
	}

	// ---- the building ---------------------------------------------------------------------------------------------------

	/** What the builders raise (9 x 7, its door north): see the class comment. */
	static Blueprint design(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(ID, 9, 7, 12);
		JobHalls.shell(s, k, 9, 7, true);
		s.door(4, 1, 0, Direction.NORTH, k.door);
		s.set(0, 2, 2, k.pane);
		s.set(0, 2, 4, k.pane);
		s.set(8, 2, 2, k.pane);
		s.set(8, 2, 4, k.pane);
		s.gable(0, 8, 0, 6, 4, k.roofStairs, k.roofSlab, k.p.planks());
		// the tubs along the back wall, full
		BlockState tub = Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, LayeredCauldronBlock.MAX_FILL_LEVEL);
		for (int x : new int[] {2, 4, 6}) {
			s.set(x, 1, 5, tub);
		}
		// between them, barrels of soap and linen
		s.set(1, 1, 5, Blocks.BARREL.defaultBlockState());
		s.set(7, 1, 5, Blocks.BARREL.defaultBlockState());
		s.set(3, 1, 5, JobHalls.carpet("white_carpet", k));
		s.set(5, 1, 5, JobHalls.carpet("white_carpet", k));
		// the stove that keeps the water warm, by the door
		s.set(7, 1, 1, Buildings.Sketch.facing(Blocks.FURNACE, Direction.WEST).setValue(BlockStateProperties.LIT, true));
		// benches to sit and dry on, towels laid out
		s.set(1, 1, 2, Buildings.Sketch.stair(k.woodStairs, Direction.WEST));
		s.set(1, 1, 3, Buildings.Sketch.stair(k.woodStairs, Direction.WEST));
		s.set(7, 1, 3, Buildings.Sketch.stair(k.woodStairs, Direction.EAST));
		s.set(1, 2, 3, JobHalls.carpet("white_carpet", k));
		s.set(4, 1, 3, JobHalls.carpet("white_carpet", k));
		// a beam across under the roof, the lantern hung from it
		for (int x = 1; x <= 7; x++) {
			s.set(x, 4, 3, Buildings.Sketch.lying(k.p.log(), Direction.Axis.X));
		}
		s.set(4, 3, 3, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}
}
