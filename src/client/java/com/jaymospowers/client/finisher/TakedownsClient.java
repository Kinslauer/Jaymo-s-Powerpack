package com.jaymospowers.client.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Takedowns;
import com.jaymospowers.core.BodyMenu;
import com.jaymospowers.core.Carry;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.rig.ArmFinishers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Kill and spare on two clicks (Andy, 2026-12-17: "The takedown menu needs an overhaul, its too hectic to turn the screen
 * during a fight, kill should be accessed through shift left click and non lethal through shift right click. when they are
 * posture broken or otherwise when the takedown prompt shows up"). It replaces the Takedowns window (Dege, 2026-12-13),
 * where you turned your view left or right to pick.
 * <p>
 * While someone takeable is in reach ({@link #candidate}) the hint box says so in red and blue ({@code hud.ContextHints}).
 * Andy's picks the same day: each is a hold of about 0.3 s, so a stray click in a fight sets nothing off, and "you should see
 * a fill from the center to the respective side in that color" ({@link #draw}):
 * <ul>
 * <li>Shift + left click held is the kill ("Kill", red, to the left): the execution on one down or guard broken, the
 * stealth kill on one who never saw you. That's {@link FinisherClient}'s click; it only draws its fill here.</li>
 * <li>Shift + right click held is the spare ("Spare", blue, to the right; {@link Finishers.Takedown}, not lethal): let go
 * once it's filled ({@link #OUT_TICKS}) and one down is put out cold, one whose guard is broken swept to the ground and the same,
 * one who never saw you taken in Quiet Word's choke hold or choked out, or your power's takedown (Chrono, Web) goes at your
 * lock-on foe further off. Held on to {@link #QUESTION_TICKS} (the picks: "Shift + right hold (0.5 s) questions them"),
 * one down is held for questioning instead, with a questioning perk. On someone down this is all a held Shift + right click
 * does while it's offered: reviving them is the body menu's (Andy's card, 2026-12-17). A tap, let go before the hold fills,
 * searches them (the body menu's loot gesture), as Shift + right tap loots a corpse.</li>
 * </ul>
 * The server decides what it is. While the right click is the spare's, until it's let go, it uses nothing else
 * ({@link #ownsUse}, from {@code HeldInputMixin}).
 */
public final class TakedownsClient {
	/** The spare's hold: filled at this many ticks (let go then: out cold), and held on to this many, the questioning. */
	public static final int OUT_TICKS = FinisherClient.HOLD_TICKS, QUESTION_TICKS = 10;
	/** The fills under the crosshair: each side's length and height (gui pixels), how far below, and their colours. */
	static final int FILL_W = 30, FILL_H = 2, FILL_BELOW = 14;
	static final int KILL = 0xFFE04848, SPARE = 0xFF4A9CE8, TRACK = 0x60101010, NOTCH = 0xFFFFFFFF;

	/** The spare's hold: on whom (entity id, -1 none) and from which client tick. */
	private static int spareOn = -1, spareAt;
	/** The right click is the spare's till it's let go (it went, or it's filling). */
	private static boolean owned;
	private static int ticks;
	/** {@link #candidate}, worked out once a tick. */
	private static int cachedTick = Integer.MIN_VALUE;
	private static @Nullable LivingEntity cached;

	private TakedownsClient() {
	}

	public static void register() {
		// ahead of the game's own keys, so the click it takes uses nothing
		ClientTickEvents.START_CLIENT_TICK.register(TakedownsClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("takedown_fill"), TakedownsClient::draw);
	}

	/** Whether there is someone to take down just now (the hint lines). */
	public static boolean available(Minecraft minecraft) {
		return candidate(minecraft) != null;
	}

	/** Whether a held Shift + left click kills the one in your sights just now (the hint's red line). */
	public static boolean killOffered(Minecraft minecraft) {
		LivingEntity body = candidate(minecraft);
		return body != null && minecraft.player != null && (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() == body || body == AmbushClient.candidate(minecraft) || ArmFinishers.offers(minecraft.player, body))
			&& Finishers.lethalTakedown(minecraft.player, body);
	}

	/** Whether a held Shift + right click spares someone just now (the hint's blue line). */
	public static boolean spareOffered(Minecraft minecraft) {
		LivingEntity body = candidate(minecraft);
		return body != null && minecraft.player != null && (out(minecraft.player, body) || Finishers.questionTakedown(minecraft.player, body));
	}

	/** Whether holding the spare on questions the one it would go to just now (the hint's blue line says so). */
	public static boolean questionOffered(Minecraft minecraft) {
		LivingEntity body = candidate(minecraft);
		return body != null && minecraft.player != null && Finishers.questionTakedown(minecraft.player, body);
	}

	/** Whether the right click is the spare's just now: it uses nothing else till it's let go. */
	public static boolean ownsUse() {
		return owned;
	}

	/**
	 * Who a takedown would go to: the one in your sights within reach with a close takedown either way, else (your power
	 * has one) your lock-on foe or the one in your sights up to {@link Takedowns#ASK_RANGE} blocks off. Null: nobody.
	 */
	public static @Nullable LivingEntity candidate(Minecraft minecraft) {
		if (ticks == cachedTick) {
			return cached;
		}
		cachedTick = ticks;
		cached = find(minecraft);
		return cached;
	}

	private static @Nullable LivingEntity find(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || player.isSpectator() || !player.isAlive() || Finishers.busy(player) || Carry.isCarrying(player)) {
			return null;
		}
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body
			&& (Finishers.lethalTakedown(player, body) || Finishers.quietTakedown(player, body) || searchable(player, body)
				|| com.jaymospowers.core.finisher.Together.joinable(player, body, false) != null)) {
			return body;
		}
		LivingEntity ambush = AmbushClient.candidate(minecraft);
		if (ambush != null) {
			return ambush;
		}
		// (or whoever the Octo Core's arms have, wherever they're swinging)
		LivingEntity held = ArmFinishers.inGrip(player);
		if (held != null && ArmFinishers.offers(player, held)) {
			return held;
		}
		if (!Takedowns.powerTakedown(player)) {
			return null;
		}
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked != null && locked.isAlive() && locked.distanceTo(player) <= Takedowns.ASK_RANGE) {
			return locked;
		}
		return lookedAt(player, Takedowns.ASK_RANGE);
	}

	/** Whether a Shift + right tap on {@code body} searches them (the body menu's loot gesture: one down, tied or fainted, an empty hand). */
	private static boolean searchable(LocalPlayer player, @Nullable LivingEntity body) {
		return body != null && player.getMainHandItem().isEmpty() && BodyMenu.body(body);
	}

	/** Whether the spare's short hold has something for {@code body}: put out cold or choked close by, or the power's takedown in range. */
	private static boolean out(LocalPlayer player, LivingEntity body) {
		return !searchable(player, body) && (Finishers.outColdTakedown(player, body) || com.jaymospowers.core.finisher.Together.joinable(player, body, false) != null
			|| Takedowns.powerTakedown(player) && body.distanceTo(player) <= Takedowns.ASK_RANGE);
	}

	/** A searchable body wins over a close spare and over a power aimed at a different foe. */
	public static boolean searchOwns(LocalPlayer player, LivingEntity victim) {
		return searchable(player, victim) && !Carry.isCarried(victim) && !Finishers.questionTakedown(player, victim)
			&& (Finishers.outColdTakedown(player, victim) || Takedowns.powerTakedown(player));
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyUse.isDown();
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null) {
			spareOn = -1;
			owned = owned && down;
			return;
		}
		if (spareOn >= 0) {
			Entity entity = minecraft.level.getEntity(spareOn);
			LivingEntity body = entity instanceof LivingEntity living && living.isAlive() ? living : null;
			int held = ticks - spareAt;
			boolean question = body != null && Finishers.questionTakedown(player, body);
			boolean out = body != null && out(player, body);
			if (body == null || !question && !out) {
				// (gone, or nothing left to do to them: the hold comes to nothing)
				let();
			} else if (!down) {
				// let go: filled, and short of the questioning, it's put out cold (or whatever the short hold does there)
				if (held >= OUT_TICKS && out) {
					ClientPlayNetworking.send(new Finishers.Takedown(spareOn, false, false));
				} else if (held < QUESTION_TICKS && searchable(player, body)) {
					// (Andy, 2026-12-17: "I was unable to search this downed enemy") a tap isn't the spare, which is a
					// hold: it's the loot gesture's, as Shift + right tap is on any corpse, straight to what they carry
					ClientPlayNetworking.send(new BodyMenu.Loot(spareOn));
				}
				let();
			} else if (question && held >= QUESTION_TICKS || !question && held >= OUT_TICKS) {
				// held on to the end: questioned, or (no questioning to hold on for) the short hold's at once
				ClientPlayNetworking.send(new Finishers.Takedown(spareOn, false, question));
				let();
			}
		}
		if (!down) {
			owned = false;
		}
		if (owned || !player.isShiftKeyDown() || Finishers.busy(player)
			|| com.jaymospowers.client.implant.ArmToolsClient.ownsUse(minecraft)) {
			return;
		}
		// Reserve the whole press for the body under the crosshair, even with a different foe locked.
		// Holding the button through the search must never start a spare.
		if (Carry.isCarrying(player) || KitchenCompat.isCarryingCorpse(player) || KitchenCompat.draggedCorpse(player) != null) {
			return;
		}
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity victim
			&& searchOwns(player, victim) && minecraft.options.keyUse.consumeClick()) {
			owned = true;
			ClientPlayNetworking.send(new BodyMenu.Loot(victim.getId()));
			return;
		}
		LivingEntity body = candidate(minecraft);
		if (body == null || !spareOffered(minecraft) || !minecraft.options.keyUse.consumeClick()) {
			return;
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// (the rest of this tick's presses are the same click's)
		}
		owned = true;
		spareOn = body.getId();
		spareAt = ticks;
		FinisherClient.holding(spareOn, false, true);
	}

	/** The spare's hold is over, one way or the other. */
	private static void let() {
		FinisherClient.holding(spareOn, false, false);
		spareOn = -1;
	}

	/**
	 * The fills, under the crosshair: the kill's red from the middle out to the left while its hold fills, the spare's blue
	 * out to the right (with a notch where it's filled enough to put them out, when holding on questions them).
	 */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return;
		}
		float kill = FinisherClient.killFill(delta.getGameTimeDeltaPartialTick(false));
		float spare = -1.0F;
		boolean notch = false;
		if (spareOn >= 0 && minecraft.level != null && minecraft.level.getEntity(spareOn) instanceof LivingEntity body) {
			boolean question = Finishers.questionTakedown(minecraft.player, body);
			int full = question ? QUESTION_TICKS : OUT_TICKS;
			spare = Math.min(1.0F, (ticks - spareAt + delta.getGameTimeDeltaPartialTick(false)) / full);
			notch = question && out(minecraft.player, body);
		}
		if (kill < 0.0F && spare < 0.0F) {
			return;
		}
		int cx = graphics.guiWidth() / 2, y = graphics.guiHeight() / 2 + FILL_BELOW;
		graphics.fill(cx - FILL_W - 1, y - 1, cx + FILL_W + 1, y + FILL_H + 1, TRACK);
		if (kill >= 0.0F) {
			graphics.fill(cx - Math.round(FILL_W * kill), y, cx, y + FILL_H, KILL);
		}
		if (spare >= 0.0F) {
			graphics.fill(cx, y, cx + Math.round(FILL_W * spare), y + FILL_H, SPARE);
			if (notch) {
				int at = cx + Math.round(FILL_W * OUT_TICKS / (float) QUESTION_TICKS);
				graphics.fill(at, y - 1, at + 1, y + FILL_H + 1, NOTCH);
			}
		}
	}

	static @Nullable LivingEntity lookedAt(LocalPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		net.minecraft.world.phys.BlockHitResult block = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(),
			eye.distanceToSqr(end));
		return hit == null ? null : (LivingEntity) hit.getEntity();
	}
}
