package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.client.mixin.mca.McaPartCubesAccessor;
import com.jaymoskingdoms.client.mixin.mca.McaRenderSetupTexturesAccessor;
import com.jaymoskingdoms.client.mixin.mca.McaRenderTypeSetupAccessor;
import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.render.VillagerVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A look at what is drawn on the figure in MCA's character creator, written to the log. Andy (2026-12-14): "what is this
 * white on various npc and player legs?", a plain grey box over the figure's right leg with nothing worn, which reading
 * the code didn't find. Two kinds of line, each written once per opening of the creator:
 * <ul>
 * <li>every model drawn on the figure as it is drawn, its tint, and whether it draws boxes on the right leg, the left leg
 * or neither, with the widest box on each ({@link #seen});</li>
 * <li>every drawing the figure's renderer and each of its layers asks for (a model, a single part, shapes of its own, an
 * item), named by the layer that asked, with the picture it is drawn from ({@link #watch}). Each picture is also saved
 * as a .png under {@code debug/figure/} in the game folder, the made-up ones (MCA's, a downloaded skin) included.</li>
 * </ul>
 * (Andy 2026-12-20, "cosmetics arent working": the life story's figure shows no heritage look, no tail, marks or raised
 * face) The same lines for the life story's stand-in ({@link EditorFigure}) while the story is open, each marked with the
 * blood shown, with every layer that runs on it and what the look layers were handed ({@link #extracted}).
 * Take this out once the box is found.
 */
public final class FigureDrawLog {
	private static final Logger LOG = LoggerFactory.getLogger("jaymoskingdoms/figure");
	/** Past this many lines in one opening, no more are written. */
	private static final int MOST = 1500;
	/** The blood the story's stand-in is shown as just now, put before each line about it; empty for MCA's creator. */
	private static String tag = "";
	private static final Set<String> SAID = new HashSet<>();
	private static final Set<Identifier> SAVED = new HashSet<>();
	private static @Nullable Object open;
	/** The layer whose drawing is being asked for on the figure now; "(body)" outside the layers. */
	private static String asking = "(body)";
	private static @Nullable Method location;

	private FigureDrawLog() {
	}

	/** Whether {@code state} is the creator figure's, the creator being open (and a new opening noted). */
	private static boolean figure(@Nullable Object state) {
		Minecraft mc = Minecraft.getInstance();
		if (state != null && mc.gui.screen() instanceof LifeStoryScreen story) {
			return storyFigure(state, story);
		}
		if (state == null || !(mc.gui.screen() instanceof DestinyScreen creator) || creator.getVillager() == null) {
			return false;
		}
		tag = "";
		int id;
		try {
			id = VillagerVisuals.require(state).entityId();
		} catch (Throwable notMca) {
			return false;
		}
		if (id != creator.getVillager().getId()) {
			return false;
		}
		if (open != creator) {
			open = creator;
			SAID.clear();
			SAVED.clear();
			LOG.info("Creator opened: what is drawn on the figure, once each");
		}
		return true;
	}

	private static void say(String line) {
		line = tag + line;
		if (SAID.size() < MOST && SAID.add(line)) {
			LOG.info(line);
		}
	}

	/** Whether {@code state} is the life story's stand-in's, the story being open (and a new opening noted). */
	private static boolean storyFigure(Object state, Object story) {
		int id;
		try {
			id = VillagerVisuals.require(state).entityId();
		} catch (Throwable notMca) {
			return false;
		}
		Entity figure = EditorFigure.byId(id);
		if (figure == null) {
			return false;
		}
		opened(story, "Life story opened: what is drawn on its figure, once each per blood shown");
		tag = "[story " + figure.getAttached(Heritage.HERITAGE) + "/" + figure.getAttached(HeritageVariants.VARIANT) + "] ";
		return true;
	}

	private static void opened(Object screen, String line) {
		if (open != screen) {
			open = screen;
			SAID.clear();
			SAVED.clear();
			LOG.info(line);
		}
	}

	/**
	 * From the end of the living renderer's extractRenderState: for the life story's stand-in, its blood and what the look
	 * layers were handed (null: that layer draws nothing on it).
	 */
	public static void extracted(Entity entity, LivingEntityRenderState state) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (!(mc.gui.screen() instanceof LifeStoryScreen story) || !EditorFigure.is(entity)) {
				return;
			}
			opened(story, "Life story opened: what is drawn on its figure, once each per blood shown");
			tag = "[story " + entity.getAttached(Heritage.HERITAGE) + "/" + entity.getAttached(HeritageVariants.VARIANT) + "] ";
			say(String.format(Locale.ROOT, "extracted %s id %d state %s invisible %b: villager look %s, raised face %s, beast parts %s",
				entity.getClass().getSimpleName(), entity.getId(), state.getClass().getSimpleName(), state.isInvisible,
				state.getData(VillagerLooks.KEY), state.getData(HeritageFaces.KEY) != null, state.getData(BeastParts.KEY) != null));
		} catch (Throwable e) {
			LOG.info("figure log: couldn't describe the story figure: " + e);
		}
	}

	/** Right before {@code model} is drawn for {@code state} with {@code tint} (ARGB; -1 is none). */
	public static void seen(Model<?> model, @Nullable Object state, int tint) {
		if (!figure(state)) {
			return;
		}
		if (model instanceof HumanoidModel<?> body) {
			float right = widest(body, body.rightLeg), left = widest(body, body.leftLeg);
			say(String.format(Locale.ROOT, "%s tint %08X right leg %s left leg %s", model.getClass().getName(), tint,
				right < 0 ? "none" : String.format(Locale.ROOT, "%.2f wide", right), left < 0 ? "none" : String.format(Locale.ROOT, "%.2f wide", left)));
		} else {
			say(String.format(Locale.ROOT, "%s tint %08X (not a body model)", model.getClass().getName(), tint));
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
			for (ModelPart.Cube cube : ((McaPartCubesAccessor) (Object) part).jaymoskingdoms$cubes()) {
				widest = Math.max(widest, cube.maxX - cube.minX);
			}
		}
		return widest;
	}

	/** The drawing queue a living renderer hands its body and its layers: for the creator's figure, one that notes each ask. */
	public static SubmitNodeCollector watch(@Nullable Object state, SubmitNodeCollector real) {
		try {
			if (!figure(state) || watching(real)) {
				return real;
			}
			asking = "(body)";
			return (SubmitNodeCollector) Proxy.newProxyInstance(FigureDrawLog.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class},
				new Watch(real));
		} catch (Throwable e) {
			return real;
		}
	}

	private static boolean watching(@Nullable Object collector) {
		return collector != null && Proxy.isProxyClass(collector.getClass()) && Proxy.getInvocationHandler(collector) instanceof Watch;
	}

	/** Before a layer draws with {@code collector}: if that is a watched queue, its asks are put down to {@code layer}. Gives what to put back. */
	public static @Nullable String enter(Object collector, Object layer) {
		if (!watching(collector)) {
			return null;
		}
		String was = asking;
		asking = layer.getClass().getName();
		say(asking + " runs");
		return was;
	}

	/** After that layer: what {@link #enter} gave back. */
	public static void leave(@Nullable String was) {
		if (was != null) {
			asking = was;
		}
	}

	private record Watch(OrderedSubmitNodeCollector real) implements InvocationHandler {
		@Override
		public @Nullable Object invoke(Object proxy, Method method, Object @Nullable [] args) throws Throwable {
			String name = method.getName();
			if (method.getDeclaringClass() == Object.class) {
				return switch (name) {
					case "equals" -> args != null && proxy == args[0];
					case "hashCode" -> System.identityHashCode(proxy);
					default -> "FigureDrawLog[" + this.real + "]";
				};
			}
			if (method.isDefault()) {
				// the short forms end in the full ones, which come back here
				return InvocationHandler.invokeDefault(proxy, method, args);
			}
			if ("order".equals(name) && this.real instanceof SubmitNodeCollector collector && args != null) {
				return Proxy.newProxyInstance(FigureDrawLog.class.getClassLoader(), new Class<?>[] {OrderedSubmitNodeCollector.class},
					new Watch(collector.order((Integer) args[0])));
			}
			if (name.startsWith("submit")) {
				try {
					note(name, args);
				} catch (Throwable e) {
					say(asking + " " + name + " (couldn't describe: " + e + ")");
				}
			}
			try {
				return method.invoke(this.real, args);
			} catch (InvocationTargetException e) {
				throw e.getCause();
			}
		}
	}

	private static void note(String name, Object @Nullable [] args) {
		StringBuilder line = new StringBuilder(asking).append(' ').append(name);
		if (args != null) {
			for (Object arg : args) {
				if (arg instanceof Model<?> model) {
					line.append(" model ").append(model.getClass().getName());
				} else if (arg instanceof ModelPart part) {
					line.append(" part");
					part.getAllParts().forEach(each -> {
						if (each.visible && !each.skipDraw && !each.isEmpty()) {
							for (ModelPart.Cube cube : ((McaPartCubesAccessor) (Object) each).jaymoskingdoms$cubes()) {
								line.append(String.format(Locale.ROOT, " [box %.1fx%.1fx%.1f at %.1f,%.1f,%.1f]", cube.maxX - cube.minX, cube.maxY - cube.minY,
									cube.maxZ - cube.minZ, each.x + cube.minX, each.y + cube.minY, each.z + cube.minZ));
							}
						}
					});
				} else if (arg instanceof RenderType type) {
					Identifier texture = textureOf(type);
					line.append(" picture ").append(texture == null ? type.toString() : texture.toString());
					if (texture != null) {
						save(texture);
					}
				} else if (arg != null && !(arg instanceof Number) && !(arg instanceof Boolean) && !arg.getClass().getName().startsWith("com.mojang.")) {
					line.append(' ').append(arg.getClass().getSimpleName());
				}
			}
		}
		say(line.toString());
	}

	/** The picture {@code type} draws from ("Sampler0"), or null if it can't be named. */
	private static @Nullable Identifier textureOf(RenderType type) {
		try {
			Map<String, ?> textures = ((McaRenderSetupTexturesAccessor) (Object) ((McaRenderTypeSetupAccessor) (Object) type).jaymoskingdoms$state())
				.jaymoskingdoms$textures();
			Object binding = textures.get("Sampler0");
			if (binding == null) {
				return null;
			}
			Method found = location;
			if (found == null) {
				RecordComponent[] parts = binding.getClass().getRecordComponents();
				if (parts == null) {
					return null;
				}
				for (RecordComponent part : parts) {
					if (part.getType() == Identifier.class) {
						found = part.getAccessor();
						break;
					}
				}
				if (found == null) {
					return null;
				}
				location = found;
			}
			return (Identifier) found.invoke(binding);
		} catch (Throwable e) {
			return null;
		}
	}

	/** {@code texture} as a .png under debug/figure/ in the game folder, once per opening: as loaded if it was made in game, else its file. */
	private static void save(Identifier texture) {
		if (!SAVED.add(texture)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Path file = mc.gameDirectory.toPath().resolve("debug").resolve("figure")
			.resolve(texture.toString().replaceAll("[^a-z0-9._-]", "_") + (texture.getPath().endsWith(".png") ? "" : ".png"));
		try {
			Files.createDirectories(file.getParent());
			AbstractTexture loaded = mc.getTextureManager().getTexture(texture);
			if (loaded instanceof DynamicTexture made && made.getPixels() != null) {
				made.getPixels().writeToFile(file);
				say("saved picture " + texture + " (made in game) as debug/figure/" + file.getFileName());
				return;
			}
			Optional<Resource> resource = mc.getResourceManager().getResource(texture);
			if (resource.isPresent()) {
				try (InputStream in = resource.get().open()) {
					Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
				}
				say("saved picture " + texture + " (from " + resource.get().sourcePackId() + ") as debug/figure/" + file.getFileName());
				return;
			}
			say("couldn't save picture " + texture + ": " + (loaded == null ? "not loaded" : loaded.getClass().getName()));
		} catch (Throwable e) {
			say("couldn't save picture " + texture + ": " + e);
		}
	}
}
