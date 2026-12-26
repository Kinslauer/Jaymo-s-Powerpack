package com.jaymospowers.client.fight;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.Swing;
import com.jaymospowers.gear.shield.NetheriteShield;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * Your side of the guard ({@link Guard}): right click with a weapon in combat mode, or the guard key, holds it up; the
 * wheel, while it's held, steps through the guards the weapon has. It always comes up on the middle guard (Andy,
 * 2026-12-17: "whenever players raise guard with F, they take the middle stance"). Right click still talks to folk, opens
 * chests and doors, throws and draws what a weapon throws and draws, and raises a shield in the off hand; Sneak with it
 * leaves everything vanilla's.
 */
public final class GuardClient {
	/**
	 * The wheel's feel, as Andy tuned it on the old guard: a step holds the wheel this long (2026-12-20, "the scroll is too
	 * responsive"), and past the low and high lines into the long and hanging guards only after this long on that line
	 * (2026-12-15), or with a fresh notch after the wheel has been still this long (2026-12-17).
	 */
	static final int STEP_COOLDOWN = 6, FORM_AFTER = 10, FRESH_SCROLL = 4;

	private static boolean held, clicked, shielding;
	private static @Nullable InteractionHand shieldHand;
	private static GuardStance stance = GuardStance.MIDDLE;
	private static double wheel;
	private static int now, steppedAt = -1000, notchedAt = -1000;

	private GuardClient() {
	}

