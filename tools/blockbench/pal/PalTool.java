import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.animation.keyframe.BoneAnimation;
import com.zigythebird.playeranimcore.animation.keyframe.Keyframe;
import com.zigythebird.playeranimcore.animation.keyframe.KeyframeStack;
import com.zigythebird.playeranimcore.loading.UniversalAnimLoader;
import org.redlance.mocha.parser.ast.Expression;

import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.Writer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads player animation files with Player Animation Library's own loader (run by tools/blockbench/player_swings.py,
 * which builds the classpath from the gradle cache).
 *
 * dump FILE...          prints, as JSON, every animation the way PAL holds it: its data, length, and per bone and
 *                       channel each axis's keys as [end tick, start value, end value, easing] (radians for rotations)
 * tobedrock IN OUT NAME writes IN (any format PAL reads, e.g. Emotecraft) as a Bedrock / GeckoLib file named NAME with the
 *                       same keys: rotations in degrees, seconds = ticks / 20, each key's easing on the stretch that ends
 *                       at it, beginTick / endTick / author / description in its player_animation_library block. A channel
 *                       keyed at 0 is kept: a keyed axis holds its value over the vanilla pose.
 */
public class PalTool {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "dump" -> {
                JsonObject out = new JsonObject();
                for (int i = 1; i < args.length; i++) out.add(args[i], dump(load(args[i])));
                System.out.println(GSON.toJson(out));
            }
            case "tobedrock" -> toBedrock(load(args[1]).values().iterator().next(), args[2], args[3]);
            default -> throw new IllegalArgumentException("dump or tobedrock");
        }
    }

    static Map<String, Animation> load(String path) throws Exception {
        try (InputStream in = new FileInputStream(path)) {
            return UniversalAnimLoader.loadAnimations(in);
        }
    }

    static JsonObject dump(Map<String, Animation> anims) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, Animation> e : anims.entrySet()) {
            Animation a = e.getValue();
            JsonObject o = new JsonObject();
            o.addProperty("length", a.length());
            JsonObject data = new JsonObject();
            a.data().data().forEach((k, v) -> {
                if (v instanceof Number n) data.addProperty(k, n);
                else if (v instanceof Boolean b) data.addProperty(k, b);
                else data.addProperty(k, String.valueOf(v));
            });
            o.add("data", data);
            JsonObject bones = new JsonObject();
            for (Map.Entry<String, BoneAnimation> b : new TreeMap<>(a.boneAnimations()).entrySet()) {
                JsonObject bone = new JsonObject();
                stack(bone, "rotation", b.getValue().rotationKeyFrames());
                stack(bone, "position", b.getValue().positionKeyFrames());
                stack(bone, "scale", b.getValue().scaleKeyFrames());
                if (b.getValue().bendKeyFrames() != null && !b.getValue().bendKeyFrames().isEmpty())
                    bone.add("bend", keys(b.getValue().bendKeyFrames()));
                bones.add(b.getKey(), bone);
            }
            o.add("bones", bones);
            out.add(e.getKey(), o);
        }
        return out;
    }

    static void stack(JsonObject bone, String name, KeyframeStack s) {
        if (!s.hasKeyframes()) return;
        JsonObject ch = new JsonObject();
        ch.add("x", keys(s.xKeyframes()));
        ch.add("y", keys(s.yKeyframes()));
        ch.add("z", keys(s.zKeyframes()));
        bone.add(name, ch);
    }

    static JsonArray keys(List<Keyframe> list) {
        JsonArray arr = new JsonArray();
        float t = 0;
        for (Keyframe k : list) {
            t += k.length();
            JsonArray one = new JsonArray();
            one.add(t);
            one.add(value(k.startValue()));
            one.add(value(k.endValue()));
            one.add(k.easingType().name());
            arr.add(one);
        }
        return arr;
    }

    static void toBedrock(Animation a, String out, String name) throws Exception {
        JsonObject bones = new JsonObject();
        for (Map.Entry<String, BoneAnimation> b : new TreeMap<>(a.boneAnimations()).entrySet()) {
            if (b.getValue().bendKeyFrames() != null && !b.getValue().bendKeyFrames().isEmpty())
                throw new IllegalStateException(b.getKey() + " bends: not handled");
            JsonObject bone = new JsonObject();
            channel(bone, "rotation", b.getValue().rotationKeyFrames(), true);
            channel(bone, "position", b.getValue().positionKeyFrames(), false);
            if (b.getValue().scaleKeyFrames().hasKeyframes()) throw new IllegalStateException(b.getKey() + " scales: not handled");
            if (bone.size() > 0) bones.add(b.getKey(), bone);
        }
        JsonObject anim = new JsonObject();
        anim.addProperty("loop", "play_once");
        anim.addProperty("animation_length", a.length() / 20.0);
        anim.add("bones", bones);
        JsonObject pal = new JsonObject();
        for (String k : new String[]{"author", "description", "beginTick", "endTick", "applyBendToOtherBones"}) {
            Object v = a.data().getRaw(k);
            if (v instanceof Number n) pal.addProperty(k, n.floatValue());
            else if (v instanceof Boolean bo) pal.addProperty(k, bo);
            else if (v != null) pal.addProperty(k, v.toString());
        }
        anim.add("player_animation_library", pal);
        JsonObject animations = new JsonObject();
        animations.add(name, anim);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.8.0");
        root.add("animations", animations);
        try (Writer w = new FileWriter(out)) {
            GSON.toJson(root, w);
            w.write("\n");
        }
    }

    /** One channel as Bedrock keys; PAL keeps x, y and z apart, so each must be keyed at the same times. */
    static void channel(JsonObject bone, String name, KeyframeStack s, boolean degrees) {
        List<Keyframe> x = s.xKeyframes(), y = s.yKeyframes(), z = s.zKeyframes();
        if (x.isEmpty() && y.isEmpty() && z.isEmpty()) return;
        if (x.size() != y.size() || x.size() != z.size()) throw new IllegalStateException(name + ": axes keyed apart");
        JsonObject keys = new JsonObject();
        float tx = 0, ty = 0, tz = 0;
        for (int i = 0; i < x.size(); i++) {
            tx += x.get(i).length();
            ty += y.get(i).length();
            tz += z.get(i).length();
            if (Math.abs(tx - ty) > 1e-4 || Math.abs(tx - tz) > 1e-4) throw new IllegalStateException(name + ": axes keyed apart");
            if (x.get(i).easingType() != y.get(i).easingType() || x.get(i).easingType() != z.get(i).easingType())
                throw new IllegalStateException(name + ": axes eased apart");
            JsonArray v = new JsonArray();
            for (Keyframe k : new Keyframe[]{x.get(i), y.get(i), z.get(i)}) {
                double f = value(k.endValue());
                v.add(round(degrees ? Math.toDegrees(f) : f));
            }
            JsonObject key = new JsonObject();
            key.add("vector", v);
            key.addProperty("easing", camel(x.get(i).easingType().name()));
            keys.add(String.format(Locale.ROOT, "%.5f", tx / 20.0).replaceAll("0+$", "").replaceAll("\\.$", ".0"), key);
        }
        bone.add(name, keys);
    }

    /** EASE_IN_QUAD -> easeInQuad, as GeckoLib and Blockbench write it. */
    static String camel(String e) {
        StringBuilder sb = new StringBuilder();
        for (String w : e.toLowerCase(Locale.ROOT).split("_"))
            sb.append(sb.length() == 0 ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        return sb.toString();
    }

    static double value(List<Expression> e) {
        if (e.size() != 1) throw new IllegalStateException("not a constant: " + e);
        return Double.parseDouble(e.get(0).toString());
    }

    static double round(double d) {
        double r = Math.round(d * 10000.0) / 10000.0;
        return r == 0 ? 0.0 : r;
    }
}
