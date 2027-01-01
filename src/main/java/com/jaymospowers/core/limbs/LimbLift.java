package com.jaymospowers.core.limbs;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-16, a clip of a body caught by spider legs and lifted on them): "tendril, octo arm and swarm users need
 * fitting ragdoll recovery and idle animations". Who gets hoisted up off the ground by limbs of their own, and how fast:
 * Kitchen's get-up asks this ({@code GetUp.SHARE_LIFTER}) and draws the body ({@code HoistPose}); the limbs themselves are
 * drawn by each power ({@code client/limbs/LimbPose}). Powers' own downed rise asks it too ({@code Downed}).
 * <p>
 * Andy's picks (2026-12-17):
 * <ul>
 * <li>a symbiote host with the Tendrils unlocked: always, out or put away (they burst out by themselves);</li>
 * <li>an Octo Core's arms out, with a working arm and power left; put away, only with a Reactor Implant in (the Mind runs
 * them);</li>
 * <li>a nanite host's back legs out; put away, only with Tock in them; a host who hasn't the legs opened yet: rough legs of
 * cubes poured out just for the get-up (only with Tock too);</li>
 * <li>a mob a symbiote rides (the same get-up for NPCs).</li>
 * </ul>
 * Their get-up takes half a plain one with no Endurance, a quarter at 100 (Kingdoms' {@code Stats.ENDURANCE}, by
 * reflection), only for these. Both sides: the client asks for the local player's own stand-in rise (Tock's sleep isn't
 * synced, so there a host's Tock counts as awake; the server's rise wins).
 */
public final class LimbLift {
	/** As Kitchen's {@code GetUp}: none, tendrils, Octo arms, nanite legs, rough nanite legs. */
	public static final int NONE = 0, TENDRILS = 1, OCTO = 2, NANITE = 3, ROUGH_NANITE = 4;
	/** The get-up's share of a plain one: with no Endurance, and with 100. */
	public static final float SLOWEST = 0.5F, FASTEST = 0.25F;
	/** Kitchen's ObjectShare key ({@code GetUp.SHARE_LIFTER}). */
	private static final String SHARE = "jaymoskitchen:rise_lifter";

	private static final Method VALUE;
	private static final Object ENDURANCE;

	static {
		Method value = null;
		Object stat = null;
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> stats = Class.forName("com.jaymoskingdoms.player.skills.Stats");
				Class<?> statType = Class.forName("com.jaymoskingdoms.player.skills.Stats$Stat");
				value = stats.getMethod("value", Player.class, statType);
				stat = statType.getField("ENDURANCE").get(null);
			} catch (ReflectiveOperationException | LinkageError e) {
				value = null;
				stat = null;
			}
		}
		VALUE = value;
		ENDURANCE = stat;
	}

	private LimbLift() {
	}

	public static void init() {
		FabricLoader.getInstance().getObjectShare().put(SHARE, (java.util.function.Function<LivingEntity, float[]>) LimbLift::lift);
	}

	/** {@code {kind, pace}} for {@code body}, or null: no limbs of its own to get up on. */
	public static float @Nullable [] lift(LivingEntity body) {
		int kind = kind(body);
		return kind == NONE ? null : new float[] {kind, pace(body)};
	}

	/** Which limbs {@code body} gets up on ({@link #NONE} for none). */
	public static int kind(LivingEntity body) {
		if (!(body instanceof Player player)) {
			return com.jaymospowers.power.web.WebInhabit.isHost(body) || body.hasAttached(com.jaymospowers.power.web.WebBehemoth.HOST) ? TENDRILS : NONE;
		}
		if (player.isSpectator()) {
			return NONE;
		}
		if (com.jaymospowers.power.web.WebSymbiote.isBonded(player) && com.jaymospowers.power.web.WebSymbiote.tendrilsUnlocked(player)) {
			return TENDRILS;
		}
		if (octo(player)) {
			return OCTO;
		}
		return nanite(player);
	}

	/** An Octo Core's arms: out, or put away with a Reactor Implant in; a working arm; power left. */
	private static boolean octo(Player player) {
		if (!com.jaymospowers.rig.RigOcto.wears(player) || com.jaymospowers.rig.RigOctoArms.working(player) <= 0
			|| com.jaymospowers.rig.Rig.power(player) <= 0) {
			return false;
		}
		return com.jaymospowers.rig.RigOcto.out(player) || com.jaymospowers.rig.RigImplant.in(player);
	}

	/** A nanite host's legs: out, or put away with Tock in them; or rough legs if the legs aren't opened yet (Tock too). */
	private static int nanite(Player player) {
		var state = com.jaymospowers.power.nanite.form.NanoAttachments.get(player);
		if (!state.absorbed()) {
			return NONE;
		}
		if (com.jaymospowers.power.nanite.form.BackLegs.out(player)) {
			return NANITE;
		}
		boolean tock = !(player instanceof ServerPlayer server) || com.jaymospowers.power.nanite.tock.TockMind.in(server);
		if (!tock || com.jaymospowers.power.nanite.form.BackLegs.scattered(player)) {
			return NONE;
		}
		boolean opened = com.jaymospowers.power.nanite.form.NanoOpening.open(player, com.jaymospowers.power.nanite.form.NanoFeatures.FOUR_LEGS);
		if (!opened) {
			return ROUGH_NANITE;
		}
		return state.feature(com.jaymospowers.power.nanite.form.NanoFeatures.FOUR_LEGS) ? NANITE : NONE;
	}

	/** The get-up's share of a plain one by Endurance: {@link #SLOWEST} at 0, {@link #FASTEST} at 100, smooth between. */
	public static float pace(LivingEntity body) {
		return Mth.lerp(Mth.clamp(endurance(body) / 100.0F, 0.0F, 1.0F), SLOWEST, FASTEST);
	}

	/** Kingdoms' Endurance points (0 to 100); 0 without Kingdoms, or for a mob. */
	public static int endurance(LivingEntity body) {
		if (VALUE == null || !(body instanceof Player player)) {
			return 0;
		}
		try {
			return (int) VALUE.invoke(null, player, ENDURANCE);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}
}
