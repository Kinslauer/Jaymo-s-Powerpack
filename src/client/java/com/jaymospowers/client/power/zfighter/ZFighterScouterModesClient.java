package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.zfighter.ZFighterForensics;
import com.jaymospowers.power.zfighter.ZFighterScouter;
import com.jaymospowers.power.zfighter.ZFighterSensesNet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Client half of the Scouter's Detective Mode and Forensic Mode (adapted from Batman by Yo Fadda, entered on the ] emote
 * wheel). Detective Mode gives a tactical cyan visor, dark-sight lift, threat-coded outlines through walls, and a quick
 * tactical readout on whatever living thing you look at. Forensic Mode gives an amber-indigo visor, highlights dropped
 * evidence through walls, draws recent footprints / blood traces / crime scenes in the world, and inspects whichever
 * clue is under the crosshair.
 */
public final class ZFighterScouterModesClient {
	static final double DETECTIVE_RANGE = 32.0;
	static final double FORENSIC_ITEM_RANGE = 24.0;
	static final double INSPECT_RANGE = 10.0;
	static final double INVISIBLE_CLOSE = 12.0;
	static final float DETECTIVE_VISION = 0.65F;
	static final float FORENSIC_VISION = 0.45F;

	/** Outline colours (RGB). */
	private static final int COL_HOSTILE = 0xFF4242;
	private static final int COL_ARMED = 0xFFB840;
	private static final int COL_ALLY = 0x4CD6FF;
	private static final int COL_BEAST = 0x66A0D8;
	private static final int COL_EVIDENCE = 0xFFD95A;
	private static final int COL_WOUNDED = 0xE89838;

	/** Visor accents (ARGB). */
	public static final int DETECTIVE_ACCENT = 0xFF4CD6FF;
	public static final int FORENSIC_ACCENT = 0xFFF0A840;

	/** Forensic world dust particles. */
	private static final DustParticleOptions PRINT_DUST = new DustParticleOptions(0xFF4CE0FF, 0.75F);
	private static final DustParticleOptions PRINT_DIR_DUST = new DustParticleOptions(0xFF98F5FF, 0.55F);
	private static final DustParticleOptions BLOOD_DUST = new DustParticleOptions(0xFFFF8830, 0.95F);
	private static final DustParticleOptions DEATH_DUST = new DustParticleOptions(0xFFFF3038, 1.15F);

	private static final String[] COMPASS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

	private static int mode = ZFighterForensics.OFF;
	private static int lastActive = -1;
	private static List<ZFighterSensesNet.ForensicTrace> traces = List.of();
	private static int nearbyHostiles;
	private static int nearbyFolk;

