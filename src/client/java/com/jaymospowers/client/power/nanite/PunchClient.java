package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.PunchRules;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Your side of the nanite long punch and barrage ({@link PunchRules}, Andy's picks p1 and b1): a tap of left mouse is your
 * normal punch; held {@link #HOLD} ticks (bare-handed or with a weapon, not at a block in reach unless a dropped item lies in
 * front of it, {@link #snatching}) the arm shoots out as the long punch, and asked again every {@link #AGAIN} ticks while it
 * finds nothing; still held once a long punch has landed, the barrage starts and runs while you hold (up to its length). Where a plain left hold is something else's (combat mode's heavy
 * blow, another power's hold) it's Sneak + left hold, as the Verdant punch is. Crouch + punch with kinetic charge stored is the
 * kinetic blast's, as before. With the four back legs out, a hold on a foe in their reach is their tug ({@link BackLegsClient}).
 */
public final class PunchClient {
	/** Held this long, it's a long punch (ticks), and while held it's asked again this often if nothing landed. */
	static final int HOLD = 4, AGAIN = 10;

	private static int held;
	private static int punchedAt = -1;
	private static boolean barraging;
	/** Whether this press of left mouse has been looked at yet, and whether it began at a dropped item in front of a block. */
	private static boolean looked, snatch;

	private PunchClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(PunchClient::tick);
	}

	private static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || !minecraft.options.keyAttack.isDown()) {
			looked = false;
			snatch = false;
		}
		final boolean down = player != null && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && NanoInput.worldHasMod()
			&& PunchRules.canPunch(player) && (barraging || claims(minecraft, player));
		if (!down) {
			if (barraging && ClientPlayNetworking.canSend(NanoPayloads.Action.TYPE)) {
				ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.UNBARRAGE));
			}
			held = 0;
			punchedAt = -1;
			barraging = false;
			return;
		}
		held++;
		if (barraging) {
			// it runs while you hold, up to its length (the world ends it)
			barraging = PunchRules.barraging(player) || held - punchedAt < PunchRules.OUT + 4;
			return;
		}
		if (punchedAt < 0 ? held >= HOLD : held - punchedAt >= AGAIN && !landed(player) && (!snatch || itemAhead(minecraft, player))) {
			punchedAt = held;
			send(NanoPayloads.Action.PUNCH);
			return;
		}
		if (punchedAt >= 0 && held - punchedAt >= PunchRules.OUT && landed(player) && PunchRules.canBarrage(player)) {
			barraging = true;
			send(NanoPayloads.Action.BARRAGE);
		}
	}

	private static boolean landed(final Player player) {
		final PunchRules.Punch punch = player.getAttached(PunchRules.PUNCH);
		return punch != null && punch.landed() && player.level().getGameTime() - punch.start() <= PunchRules.FOLLOW_UP;
	}

	private static void send(final int action) {
		if (ClientPlayNetworking.canSend(NanoPayloads.Action.TYPE)) {
			ClientPlayNetworking.send(new NanoPayloads.Action(action));
		}
	}

	/**
	 * Whether this hold is after a dropped item that lies in front of a block in reach: the punch has it, and the block behind
	 * isn't dug. Settled as the button goes down and kept till it's let go, so an item falling past never breaks off a dig.
	 */
	public static boolean snatching(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || !minecraft.options.keyAttack.isDown()) {
			return false;
		}
		if (!looked) {
			looked = true;
			snatch = NanoInput.worldHasMod() && PunchRules.canPunch(player) && !digs(minecraft, player) && itemAhead(minecraft, player);
		}
		// (nor while a race's own hold has the button: that isn't digging either)
		return snatch && PunchRules.canPunch(player) && (claims(minecraft, player)
			|| com.jaymospowers.client.power.zfighter.RaceHoldClient.keeps(minecraft, player));
	}

	/** Whether what's in hand is made for the block aimed at (a pick at stone, a shovel at earth): then it digs. */
	private static boolean digs(final Minecraft minecraft, final Player player) {
		return minecraft.hitResult instanceof BlockHitResult block
			&& player.getMainHandItem().getDestroySpeed(player.level().getBlockState(block.getBlockPos())) > 1.0F;
	}

	/** Whether a dropped item lies along the aim, nearer than the block there and within the punch's reach. */
	private static boolean itemAhead(final Minecraft minecraft, final Player player) {
		final HitResult hit = minecraft.hitResult;
		if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		final Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		final double reach = Math.min(PunchRules.RANGE, hit.getLocation().distanceTo(eye));
		return ProjectileUtil.getEntityHitResult(player, eye, eye.add(look.scale(reach)),
			player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0), e -> e instanceof ItemEntity, reach * reach) != null;
	}

	/**
	 * Whether the long punch has the left hold now: not at a block in reach (that's digging, unless it's {@link #snatching} an
	 * item), nor at someone downed (the execution's), nor crouch + punch with kinetic charge to let out, nor while a race's own hold has it (not the stretch's);
	 * and Sneak held where a plain hold is something else's.
	 */
	public static boolean claims(final Minecraft minecraft, final Player player) {
		final HitResult hit = minecraft.hitResult;
		if (hit != null && hit.getType() == HitResult.Type.BLOCK && !snatch || com.jaymospowers.client.finisher.FinisherClient.aimingAtHelpless(minecraft)) {
			return false;
		}
		if (player.isShiftKeyDown() && NanoAttachments.get(player).feature(NanoFeatures.KINETIC)
			&& NanoAttachments.charge(player) >= KineticRules.MIN_RELEASE) {
			return false;
		}
		// (pick p7) the long punch takes over only the Verdant and Rubber-folk stretch: a Frost-born's, Emberborn's, Stormborn's
		// or Dawnborn's own hold keeps the click while it has it
		if (com.jaymospowers.client.power.zfighter.RaceHoldClient.keeps(minecraft, player)) {
			return false;
		}
		// (Andy's nanite suit pick x7) with the back legs out, a hold on a foe in their reach is their tug, not the long punch
		if (BackLegsClient.aimed(minecraft, player) != null) {
			return false;
		}
		return player.isShiftKeyDown() || !secondary(player);
	}

	/** A plain left hold is something else's for {@code player}: combat mode's heavy blow, or another power's left hold. */
	static boolean secondary(final Player player) {
		return com.jaymospowers.client.fight.FightModeClient.active() || com.jaymospowers.core.Powers.of(player) != null;
	}

	/** Whether your long punch or barrage has the left hold right now (other left holds stand aside). */
	public static boolean holding() {
		return held >= HOLD || barraging;
	}
}
