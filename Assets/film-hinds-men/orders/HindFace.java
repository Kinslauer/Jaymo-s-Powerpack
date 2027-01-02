import net.minecraft.client.Minecraft; import net.minecraft.server.level.*;
/** Prints the keeper's villager look (face, head, size genes) as MCA keeps it, and what he wears on his head. */
public class HindFace { public static void run(Minecraft mc, String[] a) { var s = mc.getSingleplayerServer(); var u = mc.player.getUUID(); s.execute(() -> { try { ServerPlayer p = s.getPlayerList().getPlayer(u);
	Object d = Class.forName("net.conczin.mca.server.world.data.PlayerSaveData", true, rig.Rig.class.getClassLoader()).getMethod("get", ServerPlayer.class).invoke(null, p);
	String t = ""; for (var m : d.getClass().getMethods()) if (m.getParameterCount() == 0 && m.getReturnType().getSimpleName().equals("CompoundTag")) t += m.getName() + " " + m.invoke(d) + " ";
	rig.Rig.say("face hat " + p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD) + " invisible " + p.isInvisible() + " effects " + p.getActiveEffects()); for (int i = 0; i < t.length() && i < 3000; i += 400) rig.Rig.say("face " + t.substring(i, Math.min(t.length(), i + 400))); } catch (Throwable e) { rig.Rig.say("face err " + e + " " + e.getCause()); } }); } }