	private ZFighterScouterModesClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ZFighterSensesNet.ForensicTraces.TYPE, (payload, ctx) -> {
			traces = payload.traces();
		});
		ClientTickEvents.END_CLIENT_TICK.register(ZFighterScouterModesClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("zfighter_scouter_modes"),
			ZFighterScouterModesClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			mode = ZFighterForensics.OFF;
			traces = List.of();
			nearbyHostiles = 0;
			nearbyFolk = 0;
		});
	}

	public static int mode() {
		return mode;
	}

	public static boolean active() {
		return mode != ZFighterForensics.OFF;
	}

	/** Sets the scouter mode (from the ] wheel's Scouter Mode sub-wheel). */
	public static void setMode(Player player, int next) {
		if (next != ZFighterForensics.OFF && (!ZFighterScouter.wearing(player) || player.isSpectator())) {
			next = ZFighterForensics.OFF;
		}
		if (next == ZFighterForensics.DETECTIVE || next == ZFighterForensics.FORENSIC) {
			if (next != lastActive()) {
				lastActive = next;
				save();
			}
		}
		if (next == mode) {
			return;
		}
		mode = next;
		if (mode != ZFighterForensics.FORENSIC) {
			traces = List.of();
		}
		ClientPlayNetworking.send(new ZFighterSensesNet.ScouterModeSet(mode));
		if (player.level() != null) {
			float pitch = mode == ZFighterForensics.OFF ? 0.85F : mode == ZFighterForensics.DETECTIVE ? 1.45F : 1.2F;
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
				SoundSource.PLAYERS, 0.45F, pitch, false);
		}
	}

	/** Toggles the last-used scouter mode (Detective or Forensic) on or off (for a tap of ]). */
	public static void toggleLast(Player player) {
		if (!ZFighterScouter.wearing(player) || player.isSpectator()) {
			setMode(player, ZFighterForensics.OFF);
			return;
		}
		setMode(player, mode == ZFighterForensics.OFF ? lastActive() : ZFighterForensics.OFF);
	}

	public static int lastActive() {
		if (lastActive < 0) {
			lastActive = ZFighterForensics.DETECTIVE;
			try {
				Path path = file();
				if (Files.exists(path)) {
					int read = Integer.parseInt(Files.readString(path).trim());
					if (read == ZFighterForensics.DETECTIVE || read == ZFighterForensics.FORENSIC) {
						lastActive = read;
					}
				}
			} catch (Exception e) {
				// default to Detective Mode
			}
		}
		return lastActive;
	}

	private static void save() {
		try {
			Path path = file();
			Files.createDirectories(path.getParent());
			Files.writeString(path, Integer.toString(lastActive));
		} catch (Exception e) {
			// not kept past this session
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("scouter_mode.txt");
	}

	/** Dark-sight lift for {@code ZFighterScouterVisionMixin}, or 0 when inactive. */
	public static float visionLift(LocalPlayer player) {
		if (mode == ZFighterForensics.OFF || !ZFighterScouter.wearing(player) || player.isSpectator()) {
			return 0.0F;
		}
		return mode == ZFighterForensics.DETECTIVE ? DETECTIVE_VISION : FORENSIC_VISION;
	}

	/** Outline colour (RGB) for {@code entity} in Detective or Forensic Mode, or 0 for none. */
	public static int outlineColor(Entity entity) {
		if (mode == ZFighterForensics.OFF) {
			return 0;
		}
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || entity == player || !ZFighterScouter.wearing(player) || player.isSpectator()) {
			return 0;
		}
		double distSqr = entity.distanceToSqr(player);
		if (mode == ZFighterForensics.DETECTIVE) {
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || distSqr > DETECTIVE_RANGE * DETECTIVE_RANGE) {
				return 0;
			}
			if (living.isInvisible() && distSqr > INVISIBLE_CLOSE * INVISIBLE_CLOSE) {
				return 0;
			}
			if (living instanceof Enemy || (living instanceof Mob mob && mob.isAggressive())) {
				return COL_HOSTILE;
			}
			if (isArmed(living) || living.getHealth() < living.getMaxHealth() * 0.5F) {
				return COL_ARMED;
			}
			if (living instanceof Player || living instanceof AbstractVillager || living instanceof TamableAnimal) {
				return COL_ALLY;
			}
			return COL_BEAST;
		}
		if (mode == ZFighterForensics.FORENSIC) {
			if (entity instanceof ItemEntity && distSqr <= FORENSIC_ITEM_RANGE * FORENSIC_ITEM_RANGE) {
				return COL_EVIDENCE;
			}
			if (entity instanceof LivingEntity living && living.isAlive() && distSqr <= FORENSIC_ITEM_RANGE * FORENSIC_ITEM_RANGE
				&& living.getHealth() < living.getMaxHealth() * 0.75F) {
				return COL_WOUNDED;
			}
		}
		return 0;
	}

	private static boolean isArmed(LivingEntity entity) {
		ItemStack main = entity.getMainHandItem();
		if (main.isEmpty()) {
			return false;
		}
		if (main.getItem() instanceof BowItem || main.getItem() instanceof CrossbowItem || main.getItem() instanceof TridentItem) {
			return true;
		}
		String id = main.getItem().toString();
		return id.contains("sword") || id.contains("axe") || id.contains("spear") || id.contains("dagger") || id.contains("mace")
			|| id.contains("hammer") || id.contains("blade") || id.contains("halberd") || id.contains("claymore");
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		if (player == null || level == null) {
			return;
		}
		if (mode != ZFighterForensics.OFF && (!ZFighterScouter.wearing(player) || player.isSpectator())) {
			mode = ZFighterForensics.OFF;
			traces = List.of();
			ClientPlayNetworking.send(new ZFighterSensesNet.ScouterModeSet(ZFighterForensics.OFF));
			return;
		}
		long now = level.getGameTime();
		if (mode == ZFighterForensics.DETECTIVE && now % 5 == 0) {
			int hostiles = 0;
			int folk = 0;
			AABB box = player.getBoundingBox().inflate(DETECTIVE_RANGE);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
				if (e instanceof Enemy || (e instanceof Mob mob && mob.isAggressive())) {
					hostiles++;
				} else if (!(e instanceof Animal)) {
					folk++;
				}
			}
			nearbyHostiles = hostiles;
			nearbyFolk = folk;
		}
		if (mode == ZFighterForensics.FORENSIC && now % 4 == 0 && !traces.isEmpty()) {
			spawnTraceParticles(level, now);
		}
	}

	private static void spawnTraceParticles(ClientLevel level, long now) {
		for (ZFighterSensesNet.ForensicTrace t : traces) {
			if (t.kind() == ZFighterForensics.TRACE_FOOTPRINT) {
				level.addParticle(PRINT_DUST, t.x(), t.y() + 0.04, t.z(), 0.0, 0.0, 0.0);
				double rad = Math.toRadians(t.yaw());
				double fx = -Math.sin(rad) * 0.35;
				double fz = Math.cos(rad) * 0.35;
				level.addParticle(PRINT_DIR_DUST, t.x() + fx, t.y() + 0.05, t.z() + fz, 0.0, 0.0, 0.0);
			} else if (t.kind() == ZFighterForensics.TRACE_BLOOD) {
				double angle = (now * 0.25) % (Math.PI * 2.0);
				level.addParticle(BLOOD_DUST, t.x() + Math.cos(angle) * 0.22, t.y() + 0.12, t.z() + Math.sin(angle) * 0.22, 0.0, 0.02, 0.0);
			} else if (t.kind() == ZFighterForensics.TRACE_DEATH) {
				for (int i = 0; i < 4; i++) {
					double angle = now * 0.15 + i * (Math.PI * 0.5);
					level.addParticle(DEATH_DUST, t.x() + Math.cos(angle) * 0.45, t.y() + 0.12, t.z() + Math.sin(angle) * 0.45, 0.0, 0.03, 0.0);
				}
				level.addParticle(DEATH_DUST, t.x(), t.y() + 0.35 + ((now % 16) * 0.05), t.z(), 0.0, 0.04, 0.0);
			}
		}
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (mode == ZFighterForensics.OFF) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || !ZFighterScouter.wearing(player)) {
			return;
		}
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();
		Font font = minecraft.font;
		boolean detective = mode == ZFighterForensics.DETECTIVE;
		int accent = detective ? DETECTIVE_ACCENT : FORENSIC_ACCENT;
		int wash = detective ? 0x160C2438 : 0x18201428;

		// subtle visor tint and tactical corner brackets
		graphics.fill(0, 0, w, h, wash);
		int edge = (accent & 0x00FFFFFF) | 0x70000000;
		int m = 10, len = 18;
		graphics.fill(m, m, m + len, m + 1, edge);
		graphics.fill(m, m, m + 1, m + len, edge);
		graphics.fill(w - m - len, m, w - m, m + 1, edge);
		graphics.fill(w - m - 1, m, w - m, m + len, edge);
		graphics.fill(m, h - m - 1, m + len, h - m, edge);
		graphics.fill(m, h - m - len, m + 1, h - m, edge);
		graphics.fill(w - m - len, h - m - 1, w - m, h - m, edge);
		graphics.fill(w - m - 1, h - m - len, w - m, h - m, edge);

		// top-center mode badge
		Component badge = Component.translatable(detective ? "hud.jaymospowers.scouter_mode.detective" : "hud.jaymospowers.scouter_mode.forensic");
		Component sub = detective
			? Component.translatable("hud.jaymospowers.scouter_mode.detective_counts", nearbyHostiles, nearbyFolk)
			: Component.translatable("hud.jaymospowers.scouter_mode.forensic_counts", traces.size());
		int bw = Math.max(font.width(badge), font.width(sub)) + 16;
		int bx = (w - bw) / 2;
		int by = 8;
		UiStyle.panel(graphics, bx, by, bw, 24, accent);
		graphics.centeredText(font, badge, w / 2, by + 4, accent);
		graphics.centeredText(font, sub, w / 2, by + 14, HudStyle.DIM);

		if (detective) {
			renderDetectiveTarget(graphics, font, minecraft, player, w, h, accent);
		} else {
			renderForensicInspect(graphics, font, player, w, h, accent);
		}
	}

	private static void renderDetectiveTarget(GuiGraphicsExtractor graphics, Font font, Minecraft minecraft, LocalPlayer player, int w, int h, int accent) {
		LivingEntity target = ZFighterScouterClient.lookedAt(minecraft, player);
		if (target == null) {
			return;
		}
		int dist = Math.round((float)Math.sqrt(target.distanceToSqr(player)));
		int hpPct = Mth.clamp(Math.round(target.getHealth() / Math.max(1.0F, target.getMaxHealth()) * 100.0F), 0, 100);
		int armour = target.getArmorValue();
		String statusKey = target instanceof Enemy || (target instanceof Mob mob && mob.isAggressive()) ? "hostile"
			: isArmed(target) ? "armed" : hpPct < 50 ? "wounded" : "calm";
		Component line1 = Component.translatable("hud.jaymospowers.scouter_mode.tactical_top",
			target.getDisplayName().getString(), dist);
		Component line2 = Component.translatable("hud.jaymospowers.scouter_mode.tactical_bot",
			Component.translatable("hud.jaymospowers.scouter_mode.state." + statusKey), hpPct, armour);
		int pw = Math.max(font.width(line1), font.width(line2)) + 12;
		int px = (w - pw) / 2;
		int py = h / 2 + 22;
		UiStyle.panel(graphics, px, py, pw, 24, accent);
		graphics.text(font, line1, px + 6, py + 4, HudStyle.TEXT, false);
		graphics.text(font, line2, px + 6, py + 14, accent, false);
	}

	private static void renderForensicInspect(GuiGraphicsExtractor graphics, Font font, LocalPlayer player, int w, int h, int accent) {
		ZFighterSensesNet.ForensicTrace trace = lookedTrace(player);
		if (trace == null) {
			return;
		}
		Component title;
		Component info;
		int col = accent;
		if (trace.kind() == ZFighterForensics.TRACE_DEATH) {
			col = 0xFFFF5058;
			title = Component.translatable("hud.jaymospowers.scouter_mode.clue_death", trace.subject());
			info = Component.translatable("hud.jaymospowers.scouter_mode.clue_by", trace.detail(), formatAge(trace.ageSeconds()));
		} else if (trace.kind() == ZFighterForensics.TRACE_BLOOD) {
			col = 0xFFFF9840;
			title = Component.translatable("hud.jaymospowers.scouter_mode.clue_blood", trace.subject());
			info = Component.translatable("hud.jaymospowers.scouter_mode.clue_by", trace.detail(), formatAge(trace.ageSeconds()));
		} else {
			col = 0xFF5AE8FF;
			title = Component.translatable("hud.jaymospowers.scouter_mode.clue_tracks", trace.subject(), trace.detail());
			info = Component.translatable("hud.jaymospowers.scouter_mode.clue_heading", heading(trace.yaw()), formatAge(trace.ageSeconds()));
		}
		int pw = Math.max(font.width(title), font.width(info)) + 12;
		int px = (w - pw) / 2;
		int py = h / 2 + 22;
		UiStyle.panel(graphics, px, py, pw, 24, col);
		graphics.text(font, title, px + 6, py + 4, col, false);
		graphics.text(font, info, px + 6, py + 14, HudStyle.TEXT, false);
	}

	private static ZFighterSensesNet.@Nullable ForensicTrace lookedTrace(LocalPlayer player) {
		if (traces.isEmpty()) {
			return null;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		ZFighterSensesNet.ForensicTrace best = null;
		double bestScore = Double.MAX_VALUE;
		for (ZFighterSensesNet.ForensicTrace t : traces) {
			Vec3 to = new Vec3(t.x() - eye.x, t.y() - eye.y, t.z() - eye.z);
			double dist = to.length();
			if (dist > INSPECT_RANGE || dist < 0.25) {
				continue;
			}
			double dot = look.dot(to.scale(1.0 / dist));
			if (dot < 0.92) {
				continue;
			}
			// prefer clues closer to the crosshair center, with blood/death slightly favored
			double score = (1.0 - dot) * dist * (t.kind() == ZFighterForensics.TRACE_FOOTPRINT ? 1.0 : 0.7);
			if (score < bestScore) {
				bestScore = score;
				best = t;
			}
		}
		return best;
	}

	private static String heading(float yaw) {
		int idx = Math.floorMod(Math.round(yaw / 45.0F), 8);
		return COMPASS[idx];
	}

	private static String formatAge(int seconds) {
		if (seconds < 60) {
			return seconds + "s";
		}
		return (seconds / 60) + "m " + (seconds % 60) + "s";
	}
}
