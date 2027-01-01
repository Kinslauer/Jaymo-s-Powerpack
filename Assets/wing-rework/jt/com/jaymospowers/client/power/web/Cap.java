package com.jaymospowers.client.power.web;
import com.mojang.blaze3d.vertex.*; import java.lang.reflect.*; import java.util.*; import java.io.*;
/** Runs the real wing code into a recording buffer: one line per vertex: batch x y z u v shade. */
public class Cap {
	static StringBuilder out = new StringBuilder(); static int batch = -1; static List<String> names = new ArrayList<>();
	static VertexConsumer rec() {
		float[] s = new float[6]; boolean[] open = {false};
		return (VertexConsumer)Proxy.newProxyInstance(Cap.class.getClassLoader(), new Class<?>[] {VertexConsumer.class}, (p, m, a) -> {
			if (m.getName().equals("addVertex")) { flush(s, open); org.joml.Vector3f v;
				if (a[0] instanceof PoseStack.Pose ps) v = ps.pose().transformPosition(new org.joml.Vector3f((Float)a[1], (Float)a[2], (Float)a[3])); else v = new org.joml.Vector3f((Float)a[0], (Float)a[1], (Float)a[2]);
				s[0]=v.x; s[1]=v.y; s[2]=v.z; s[3]=0; s[4]=0; s[5]=255; open[0]=true; cur=s; curOpen=open; }
			else if (m.getName().equals("setUv")) { s[3]=(Float)a[0]; s[4]=(Float)a[1]; }
			else if (m.getName().equals("setColor") && a.length == 4) s[5]=(Integer)a[0];
			else if (m.isDefault()) return InvocationHandler.invokeDefault(p, m, a);
			return p; });
	}
	static float[] cur; static boolean[] curOpen;
	static void flush(float[] s, boolean[] o) { if (o[0]) out.append(batch).append(' ').append(s[0]).append(' ').append(s[1]).append(' ').append(s[2]).append(' ').append(s[3]).append(' ').append(s[4]).append(' ').append(s[5]).append('\n'); o[0]=false; }
	static Object collector() {
		return Proxy.newProxyInstance(Cap.class.getClassLoader(), new Class<?>[] {net.minecraft.client.renderer.SubmitNodeCollector.class}, (p, m, a) -> {
			if (m.getName().equals("submitCustomGeometry")) { batch++; names.add(String.valueOf(a[1])); VertexConsumer r = rec(); cur=null;
				((net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer)a[2]).render(((PoseStack)a[0]).last(), r); if (cur != null) flush(cur, curOpen); return null; }
			if (m.getName().equals("order")) return p; return null; });
	}
	public static void main(String[] a) throws Throwable {
		net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
		String what = a[0]; float open = Float.parseFloat(a[1]), time = Float.parseFloat(a[2]);
		PoseStack ps = new PoseStack(); Object c = collector();
		if (what.equals("xanu")) { Method m = Arrays.stream(Xanu.class.getDeclaredMethods()).filter(q -> q.getName().equals("wings")).findFirst().get(); m.setAccessible(true); m.invoke(null, ps, c, 0xF000F0, open, time * 0.145F, false); }
		else { Class<?> w = Class.forName("com.jaymospowers.client.power.arsenal.ArsenalWings"); Method m = Arrays.stream(w.getDeclaredMethods()).filter(q -> q.getName().equals("submitPair")).findFirst().get(); m.setAccessible(true);
			Object[] specs; Field f = w.getDeclaredField(what.equals("convergence") ? "CONVERGENCE" : what.equals("rift") ? "RIFTSTRIDER" : "SOVEREIGN_SINGLE"); f.setAccessible(true); Object v = f.get(null); specs = v instanceof Object[] o ? o : new Object[] {v};
			Field at = w.getDeclaredField(what.equals("rift") ? "RIFT_ATLAS" : "SOVEREIGN_ATLAS"); at.setAccessible(true); int i = 0;
			for (Object s : specs) { float po = specs.length == 1 ? open : Math.clamp(open * 1.2F - i++ * 0.1F, 0F, 1F);
				m.invoke(null, ps, c, net.minecraft.resources.Identifier.parse("a:" + what), at.get(null), s, po, time, 0F, !what.equals("rift") && !what.equals("infernal"), false, 0xF000F0); } }
		try (PrintWriter p = new PrintWriter(a[3])) { for (int i = 0; i < names.size(); i++) p.println("# " + i + " " + names.get(i)); p.print(out); }
		System.out.println("captured " + names.size() + " batches, " + out.toString().lines().count() + " vertices");
	}
}
