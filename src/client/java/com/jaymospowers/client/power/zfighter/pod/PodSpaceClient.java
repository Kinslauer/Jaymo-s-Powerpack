package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.client.power.zfighter.DuelClient;
import com.jaymospowers.client.power.zfighter.FlightClient;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.power.zfighter.pod.SpaceSolo;
import com.jaymospowers.wreaths.SigilWreath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What is out in deep space round a pod on a crossing ({@code PodSpace}), drawn where it is: rock fields (lumps of the stone of
 * the world they broke from), a derelict pod tumbling slowly, gutted once it is stripped, raider pods in their red, their bolts of
 * fire, and a Farwatch's Patrol post (a hub on two arms, its panels out). Dust hangs in the dark round the pod and streams past it,
 * so you feel the speed. Only the pod's pilot and passenger see these (they are the crossing's, not the world's). Positions come
 * from the last two {@link PodFlight.State}s, smoothed between.
 */
public final class PodSpaceClient {
	// ---- tuning ----
	/** Beyond this (blocks) no rock or bolt is drawn, and nothing at all past the second. */
	static final double DRAW_RANGE = 400.0, FAR_RANGE = 700.0;
	/** What a wreck is (its tag, {@code SpaceSignals}): an old hulk, somebody adrift, the raiders' hoard; otherwise a derelict pod. */
	static final int HULK = 1, ADRIFT = 2, HOARD = 3;
	/** A rock's lumps: rings and segments round it, and how far its face rises and falls (share of its size). */
	static final int ROCK_RINGS = 6, ROCK_SEGMENTS = 10;
	static final float ROCK_LUMP = 0.32F;
	/** How much bigger a derelict is drawn than a pod you fly (it is seen far off). */
	static final float WRECK_SCALE = 2.4F;
	/** A derelict's grey, a stripped one's darker grey. */
	static final int WRECK_TINT = 0xFF9A9A9A, GUTTED_TINT = 0xFF5A5A5A;
	/** A bolt of raider fire: its colour and size. */
	static final int BOLT_RGB = 0xFF8A40;
	static final float BOLT_SIZE = 1.2F;
	/** Dust: the cells it hangs in (blocks), how many cells either way, how big a speck is, and how long a streak per block a tick of speed. */
	static final double DUST_CELL = 9.0;
	static final int DUST_REACH = 3;
	static final float DUST_SIZE = 0.05F, DUST_STREAK = 1.6F;
	/** Faster than this (blocks a tick) isn't flying: a jump's end, or a snare's. */
	static final double FASTEST = 24.0;
	/** How fast the dark seems to run past in a jump (blocks a tick), for the streaks. */
	static final double LEAP_RUSH = 7.0;
	/** How much longer the streaks are at full boost (times as long again). */
	static final float DUST_RUSH = 2.2F;

	/** The stone of each world a rock may break from, by index (home first, then the far worlds in order; the giant, the Reef). */
	private static final Identifier[] STONES = {
		mc("cobblestone"), mc("andesite"), mc("granite"), mc("packed_ice"), mc("blackstone"), mc("obsidian"), mc("mossy_cobblestone"), mc("stone_bricks"),
		mc("calcite"), mc("blackstone")};
	private static final Identifier IRON = mc("iron_block"), PANEL = mc("light_blue_stained_glass"), WHITE = mc("white_concrete"),
		BONE = mc("bone_block_side");
	/** Other people's ships ({@code SpaceFlyer#packed}'s looks): which pieces of their models are drawn, how many times life size, and their tints. */
	private static final int CHIEF = 1, OUTRIDER = 2;
	private static final float FLYER_SCALE = 2.6F;
	private static final int CHIEF_TINT = 0xFFFFC890, OUTRIDER_TINT = 0xFFF0A070, PATROL_BOLT = 0x9FD0FF;
	private static final String[] HUNTER_PARTS = {"hull", "glow"}, CUTTER_LIT_L = {"hull", "glow", "siren_l"}, CUTTER_LIT_R = {"hull", "glow", "siren_r"},
		OUTRIDER_PARTS = {"keel", "fin_l", "fin_r", "fin_b", "bell", "tank", "plate_f", "plate_r", "plate_b", "plate_l", "mast", "canopy"};
	private static final String[] WRECK_PARTS = {"keel", "fin_r", "bell", "plate_f", "plate_b", "gash_f", "gash_b"};

	private PodSpaceClient() {
	}

