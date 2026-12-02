package com.jaymospowers.client.power.smoke;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.smoke.SmokeNet;
import com.jaymospowers.power.smoke.SmokeSight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws the smoke the server sends ({@link SmokeNet.Field}, every few ticks) as soft volume: each block of smoke is
 * one to three big camera-facing puffs (twelve ragged puffs on a 4x4 sheet, {@code textures/entity/smoke/puff.png}),
 * slowly turning and bobbing, overlapping their neighbours so a cloud reads as one mass, lit by the world's light (dark at
 * night, glowing by a torch), pale grey or sooty black by what made it and what it passed through. Between updates each
 * block's thickness eases from the last value to the new one.
 * <p>The Ripple look (Andy's picks, 2026-12-02): each puff is lighter on top and darker underneath, and darker still deep
 * inside a cloud (smoke above it); fire, lava or a lit campfire under smoke lights it orange from below, flickering. New
 * smoke rolls out: a fresh block's puffs swell from small and unfurl as they settle. The cloud's edges fray into thin curls
 * (the sheet's last four cells) that drift and turn. Anything moving through smoke parts it: bodies, arrows and swung
 * arms push the puffs aside and thin them, and the gap closes again behind (curls and parting are off in low-end mode).
 * Your own smoke is drawn faint (you see through it). With your head in someone else's smoke the screen greys out.
 * <p>(0.14.0) Freezing fog ({@link SmokeNet.Field#FROZEN}, Cryokinesis' cold on smoke) hangs still (no bobbing or
 * turning), pale blue, and glitters: each puff catches the light now and then (drawn bright), and a few snowflakes drift
 * down out of it. Your head in it tints the view frost-blue instead of grey.
 */
public final class SmokeFieldClient {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/smoke/puff.png");
	/** Ticks between the server's updates (matches the server's {@code SmokeField.SYNC}). */
	static final int SYNC = 4;
	/** Thickness of a byte step: the server sends 0-255 of its cap of 3. */
	static final float UNIT = 3.0F / 255.0F;
	/** Blocks from the camera that are drawn. */
	static final int RANGE = 56;
	/** How see-through your own smoke is drawn. */
	static final float OWN_ALPHA = 0.5F;
	/** Your own smoke with Smoke Sight on: barely there. */
	static final float OWN_ALPHA_SIGHT = 0.15F;
	/** The grey your view goes in thick smoke, and the thickness that greys it out completely. */
	static final int VIEW_GREY = 0x8E9094;
	static final float VIEW_FULL = 1.6F;
	static final float VIEW_MAX_ALPHA = 0.93F;
	/** (0.14.0) Freezing fog: the view's frost-blue, how fast a puff's glint comes round, the glint drawn at full light, and snowflakes a tick. */
	static final int VIEW_FROST = 0xC2D8EA;
	static final float GLINT_SPEED = 0.23F;
	static final float GLINT_BRIGHT = 0.82F;
	static final int FULL_BRIGHT = 0xF000F0;
	static final int FLAKES = 3;
	static final double FLAKE_RANGE = 24.0;

	private static Long2FloatOpenHashMap before = new Long2FloatOpenHashMap();
	private static Long2FloatOpenHashMap now = new Long2FloatOpenHashMap();
	private static LongOpenHashSet yours = new LongOpenHashSet();
	/** Each block's soot (0 pale grey to 1 black), from the latest update. */
	private static Long2FloatOpenHashMap soot = new Long2FloatOpenHashMap();
	/** Blocks whose smoke is smog (a corrupted Smoke user's): drawn yellow-brown. */
	private static LongOpenHashSet smog = new LongOpenHashSet();
	/** (0.14.0) Blocks whose smoke is freezing fog, and the same as an array (for picking snowflakes at random). */
	private static LongOpenHashSet frozen = new LongOpenHashSet();
	private static long[] frozenKeys = new long[0];
	/** Blocks of smoke lit from below by fire (0-1). */
	private static Long2FloatOpenHashMap glow = new Long2FloatOpenHashMap();
	/** When each block's smoke first came (in {@link #age}), so new smoke rolls out. */
	private static final Long2IntOpenHashMap BORN = new Long2IntOpenHashMap();
	/** How far movers have pushed each block's puffs aside (x, y, z), easing back each tick. */
	private static final Long2ObjectOpenHashMap<float[]> PUSHED = new Long2ObjectOpenHashMap<>();
	private static int sinceUpdate;
	private static int age;

	/** Ticks a new block's smoke takes to roll out to full size. */
	static final float ROLL_OUT = 24.0F;
	/** Fire this many blocks below smoke lights it. */
	static final int GLOW_REACH = 3;
	/** Parting: how far movers are looked for, how near a puff must be to a body, the most a puff moves, how fast it comes back. */
	static final double PART_RANGE = 32.0;
	static final float PART_NEAR = 1.6F, PART_MOST = 0.9F, PART_BACK = 0.9F;
	static final int PART_MOVERS = 48;

	private SmokeFieldClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SmokeNet.Field.TYPE, (field, context) -> receive(field));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level == null) {
				clear();
				return;
			}
			if (!minecraft.isPaused()) {
				sinceUpdate++;
				age++;
				flakes(minecraft);
				part(minecraft);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(SmokeFieldClient::render);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("smoke_view"), SmokeFieldClient::renderView);
	}

	private static void clear() {
		before = new Long2FloatOpenHashMap();
		now = new Long2FloatOpenHashMap();
		yours = new LongOpenHashSet();
		soot = new Long2FloatOpenHashMap();
		smog = new LongOpenHashSet();
		frozen = new LongOpenHashSet();
		frozenKeys = new long[0];
		glow = new Long2FloatOpenHashMap();
		BORN.clear();
		PUSHED.clear();
	}

	private static void receive(SmokeNet.Field field) {
		byte[] cells = field.cells();
		Long2FloatOpenHashMap next = new Long2FloatOpenHashMap(cells.length / SmokeNet.Field.STRIDE * 2);
		LongOpenHashSet mine = new LongOpenHashSet();
		Long2FloatOpenHashMap soots = new Long2FloatOpenHashMap();
		LongOpenHashSet smogs = new LongOpenHashSet();
		LongOpenHashSet frosts = new LongOpenHashSet();
		int ox = BlockPos.getX(field.origin());
		int oy = BlockPos.getY(field.origin());
		int oz = BlockPos.getZ(field.origin());
		for (int i = 0; i + SmokeNet.Field.STRIDE <= cells.length; i += SmokeNet.Field.STRIDE) {
			long key = BlockPos.asLong(ox + cells[i], oy + cells[i + 1], oz + cells[i + 2]);
			next.put(key, (cells[i + 3] & 0xFF) * UNIT);
			if ((cells[i + 4] & SmokeNet.Field.YOURS) != 0) {
				mine.add(key);
			}
			soots.put(key, ((cells[i + 4] & 0xFF) >> 1) / 127.0F);
			if ((cells[i + 5] & SmokeNet.Field.SMOG) != 0) {
				smogs.add(key);
			}
			if ((cells[i + 5] & SmokeNet.Field.FROZEN) != 0) {
				frosts.add(key);
			}
		}
		Long2FloatOpenHashMap lit = new Long2FloatOpenHashMap();
		Minecraft minecraft = Minecraft.getInstance();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (LongIterator it = next.keySet().iterator(); it.hasNext();) {
			long key = it.nextLong();
			if (!now.containsKey(key) && !BORN.containsKey(key)) {
				BORN.put(key, age);
			}
			if (minecraft.level != null && !frosts.contains(key)) {
				float fire = fireBelow(minecraft, cursor, key);
				if (fire > 0.0F) {
					lit.put(key, fire);
				}
			}
		}
		BORN.keySet().removeIf((long key) -> !next.containsKey(key));
		PUSHED.keySet().removeIf((long key) -> !next.containsKey(key));
		glow = lit;
		before = now;
		now = next;
		yours = mine;
		soot = soots;
		smog = smogs;
		frozen = frosts;
		frozenKeys = frosts.toLongArray();
		sinceUpdate = 0;
	}

	/** How strongly fire within {@link #GLOW_REACH} blocks under the block {@code key} lights it (0 none). */
	private static float fireBelow(Minecraft minecraft, BlockPos.MutableBlockPos cursor, long key) {
		int x = BlockPos.getX(key);
		int y = BlockPos.getY(key);
		int z = BlockPos.getZ(key);
		for (int down = 0; down <= GLOW_REACH; down++) {
			cursor.set(x, y - down, z);
			if (!minecraft.level.isLoaded(cursor)) {
				return 0.0F;
			}
			BlockState state = minecraft.level.getBlockState(cursor);
			if (state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state) || state.getFluidState().is(FluidTags.LAVA)) {
				return 1.0F - down * 0.22F;
			}
			if (down > 0 && state.isSolidRender()) {
				return 0.0F; // a floor between them
			}
		}
		return 0.0F;
	}

	// ---------------------------------------------------------------- things moving through it part it

	/** Bodies, arrows and swung arms push the puffs they pass aside; pushed puffs ease back. */
	private static void part(Minecraft minecraft) {
		if (!PUSHED.isEmpty()) {
			for (var it = PUSHED.long2ObjectEntrySet().fastIterator(); it.hasNext();) {
				Long2ObjectMap.Entry<float[]> entry = it.next();
				float[] v = entry.getValue();
				v[0] *= PART_BACK;
				v[1] *= PART_BACK;
				v[2] *= PART_BACK;
				if (Math.abs(v[0]) + Math.abs(v[1]) + Math.abs(v[2]) < 0.01F) {
					it.remove();
				}
			}
		}
		if (now.isEmpty() || minecraft.level == null || minecraft.player == null || LowEndMode.on()) {
			return;
		}
		Vec3 camera = minecraft.player.position();
		int movers = 0;
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity.isSpectator() || entity.distanceToSqr(camera) > PART_RANGE * PART_RANGE) {
				continue;
			}
			double mx = entity.getX() - entity.xo;
			double my = entity.getY() - entity.yo;
			double mz = entity.getZ() - entity.zo;
			double speed = Math.sqrt(mx * mx + my * my + mz * mz);
			boolean swing = entity instanceof LivingEntity living && living.isSwinging();
			if (speed < 0.03 && !swing) {
				continue;
			}
			if (++movers > PART_MOVERS) {
				break;
			}
			AABB body = entity.getBoundingBox();
			if (speed >= 0.03) {
				shove(body, mx, my, mz, Math.min(speed, 1.5));
			}
			if (swing) {
				// a swung arm sweeps the smoke in front of it aside
				Vec3 look = entity.getLookAngle();
				Vec3 reach = entity.getEyePosition().add(look.scale(1.6));
				shove(new AABB(reach, reach).inflate(0.5), look.x * 0.4 - look.z * 0.3, 0.05, look.z * 0.4 + look.x * 0.3, 0.3);
			}
		}
	}

	/** Pushes the puffs round {@code body} out of its way and a little along with it. */
	private static void shove(AABB body, double mx, double my, double mz, double speed) {
		int x0 = Mth.floor(body.minX - PART_NEAR), x1 = Mth.floor(body.maxX + PART_NEAR);
		int y0 = Mth.floor(body.minY - 0.5), y1 = Mth.floor(body.maxY + 0.5);
		int z0 = Mth.floor(body.minZ - PART_NEAR), z1 = Mth.floor(body.maxZ + PART_NEAR);
		double cx = (body.minX + body.maxX) * 0.5, cz = (body.minZ + body.maxZ) * 0.5;
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					long key = BlockPos.asLong(x, y, z);
					if (now.get(key) < 0.03F) {
						continue;
					}
					double rx = x + 0.5 - cx;
					double rz = z + 0.5 - cz;
					double ry = y + 0.5 - Mth.clamp(y + 0.5, body.minY, body.maxY);
					double distance = Math.sqrt(rx * rx + ry * ry + rz * rz);
					if (distance > PART_NEAR) {
						continue;
					}
					double weight = 1.0 - distance / PART_NEAR;
					double flat = Math.max(0.2, Math.sqrt(rx * rx + rz * rz));
					float[] v = PUSHED.computeIfAbsent(key, k -> new float[3]);
					v[0] += (float)((rx / flat * speed * 1.1 + mx * 0.5) * weight);
					v[1] += (float)((ry * speed * 0.6 + my * 0.5 + speed * 0.15) * weight);
					v[2] += (float)((rz / flat * speed * 1.1 + mz * 0.5) * weight);
					float length = Mth.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
					if (length > PART_MOST) {
						float cut = PART_MOST / length;
						v[0] *= cut;
						v[1] *= cut;
						v[2] *= cut;
					}
				}
			}
		}
	}

	/** How thick the smoke in the block {@code key} is right now, eased between the last two updates. */
	static float density(long key, float partial) {
		float t = Mth.clamp((sinceUpdate + partial) / SYNC, 0.0F, 1.0F);
		return Mth.lerp(t, before.get(key), now.get(key));
	}

	// ---------------------------------------------------------------- the view in smoke

	private static void renderView(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || now.isEmpty() && before.isEmpty()) {
			return;
		}
		long key = minecraft.gameRenderer.mainCamera().blockPosition().asLong();
		if (yours.contains(key)) {
			return;
		}
		float d = density(key, delta.getGameTimeDeltaPartialTick(false));
		if (d < 0.08F) {
			return;
		}
		float alpha = Math.min(VIEW_MAX_ALPHA, d / VIEW_FULL * VIEW_MAX_ALPHA);
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (int)(alpha * 255.0F) << 24 | (frozen.contains(key) ? VIEW_FROST : VIEW_GREY));
	}

	// ---------------------------------------------------------------- the smoke

	private static void render(LevelRenderContext context) {
		if (now.isEmpty() && before.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Quaternionf facing = context.levelState().cameraRenderState.orientation;
		float time = age + partial;
		float ownAlpha = minecraft.player != null && SmokeSight.on(minecraft.player) ? OWN_ALPHA_SIGHT : OWN_ALPHA;
		// gather the puffs first, then draw them in one go
		boolean full = !LowEndMode.on();
		int most = (now.size() + before.size()) * 4;
		float[] puffs = new float[most * PUFF];
		int[] lights = new int[most];
		int count = 0;
		LongOpenHashSet done = new LongOpenHashSet(now.size() + before.size());
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (Long2FloatOpenHashMap map : new Long2FloatOpenHashMap[] {now, before}) {
			for (LongIterator it = map.keySet().iterator(); it.hasNext();) {
				long key = it.nextLong();
				if (!done.add(key)) {
					continue;
				}
				float d = density(key, partial);
				if (d < 0.03F) {
					continue;
				}
				int x = BlockPos.getX(key);
				int y = BlockPos.getY(key);
				int z = BlockPos.getZ(key);
				if (Math.abs(x + 0.5 - camera.x) > RANGE || Math.abs(y + 0.5 - camera.y) > RANGE || Math.abs(z + 0.5 - camera.z) > RANGE) {
					continue;
				}
				int light = LightCoordsUtil.getLightCoords(minecraft.level, cursor.set(x, y, z));
				float own = yours.contains(key) ? ownAlpha : 1.0F;
				// freezing fog hangs still: its puffs keep the pose they froze in
				boolean ice = frozen.contains(key);
				float still = ice ? 0.0F : time;
				// new smoke rolls out: small and turning at first, settling to full size
				float rolled = ice || !BORN.containsKey(key) ? 1.0F : Mth.clamp((time - BORN.get(key)) / ROLL_OUT, 0.0F, 1.0F);
				rolled = 1.0F - (1.0F - rolled) * (1.0F - rolled);
				// smoke above it shades it from inside; fire below lights it orange, flickering
				float above = Math.min(1.0F, density(BlockPos.offset(key, 0, 1, 0), partial) / 1.5F);
				float depth = 1.0F - 0.3F * above;
				float fire = glow.get(key);
				int lit = light;
				if (fire > 0.0F) {
					fire *= 0.85F + 0.15F * Mth.sin(time * 0.7F + (key & 0xFF));
					lit = LightCoordsUtil.withBlock(light, Math.max(LightCoordsUtil.block(light), (int)(11 * fire) + 4));
				}
				// and its puffs roll outward from the middle of the block as it fills
				float spread = 0.3F + 0.7F * rolled;
				float[] pushed = full ? PUSHED.get(key) : null;
				float shoveX = 0.0F, shoveY = 0.0F, shoveZ = 0.0F, parted = 1.0F;
				if (pushed != null) {
					shoveX = pushed[0];
					shoveY = pushed[1];
					shoveZ = pushed[2];
					parted = 1.0F - 0.5F * Math.min(1.0F, Mth.sqrt(shoveX * shoveX + shoveY * shoveY + shoveZ * shoveZ) / 0.7F);
				}
				int n = d >= 1.8F ? 3 : d >= 0.6F ? 2 : 1;
				for (int i = 0; i < n; i++) {
					long h = mix(key * 31L + i);
					float phase = (h & 0xFFFF) / 65535.0F * Mth.TWO_PI;
					float px = x + 0.5F + ((h >>> 16 & 0xFF) / 255.0F - 0.5F) * 0.7F * spread + 0.12F * Mth.sin(still * 0.021F + phase) + shoveX;
					float py = y + 0.5F + ((h >>> 24 & 0xFF) / 255.0F - 0.5F) * 0.6F * spread + 0.15F * Mth.sin(still * 0.017F + phase * 1.7F) + shoveY
						- 0.2F * (1.0F - rolled);
					float pz = z + 0.5F + ((h >>> 32 & 0xFF) / 255.0F - 0.5F) * 0.7F * spread + 0.12F * Mth.cos(still * 0.019F + phase) + shoveZ;
					double dx = px - camera.x;
					double dy = py - camera.y;
					double dz = pz - camera.z;
					double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
					// right by the camera a puff would be one flat sprite filling the view: let the grey view do that
					float near = (float)Mth.clamp((distance - 0.4) / 1.2, 0.0, 1.0);
					float thin = Math.min(1.0F, d / 0.3F);
					float alpha = Math.min(0.85F, 0.22F + d * 0.35F) * thin * near * own * parted / (1.0F + 0.35F * (n - 1));
					if (alpha < 0.01F) {
						continue;
					}
					int o = count++ * PUFF;
					puffs[o] = (float)dx;
					puffs[o + 1] = (float)dy;
					puffs[o + 2] = (float)dz;
					float way = (h & 0x10000) == 0 ? 1.0F : -1.0F;
					puffs[o + 3] = (0.7F + 0.32F * Math.min(d, 2.5F) + 0.06F * Mth.sin(still * 0.03F + phase)) * (0.45F + 0.55F * rolled);
					puffs[o + 4] = phase + still * 0.004F * way + 1.4F * (1.0F - rolled) * way;
					puffs[o + 5] = alpha;
					puffs[o + 6] = (int)((h >>> 40 & 0xFFFF) % PUFF_CELLS);
					puffs[o + 8] = ice ? 0.0F : fire;
					// the shade; smog is flagged by adding SMOG_FLAG to it, freezing fog by adding FROST_FLAG to its glint (0-1)
					if (ice) {
						float glint = Math.max(0.0F, Mth.sin(time * GLINT_SPEED + phase * 5.0F + (h >>> 44 & 0xFF) * 0.1F));
						glint = glint * glint * glint;
						puffs[o + 7] = FROST_FLAG + glint;
						lights[count - 1] = glint > GLINT_BRIGHT ? FULL_BRIGHT : light;
					} else {
						puffs[o + 7] = ((h >>> 42 & 0x1F) / 31.0F * 0.15F + 0.85F * (1.0F - soot.get(key))) * depth + (smog.contains(key) ? SMOG_FLAG : 0.0F);
						lights[count - 1] = lit;
					}
				}
				// the cloud's edges fray into thin curls drifting off the open side
				if (full && !ice && d >= 0.25F && count < most) {
					float ex = 0.0F, ey = 0.0F, ez = 0.0F;
					if (density(BlockPos.offset(key, 1, 0, 0), partial) < 0.05F) ex += 1.0F;
					if (density(BlockPos.offset(key, -1, 0, 0), partial) < 0.05F) ex -= 1.0F;
					if (density(BlockPos.offset(key, 0, 0, 1), partial) < 0.05F) ez += 1.0F;
					if (density(BlockPos.offset(key, 0, 0, -1), partial) < 0.05F) ez -= 1.0F;
					if (density(BlockPos.offset(key, 0, 1, 0), partial) < 0.05F) ey += 1.0F;
					float edge = Mth.sqrt(ex * ex + ey * ey + ez * ez);
					if (edge > 0.0F) {
						long h = mix(key * 31L + 7);
						float phase = (h & 0xFFFF) / 65535.0F * Mth.TWO_PI;
						float out = (0.5F + 0.12F * Mth.sin(time * 0.05F + phase)) / edge;
						double dx = x + 0.5F + ex * out + 0.15F * Mth.cos(time * 0.04F + phase) + shoveX - camera.x;
						double dy = y + 0.5F + ey * out + 0.1F * Mth.sin(time * 0.06F + phase) + shoveY - camera.y;
						double dz = z + 0.5F + ez * out + 0.15F * Mth.sin(time * 0.04F + phase) + shoveZ - camera.z;
						float near = (float)Mth.clamp((Math.sqrt(dx * dx + dy * dy + dz * dz) - 0.6) / 1.2, 0.0, 1.0);
						float alpha = Math.min(0.5F, 0.15F + d * 0.2F) * Math.min(1.0F, d / 0.5F) * near * own * parted * rolled;
						if (alpha >= 0.01F) {
							int o = count++ * PUFF;
							puffs[o] = (float)dx;
							puffs[o + 1] = (float)dy;
							puffs[o + 2] = (float)dz;
							puffs[o + 3] = 0.55F + 0.2F * Math.min(d, 2.0F);
							puffs[o + 4] = phase + time * 0.02F * ((h & 0x10000) == 0 ? 1.0F : -1.0F);
							puffs[o + 5] = alpha;
							puffs[o + 6] = PUFF_CELLS + (int)(h >>> 40 & 3);
							puffs[o + 7] = Math.min(1.0F, (0.15F + 0.85F * (1.0F - soot.get(key))) * 1.08F) + (smog.contains(key) ? SMOG_FLAG : 0.0F);
							puffs[o + 8] = fire * 0.5F;
							lights[count - 1] = lit;
						}
					}
				}
			}
		}
		if (count == 0) {
			return;
		}
		int total = count;
		Quaternionf camera0 = new Quaternionf(facing);
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(TEXTURE, false),
			(pose, buffer) -> {
				Quaternionf turn = new Quaternionf();
				Vector3f corner = new Vector3f();
				for (int p = 0; p < total; p++) {
					int o = p * PUFF;
					turn.set(camera0).rotateZ(puffs[o + 4]);
					puff(buffer, pose, turn, corner, puffs[o], puffs[o + 1], puffs[o + 2], puffs[o + 3], puffs[o + 5],
						lights[p], (int)puffs[o + 6], puffs[o + 7], puffs[o + 8]);
				}
			});
	}

	/** Floats kept per puff: x, y, z off the camera, half-size, turn, alpha, sheet cell, shade, fire glow from below. */
	private static final int PUFF = 9;
	/** The sheet's first twelve cells are puffs, the last four thin curls. */
	private static final int PUFF_CELLS = 12;
	private static final float CELL = 0.25F;
	/** How much lighter a puff's top is than its middle (and its bottom darker). */
	private static final float TOP_LIGHT = 0.18F;
	/** Added to a puff's shade to mark it as smog. */
	private static final float SMOG_FLAG = 2.0F;
	/** (0.14.0) Added to a frozen puff's glint to mark it as freezing fog. */
	private static final float FROST_FLAG = 4.0F;

	private static void puff(VertexConsumer buffer, PoseStack.Pose pose, Quaternionf turn, Vector3f corner, float x, float y, float z, float half,
			float alpha, int light, int cell, float shade, float fire) {
		float u0 = (cell & 3) * CELL;
		float v0 = (cell >> 2) * CELL;
		int r, g, b, a;
		if (shade >= FROST_FLAG) {
			// freezing fog: pale ice-blue, going white as it glints
			float glint = Math.min(1.0F, shade - FROST_FLAG);
			r = (int)(176 + 79 * glint);
			g = (int)(212 + 43 * glint);
			b = 255;
			a = (int)(Math.min(1.0F, alpha * (1.0F + 0.6F * glint)) * 255.0F);
			fire = 0.0F;
		} else {
			boolean smoggy = shade >= SMOG_FLAG;
			int grey = (int)(40 + 196 * (smoggy ? shade - SMOG_FLAG : shade));
			// smog is a sickly yellow-brown; plain smoke a faintly blue grey
			r = smoggy ? Math.min(255, grey + 50) : grey;
			g = smoggy ? Math.min(255, grey + 32) : grey;
			b = smoggy ? Math.max(0, grey - 12) : Math.min(255, grey + 6);
			a = (int)(alpha * 255.0F);
		}
		vertex(buffer, pose, turn, corner, x, y, z, -half, -half, half, r, g, b, a, fire, u0, v0 + CELL, light);
		vertex(buffer, pose, turn, corner, x, y, z, half, -half, half, r, g, b, a, fire, u0 + CELL, v0 + CELL, light);
		vertex(buffer, pose, turn, corner, x, y, z, half, half, half, r, g, b, a, fire, u0 + CELL, v0, light);
		vertex(buffer, pose, turn, corner, x, y, z, -half, half, half, r, g, b, a, fire, u0, v0, light);
	}

	/** One corner, lighter the higher it sits on the puff and lit orange underneath by fire below. */
	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Quaternionf turn, Vector3f corner, float x, float y, float z, float cx,
			float cy, float half, int r, int g, int b, int a, float fire, float u, float v, int light) {
		turn.transform(corner.set(cx, cy, 0.0F));
		float up = Mth.clamp(corner.y / half, -1.0F, 1.0F);
		float shade = 1.0F + TOP_LIGHT * up;
		float under = fire * (0.45F + 0.55F * Math.max(0.0F, -up));
		int rr = Mth.clamp((int)(r * shade + 170 * under), 0, 255);
		int gg = Mth.clamp((int)(g * shade + 70 * under), 0, 255);
		int bb = Mth.clamp((int)(b * shade - 30 * under), 0, 255);
		buffer.addVertex(pose, x + corner.x, y + corner.y, z + corner.z).setColor(a << 24 | rr << 16 | gg << 8 | bb).setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** (0.14.0) A few snowflakes drift down out of freezing fog near the camera. */
	private static void flakes(Minecraft minecraft) {
		if (frozenKeys.length == 0 || minecraft.level == null || minecraft.player == null) {
			return;
		}
		Vec3 camera = minecraft.player.getEyePosition();
		net.minecraft.util.RandomSource random = minecraft.level.getRandom();
		for (int i = 0; i < FLAKES; i++) {
			long key = frozenKeys[random.nextInt(frozenKeys.length)];
			double x = BlockPos.getX(key) + random.nextDouble();
			double y = BlockPos.getY(key) + random.nextDouble();
			double z = BlockPos.getZ(key) + random.nextDouble();
			if (Math.abs(x - camera.x) > FLAKE_RANGE || Math.abs(y - camera.y) > FLAKE_RANGE || Math.abs(z - camera.z) > FLAKE_RANGE) {
				continue;
			}
			minecraft.level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, 0.0, -0.02, 0.0);
		}
	}

	/** A quick 64-bit mix, for each puff's own offsets. */
	private static long mix(long h) {
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		h *= 0xC4CEB9FE1A85EC53L;
		h ^= h >>> 33;
		return h;
	}
}
