package com.jaymoskitchen.client.gore.torn;

import com.jaymoskitchen.client.corpse.StreamerSafe;
import com.jaymoskitchen.client.splat.BloodSettings;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Wear;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;

/**
 * What's torn on the bodies the Kitchen draws itself ({@link TornDraw#STATE}): Vanilla+'s living mobs (with Jaymo's Powers
 * it says this for the living, through {@link TornBridge}) and every corpse. Streamer safe (or the Kitchen's own gore
 * switched off) draws bodies whole, so nothing is torn then.
 */
public final class TornBodies {
	private static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16, LIMBS = 2 | 4 | 8 | 16;

	private TornBodies() {
	}

	/** A Vanilla+ mob's lost parts ({@code pw.core.Dismember}): every one a blade's, so every stump cut clean. */
	public static void living(LivingEntity entity, EntityRenderState state) {
		int missing = com.jaymoskitchen.pw.core.Dismember.missing(entity) & (HEAD | LIMBS);
		if (missing == 0 || StreamerSafe.on()) {
			state.setData(TornDraw.STATE, null);
			return;
		}
		state.setData(TornDraw.STATE, new TornState(missing & LIMBS, (missing & HEAD) != 0, 0, com.jaymoskitchen.pw.core.Dismember.clean(entity),
			seed(entity.getUUID()), TornKind.of(entity), BloodSettings.on()));
	}

	/**
	 * A corpse's lost parts: the head (a torn collar) and the limbs (torn stumps), less those it's faded from and those that
	 * went with a half of it (a split head to toe takes its arm and leg, a shoulder-to-hip piece its head and arm).
	 */
	public static void corpse(CorpseEntity corpse, EntityRenderState state) {
		int missing = corpse.missing();
		int lost = missing & (HEAD | LIMBS) & ~Wear.hidden(corpse.wear());
		if ((missing & CorpseEntity.PART_RIGHT_SIDE) != 0) {
			lost &= ~(RIGHT_ARM | RIGHT_LEG);
		}
		if ((missing & CorpseEntity.PART_LEFT_SIDE) != 0) {
			lost &= ~(LEFT_ARM | LEFT_LEG);
		}
		if ((missing & CorpseEntity.PART_RIGHT_DIAGONAL) != 0) {
			lost &= ~(HEAD | RIGHT_ARM);
		}
		if ((missing & CorpseEntity.PART_LEFT_DIAGONAL) != 0) {
			lost &= ~(HEAD | LEFT_ARM);
		}
		if (lost == 0 || StreamerSafe.on()) {
			state.setData(TornDraw.STATE, null);
			return;
		}
		Optional<UUID> who = corpse.isPlayerCorpse() ? corpse.owner() : corpse.deadId();
		TornKind kind = corpse.isPlayerCorpse() ? TornKind.FLESH : TornKind.of(corpse.clientBody());
		state.setData(TornDraw.STATE, new TornState(lost & LIMBS, (lost & HEAD) != 0, 0, corpse.cleanCuts(),
			seed(who.orElse(corpse.getUUID())), kind, BloodSettings.on()));
	}

	/** A body's tears' variant, the same on every client: from who it is (a severed part's owner, a corpse's living self). */
	public static int seed(UUID id) {
		return id.hashCode();
	}
}