	private static Identifier mc(String block) {
		return Identifier.withDefaultNamespace("textures/block/" + block + ".png");
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(PodSpaceClient::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		PodFlight.State state = FlightClient.state();
		if (state == null || state.phase() != PodFlight.PHASE_SPACE) {
			// (out there with no ship)
			SpaceSolo.Near near = DuelClient.now(), before = DuelClient.before();
			if (near != null) {
				things(context, minecraft, near.objs(), before == null ? List.of() : before.objs(), DuelClient.between(partial), partial, -1);
			}
			return;
		}
		PodFlight.State before = FlightClient.previous();
		things(context, minecraft, state.objs(), before == null ? List.of() : before.objs(), FlightClient.between(partial), partial, state.toolTarget());
		dust(context.submitNodeCollector(), context.poseStack(), context.levelState().cameraRenderState.pos, state, before == null ? state : before);
	}

	/** Everything in {@code objs}, {@code t} of the way there from where {@code last} had it. */
	private static void things(LevelRenderContext context, Minecraft minecraft, List<PodFlight.Obj> objs, List<PodFlight.Obj> last, float t, float partial, int tool) {
		Map<Integer, PodFlight.Obj> was = new HashMap<>();
		for (PodFlight.Obj o : last) {
			was.put(o.id(), o);
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();
		float time = minecraft.level.getGameTime() + partial;
		for (PodFlight.Obj o : objs) {
			PodFlight.Obj p = was.getOrDefault(o.id(), o);
			Vec3 at = new Vec3(Mth.lerp(t, p.x(), o.x()), Mth.lerp(t, p.y(), o.y()), Mth.lerp(t, p.z(), o.z()));
			Vec3 rel = at.subtract(camera);
			if (rel.length() > (o.kind() == PodFlight.ROCK || o.kind() == PodFlight.BOLT ? DRAW_RANGE : FAR_RANGE) + o.r()) {
				continue;
			}
			switch (o.kind()) {
				case PodFlight.ROCK -> rock(collector, poseStack, rel, o, time);
				case PodFlight.WRECK -> {
					if (o.tag() == HULK) {
						hulk(collector, poseStack, rel, time);
						break;
					}
					if (o.tag() == HOARD) {
						hoard(collector, poseStack, rel, time);
						break;
					}
					pod(collector, poseStack, rel, WRECK_PARTS, WRECK_SCALE, o.f() <= 0.0F && o.id() != tool ? GUTTED_TINT : WRECK_TINT,
					time * 0.6F + o.id() * 47.0F, (time * 0.35F + o.id() * 13.0F) % 360.0F);
					if (o.tag() == ADRIFT && (int) time / 10 % 2 == 0) {
						// its lamp, still blinking
						lamp(collector, poseStack, rel.add(0.0, 5.0, 0.0), 1.2F, 0xFFD070);
					}
				}
				case PodFlight.RAIDER -> {
					int look = o.tag() & 15;
					if (look == OUTRIDER) {
						flyer(collector, poseStack, rel, "dart", OUTRIDER_PARTS, FLYER_SCALE * 1.15F, OUTRIDER_TINT, o, p, t, time, 13.0F, -32.0F);
					} else {
						flyer(collector, poseStack, rel, "raider", HUNTER_PARTS, FLYER_SCALE * (look == CHIEF ? 1.3F : 1.0F), look == CHIEF ? CHIEF_TINT : 0xFFFFFFFF, o, p, t, time, 13.5F, -32.0F);
					}
				}
				case PodFlight.CUTTER -> {
					boolean red = (int) (time / 5.0F) % 2 == 0;
					flyer(collector, poseStack, rel, "cutter", red ? CUTTER_LIT_L : CUTTER_LIT_R, FLYER_SCALE, 0xFFFFFFFF, o, p, t, time, 13.0F, -33.0F);
					lamp(collector, poseStack, rel.add(0.0, 3.4, 0.0), 1.1F, red ? 0xFF4038 : 0x4080FF);
				}
				case PodFlight.LINER -> liner(collector, poseStack, rel, o, p, time);
				case PodFlight.BREACHER -> breacher(collector, poseStack, rel, o, was.getOrDefault(o.id(), o), time);
				case PodFlight.RAID_SHIP -> raidShip(collector, poseStack, rel, o, time, Math.min(150.0, minecraft.options.getEffectiveRenderDistance() * 16.0 - 24.0));
				case PodFlight.BOLT -> bolt(collector, poseStack, rel, o.tag() > 1 ? SigilWreath.values()[Math.min(o.tag() - 2, SigilWreath.values().length - 1)].color : o.tag() == 1 ? PATROL_BOLT : BOLT_RGB);
				case PodFlight.HAULER -> hauler(collector, poseStack, rel, o, was.getOrDefault(o.id(), o));
				case PodFlight.PLACE -> {
					if (o.tag() - 1 == SpacePlaces.FOLD) {
						com.jaymospowers.client.power.zfighter.sky.FarShoreSky.fold(context);
					} else if (o.r() > 0.0F) {
						if (SpacePlaces.ALL.get(o.tag() - 1).kind() == SpacePlaces.Kind.HIDEOUT) {
							hideout(collector, poseStack, rel, o, time);
						} else if (SpacePlaces.ALL.get(o.tag() - 1).kind() == SpacePlaces.Kind.DEAD) {
							// (a world's drawn for everybody out there, ship or none: sky.DeadWorlds)
							break;
						} else if (SpacePlaces.ALL.get(o.tag() - 1).kind() == SpacePlaces.Kind.WATCH) {
							watch(collector, poseStack, rel, o, time, minecraft.options.getEffectiveRenderDistance() * 16.0 - 24.0);
						} else if (SpacePlaces.ALL.get(o.tag() - 1).kind() == SpacePlaces.Kind.DERELICT) {
							derelict(collector, poseStack, rel, time, minecraft.options.getEffectiveRenderDistance() * 16.0 - 24.0);
						} else {
							stop(collector, poseStack, rel, time, minecraft.options.getEffectiveRenderDistance() * 16.0 - 24.0);
						}
					}
				}
				case PodFlight.POST -> post(collector, poseStack, rel, o, time);
				default -> {
				}
			}
		}
	}

	// ---------------------------------------------------------------- rocks

	/** A lumpy rock of the stone it broke from, turning slowly, as big as it is. */
	private static void rock(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time) {
		int ore = Mth.clamp(o.tag() - 1, ZFighterSpace.HOME_INDEX, STONES.length - 2) + 1;
		RenderType type = RenderTypes.entitySolid(STONES[ore]);
		float r = o.r();
		int id = o.id();
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(time * 0.3F + id * 37.0F));
		poseStack.rotate(Axis.XP.rotationDegrees(id * 23.0F));
		collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> {
			float[][][] at = new float[ROCK_RINGS + 1][ROCK_SEGMENTS][];
			for (int i = 0; i <= ROCK_RINGS; i++) {
				double lat = Math.PI * i / ROCK_RINGS - Math.PI / 2.0;
				for (int j = 0; j < ROCK_SEGMENTS; j++) {
					double lon = Math.PI * 2.0 * j / ROCK_SEGMENTS;
					boolean pole = i == 0 || i == ROCK_RINGS;
					float size = r * (pole ? 0.8F : 1.0F - ROCK_LUMP + ROCK_LUMP * 2.0F * lump(id, i, j));
					// a little flattened, as most rocks are
					at[i][j] = new float[] {(float) (Math.cos(lat) * Math.cos(lon)) * size, (float) Math.sin(lat) * size * 0.8F,
						(float) (Math.cos(lat) * Math.sin(lon)) * size};
				}
			}
			for (int i = 0; i < ROCK_RINGS; i++) {
				for (int j = 0; j < ROCK_SEGMENTS; j++) {
					int k = (j + 1) % ROCK_SEGMENTS;
					face(buffer, pose, at[i][j], at[i][k], at[i + 1][k], at[i + 1][j], 0xFFFFFFFF);
				}
			}
		});
		poseStack.popPose();
	}

