package com.jaymoskitchen.client.climate;

import com.jaymoskitchen.client.hud.HudStyle;
import com.jaymoskitchen.client.hud.HudZones;
import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.climate.BodyHeat;
import com.jaymoskitchen.climate.Climate;
import com.jaymoskitchen.climate.Lining;
import com.jaymoskitchen.climate.Stamina;
import com.jaymoskitchen.climate.Warmth;
import com.jaymoskitchen.climate.Thirst;
import com.jaymoskitchen.climate.WaterskinItem;
import com.jaymoskitchen.climate.Wetness;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.HitResult;

/**
 * (0.5.25) Thirst and body heat on the screen. The thirst row sits in vanilla's place for such things, above the hunger
 * bar (above the air bubbles when they show and a mount's hearts), ten
 * drops draining as hunger does, murky while bad water has you thirsty (ThirstEffect). Body heat is a little thermometer
 * between the hearts and the hunger bar, with an arrow while it's moving; the frost on the screen is the game's own
 * freezing, and overheating reddens the edges. Sneaking with an empty hand at water out of a block's reach (deep
 * water) or up at the rain asks the server for a sip. Art: {@code tools/gen_climate.py}.
 */
public final class ClimateHud {
	private static final Identifier FULL = JaymosKitchen.id("hud/thirst_full");
	private static final Identifier HALF = JaymosKitchen.id("hud/thirst_half");
	private static final Identifier EMPTY = JaymosKitchen.id("hud/thirst_empty");
	private static final Identifier MURKY_FULL = JaymosKitchen.id("hud/thirst_murky_full");
	private static final Identifier MURKY_HALF = JaymosKitchen.id("hud/thirst_murky_half");
	/** Ticks between sips asked for while use is held. */
	static final int SIP_EVERY = 10;
	/** The thermometer's tube (px) and how far the arrow needs the body and air apart to show. */
	static final int TUBE = 14;
	static final float TREND = 4.0F;
	/** Overheating's red edges: bands and how deep each is. */
	static final int BANDS = 10, BAND = 4;
	/** Heat haze on the red edges: wave speed (radians a millisecond), how much of the strength it takes, lag between bands, sway (px). */
	static final double HAZE_SPEED = 0.004;
	static final float HAZE_DEPTH = 0.45F;
	static final double HAZE_BAND_LAG = 0.6;
	static final float HAZE_SWAY = 3.0F;
	/** The burning thermometer's flames: how tall (px) at overheating and at the most, and how fast they flicker. */
	static final float FLAME_LOW = 3.0F, FLAME_HIGH = 10.0F, FLICKER_SPEED = 0.012F;
	/** The freezing thermometer's shake: ms between jolts at freezing and at the coldest; and its frost. */
	static final int SHAKE_SLOWEST = 140, SHAKE_FASTEST = 40, FROST = 0xE0DFF4FF;

	/** The thermometer goes while you are comfortable: how long it stays after (ticks), how fast it fades (per tick), the give at the edge. */
	static final int HEAT_HOLD = 60;
	static final float HEAT_FADE = 0.1F, HEAT_SLACK = 5.0F;

	private static int heatHold;
	private static float heatAlpha;
	private static int sipWait;

	private ClimateHud() {
	}