	static void init() {
		if (!FightModules.GUARD) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(GuardClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			held = clicked = shielding = false;
			shieldHand = null;
			MobSwingPose.clear();
		});
		ClientPlayNetworking.registerGlobalReceiver(Guard.State.TYPE, (payload, context) -> {
			if (context.client().level != null && context.client().level.getEntity(payload.id()) instanceof net.minecraft.world.entity.Mob body) {
				MobSwingPose.guard(body, payload);
				return;
			}
			SwingAnim.guard(payload);
			LocalPlayer player = context.client().player;
			if (FightModules.HIT_FEEL && player != null && payload.id() == player.getId()) {
				if (payload.event() == Guard.Event.PARRY) {
					ScreenShake.add(1.1F, 5, null);
				} else if (payload.event() == Guard.Event.BLOCK) {
					ScreenShake.add(0.7F, 4, null);
				}
			}
		});
	}

	/** Whether your guard is held (for what else reads the keys). */
	public static boolean held() {
		return held;
	}

	/** Whether you are holding up a shield on the new core. */
	public static boolean shielding() {
		return held && shielding;
	}

	/** Which hand holds the raised shield, or null. */
	public static @Nullable InteractionHand shieldHand() {
		return held && shielding ? shieldHand : null;
	}

	/** Whether you are raising a vanilla or tower shield that keeps its vanilla first-person look. */
	public static boolean vanillaShieldUp() {
		if (!held || !shielding || shieldHand == null) {
			return false;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && Shields.vanillaLook(player.getItemInHand(shieldHand));
	}

	/** Whether a left click now should send a shield bash. */
	static boolean bashClaim(Minecraft client) {
		return held && shielding && FightModules.shieldBashOn() && client.player != null && client.gui.screen() == null && !client.player.isSpectator();
	}

	private static @Nullable InteractionHand shield(Minecraft client) {
		if (!FightModules.shieldsOn()) {
			return null;
		}
		LocalPlayer player = client.player;
		return player != null && player.isAlive() && client.gui.screen() == null && !player.isSpectator() && !player.isUsingItem()
			? Shields.hand(player) : null;
	}

	private static @Nullable Style style(Minecraft client) {
		LocalPlayer player = client.player;
		return player != null && player.isAlive() && client.gui.screen() == null && FightModeClient.active() && !player.isSpectator() && !player.isUsingItem()
			? Style.of(player.getMainHandItem()) : null;
	}

	private static void tick(Minecraft client) {
		now++;
		InteractionHand sh = shield(client);
		Style style = sh == null ? style(client) : null;
		if (!client.options.keyUse.isDown()) {
			clicked = false;
		}
		boolean want = (sh != null || style != null) && (clicked || GuardKeyClient.down());
		boolean wantShield = want && sh != null;
		if (want == held && wantShield == shielding && (!wantShield || sh == shieldHand)
			&& (!held || (wantShield ? Shields.fits(stance) : style != null && stance.fits(style)))) {
			return;
		}
		held = want;
		shielding = wantShield;
		shieldHand = wantShield ? sh : null;
		stance = GuardStance.MIDDLE;
		wheel = 0.0;
		steppedAt = now - STEP_COOLDOWN;
		send(client);
	}

	private static void send(Minecraft client) {
		if (client.player == null || !ClientPlayNetworking.canSend(Guard.Hold.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new Guard.Hold(held, (byte) stance.ordinal()));
		// drawn at once, not a round trip later; the server's word on it follows
		SwingAnim.predictGuard(client.player, held ? stance : null, shielding);
	}

	/** A right click: true if it raises the guard or shield (and nothing else is done with it). */
	static boolean use(Minecraft client) {
		if (!FightModules.GUARD || client.player == null || client.player.isShiftKeyDown()) {
			return false;
		}
		LocalPlayer player = client.player;
		InteractionHand sh = shield(client);
		if (sh != null) {
			if (clicked) {
				return true;
			}
			ItemUseAnimation mainUse = player.getMainHandItem().getUseAnimation();
			if (sh == InteractionHand.OFF_HAND && mainUse != ItemUseAnimation.NONE && mainUse != ItemUseAnimation.BLOCK || busy(client, client.hitResult)) {
				return false;
			}
			clicked = true;
			return true;
		}
		if (style(client) == null) {
			return false;
		}
		if (clicked) {
			return true;
		}
		ItemStack weapon = player.getMainHandItem();
		ItemUseAnimation own = weapon.getUseAnimation();
		ItemStack off = player.getOffhandItem();
		if (own != ItemUseAnimation.NONE && own != ItemUseAnimation.BLOCK || NetheriteShield.isShield(off) && !Swing.fights(off) || busy(client, client.hitResult)) {
			return false;
		}
		clicked = true;
		return true;
	}

	/** Whether a right click on what you look at does something of its own: folk to talk to, a chest, a door, a lever. */
	private static boolean busy(Minecraft client, @Nullable HitResult hit) {
		if (hit instanceof EntityHitResult at && hit.getType() == HitResult.Type.ENTITY) {
			return !(at.getEntity() instanceof Enemy) && !(at.getEntity() instanceof Player) && !(at.getEntity() instanceof Mob mob && mob.isAggressive());
		}
		if (hit instanceof BlockHitResult at && hit.getType() == HitResult.Type.BLOCK && client.level != null) {
			BlockState state = client.level.getBlockState(at.getBlockPos());
			if (state.is(com.jaymospowers.core.within.WithinRack.RACK)) {
				return true;
			}
			return state.getMenuProvider(client.level, at.getBlockPos()) != null || state.hasBlockEntity() || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)
				|| state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.BUTTONS) || state.is(BlockTags.BEDS) || state.getBlock() instanceof LeverBlock;
		}
		return false;
	}

	/** The wheel turned: true if your raised guard took it. */
	public static boolean scroll(double amount) {
		Minecraft client = Minecraft.getInstance();
		if (!held || amount == 0.0 || JaymosPowersClient.modeKey().isDown()) {
			return false;
		}
		boolean shieldUp = shielding && shield(client) != null;
		Style style = shieldUp ? null : style(client);
		if (!shieldUp && style == null) {
			return false;
		}
		boolean fresh = now - notchedAt > FRESH_SCROLL;
		notchedAt = now;
		wheel = Math.signum(amount) == Math.signum(wheel) ? wheel + amount : amount;
		if (Math.abs(wheel) < 1.0 || now - steppedAt < STEP_COOLDOWN) {
			return true;
		}
		GuardStance next = shieldUp ? nextShield(stance, wheel > 0.0 ? 1 : -1) : next(style, stance, wheel > 0.0 ? 1 : -1);
		wheel = 0.0;
		if (next == null || (next == GuardStance.LONG || next == GuardStance.HANGING) && !fresh && now - steppedAt < FORM_AFTER) {
			return true;
		}
		stance = next;
		steppedAt = now;
		send(client);
		client.gui.hud.setOverlayMessage(Component.translatable("message.jaymospowers.guard_stance." + stance.id()).withStyle(ChatFormatting.GOLD), false);
		return true;
	}

	private static @Nullable GuardStance nextShield(GuardStance from, int way) {
		int i = from.ordinal() + way;
		GuardStance[] all = GuardStance.values();
		return i >= 0 && i < all.length && Shields.fits(all[i]) ? all[i] : null;
	}

	private static @Nullable GuardStance next(Style style, GuardStance from, int way) {
		int i = from.ordinal() + way;
		GuardStance[] all = GuardStance.values();
		return i >= 0 && i < all.length && all[i].fits(style) ? all[i] : null;
	}
}