	/** How far out a rock's face is at ring {@code i}, segment {@code j}: 0 to 1, its own for each rock. */
	private static float lump(int id, int i, int j) {
		int h = id * 73856093 ^ i * 19349663 ^ j * 83492791;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65535.0F;
	}

	// ---------------------------------------------------------------- pods: raiders and a derelict

	/** A pod of the parts named, {@code scale} times a pod's size, tinted, turned to {@code yaw} and tumbled {@code roll} degrees. */
	private static void pod(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, String[] parts, float scale, int tint, float yaw, float roll) {
		RenderType solid = RenderTypes.entityCutout(PodModel.TEXTURE);
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(-yaw));
		poseStack.rotate(Axis.ZP.rotationDegrees(roll));
		poseStack.scale(scale, scale, scale);
		// the model stands on its feet: lifted so it turns about its middle
		poseStack.translate(0.0F, -1.0F, 0.0F);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		for (String name : parts) {
			ModelPart part = PodModel.part(name);
			collector.submitModelPart(part, poseStack, solid, LIGHT, OverlayTexture.NO_OVERLAY, null, tint);
		}
		poseStack.popPose();
	}

	/** A ship somebody else flies, nose and lean as it flies, its fire behind it; {@code up} and {@code back} are its engine's mouth (pixels). */
	private static void flyer(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, String name, String[] parts, float scale, int tint, PodFlight.Obj o, PodFlight.Obj p,
		float t, float time, float up, float back) {
		ShipModels.Ship ship = ShipModels.of(name);
		if (ship == null) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(-turn(p.tag(), o.tag(), 4, t)));
		poseStack.rotate(Axis.XP.rotationDegrees(turn(p.tag(), o.tag(), 12, t)));
		poseStack.rotate(Axis.ZP.rotationDegrees(-turn(p.tag(), o.tag(), 20, t)));
		poseStack.scale(scale, scale, scale);
		poseStack.translate(0.0F, -0.9F, 0.0F);
		poseStack.pushPose();
		poseStack.translate(0.0F, up / 16.0F, back / 16.0F);
		ShipEngine.flame(collector, poseStack, 1.0F, time + o.id() * 7.0F);
		poseStack.popPose();
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		RenderType solid = RenderTypes.entityCutout(ship.texture());
		for (String part : parts) {
			ModelPart model = ship.part(part);
			if (model != null) {
				collector.submitModelPart(model, poseStack, part.equals("canopy") ? RenderTypes.entityTranslucent(ship.texture()) : solid, LIGHT, OverlayTexture.NO_OVERLAY, null, tint);
			}
		}
		poseStack.popPose();
	}

	/** An angle out of two packed looks ({@code SpaceFlyer#packed}), between them (degrees). */
	private static float turn(int was, int now, int shift, float t) {
		return Mth.rotLerp(t, (was >> shift & 255) * 360.0F / 256.0F, (now >> shift & 255) * 360.0F / 256.0F);
	}

	// ---------------------------------------------------------------- bolts

	/** A bolt of fire, the raiders' or the Patrol's: a hot core in a glow, turned to the camera. */
	private static void bolt(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, int rgb) {
		RenderType glow = RenderTypes.entityTranslucentEmissive(WHITE);
		collector.submitCustomGeometry(poseStack, glow, (pose, buffer) -> {
			billboard(buffer, pose, rel, BOLT_SIZE * 2.4F, 0x60 << 24 | rgb);
			billboard(buffer, pose, rel, BOLT_SIZE, 0xFF << 24 | (rgb == BOLT_RGB ? 0xFFE0A0 : 0xE0F4FF));
		});
	}

	// ---------------------------------------------------------------- hulks, haulers, the raiders' rock

	/** A lamp in the dark: a hot middle in a glow. */
	static void lamp(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, float size, int rgb) {
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			billboard(buffer, pose, rel, size * 2.4F, 0x50 << 24 | rgb);
			billboard(buffer, pose, rel, size, 0xFF << 24 | rgb);
		});
	}

	/** One of a ship's boxes: its corner, its size, its colour. */
	private record Part(float x, float y, float z, float w, float h, float d, int colour) {
	}

	private static Part part(double x, double y, double z, double w, double h, double d, int rgb) {
		return new Part((float) x, (float) y, (float) z, (float) w, (float) h, (float) d, 0xFF000000 | rgb);
	}

	private static final int BRASS = 0xB08A3C, COPPER = 0xA85F3E, STEEL = 0x6E7480, DARK = 0x2E3138, VERDIGRIS = 0x4F8F7E;

	/** A Tinkerer's hauler of long ago (nose along +z): a round-shouldered hold between two bells, brass-banded, its cabin forward. */
	private static final Part[] HAULER = {
		part(-3.2, -2.4, -7.0, 6.4, 5.0, 11.0, COPPER), part(-2.4, 2.6, -6.4, 4.8, 0.9, 9.8, VERDIGRIS), part(-2.4, -3.2, -6.0, 4.8, 0.8, 9.0, DARK),
		part(-3.5, -2.7, -5.0, 7.0, 5.7, 0.7, BRASS), part(-3.5, -2.7, -1.2, 7.0, 5.7, 0.7, BRASS), part(-3.5, -2.7, 2.6, 7.0, 5.7, 0.7, BRASS),
		part(-2.0, -1.6, 4.0, 4.0, 3.6, 3.4, STEEL), part(-1.6, 0.2, 6.6, 3.2, 1.6, 1.0, 0xFFE0A0), part(-1.4, -1.2, 7.2, 2.8, 1.4, 0.8, BRASS),
		part(-5.2, -1.6, -8.4, 2.2, 2.6, 6.0, STEEL), part(3.0, -1.6, -8.4, 2.2, 2.6, 6.0, STEEL),
		part(-5.4, -1.8, -9.4, 2.6, 3.0, 1.2, DARK), part(2.8, -1.8, -9.4, 2.6, 3.0, 1.2, DARK), part(-0.4, 3.4, -3.0, 0.8, 1.8, 0.8, BRASS)};

	/** The same ship long dead: its back broken, a side open, a bell gone. */
	private static final Part[] WRECKED_AFT = {HAULER[0], HAULER[2], HAULER[3], HAULER[4], HAULER[9], HAULER[11], part(-2.4, 2.6, -6.4, 2.6, 0.7, 5.0, VERDIGRIS)},
		WRECKED_FORE = {HAULER[6], HAULER[5], HAULER[8], part(-3.2, -2.4, 1.0, 6.4, 2.4, 3.0, COPPER), part(-3.2, 0.0, 1.0, 0.8, 2.6, 3.0, COPPER)};

	/** {@code parts} as boxes of iron tinted, {@code dim} (0 to 1) of their brightness. */
	private static void ship(SubmitNodeCollector collector, PoseStack poseStack, Part[] parts, float dim) {
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(IRON), (pose, buffer) -> {
			for (Part p : parts) {
				box(buffer, pose, p.x, p.y, p.z, p.x + p.w, p.y + p.h, p.z + p.d, net.minecraft.util.ARGB.scaleRGB(p.colour, dim));
			}
		});
	}

	/** One of a convoy's haulers, nose the way it goes. */
	private static void hauler(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, PodFlight.Obj before) {
		double dx = o.x() - before.x(), dz = o.z() - before.z();
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		if (dx * dx + dz * dz > 1.0E-6) {
			poseStack.rotate(Axis.YP.rotation((float) Math.atan2(dx, dz)));
		}
		poseStack.scale(1.5F, 1.5F, 1.5F);
		ship(collector, poseStack, HAULER, 1.0F);
		poseStack.popPose();
		lamp(collector, poseStack, rel.add(0.0, 8.0, 0.0), 0.9F, 0xFFE0A0);
	}

	/** An old hulk, in two halves turning slowly apart. */
	private static void hulk(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, float time) {
		for (int half = 0; half < 2; half++) {
			poseStack.pushPose();
			poseStack.translate(rel.x, rel.y + (half == 0 ? 0.0 : 4.0), rel.z + (half == 0 ? -3.0 : 5.0));
			poseStack.rotate(Axis.YP.rotationDegrees(time * 0.03F + half * 24.0F));
			poseStack.rotate(Axis.ZP.rotationDegrees(half == 0 ? 17.0F : -31.0F));
			poseStack.scale(2.4F, 2.4F, 2.4F);
			ship(collector, poseStack, half == 0 ? WRECKED_AFT : WRECKED_FORE, 0.62F);
			poseStack.popPose();
		}
	}

	/** The Solmeri's raid ship: a copper boiler and her decks slung under a hooped bag, four funnels, two great screws astern (nose along +z). */
	private static final int CLOTH = 0xC9B58A, HOOP = 0x7A5230;
	private static final Part[] LINER = {
		part(-7.0, 6.0, -22.0, 14.0, 12.0, 44.0, CLOTH), part(-9.0, 8.0, -18.0, 18.0, 8.0, 36.0, CLOTH), part(-5.0, 18.0, -17.0, 10.0, 2.0, 34.0, CLOTH),
		part(-5.0, 8.0, 22.0, 10.0, 8.0, 5.0, CLOTH), part(-5.0, 8.0, -27.0, 10.0, 8.0, 5.0, CLOTH), part(-2.0, 10.0, 27.0, 4.0, 4.0, 3.0, BRASS),
		part(-9.4, 5.6, -13.0, 18.8, 12.8, 1.0, HOOP), part(-9.4, 5.6, -1.0, 18.8, 12.8, 1.0, HOOP), part(-9.4, 5.6, 11.0, 18.8, 12.8, 1.0, HOOP),
		part(-0.6, 16.0, -30.0, 1.2, 9.0, 9.0, CLOTH), part(-12.0, 11.0, -30.0, 24.0, 1.0, 8.0, CLOTH),
		part(-5.0, -8.0, -17.0, 10.0, 7.0, 34.0, COPPER), part(-6.0, -1.5, -18.0, 12.0, 1.0, 36.0, 0x6B4A2E), part(-3.5, -10.0, -14.0, 7.0, 2.0, 28.0, VERDIGRIS),
		part(-3.5, -7.0, 17.0, 7.0, 5.5, 5.0, COPPER), part(-1.6, -6.0, 22.0, 3.2, 3.4, 4.0, BRASS), part(-4.0, -0.5, -15.0, 8.0, 4.0, 8.0, 0x8A5A2C),
		part(-5.3, -8.3, -9.0, 10.6, 7.6, 1.0, BRASS), part(-5.3, -8.3, 3.0, 10.6, 7.6, 1.0, BRASS), part(-5.3, -8.3, 13.0, 10.6, 7.6, 1.0, BRASS),
		part(-7.6, -3.0, 2.0, 1.8, 8.0, 1.8, DARK), part(5.8, -3.0, 2.0, 1.8, 8.0, 1.8, DARK), part(-7.6, -3.0, 7.0, 1.8, 8.0, 1.8, DARK), part(5.8, -3.0, 7.0, 1.8, 8.0, 1.8, DARK),
		part(-5.5, -0.5, 14.0, 0.5, 7.0, 0.5, HOOP), part(5.0, -0.5, 14.0, 0.5, 7.0, 0.5, HOOP), part(-5.5, -0.5, -14.0, 0.5, 7.0, 0.5, HOOP), part(5.0, -0.5, -14.0, 0.5, 7.0, 0.5, HOOP),
		part(-4.4, -7.6, -20.0, 2.6, 2.6, 3.0, DARK), part(1.8, -7.6, -20.0, 2.6, 2.6, 3.0, DARK)};
	private static final Part[] SCREW = {part(-3.4, -0.4, 0.0, 6.8, 0.8, 0.4, BRASS), part(-0.4, -3.4, 0.0, 0.8, 6.8, 0.4, BRASS)};

	private static void liner(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, PodFlight.Obj before, float time) {
		double dx = o.x() - before.x(), dz = o.z() - before.z();
		// (standing still for a moment, she keeps her head toward home)
		Vec3 home = com.jaymospowers.power.zfighter.SpaceFlight.homeCentre();
		boolean still = dx * dx + dz * dz < 1.0E-6;
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotation((float) Math.atan2(still ? home.x - o.x() : dx, still ? home.z - o.z() : dz)));
		poseStack.scale(1.25F, 1.25F, 1.25F);
		ship(collector, poseStack, LINER, 1.0F);
		for (int side = -1; side <= 1; side += 2) {
			poseStack.pushPose();
			poseStack.translate(side * 3.1F, -6.3F, -20.4F);
			poseStack.rotate(Axis.ZP.rotationDegrees(time * 14.0F * side));
			ship(collector, poseStack, SCREW, 1.0F);
			poseStack.popPose();
		}
		poseStack.popPose();
		lamp(collector, poseStack, rel.add(0.0, -14.0, 0.0), 2.0F, 0xFF9040);
		lamp(collector, poseStack, rel.add(0.0, 26.0, 0.0), 1.6F, 0xFF5030);
	}

	/** The raiders' big ship from too far off for her blocks to show ({@code RaidShips}): a long back, a hump aft, fins, red eyes and tusks. */
	private static final Part[] RAIDERS = {part(-4.5, -4.0, -13.0, 9.0, 4.0, 23.0, 0x5B1C1F), part(-3.5, -4.0, 10.0, 7.0, 4.0, 4.0, 0x5B1C1F), part(-4.5, 0.0, -13.0, 9.0, 1.0, 25.0, DARK),
		part(-2.5, 1.0, -12.0, 5.0, 1.5, 7.0, 0x5B1C1F), part(-2.5, -5.0, -11.0, 5.0, 1.0, 23.0, DARK), part(-1.5, -2.0, 13.9, 3.0, 1.0, 0.3, 0xFF6040), part(-1.5, -4.0, 14.0, 3.0, 2.0, 2.5, DARK),
		part(4.5, -2.0, -12.0, 2.0, 2.0, 8.0, 0x47161B), part(-6.5, -2.0, -12.0, 2.0, 2.0, 8.0, 0x47161B), part(2.5, -4.0, 13.0, 1.0, 1.0, 6.0, 0xD8C9A6), part(-3.5, -4.0, 13.0, 1.0, 1.0, 6.0, 0xD8C9A6)};

	private static void raidShip(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time, double blocksTo) {
		boolean flying = (o.tag() & 15) == 0;
		if (rel.length() > blocksTo) {
			float yaw = (o.tag() >> 4 & 255) * 360.0F / 256.0F;
			poseStack.pushPose();
			poseStack.translate(rel.x, rel.y, rel.z);
			poseStack.rotate(Axis.YP.rotationDegrees(-yaw));
			ship(collector, poseStack, RAIDERS, flying ? 1.0F : 0.6F);
			poseStack.popPose();
		}
		lamp(collector, poseStack, rel.add(0.0, 4.0, 0.0), flying ? 1.6F : 0.6F + 0.5F * Mth.sin(time * 0.5F) * Mth.sin(time * 0.13F), 0xFF5030);
	}

	/** A breaching pod: a blunt iron slug with a ring of teeth, and the lamp in its nose that gives it away. */
	private static final Part[] SLUG = {part(-1.2, -1.2, -2.4, 2.4, 2.4, 4.4, 0x5B1C1F), part(-1.5, -1.5, 0.6, 3.0, 3.0, 0.8, DARK), part(-0.8, -0.8, -3.0, 1.6, 1.6, 0.6, DARK),
		part(-1.3, 0.9, 2.0, 0.5, 0.5, 1.2, 0xD8C9A6), part(0.8, 0.9, 2.0, 0.5, 0.5, 1.2, 0xD8C9A6), part(-1.3, -1.4, 2.0, 0.5, 0.5, 1.2, 0xD8C9A6), part(0.8, -1.4, 2.0, 0.5, 0.5, 1.2, 0xD8C9A6)};

	private static void breacher(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, PodFlight.Obj before, float time) {
		double dx = o.x() - before.x(), dy = o.y() - before.y(), dz = o.z() - before.z();
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		if (dx * dx + dz * dz > 1.0E-6) {
			poseStack.rotate(Axis.YP.rotation((float) Math.atan2(dx, dz)));
			poseStack.rotate(Axis.XP.rotation((float) -Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
		}
		poseStack.rotate(Axis.ZP.rotationDegrees(time * 9.0F));
		ship(collector, poseStack, SLUG, 1.0F);
		poseStack.popPose();
		lamp(collector, poseStack, rel, 2.6F + 0.8F * Mth.sin(time * 0.8F), 0xFFB050);
	}

	/** The raiders' hoard: crates and a strongbox lashed together, a red lamp on them. */
	private static final Part[] HOARDED = {part(-2.0, -1.0, -2.0, 1.9, 2.0, 1.9, 0x8A5A2C), part(0.1, -1.0, -1.8, 2.0, 1.6, 2.0, 0x9A6A38), part(-1.0, -1.0, 0.2, 2.2, 2.2, 1.8, 0x74491F),
		part(-0.6, 1.2, -0.8, 1.6, 1.0, 1.4, 0xD8B040), part(-2.2, -0.2, -0.2, 4.4, 0.25, 0.25, DARK)};

	private static void hoard(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, float time) {
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(time * 0.4F));
		poseStack.scale(1.4F, 1.4F, 1.4F);
		ship(collector, poseStack, HOARDED, 1.0F);
		poseStack.popPose();
		lamp(collector, poseStack, rel.add(0.0, 4.4, 0.0), 0.7F, 0xFF5040);
	}

	/** The raiders' rock: a great lump with tusks of bone set round it and fires in its mouths. */
	private static void hideout(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time) {
		float r = o.r();
		rock(collector, poseStack, rel, new PodFlight.Obj(o.id(), PodFlight.ROCK, o.x(), o.y(), o.z(), r * 1.08F, 1.0F, ZFighterSpace.RUSTFALL + 1), 0.0F);
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(BONE), (pose, buffer) -> {
			for (int i = 0; i < 7; i++) {
				double a = Math.PI * 2.0 * i / 7.0;
				float x = (float) Math.cos(a) * r * 0.98F, z = (float) Math.sin(a) * r * 0.98F, w = r * 0.06F;
				box(buffer, pose, x - w, -r * 0.1F, z - w, x + w, r * 0.5F, z + w, 0xFFFFFFFF);
				box(buffer, pose, x * 0.94F - w * 0.7F, r * 0.5F, z * 0.94F - w * 0.7F, x * 0.94F + w * 0.7F, r * 0.8F, z * 0.94F + w * 0.7F, 0xFFFFFFFF);
			}
		});
		poseStack.popPose();
		float shake = 1.0F + 0.12F * Mth.sin(time * 0.4F);
		for (int i = 0; i < 5; i++) {
			double a = Math.PI * 2.0 * (i + 0.5) / 5.0;
			lamp(collector, poseStack, rel.add(Math.cos(a) * r * 1.12, r * (0.25 * Math.sin(i * 2.4)), Math.sin(a) * r * 1.12), r * 0.07F * shake, 0xFF7030);
		}
	}

	/** The Farwatch's post at the Far Shore, from too far off for its blocks to show: a lump of dark rock with one lit window, and its three pads. */
	private static void watch(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time, double blocksTo) {
		if (rel.length() > blocksTo) {
			rock(collector, poseStack, rel, new PodFlight.Obj(o.id(), PodFlight.ROCK, o.x(), o.y(), o.z(), 12.5F, 1.0F, ZFighterSpace.CINDER + 1), 0.0F);
			poseStack.pushPose();
			poseStack.translate(rel.x, rel.y, rel.z);
			ship(collector, poseStack, PADS, 1.0F);
			poseStack.popPose();
		}
		// the light that doesn't twinkle
		lamp(collector, poseStack, rel.add(12.5, 4.0, 0.0), 1.8F, 0xFFC080);
	}

	private static final Part[] PADS = {part(-2.5, 0.0, -17.0, 5.0, 1.0, 10.0, STEEL), part(7.0, 0.0, -2.5, 10.0, 1.0, 5.0, STEEL), part(-17.0, 0.0, -2.5, 10.0, 1.0, 5.0, STEEL),
		part(-4.5, -1.0, -25.5, 9.0, 2.0, 9.0, STEEL), part(16.5, -1.0, -4.5, 9.0, 2.0, 9.0, STEEL), part(-25.5, -1.0, -4.5, 9.0, 2.0, 9.0, STEEL)};

	/** A trade stop seen from too far off for its blocks ({@code SpaceStops}) to show: the hall, its keel and roof, and the three pads. */
	private static final Part[] STOP = {part(-7.5, 0.0, -7.5, 15.0, 6.0, 15.0, COPPER), part(-6.0, 6.0, -6.0, 12.0, 3.0, 12.0, 0x9CC8D8), part(-3.0, 9.0, -3.0, 6.0, 1.5, 6.0, 0x9CC8D8),
		part(-6.0, -3.0, -6.0, 12.0, 3.0, 12.0, VERDIGRIS), part(-3.0, -7.0, -3.0, 6.0, 4.0, 6.0, DARK), part(-2.5, 0.0, -17.0, 5.0, 1.0, 10.0, COPPER), part(7.0, 0.0, -2.5, 10.0, 1.0, 5.0, COPPER),
		part(-17.0, 0.0, -2.5, 10.0, 1.0, 5.0, COPPER), part(-4.5, -1.0, -25.5, 9.0, 2.0, 9.0, STEEL), part(16.5, -1.0, -4.5, 9.0, 2.0, 9.0, STEEL), part(-25.5, -1.0, -4.5, 9.0, 2.0, 9.0, STEEL)};

	private static void stop(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, float time, double blocksTo) {
		if (rel.length() > blocksTo) {
			poseStack.pushPose();
			poseStack.translate(rel.x, rel.y, rel.z);
			ship(collector, poseStack, STOP, 1.0F);
			poseStack.popPose();
		}
		// its lamps, warm, turned slowly through by the great clock
		lamp(collector, poseStack, rel.add(0.0, 13.0, 0.0), 1.6F + 0.4F * Mth.sin(time * 0.1F), 0xFFD890);
		lamp(collector, poseStack, rel.add(0.0, -8.0, 0.0), 1.2F, 0x9FE0C0);
	}

	/** The lost Wayfarer from too far off for her blocks to show: her hull, broken off forward, her cabin, bridge and engines, and the looters' pads. */
	private static final Part[] DERELICT = {part(-4.5, -3.0, -12.0, 9.0, 3.0, 23.0, COPPER), part(-4.5, 0.0, -12.0, 9.0, 1.0, 23.0, 0xCFB03C), part(-3.5, 1.0, -11.0, 7.0, 4.0, 8.0, 0xE8E2D8),
		part(-0.5, 5.0, -12.0, 1.0, 4.0, 4.0, 0xE8E2D8), part(-2.5, 1.0, 6.0, 5.0, 2.0, 5.0, 0x9CC8D8), part(4.5, -3.0, -12.0, 3.0, 3.0, 9.0, 0xE8E2D8), part(-7.5, -3.0, -10.0, 3.0, 2.0, 7.0, 0xE8E2D8),
		part(0.5, -4.0, 16.0, 5.0, 3.0, 5.0, COPPER), part(5.0, 0.0, -2.5, 12.0, 1.0, 5.0, STEEL), part(-17.0, 0.0, -2.5, 12.0, 1.0, 5.0, STEEL),
		part(16.5, -1.0, -4.5, 9.0, 2.0, 9.0, STEEL), part(-25.5, -1.0, -4.5, 9.0, 2.0, 9.0, STEEL)};

	private static void derelict(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, float time, double blocksTo) {
		if (rel.length() > blocksTo) {
			poseStack.pushPose();
			poseStack.translate(rel.x, rel.y, rel.z);
			ship(collector, poseStack, DERELICT, 1.0F);
			poseStack.popPose();
		}
		// her engine still burns in her, faint and unsteady
		lamp(collector, poseStack, rel.add(0.0, 3.0, -9.0), 1.0F + 0.5F * Mth.sin(time * 0.31F) * Mth.sin(time * 0.07F), 0xFFC060);
	}

	// ---------------------------------------------------------------- a Patrol post

	/** A Patrol post: a hub, two arms across, panels on their ends, turning slowly. */
	private static void post(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time) {
		float r = o.r();
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(time * 0.2F));
		float hub = r * 0.35F, arm = r * 1.6F, thick = r * 0.07F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(IRON), (pose, buffer) -> {
			box(buffer, pose, -hub, -hub, -hub, hub, hub, hub, 0xFFFFFFFF);
			box(buffer, pose, -arm, -thick, -thick, arm, thick, thick, 0xFFFFFFFF);
			box(buffer, pose, -thick, -thick, -arm, thick, thick, arm, 0xFFFFFFFF);
			// the docking ring under the hub
			box(buffer, pose, -hub * 0.6F, -hub * 1.6F, -hub * 0.6F, hub * 0.6F, -hub, hub * 0.6F, 0xFFB0B8C8);
		});
		float pw = r * 0.45F, pl = r * 0.7F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(PANEL), (pose, buffer) -> {
			box(buffer, pose, arm - pw * 0.2F, -thick * 0.5F, -pl, arm + pw * 1.8F, thick * 0.5F, pl, 0xFF8FB8FF);
			box(buffer, pose, -arm - pw * 1.8F, -thick * 0.5F, -pl, -arm + pw * 0.2F, thick * 0.5F, pl, 0xFF8FB8FF);
			box(buffer, pose, -pl, -thick * 0.5F, arm - pw * 0.2F, pl, thick * 0.5F, arm + pw * 1.8F, 0xFF8FB8FF);
			box(buffer, pose, -pl, -thick * 0.5F, -arm - pw * 1.8F, pl, thick * 0.5F, -arm + pw * 0.2F, 0xFF8FB8FF);
		});
		poseStack.popPose();
	}

	// ---------------------------------------------------------------- dust

	/** Specks fixed in the dark round the camera, each drawn as a short streak back along the pod's way. */
	private static void dust(SubmitNodeCollector collector, PoseStack poseStack, Vec3 camera, PodFlight.State now, PodFlight.State before) {
		Vec3 motion = new Vec3(now.x() - before.x(), now.y() - before.y(), now.z() - before.z());
		if (motion.lengthSqr() > FASTEST * FASTEST) {
			motion = Vec3.ZERO;
		}
		// through a jump the ship stands still, and the dark runs past it instead
		float leap = ShipView.leap(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (leap > 0.02F) {
			motion = motion.add(Vec3.directionFromRotation(now.pitch(), now.yaw()).scale(LEAP_RUSH * leap));
		}
		// boosted, it hangs further out and is drawn out into long streaks
		float rush = Math.min(1.0F, ShipView.rush(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		int reach = rush > 0.2F && !com.jaymospowers.client.LowEndMode.on() ? DUST_REACH + 1 : DUST_REACH;
		Vec3 streak = motion.scale(-DUST_STREAK * (1.0F + DUST_RUSH * rush));
		int ix0 = Mth.floor(camera.x / DUST_CELL), iy0 = Mth.floor(camera.y / DUST_CELL), iz0 = Mth.floor(camera.z / DUST_CELL);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			for (int ix = ix0 - reach; ix <= ix0 + reach; ix++) {
				for (int iy = iy0 - reach; iy <= iy0 + reach; iy++) {
					for (int iz = iz0 - reach; iz <= iz0 + reach; iz++) {
						int h = (ix * 73856093) ^ (iy * 19349663) ^ (iz * 83492791);
						h ^= h >>> 13;
						h *= 0x5bd1e995;
						h ^= h >>> 15;
						if ((h & 3) != 0) {
							continue;
						}
						Vec3 at = new Vec3((ix + (h >>> 4 & 255) / 255.0) * DUST_CELL, (iy + (h >>> 12 & 255) / 255.0) * DUST_CELL,
							(iz + (h >>> 20 & 255) / 255.0) * DUST_CELL).subtract(camera);
						double d = at.length();
						if (d < 1.5 || d > DUST_CELL * reach) {
							continue;
						}
						int alpha = (int) (200 * (1.0 - d / (DUST_CELL * reach)));
						streak(buffer, pose, at, at.add(streak), DUST_SIZE, alpha << 24 | 0xD8E0F0);
					}
				}
			}
		});
	}

	// ---------------------------------------------------------------- drawing

	static final int LIGHT = 15728880;

	/** A box from (x0, y0, z0) to (x1, y1, z1), its faces lit by which way they face. */
	private static void box(VertexConsumer buffer, PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1, int colour) {
		float[] a = {x0, y0, z0}, b = {x1, y0, z0}, c = {x1, y1, z0}, d = {x0, y1, z0};
		float[] e = {x0, y0, z1}, f = {x1, y0, z1}, g = {x1, y1, z1}, h = {x0, y1, z1};
		face(buffer, pose, d, c, b, a, colour);
		face(buffer, pose, e, f, g, h, colour);
		face(buffer, pose, a, e, h, d, colour);
		face(buffer, pose, c, g, f, b, colour);
		face(buffer, pose, h, g, c, d, colour);
		face(buffer, pose, a, b, f, e, colour);
	}

	/** One face, the whole texture on it, its normal from its corners. */
	private static void face(VertexConsumer buffer, PoseStack.Pose pose, float[] p0, float[] p1, float[] p2, float[] p3, int colour) {
		float ux = p2[0] - p0[0], uy = p2[1] - p0[1], uz = p2[2] - p0[2];
		float vx = p3[0] - p1[0], vy = p3[1] - p1[1], vz = p3[2] - p1[2];
		float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
		float n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (n < 1.0E-6F) {
			nx = 0.0F;
			ny = 1.0F;
			nz = 0.0F;
		} else {
			nx /= -n;
			ny /= -n;
			nz /= -n;
		}
		vertex(buffer, pose, p0, colour, 0.0F, 0.0F, nx, ny, nz);
		vertex(buffer, pose, p1, colour, 1.0F, 0.0F, nx, ny, nz);
		vertex(buffer, pose, p2, colour, 1.0F, 1.0F, nx, ny, nz);
		vertex(buffer, pose, p3, colour, 0.0F, 1.0F, nx, ny, nz);
	}

	/** A square {@code size} across at {@code at}, turned to the camera (at the origin), shown from both sides. */
	private static void billboard(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float size, int colour) {
		Vec3 n = at.normalize();
		Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 up = side.cross(n).normalize();
		float h = size * 0.5F;
		Vec3 s = side.scale(h), u = up.scale(h);
		float[] p0 = point(at.subtract(s).add(u)), p1 = point(at.add(s).add(u)), p2 = point(at.add(s).subtract(u)), p3 = point(at.subtract(s).subtract(u));
		twoSided(buffer, pose, p0, p1, p2, p3, colour);
	}

	/** A thin streak from {@code a} to {@code b}, its flat side to the camera. */
	private static void streak(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, float width, int colour) {
		Vec3 along = b.subtract(a);
		if (along.lengthSqr() < 1.0E-4) {
			billboard(buffer, pose, a, width * 2.0F, colour);
			return;
		}
		Vec3 across = along.cross(a).normalize().scale(width);
		twoSided(buffer, pose, point(a.add(across)), point(b.add(across)), point(b.subtract(across)), point(a.subtract(across)), colour);
	}

	private static void twoSided(VertexConsumer buffer, PoseStack.Pose pose, float[] p0, float[] p1, float[] p2, float[] p3, int colour) {
		vertex(buffer, pose, p0, colour, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p1, colour, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p2, colour, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p3, colour, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p3, colour, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p2, colour, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p1, colour, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p0, colour, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
	}

	private static float[] point(Vec3 v) {
		return new float[] {(float) v.x, (float) v.y, (float) v.z};
	}

	static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float[] p, int colour, float u, float v, float nx, float ny, float nz) {
		buffer.addVertex(pose, p[0], p[1], p[2]).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LIGHT)
			.setNormal(pose, nx, ny, nz);
	}
}
