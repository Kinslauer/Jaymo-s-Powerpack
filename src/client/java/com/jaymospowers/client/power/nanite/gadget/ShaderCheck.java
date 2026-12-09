package com.jaymospowers.client.power.nanite.gadget;

import java.lang.reflect.Method;

/** Is a shader pack on (Iris)? Shader packs light the world their own way, so the mod's own light tints stay off. */
public final class ShaderCheck {
	private ShaderCheck() {
	}

	private static boolean looked;
	private static Object api;
	private static Method inUse;

	public static boolean shadersOn() {
		if (!looked) {
			looked = true;
			try {
				final Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				api = type.getMethod("getInstance").invoke(null);
				inUse = type.getMethod("isShaderPackInUse");
			} catch (ReflectiveOperationException | LinkageError missing) {
				api = null;
			}
		}
		if (api == null) {
			return false;
		}
		try {
			return (Boolean) inUse.invoke(api);
		} catch (ReflectiveOperationException | RuntimeException failure) {
			return false;
		}
	}
}