	public static void register() {
		// (Powers' body block, in its HUD style, shows thirst, warmth and wetness itself: {thirst 0-1, body heat, soaked 1/0, thirsty from bad water 1/0})
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymos:body_readout",
			(java.util.function.Supplier<float[]>)() -> {
				LocalPlayer player = Minecraft.getInstance().player;
				return player == null ? null : new float[] {Thirst.water(player) / (float)Thirst.MAX, BodyHeat.heat(player).body(),
					com.jaymoskitchen.climate.Wetness.soaked(player) ? 1.0F : 0.0F,
					player.hasEffect(com.jaymoskitchen.climate.ThirstEffect.THIRST) ? 1.0F : 0.0F};
			});
		HudElementRegistry.attachElementAfter(VanillaHudElements.FOOD_BAR, JaymosKitchen.id("thirst"), ClimateHud::thirst);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKitchen.id("body_heat"), ClimateHud::heat);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKitchen.id("wind"), ClimateHud::wind);
		ClientTickEvents.END_CLIENT_TICK.register(ClimateHud::tick);
		ClientTickEvents.END_CLIENT_TICK.register(ClimateHud::heatTick);
		// the hearth's and the icebox's screen, with its fuel bar
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(com.jaymoskitchen.net.Payloads.OpenHearth.TYPE,
			(payload, ctx) -> ctx.client().gui.setScreen(new HearthScreen(payload)));
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (stack.getItem() instanceof WaterskinItem) {
				WaterskinItem.Water water = WaterskinItem.water(stack);
				lines.add(water.sips() <= 0 ? Component.translatable("tooltip.jaymoskitchen.waterskin.empty").withStyle(ChatFormatting.GRAY)
					: Component.translatable(water.clean() ? "tooltip.jaymoskitchen.waterskin.clean" : "tooltip.jaymoskitchen.waterskin.dirty",
						water.sips(), ((WaterskinItem) stack.getItem()).maxSips()).withStyle(water.clean() ? ChatFormatting.AQUA : ChatFormatting.DARK_GREEN));
				// (Hardrock picks) hot off the fire, or cold from the snow
				Minecraft minecraft = Minecraft.getInstance();
				int temp = minecraft.level == null ? 0 : water.tempAt(minecraft.level.getGameTime());
				if (temp != 0) {
					lines.add(Component.translatable(temp > 0 ? "tooltip.jaymoskitchen.waterskin.hot" : "tooltip.jaymoskitchen.waterskin.cold")
						.withStyle(temp > 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA));
				}
			} else if (stack.is(Climate.CLEAN_WATER)) {
				lines.add(Component.translatable("tooltip.jaymoskitchen.clean_water").withStyle(ChatFormatting.AQUA));
			} else if (stack.is(Climate.WATER_FILTER)) {
				lines.add(Component.translatable("tooltip.jaymoskitchen.water_filter").withStyle(ChatFormatting.GRAY));
			} else if (stack.is(net.minecraft.world.item.Items.POTION) && com.jaymoskitchen.climate.Thirst.bottledWater(stack)) {
				// a plain water bottle: river water until it's purified
				lines.add(Component.translatable("tooltip.jaymoskitchen.unpurified_water").withStyle(ChatFormatting.DARK_GREEN));
			} else if (stack.is(Warmth.THERMOMETER)) {
				lines.add(Component.translatable("tooltip.jaymoskitchen.thermometer").withStyle(ChatFormatting.GRAY));
			}
			// what a worn piece is made of, by name only (Andy's armour-warmth picks): plate, mail, leather and the rest
			com.jaymoskitchen.climate.ArmourKinds.Kind kind = com.jaymoskitchen.climate.ArmourKinds.kind(stack);
			if (kind != null) {
				lines.add(Component.translatable("tooltip.jaymoskitchen.armour_kind." + kind.id).withStyle(ChatFormatting.GRAY));
			}
			// (Hardrock picks) a lining sewn in at a loom
			Lining lining = stack.get(Warmth.LINING);
			if (lining != null) {
				// the lining's name, then its flame and snowflake pips (our own little glyphs, font jaymoskitchen:pips)
				MutableComponent line = Component.translatable("tooltip.jaymoskitchen.lining." + lining.id)
					.withStyle(lining.warm > lining.cool ? ChatFormatting.GOLD : lining.cool > lining.warm ? ChatFormatting.AQUA : ChatFormatting.YELLOW);
				lines.add(line);
				lines.add(pips(lining));
			}
		});
	}

	/** Font with the two pips: a flame at U+E000 and a snowflake at U+E001. */
	static final FontDescription PIPS = new FontDescription.Resource(JaymosKitchen.id("pips"));

	/** A row of flame pips for the warm a lining gives and snowflake pips for the cool, as many as half-pieces of it. */
	static Component pips(Lining lining) {
		MutableComponent row = Component.empty();
		for (int i = 0; i < lining.warmPips(); i++) {
			row.append(Component.literal("\uE000").withStyle(Style.EMPTY.withFont(PIPS).withColor(0xFFFFFF)));
		}
		for (int i = 0; i < lining.coolPips(); i++) {
			row.append(Component.literal("\uE001").withStyle(Style.EMPTY.withFont(PIPS).withColor(0xFFFFFF)));
		}
		return row;
	}

	private static void tick(Minecraft minecraft) {
		if (sipWait > 0) {
			sipWait--;
		}
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.screen() != null || sipWait > 0 || !minecraft.options.keyUse.isDown()
			|| !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) {
			return;
		}
		// a block in reach is the block use's business (the server sips there too); this is for open water and rain
		if (minecraft.hitResult != null && minecraft.hitResult.getType() != HitResult.Type.MISS) {
			return;
		}
		HitResult hit = player.pick(player.blockInteractionRange(), 0.0F, true);
		boolean water = hit.getType() == HitResult.Type.BLOCK
			&& player.level().getFluidState(((net.minecraft.world.phys.BlockHitResult) hit).getBlockPos()).is(FluidTags.WATER);
		boolean rain = player.getXRot() < -60.0F && player.level().isRainingAt(player.blockPosition().above());
		// (0.5.48) a fire drinker gulps from open lava too (the server decides who that is)
		boolean lava = hit.getType() == HitResult.Type.BLOCK
			&& player.level().getFluidState(((net.minecraft.world.phys.BlockHitResult) hit).getBlockPos()).is(FluidTags.LAVA);
		if (water || rain || lava) {
			ClientPlayNetworking.send(new Payloads.Sip());
			sipWait = SIP_EVERY;
		}
	}

	private static boolean shown(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		return player != null && !player.isCreative() && !player.isSpectator();
	}

	/** Whether Powers' body block stands in for the thirst row, thermometer and wetness glass now (our HUD style, HUD-less play). */
	public static boolean bodyBlock() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("jaymos:body_block") instanceof java.util.function.BooleanSupplier on
			&& on.getAsBoolean();
	}

	private static final boolean AUTO_HUD = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("autohud");

	private static float foodAlpha(float partial) {
		var food = mod.crend.autohud.hud.element.HudElements.FOOD_BAR;
		if (food == null || !food.isActive()) {
			return 1.0F;
		}
		return food.isVisible() ? (float) food.getAlpha(partial) : 0.0F;
	}

	private static void thirst(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!shown(minecraft) || bodyBlock()) {
			return;
		}
		LocalPlayer player = minecraft.player;
		// (low on water it stays up, as Auto HUD keeps a low food bar up)
		float alpha = AUTO_HUD && Thirst.water(player) > Thirst.NO_SPRINT ? foodAlpha(delta.getGameTimeDeltaPartialTick(false)) : 1.0F;
		if (alpha <= 0.0F) {
			return;
		}
		int tint = ARGB.multiplyAlpha(0xFFFFFFFF, alpha);
		int right = graphics.guiWidth() / 2 + 91;
		int y = graphics.guiHeight() - 49;
		if (player.getVehicle() instanceof LivingEntity mount) {
			int hearts = Mth.ceil(mount.getMaxHealth() / 2.0F);
			y -= (Math.max(1, Mth.ceil(Math.min(hearts, 30) / 10.0F)) - 1) * 10;
		}
		if (player.isEyeInFluid(FluidTags.WATER) || player.getAirSupply() < player.getMaxAirSupply()) {
			y -= 10;
		}
		int water = Thirst.water(player);
		boolean murky = player.hasEffect(com.jaymoskitchen.climate.ThirstEffect.THIRST);
		for (int i = 0; i < Thirst.MAX / 2; i++) {
			int x = right - i * 8 - 9;
			int at = y;
			if (water <= Thirst.PARCHED) {
				// parched: the row trembles, as an empty hunger bar does
				at += (player.tickCount * 3 + i * 7) % 3 - 1;
			}
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EMPTY, x, at, 9, 9, tint);
			if (i * 2 + 1 < water) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, murky ? MURKY_FULL : FULL, x, at, 9, 9, tint);
			} else if (i * 2 + 1 == water) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, murky ? MURKY_HALF : HALF, x, at, 9, 9, tint);
			}
		}
	}

	private static void heat(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!shown(minecraft)) {
			return;
		}
		BodyHeat.Heat heat = BodyHeat.heat(minecraft.player);
		float body = heat.body();
		if (body >= BodyHeat.OVERHEATING) {
			edges(graphics, Mth.clamp((body - BodyHeat.OVERHEATING) / (BodyHeat.MAX - BodyHeat.OVERHEATING), 0.0F, 1.0F));
		}
		LocalPlayer player = minecraft.player;
		boolean block = bodyBlock();
		if (!block) {
			thermometer(graphics, body, heat.ambient());
		}
		int wet = Wetness.meter(player);
		if (wet > 0 && !block) {
			wetness(graphics, wet);
		}
		if (player.getMainHandItem().is(Warmth.THERMOMETER) || player.getOffhandItem().is(Warmth.THERMOMETER)) {
			air(graphics, heat.air());
		}
	}

	/**
	 * (Hardrock picks) Held, the thermometer shows the air beside your body heat: a brass-framed tube in the same row,
	 * filled to how hot or cold this place is, before what you wear (BodyHeat.Heat#air).
	 */
	private static void air(GuiGraphicsExtractor graphics, float ambient) {
		int boxH = TUBE + 6;
		int[] at = HudZones.place(HudZones.DOCK_LEFT, "jaymoskitchen:air_heat", 30, 7, boxH);
		if (at == null) {
			return;
		}
		int cx = at[0] + 3;
		int bottom = at[1] + boxH;
		int top = bottom - 5 - TUBE;
		int colour = colour(ambient);
		graphics.fill(cx - 2, top - 1, cx + 2, bottom - 4, 0xFF6B4A1E);
		graphics.fill(cx - 3, bottom - 6, cx + 3, bottom, 0xFF6B4A1E);
		graphics.fill(cx - 1, top, cx + 1, bottom - 4, 0xFF505050);
		int filled = Math.round(TUBE * Mth.clamp((ambient - BodyHeat.MIN) / (BodyHeat.MAX - BodyHeat.MIN), 0.0F, 1.0F));
		graphics.fill(cx - 1, bottom - 5 - filled, cx + 1, bottom - 4, colour);
		graphics.fill(cx - 2, bottom - 5, cx + 2, bottom - 1, colour);
		int comfort = bottom - 5 - TUBE / 2;
		graphics.fill(cx - 3, comfort, cx - 2, comfort + 1, 0xA0FFFFFF);
	}

	/**
	 * How wet you are (Wetness), beside the thermometer in the body row while you're wet at all: a narrow glass filled
	 * blue from the bottom, deeper blue once you're soaked through, with a drop on top.
	 */
	private static void wetness(GuiGraphicsExtractor graphics, int wet) {
		int boxH = TUBE + 6;
		int[] at = HudZones.place(HudZones.DOCK_LEFT, "jaymoskitchen:wetness", 30, 5, boxH);
		if (at == null) {
			return;
		}
		int x = at[0], bottom = at[1] + boxH;
		int top = bottom - TUBE - 1;
		int colour = wet >= Wetness.SOAKED_AT ? 0xFF2F5FD8 : 0xFF6FA8F0;
		// a drop over the glass
		graphics.fill(x + 2, at[1], x + 3, at[1] + 1, colour);
		graphics.fill(x + 1, at[1] + 1, x + 4, at[1] + 3, colour);
		// the glass and what's in it
		graphics.fill(x, top - 1, x + 5, bottom, 0xFF1A1A1A);
		graphics.fill(x + 1, top, x + 4, bottom - 1, 0xFF505050);
		int filled = Math.max(1, Math.round(TUBE * wet / (float) Wetness.MAX));
		graphics.fill(x + 1, bottom - 1 - filled, x + 4, bottom - 1, colour);
	}

	/**
	 * Wind for sprinting (Stamina), in the focus band while it isn't full: a flat bar the width of a full stomach's
	 * wind, the part past what you can hold now (how full you are) shaded off, red while you're winded.
	 */
	private static void wind(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (Stamina.MERGED || !shown(minecraft) || !minecraft.player.hasAttached(Stamina.WIND)) {
			return;
		}
		Stamina.Wind wind = Stamina.wind(minecraft.player);
		if (!wind.winded() && wind.left() >= wind.cap()) {
			return;
		}
		int w = HudStyle.CENTRE_BAR_W;
		int[] at = HudZones.place(HudZones.FOCUS, "jaymoskitchen:wind", 5, w, HudStyle.BAR_H);
		if (at == null) {
			return;
		}
		HudStyle.bar(graphics, at[0], at[1], w, HudStyle.BAR_H, wind.left() / Stamina.MAX, wind.winded() ? HudStyle.WARN : 0xFFE8E0A0);
		int held = Math.round(w * Mth.clamp(wind.cap() / Stamina.MAX, 0.0F, 1.0F));
		if (held < w) {
			graphics.fill(at[0] + held, at[1], at[0] + w, at[1] + HudStyle.BAR_H, HudStyle.LOCKED);
		}
	}

	/**
	 * Red-orange edges creeping in as the heat climbs. They shimmer like heat haze: each band's strength rises and falls
	 * on its own slow wave, and the bands wobble in and out a pixel or two, more so in heatstroke.
	 */
	private static void edges(GuiGraphicsExtractor graphics, float strength) {
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		double now = Util.getMillis() * HAZE_SPEED;
		for (int i = 0; i < BANDS; i++) {
			float wave = 1.0F - HAZE_DEPTH * (0.5F + 0.5F * (float) Math.sin(now + i * HAZE_BAND_LAG));
			int alpha = Math.round(strength * 70.0F * (BANDS - i) / BANDS * wave);
			if (alpha <= 0) {
				continue;
			}
			int colour = ARGB.color(alpha, 220, 70, 20);
			int sway = Math.round((float) Math.sin(now * 0.7 + i * 1.3) * HAZE_SWAY * strength);
			int a = i * BAND + Math.max(0, sway), b = a + BAND;
			graphics.fill(a, a, w - a, b, colour);
			graphics.fill(a, h - b, w - a, h - a, colour);
			graphics.fill(a, b, b, h - b, colour);
			graphics.fill(w - b, b, w - a, h - b, colour);
		}
	}

	/** A fill of the thermometer's, as faded as it is. */
	private static void paint(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int colour) {
		graphics.fill(x0, y0, x1, y1, ARGB.multiplyAlpha(colour, heatAlpha));
	}

	/** Whether the thermometer has something to say: you are hot or cold, the air is taking you there, or you hold a thermometer. */
	private static boolean heatMatters(LocalPlayer player) {
		BodyHeat.Heat heat = BodyHeat.heat(player);
		// (once up it stays until you are well inside comfort, so it doesn't blink at the edge)
		float slack = heatHold > 0 ? HEAT_SLACK : 0.0F;
		float hot = BodyHeat.WARM - slack, cold = BodyHeat.CHILLY + slack;
		return heat.body() >= hot || heat.body() <= cold || heat.ambient() >= hot || heat.ambient() <= cold
			|| player.getMainHandItem().is(Warmth.THERMOMETER) || player.getOffhandItem().is(Warmth.THERMOMETER);
	}

	/** Fades the thermometer in while it matters, and out {@link #HEAT_HOLD} ticks after. */
	private static void heatTick(Minecraft minecraft) {
		if (minecraft.player == null) {
			heatHold = 0;
			heatAlpha = 0.0F;
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		if (heatMatters(minecraft.player)) {
			heatHold = HEAT_HOLD;
		} else if (heatHold > 0) {
			heatHold--;
		}
		heatAlpha = Mth.clamp(heatAlpha + (heatHold > 0 ? HEAT_FADE : -HEAT_FADE), 0.0F, 1.0F);
	}

	/** Between the hearts and the hunger bar: a tube that fills from blue to red, and which way it's going. */
	private static void thermometer(GuiGraphicsExtractor graphics, float body, float ambient) {
		// (HUD rework) left dock, row 30 (the body row): a 12 wide box, tube centre 3 px in, bulb at the bottom, arrow out to +9
		int boxH = TUBE + 6;
		if (heatAlpha <= 0.01F) {
			HudZones.rest(HudZones.DOCK_LEFT, "jaymoskitchen:body_heat", 30, 12, boxH);
			return;
		}
		int[] at = HudZones.place(HudZones.DOCK_LEFT, "jaymoskitchen:body_heat", 30, 12, boxH);
		if (at == null) {
			return;
		}
		int cx = at[0] + 3;
		int bottom = at[1] + boxH;
		long now = Util.getMillis();
		float hot = Mth.clamp((body - BodyHeat.OVERHEATING) / (BodyHeat.MAX - BodyHeat.OVERHEATING), 0.0F, 1.0F);
		float cold = Mth.clamp((BodyHeat.FREEZING - body) / (BodyHeat.FREEZING - BodyHeat.MIN), 0.0F, 1.0F);
		if (body <= BodyHeat.FREEZING) {
			// freezing: it shakes, harder and faster the colder you are
			int amp = cold < 0.5F ? 1 : 2;
			long step = now / Math.round(SHAKE_SLOWEST - (SHAKE_SLOWEST - SHAKE_FASTEST) * cold);
			int roll = (int) ((step * 0x9E3779B1L >>> 16) & 0xFF);
			cx += (roll % 3 - 1) * amp;
			bottom += (roll / 3 % 3 - 1) * (amp - 1);
		}
		int top = bottom - 5 - TUBE;
		int colour = colour(body);
		if (body >= BodyHeat.OVERHEATING) {
			flames(graphics, cx, top, hot, now);
		}
		// glass
		paint(graphics, cx - 2, top - 1, cx + 2, bottom - 4, 0xFF1A1A1A);
		paint(graphics, cx - 3, bottom - 6, cx + 3, bottom, 0xFF1A1A1A);
		paint(graphics, cx - 1, top, cx + 1, bottom - 4, 0xFF505050);
		// what's in it
		int filled = Math.round(TUBE * Mth.clamp((body - BodyHeat.MIN) / (BodyHeat.MAX - BodyHeat.MIN), 0.0F, 1.0F));
		paint(graphics, cx - 1, bottom - 5 - filled, cx + 1, bottom - 4, colour);
		paint(graphics, cx - 2, bottom - 5, cx + 2, bottom - 1, colour);
		if (body <= BodyHeat.FREEZING) {
			frost(graphics, cx, top, bottom, cold);
		}
		// marks where trouble starts
		int comfort = bottom - 5 - TUBE / 2;
		paint(graphics, cx + 2, comfort, cx + 3, comfort + 1, 0xA0FFFFFF);
		if (ambient > body + TREND) {
			arrow(graphics, cx + 4, top + 2, true, colour(Math.max(body, 0.0F) + 30.0F));
		} else if (ambient < body - TREND) {
			arrow(graphics, cx + 4, top + 2, false, colour(Math.min(body, 0.0F) - 30.0F));
		}
	}

	/**
	 * Overheating and worse: the thermometer burns, flames licking up round the top of the tube, taller and wilder the
	 * hotter you get ({@code hot}, 0 at overheating, 1 at the most). Andy: "whenever heat is a danger the thermometer should
	 * be animated on fire with the flames growing near the top of the meter". Drawn behind the glass.
	 */
	private static void flames(GuiGraphicsExtractor graphics, int cx, int top, float hot, long now) {
		int base = top + 5;
		// (kept small: a float can't tell one millisecond from the next this long after 1970)
		float t = now % 600_000L;
		for (int c = -4; c <= 3; c++) {
			float flicker = 0.55F + 0.45F * Mth.sin(t * FLICKER_SPEED * (1.0F + hot) + c * 1.7F) * Mth.sin(t * 0.0031F + c * 0.9F);
			int h = Math.round((FLAME_LOW + (FLAME_HIGH - FLAME_LOW) * hot) * flicker * (Math.abs(c + 0.5F) < 2.0F ? 1.0F : 0.7F));
			if (h <= 0) {
				continue;
			}
			int x = cx + c;
			// red tips, orange body, a yellow heart low in the middle columns
			paint(graphics, x, base - h, x + 1, base, 0xFFE0401A);
			paint(graphics, x, base - h + Math.max(1, h / 3), x + 1, base, 0xFFFF8A1E);
			if (Math.abs(c + 0.5F) < 2.0F && h > 3) {
				paint(graphics, x, base - h / 2, x + 1, base, 0xFFFFE15A);
			}
		}
	}

	/**
	 * Freezing and worse: frost crusts the glass from the bulb up, and icicles hang off the bulb, further the colder you
	 * are ({@code cold}, 0 at freezing, 1 at the most); the shake is in {@link #thermometer}.
	 */
	private static void frost(GuiGraphicsExtractor graphics, int cx, int top, int bottom, float cold) {
		int up = Math.round((bottom - top + 1) * (0.25F + 0.75F * cold));
		for (int y = bottom - 1; y >= bottom - up; y--) {
			// rime on both sides of the glass, every other pixel, offset side to side
			int side = (y & 1) == 0 ? cx - 2 : cx + 1;
			if (y < bottom - 6) {
				paint(graphics, side, y, side + 1, y + 1, FROST);
			} else {
				paint(graphics, (y & 1) == 0 ? cx - 3 : cx + 2, y, ((y & 1) == 0 ? cx - 3 : cx + 2) + 1, y + 1, FROST);
			}
		}
		if (cold > 0.4F) {
			paint(graphics, cx - 2, bottom, cx - 1, bottom + 1 + (cold > 0.8F ? 1 : 0), FROST);
			paint(graphics, cx + 1, bottom, cx + 2, bottom + 2, FROST);
		}
	}

	private static void arrow(GuiGraphicsExtractor graphics, int x, int y, boolean up, int colour) {
		for (int row = 0; row < 3; row++) {
			int width = up ? row : 2 - row;
			paint(graphics, x + 2 - width, y + row, x + 3 + width, y + row + 1, colour);
		}
	}

	/** Deep blue frozen, pale comfortable, red with heatstroke. */
	static int colour(float body) {
		float t = Mth.clamp(body / BodyHeat.MAX, -1.0F, 1.0F);
		if (t < 0.0F) {
			return ARGB.srgbLerp(-t, 0xFFE8E8E8, 0xFF2E6CFF);
		}
		return ARGB.srgbLerp(t, 0xFFE8E8E8, 0xFFFF3A1A);
	}
}
