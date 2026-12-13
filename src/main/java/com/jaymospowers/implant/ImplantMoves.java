package com.jaymospowers.implant;

import java.util.ArrayList;
import java.util.List;

import com.jaymospowers.JaymosPowers;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The implants that aren't an arm's go on the skill bar (Dege's picks: "in combat mode an arm implant takes that hand's
 * click; others go on the skill bar"). They join Powers' bar moves ({@code combat.Takedowns#moves}, which Kingdoms' bar
 * reads as {@code jaymoskingdoms:move_<move>} spells) with anything or nothing in hand.
 * <ul>
 * <li>{@link #EYEPIECE}: the brass eyepiece's lens down, or up again. While it's down the Shift + Alt zoom is the
 * eyepiece's, foes show outlined on your screen ({@code client.implant.EyepieceClient}), and an MCA villager you look
 * at has their mood read over the hotbar.</li>
 * <li>{@link #ESCAPEMENT}: the world's clock runs slow round you for a few seconds ({@link Escapement}).</li>
 * </ul>
 */
public final class ImplantMoves {
	public static final String EYEPIECE = "eyepiece", ESCAPEMENT = "escapement";
	/** How far the lens reads a villager's mood (blocks). */
	static final double MOOD_REACH = 24.0;
	/** How often (ticks) the lens reads the one looked at. */
	static final int READ_EVERY = 10;
	/** {@code ScouterBridge.NO_MOOD}: not someone with a mood. */
	static final int NO_MOOD = Integer.MIN_VALUE;

	/** On a player with the eyepiece's lens down; synced to everyone (the lens is drawn down over the eye). */
	public static final AttachmentType<Boolean> LENS = AttachmentRegistry.create(JaymosPowers.id("implant_lens"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private ImplantMoves() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ImplantMoves::tick);
	}

	/** Every implant move a bar move name can be. */
	public static boolean owns(String move) {
		return EYEPIECE.equals(move) || ESCAPEMENT.equals(move);
	}

	/** {@code player}'s implant moves for the bar just now, either side. */
	public static List<String> moves(Player player) {
		if (player.isSpectator()) {
			return List.of();
		}
		List<String> out = new ArrayList<>(2);
		if (Implants.shownKind(player, ImplantSlot.EYES) == ImplantKind.EYEPIECE) {
			out.add(EYEPIECE);
		}
		if (Implants.shownKind(player, ImplantSlot.SPINE) == ImplantKind.ESCAPEMENT) {
			out.add(ESCAPEMENT);
		}
		return out;
	}

	/** {@code move} from the bar. False if it didn't go. */
	public static boolean cast(ServerPlayer player, String move, @Nullable LivingEntity target) {
		if (!moves(player).contains(move) || !player.isAlive()) {
			return false;
		}
		if (EYEPIECE.equals(move)) {
			boolean down = !lensDown(player);
			if (down) {
				player.setAttached(LENS, true);
			} else {
				player.removeAttached(LENS);
			}
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS,
				0.6F, down ? 1.3F : 1.0F);
			return true;
		}
		if (ESCAPEMENT.equals(move)) {
			return Escapement.start(player);
		}
		return false;
	}

	/** Whether {@code player} has the eyepiece's lens down. Either side. */
	public static boolean lensDown(Player player) {
		return Boolean.TRUE.equals(player.getAttached(LENS));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % READ_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!lensDown(player)) {
				continue;
			}
			if (Implants.shownKind(player, ImplantSlot.EYES) != ImplantKind.EYEPIECE || !player.isAlive()) {
				// (taken out, or dead) the lens goes with it
				player.removeAttached(LENS);
				continue;
			}
			LivingEntity seen = lookedAt(player, MOOD_REACH);
			if (seen == null) {
				continue;
			}
			Object read = com.jaymospowers.compat.KingdomsCompat.call("ScouterBridge", "mood", new Class<?>[] {LivingEntity.class}, NO_MOOD, seen);
			if (read instanceof Integer mood && mood != NO_MOOD) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.mood", seen.getDisplayName(), moodWord(mood))
					.withStyle(ChatFormatting.GOLD));
			}
		}
	}

	/** A mood (-15 to 15) in a word. */
	static Component moodWord(int mood) {
		String key = mood <= -10 ? "miserable" : mood <= -4 ? "unhappy" : mood < 4 ? "fine" : mood < 10 ? "content" : "cheerful";
		ChatFormatting colour = mood <= -4 ? ChatFormatting.RED : mood < 4 ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
		return Component.translatable("message.jaymospowers.implant.mood." + key).withStyle(colour);
	}

	/** The living thing {@code player} is looking at within {@code range}, not behind a wall. */
	static @Nullable LivingEntity lookedAt(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		BlockHitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(),
			eye.distanceToSqr(end));
		return hit == null ? null : (LivingEntity)hit.getEntity();
	}
}
