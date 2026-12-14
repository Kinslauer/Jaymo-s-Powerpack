package com.jaymoskingdoms.client;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.render.VillagerVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A look at what is drawn on the figure in MCA's character creator, written to the log: every model drawn on it, its tint,
 * and for body models whether it draws boxes on the right leg, the left leg or neither, with the widest box on each. Andy (2026-12-14): "what
 * is this white on various npc and player legs?", a plain grey box over the figure's right leg with nothing worn, which
 * reading the code didn't find. Each line is written once per opening of the creator; lines start
 * "[jaymoskingdoms/figure]". Take this out once the box is found.
 */
public final class FigureDrawLog {
	private static final Logger LOG = LoggerFactory.getLogger("jaymoskingdoms/figure");
	private static final Set<String> SAID = new HashSet<>();
	private static @Nullable Object open;

	private FigureDrawLog() {
	}

	/** Right before {@code model} is drawn for {@code state} with {@code tint} (ARGB; -1 is none). */
	public static void seen(Model<?> model, @Nullable Object state, int tint) {
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.gui.screen() instanceof DestinyScreen creator) || creator.getVillager() == null) {
			return;
		}
		if (state == null) {
			return;
		}
		int id;
		try {
			id = VillagerVisuals.require(state).entityId();
		} catch (Throwable notMca) {
			return;
		}
		if (id != creator.getVillager().getId()) {
			return;
		}
		if (open != creator) {
			open = creator;
			SAID.clear();
			LOG.info("Creator opened: what is drawn on the figure, once each");
		}
		String line;
		if (model instanceof HumanoidModel<?> body) {
			float right = widest(body, body.rightLeg), left = widest(body, body.leftLeg);
			line = String.format(Locale.ROOT, "%s tint %08X right leg %s left leg %s", model.getClass().getName(), tint,
				right < 0 ? "none" : String.format(Locale.ROOT, "%.2f wide", right), left < 0 ? "none" : String.format(Locale.ROOT, "%.2f wide", left));
		} else {
			line = String.format(Locale.ROOT, "%s tint %08X (not a body model)", model.getClass().getName(), tint);
		}
		if (SAID.add(line)) {
			LOG.info(line);
		}
	}

	/** The width (pixels) of the widest box drawn on {@code limb} or what hangs from it, or -1 for none drawn. */
	private static float widest(HumanoidModel<?> body, ModelPart limb) {
		if (!body.root().visible || !limb.visible) {
			return -1.0F;
		}
		float widest = -1.0F;
		for (ModelPart part : limb.getAllParts()) {
			if (!part.visible || part.skipDraw || part.isEmpty()) {
				continue;
			}
			for (ModelPart.Cube cube : ((com.jaymoskingdoms.client.mixin.mca.McaPartCubesAccessor) (Object) part).jaymoskingdoms$cubes()) {
				widest = Math.max(widest, cube.maxX - cube.minX);
			}
		}
		return widest;
	}
}
