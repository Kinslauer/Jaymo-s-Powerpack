package com.jaymospowers.freerun.moves;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.freerun.LandingRoll;
import com.jaymospowers.freerun.Slide;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (ParCool track B, Andy 2026-11-07: "make a checklist of everything we dont have yet", then his picks) The running,
 * falling, swimming and hiding moves, everyone's, after ParCool's ideas (alRex-U, LGPL, Forge-only: read for the idea,
 * nothing of its code or art taken). Their costs come out of {@code Feathers}.
 * <ul>
 * <li>{@link LongJump}: in a fast run, tap Sneak as you jump: a long, flat leap.</li>
 * <li>{@link ChargeJump}: stand still and hold Sneak to wind up, Jump to leap up to twice as high.</li>
 * <li>{@link TrickJump}: a jump out of a fast run now and then flips on its own.</li>
 * <li>Safety tap ({@link LandingRoll#safetyTap}): the dodge at touchdown with no direction held, a crouched landing
 * that soaks up part of the fall without the roll.</li>
 * <li>{@link SkyDive}: in a long fall, Jump spreads you out: a slower fall, faster steering; Jump again ends it.</li>
 * <li>{@link FastSwim}: swimming flat out for a while breaks into a faster butterfly stroke.</li>
 * <li>{@link SwimBurst}: tap Sprint while swimming for a short surge forward.</li>
 * <li>{@link Breach}: swimming flat out at the surface, Jump throws you out of the water head first.</li>
 * <li>{@link Hiding}: sneak into a leaves block or a hay bale to hide inside it.</li>
 * <li>{@link Leap}: just after a sprint jump, the Crawl key dives you forward onto your belly and you land prone.</li>
 * <li>{@link AirRoll}: just after a sprint jump, a fresh Sprint press rolls you forward through the air (a Freerun perk).</li>
 * <li>Water skip ({@link Slide#waterSkip}): a slide that reaches water bounces off it.</li>
 * <li>{@link Acrobatics}: the dodge key's standing backflip (Back held, a perk) and its mid-air tricks.</li>
 * <li>{@link BulletJump}: the air jump spent to shoot off the ground, a slide or a wall; {@link AimGlide} and
 * {@link WallHang}, a bow drawn in the air or on a wall.</li>
 * </ul>
 * Like the other freerun moves they are the client's ({@code client/freerun/moves/RunMovesClient} moves the body), and it
 * tells the server each one ({@link Ask}), which checks it, charges the feathers and shows it to everyone
 * ({@link #POSE}, drawn by {@code RunMovesPose}).
 */
public final class RunMoves {
	/** What an {@link Ask} is for. */
	public static final int LONG_JUMP = 1, CHARGE_JUMP = 2, TRICK_JUMP = 3, SAFETY_TAP = 4, SKY_DIVE = 5, SKY_DIVE_END = 6, HIDE = 7, UNHIDE = 8,
		/** The swim burst, the breach leap and a skip off the water after it; the leap into prone, the air roll, a slide's water skip. */
		SWIM_BURST = 9, BREACH = 10, BREACH_SKIP = 11, LEAP = 12, AIR_ROLL = 13, WATER_SKIP = 14,
		/** Acrobatics: a mid-air trick (the arg packs it, {@link Acrobatics#arg}) and the standing backflip. */
		AIR_TRICK = 15, BACKFLIP = 16,
		/** The bullet jump off the ground (the arg: which air jump it spent, {@link BulletJump#source}). */
		BULLET_JUMP = 17,
		/** Andy's movement picks (2026-12-14): a glide's feather while a bow is drawn in the air ({@link AimGlide}), a hang on a wall with one ({@link WallHang}: the arg, the wall's side). */
		AIM_GLIDE = 18, WALL_HANG = 19,
		/** The Solmeri's launch in the charge jump's place (the arg packs it, {@link com.jaymospowers.mortal.gravitas.SuperJump#pack}). */
		SUPER_JUMP = 20;

	/**
	 * A short whole-body move everyone draws ({@code RunMovesPose}): the kind ({@link #LONG_JUMP}, {@link #SAFETY_TAP},
	 * {@link #BREACH} or {@link #LEAP}) in the top byte, the game time it began below. Missing: none.
	 */
	public static final AttachmentType<Long> POSE = AttachmentRegistry.create(JaymosPowers.id("run_move_pose"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Client → server: {@code move} ({@link #LONG_JUMP} and the rest), with what it needs ({@code arg}). */
	public record Ask(int move, long arg) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("run_move"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Ask::move, ByteBufCodecs.VAR_LONG, Ask::arg, Ask::new);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	private RunMoves() {
	}

	/** From {@code JaymosPowers.onInitialize}. */
	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, ctx) -> ask(ctx.player(), payload));
		SkyDive.init();
		FastSwim.init();
		Hiding.init();
		Acrobatics.init();
		BulletJump.init();
		// (the moves' last-used times are game times: cleared at a stop, or a second world opened in the same game would wait for the first one's clock)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LongJump.forget();
			Breach.forget();
			AirRoll.forget();
			SwimBurst.forget();
			Leap.forget();
			BulletJump.forget();
			AimGlide.forget();
			WallHang.forget();
		});
	}

	private static void ask(ServerPlayer player, Ask ask) {
		switch (ask.move()) {
			case LONG_JUMP -> LongJump.jumped(player);
			case CHARGE_JUMP -> ChargeJump.jumped(player, (int)Math.max(0L, Math.min(ChargeJump.FULL_TICKS, ask.arg())));
			case TRICK_JUMP -> TrickJump.flip(player, (int)ask.arg());
			case SAFETY_TAP -> LandingRoll.safetyTap(player);
			case SKY_DIVE -> SkyDive.start(player);
			case SKY_DIVE_END -> SkyDive.stop(player);
			case HIDE -> Hiding.hide(player, ask.arg());
			case UNHIDE -> Hiding.leave(player);
			case SWIM_BURST -> SwimBurst.burst(player);
			case BREACH -> Breach.leap(player);
			case BREACH_SKIP -> Breach.skipped(player);
			case LEAP -> Leap.jumped(player);
			case AIR_ROLL -> AirRoll.rolled(player);
			case WATER_SKIP -> Slide.waterSkip(player);
			case AIR_TRICK -> Acrobatics.trick(player, ask.arg());
			case BACKFLIP -> Acrobatics.backflip(player);
			case BULLET_JUMP -> BulletJump.launched(player, ask.arg());
			case AIM_GLIDE -> AimGlide.glided(player);
			case WALL_HANG -> WallHang.hung(player, (int)ask.arg());
			case SUPER_JUMP -> com.jaymospowers.mortal.gravitas.SuperJump.launched(player, ask.arg());
			default -> {
			}
		}
	}

	/** Shows {@code kind} on {@code player}'s body for everyone, from now. */
	public static void pose(ServerPlayer player, int kind) {
		player.setAttached(POSE, (long)kind << 56 | player.level().getGameTime() & 0x00FF_FFFF_FFFF_FFFFL);
	}

	/** The move {@code player}'s body shows (any side): {kind, start game time}, or null. */
	public static long @Nullable [] pose(Player player) {
		Long packed = player.getAttached(POSE);
		return packed == null ? null : new long[] {packed >>> 56, packed & 0x00FF_FFFF_FFFF_FFFFL};
	}
}
