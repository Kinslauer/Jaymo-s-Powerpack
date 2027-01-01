package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.undead.DrownedCrews;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * What a drowned drowned in ({@link DrownedCrews}): its whole body's skin, and what hangs off it (coat cuffs, weed) in place
 * of the game's own outer layer. Read by mixin.deadlooks.TissouDrownedMixin and DrownedOuterMixin.
 */
public final class DrownedCrewSkins {
	private static final Identifier[][] BODY = made(""), OVER = made("_over");
	static final RenderStateDataKey<Integer> WORE = RenderStateDataKey.create(() -> "jaymoskingdoms:drowned_crew");

	private DrownedCrewSkins() {
	}

	private static Identifier[][] made(String end) {
		DrownedCrews.Role[] roles = DrownedCrews.Role.values();
		Identifier[][] out = new Identifier[roles.length][DrownedCrews.COUNT];
		for (DrownedCrews.Role role : roles) {
			for (int i = 0; i < DrownedCrews.COUNT; i++) {
				out[role.ordinal()][i] = JaymosKingdoms.id("textures/entity/drowned_crew/" + role.id + "_" + i + end + ".png");
			}
		}
		return out;
	}

	public static void extract(LivingEntity drowned, LivingEntityRenderState state) {
		Integer wore = drowned.isBaby() ? null : drowned.getAttached(DrownedCrews.WORE);
		state.setData(WORE, DrownedCrews.role(wore) == null ? null : wore);
	}

	/** Its body's skin, or null for a plain one. */
	public static @Nullable Identifier body(LivingEntityRenderState state) {
		return of(state, BODY);
	}

	/** What hangs off it, or null for a plain one. */
	public static @Nullable Identifier over(LivingEntityRenderState state) {
		return of(state, OVER);
	}

	private static @Nullable Identifier of(LivingEntityRenderState state, Identifier[][] skins) {
		Integer wore = state.getData(WORE);
		DrownedCrews.Role role = DrownedCrews.role(wore);
		return role == null ? null : skins[role.ordinal()][(wore - 1) % DrownedCrews.COUNT];
	}
}
