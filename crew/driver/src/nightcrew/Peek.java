package nightcrew;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** /crewpeek <class> <static field>: what the running server holds there, so a tester can say why something waits. */
public class Peek implements ModInitializer {
	static final java.util.List<String> BLOWS = new java.util.ArrayList<>();
	static int watching; // 0 no, 1 blows, 2 also which rule refuses one (it is asked twice, so only for finding out)
	static boolean asking;
	/** Every blow asked for and every blow taken, for a scene that must say whether a hit landed or what refused it. */
	static void blows() {
		var allow = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE;
		var first = net.minecraft.resources.Identifier.fromNamespaceAndPath("nightcrew", "first");
		allow.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		allow.register(first, (who, source, amount) -> {
			if (watching == 0 || asking) return true;
			String no = "";
			if (watching == 2) { asking = true; try {
				Class<?> k = allow.getClass(); while (k.getSuperclass() != net.fabricmc.fabric.api.event.Event.class) k = k.getSuperclass();
				var f = k.getDeclaredField("handlers"); f.setAccessible(true);
				for (Object h : (Object[]) f.get(allow)) if (!((net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AllowDamage) h).allowDamage(who, source, amount)) { no = " refused by " + h.getClass().getName(); break; }
			} catch (ReflectiveOperationException x) { no = " " + x; } finally { asking = false; } }
			told(who, "asked", source, amount, no); return true; });
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((who, source, base, taken, blocked) -> told(who, "took", source, taken, blocked ? " blocked" : ""));
	}
	static void told(net.minecraft.world.entity.LivingEntity who, String what, net.minecraft.world.damagesource.DamageSource source, float amount, String more) {
		if (watching > 0 && BLOWS.size() < 400) BLOWS.add(who.level().getGameTime() + " " + who.getId() + " " + what + " " + source.typeHolder().getRegisteredName() + " " + amount + " hp " + who.getHealth() + more); }
	@Override public void onInitialize() {
		blows();
		// /crewblows on | why | read: starts the list of blows (why: and which rule refused each), then tells it
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewblows").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("what", StringArgumentType.word()).executes(c -> {
				String w = StringArgumentType.getString(c, "what"), out = String.join("; ", BLOWS);
				BLOWS.clear(); watching = w.equals("on") ? 1 : w.equals("why") ? 2 : 0;
				c.getSource().sendSuccess(() -> Component.literal(w.equals("read") ? out : "watching"), false); return 1; }))));
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewpeek").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("what", StringArgumentType.greedyString()).executes(c -> {
				String[] w = StringArgumentType.getString(c, "what").split(" ");
				String v = read(w[0], w[1]); c.getSource().sendSuccess(() -> Component.literal(v), false); return 1; }))));
		// /crewmods <attribute>: everything that raises or lowers it on the one it runs as, the kind that is never saved too
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewmods").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("what", StringArgumentType.greedyString()).executes(c -> {
				var holder = net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.get(net.minecraft.resources.Identifier.parse(StringArgumentType.getString(c, "what"))).orElseThrow();
				var it = ((net.minecraft.world.entity.LivingEntity) c.getSource().getEntityOrException()).getAttribute(holder);
				StringBuilder b = new StringBuilder("base " + it.getBaseValue() + " now " + it.getValue());
				it.getModifiers().forEach(m -> b.append("; ").append(m.id()).append(' ').append(m.amount()).append(' ').append(m.operation()));
				c.getSource().sendSuccess(() -> Component.literal(b.toString()), false); return 1; }))));
		// /crewset <class> <static true/false field> <true|false>: for getting past a wait that is tested on its own
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewset").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("what", StringArgumentType.greedyString()).executes(c -> {
				String[] w = StringArgumentType.getString(c, "what").split(" ");
				try { java.lang.reflect.Field f = Class.forName(w[0]).getDeclaredField(w[1]); f.setAccessible(true); f.setBoolean(null, Boolean.parseBoolean(w[2])); }
				catch (ReflectiveOperationException x) { c.getSource().sendFailure(Component.literal(x.toString())); return 0; }
				c.getSource().sendSuccess(() -> Component.literal("set"), false); return 1; }))));
		// /crewforget <id> ...: takes something saved off the player it runs as (a look picked for good, a gift given once), so it can happen again; "world" first: off the world itself
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewforget").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("what", StringArgumentType.greedyString()).executes(c -> {
				String what = StringArgumentType.getString(c, "what"); boolean world = what.startsWith("world ");
				for (String id : (world ? what.substring(6) : what).split(" ")) {
					var type = net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl.get(net.minecraft.resources.Identifier.parse(id));
					if (type == null) { c.getSource().sendFailure(Component.literal("nothing is saved as " + id)); return 0; }
					((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) (world ? c.getSource().getServer().overworld() : c.getSource().getPlayerOrException())).removeAttached(type); }
				c.getSource().sendSuccess(() -> Component.literal("forgotten"), false); return 1; }))));
		// /crewrested: as if the player it runs as had just slept (he never does, and after two days awake he drops where he stands)
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewrested").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
			c.getSource().getPlayerOrException().resetStat(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TIME_SINCE_REST));
			c.getSource().sendSuccess(() -> Component.literal("rested"), false); return 1; })));
		// /crewform <id>: does a weapon form (or "charge") at once as the player it runs as, for a scene about where the move takes them
		CommandRegistrationCallback.EVENT.register((d, a, e) -> d.register(Commands.literal("crewform").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("what", StringArgumentType.word()).executes(c -> form(c.getSource(), StringArgumentType.getString(c, "what"))))));
	}
	static int form(net.minecraft.commands.CommandSourceStack source, String id) {
		try {
			var who = source.getPlayerOrException();
			if (id.equals("charge")) {
				Class<?> arts = Class.forName("com.jaymoskingdoms.fight.combat.CombatArts");
				var go = arts.getDeclaredMethod("go", net.minecraft.server.level.ServerLevel.class, net.minecraft.server.level.ServerPlayer.class, boolean.class); go.setAccessible(true);
				boolean went = (boolean) go.invoke(null, who.level(), who, false); source.sendSuccess(() -> Component.literal(went ? "charged" : "no charge"), false); return 1;
			}
			Class<?> forms = Class.forName("com.jaymoskingdoms.forms.Forms"); var get = forms.getDeclaredMethod("get", String.class); get.setAccessible(true); Object form = get.invoke(null, id);
			if (form == null) { source.sendFailure(Component.literal("no form " + id)); return 0; }
			for (var m : forms.getDeclaredMethods()) if (m.getName().equals("perform") && m.getParameterCount() == 2) { m.setAccessible(true); m.invoke(null, who, form); source.sendSuccess(() -> Component.literal("did " + id), false); return 1; }
			source.sendFailure(Component.literal("no way to do it")); return 0;
		} catch (Exception x) { source.sendFailure(Component.literal(x + " " + x.getCause())); return 0; }
	}
	/** A static field, and through "." the fields of what it holds: capital.waiting */
	static String read(String cls, String field) {
		try {
			Class<?> c = Class.forName(cls); Object o = null;
			for (String f : field.split("\\.")) { java.lang.reflect.Field x = null; for (Class<?> k = c; k != null && x == null; k = k.getSuperclass()) try { x = k.getDeclaredField(f); } catch (NoSuchFieldException n) { }
				if (x == null) return "no field " + f + " in " + c.getName(); x.setAccessible(true); o = x.get(o); if (o == null) return "null"; c = o.getClass(); }
			String s = String.valueOf(o); return s.length() > 3000 ? s.substring(0, 3000) + "..." : s;
		} catch (Throwable t) { return t.toString(); }
	}
}
