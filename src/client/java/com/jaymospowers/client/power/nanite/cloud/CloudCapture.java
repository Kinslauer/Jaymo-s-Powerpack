package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Predicate;

/**
 * Andy (2026-12-10, a clip of the scout swarm): "the playermodel when in warm form still showed hair and a bandage,
 * everything equipped should morph". In a form that isn't a body, what a player wears (bandages and splints, baubles, a
 * backpack, a quiver, a cloak, a cape, MCA's 3D hair...) goes into the cloud as cubes of its own colours, flying apart with
 * the body and coming back where it was, the way the skin, clothes and armour already do.
 * <p>
 * Each of the player's render layers is handed this stand-in for the drawing queue: every model it queues becomes one of the
 * cloud's layers ({@link PlayerFrame#addLayer}) and is never drawn whole; everything else it queues (items in the hands,
 * flat pictures, effects) is dropped, as all of it was before. Jaymo's Kingdoms asks {@link #SHARE} whether it is drawing
 * into one, so its 3D hair can hand over a model built of cubes.
 */
public final class CloudCapture {
	/** In Fabric's object share: a {@code Predicate<Object>}, true for a drawing queue that turns models into the cloud's cubes. */
	public static final String SHARE = "jaymospowers:cloud_capture";

	private CloudCapture() {
	}

	public static void register() {
		FabricLoader.getInstance().getObjectShare().put(SHARE, (Predicate<Object>) CloudCapture::is);
	}

	/** {@code real} as seen by a layer worn by {@code frame}'s player: its models become the cloud's cubes. */
	public static SubmitNodeCollector wrap(final SubmitNodeCollector real, final PlayerFrame frame) {
		if (is(real)) {
			return real;
		}
		return (SubmitNodeCollector) Proxy.newProxyInstance(CloudCapture.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class},
			new Catch(real, frame));
	}

	/** Whether {@code collector} is one of these stand-ins. */
	public static boolean is(final @Nullable Object collector) {
		return collector != null && Proxy.isProxyClass(collector.getClass()) && Proxy.getInvocationHandler(collector) instanceof Catch;
	}

	/** The real drawing queue behind {@code collector} (itself, if it isn't a stand-in). */
	@SuppressWarnings("unchecked")
	public static <C extends OrderedSubmitNodeCollector> C unwrap(final C collector) {
		if (is(collector)) {
			return (C) ((Catch) Proxy.getInvocationHandler(collector)).real;
		}
		return collector;
	}

	private record Catch(OrderedSubmitNodeCollector real, PlayerFrame frame) implements InvocationHandler {
		@Override
		public Object invoke(final Object proxy, final Method method, final Object[] args) throws Throwable {
			final String name = method.getName();
			if (method.getDeclaringClass() == Object.class) {
				return switch (name) {
					case "equals" -> proxy == args[0];
					case "hashCode" -> System.identityHashCode(proxy);
					default -> "CloudCapture[" + this.real + "]";
				};
			}
			if ("order".equals(name) && this.real instanceof SubmitNodeCollector collector) {
				// the later passes (a trim, a coat over a coat) land in the cloud the same way
				final OrderedSubmitNodeCollector ordered = collector.order((Integer) args[0]);
				return Proxy.newProxyInstance(CloudCapture.class.getClassLoader(), new Class<?>[] {OrderedSubmitNodeCollector.class},
					new Catch(ordered, this.frame));
			}
			if (!name.startsWith("submit")) {
				try {
					return method.invoke(this.real, args);
				} catch (InvocationTargetException e) {
					throw e.getCause();
				}
			}
			if (method.isDefault()) {
				// the short forms of submitModel end in the full one below; the rest end in drawing we leave out
				return InvocationHandler.invokeDefault(proxy, method, args);
			}
			if ("submitModel".equals(name) && args.length == 9) {
				this.capture((Model<?>) args[0], args[1], (PoseStack) args[2], (RenderType) args[3], (Integer) args[4], (Integer) args[5],
					(Integer) args[6], (UvMapping) args[7], (Integer) args[8]);
			}
			return null;
		}

		private void capture(final Model<?> model, final Object state, final PoseStack pose, final RenderType renderType, final int light,
			final int overlay, final int color, final @Nullable UvMapping uvMapping, final int outlineColor) {
			if (renderType.isOutline()) {
				// (the cloud draws its own outline round every cube)
				return;
			}
			final Identifier texture = MobShape.textureOf(renderType);
			// solid cubes of the piece's own picture; a picture we can't name keeps the type it came with
			final RenderType drawType = texture != null ? RenderTypes.entityCutout(texture) : renderType;
			this.frame.addLayer(new Layer(model, state, drawType, light, overlay, color, uvMapping, 1.0F, pose.last().copy(),
				this.real, outlineColor, texture, null));
		}
	}
}
