package com.jaymospowers.client.fight;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardStance;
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

	private static boolean held, clicked;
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
			held = clicked = false;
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

	private static @Nullable Style style(Minecraft client) {
		LocalPlayer player = client.player;
		return player != null && player.isAlive() && client.gui.screen() == null && FightModeClient.active() && !player.isSpectator() && !player.isUsingItem()
			? Style.of(player.getMainHandItem()) : null;
	}

	private static void tick(Minecraft client) {
		now++;
		Style style = style(client);
		if (!client.options.keyUse.isDown()) {
			clicked = false;
		}
		boolean want = style != null && (clicked || GuardKeyClient.down());
		if (want == held && (!held || stance.fits(style))) {
			return;
		}
		held = want;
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
		SwingAnim.predictGuard(client.player, held ? stance : null);
	}

	/** A right click: true if it raises the guard (and nothing else is done with it). */
	static boolean use(Minecraft client) {
		if (!FightModules.GUARD || style(client) == null || client.player.isShiftKeyDown()) {
			return false;
		}
		LocalPlayer player = client.player;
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
		Style style = held && amount != 0.0 ? style(client) : null;
		if (style == null || JaymosPowersClient.modeKey().isDown()) {
			return false;
		}
		boolean fresh = now - notchedAt > FRESH_SCROLL;
		notchedAt = now;
		wheel = Math.signum(amount) == Math.signum(wheel) ? wheel + amount : amount;
		if (Math.abs(wheel) < 1.0 || now - steppedAt < STEP_COOLDOWN) {
			return true;
		}
		GuardStance next = next(style, stance, wheel > 0.0 ? 1 : -1);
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

	private static @Nullable GuardStance next(Style style, GuardStance from, int way) {
		int i = from.ordinal() + way;
		GuardStance[] all = GuardStance.values();
		return i >= 0 && i < all.length && all[i].fits(style) ? all[i] : null;
	}
}
