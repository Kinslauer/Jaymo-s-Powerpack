import java.lang.classfile.Annotation;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.PseudoInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.SwitchCase;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarFile;

/**
 * Test-only: which methods, fields and files differ between two built jars of one of our mods. Compared is the code that runs, so a
 * moved line or a reworded comment is no difference. What's marked as the client's own in the jar is told apart from what a
 * server runs. Usage: java JarDiff.java old.jar new.jar
 */
public final class JarDiff {
	public static void main(final String[] args) throws Exception {
		final Map<String, byte[]> was = new TreeMap<>(), is = new TreeMap<>();
		final Set<String> client = new TreeSet<>();
		read(Path.of(args[0]), was, client);
		read(Path.of(args[1]), is, client);
		final Set<String> names = new TreeSet<>(was.keySet());
		names.addAll(is.keySet());
		int same = 0, clients = 0, serverClasses = 0;
		final List<String> server = new ArrayList<>(), other = new ArrayList<>();
		for (String name : names) {
			final byte[] a = was.get(name), b = is.get(name);
			final boolean code = name.endsWith(".class"), own = client.contains(name) || name.contains("/client/");
			serverClasses += code && !own ? 1 : 0;
			if (a != null && b != null && Arrays.equals(a, b)) {
				same++;
				continue;
			}
			final List<String> found = new ArrayList<>();
			if (a == null) {
				found.add("+ " + name + (code ? " (new class)" : " (new file)"));
			} else if (b == null) {
				found.add("- " + name + " (gone)");
			} else if (!code) {
				found.add("~ " + name);
			} else {
				final Map<String, String> x = parts(a), y = parts(b);
				final Set<String> parts = new TreeSet<>(x.keySet());
				parts.addAll(y.keySet());
				for (String part : parts) {
					if (!x.getOrDefault(part, "").equals(y.getOrDefault(part, ""))) {
						found.add((x.containsKey(part) ? y.containsKey(part) ? "~ " : "- " : "+ ") + name.replace(".class", "") + "  " + part);
					}
				}
			}
			if (found.isEmpty()) {
				same++;
			} else if (own) {
				clients++;
			} else {
				(code ? server : other).addAll(found);
			}
		}
		System.out.println("files alike: " + same + "; client-only files that differ: " + clients + "; classes a server can run: " + serverClasses);
		System.out.println("code a server can run that differs: " + server.size());
		server.forEach(line -> System.out.println("  " + line));
		System.out.println("other files that differ: " + other.size());
		other.forEach(line -> System.out.println("  " + line));
	}

	private static void read(final Path jar, final Map<String, byte[]> into, final Set<String> client) throws Exception {
		try (JarFile file = new JarFile(jar.toFile())) {
			final String only = file.getManifest() == null ? null : file.getManifest().getMainAttributes().getValue("Fabric-Loom-Client-Only-Entries");
			if (only != null) {
				client.addAll(List.of(only.split(";")));
			}
			for (var entry : (Iterable<java.util.jar.JarEntry>) file.stream()::iterator) {
				if (!entry.isDirectory() && !entry.getName().equals("META-INF/MANIFEST.MF")) {
					into.put(entry.getName(), file.getInputStream(entry).readAllBytes());
				}
			}
		}
	}

	/** Each field and method by name, with all it does written out. Lambdas are numbered by the compiler, so their numbers don't count, nor does how far off in its list a constant stands. */
	private static Map<String, String> parts(final byte[] bytes) {
		final ClassModel model = ClassFile.of(ClassFile.DebugElementsOption.DROP_DEBUG, ClassFile.LineNumbersOption.DROP_LINE_NUMBERS).parse(bytes);
		final Map<String, List<String>> all = new TreeMap<>();
		all.put("(class)", List.of(model.flags().flagsMask() + " " + model.superclass() + " " + model.interfaces() + " " + notes(model.findAttribute(Attributes.runtimeVisibleAnnotations()).map(a -> a.annotations()).orElse(List.of()))
			+ notes(model.findAttribute(Attributes.runtimeInvisibleAnnotations()).map(a -> a.annotations()).orElse(List.of()))));
		for (FieldModel field : model.fields()) {
			all.computeIfAbsent("field " + field.fieldName().stringValue(), n -> new ArrayList<>()).add(field.fieldType().stringValue() + field.flags().flagsMask()
				+ field.findAttribute(Attributes.constantValue()).map(c -> c.constant().constantValue().toString()).orElse("")
				+ notes(field.findAttribute(Attributes.runtimeVisibleAnnotations()).map(a -> a.annotations()).orElse(List.of())));
		}
		for (MethodModel method : model.methods()) {
			all.computeIfAbsent(plain(method.methodName().stringValue()) + plain(method.methodType().stringValue()), n -> new ArrayList<>()).add(method.flags().flagsMask()
				+ notes(method.findAttribute(Attributes.runtimeVisibleAnnotations()).map(a -> a.annotations()).orElse(List.of())) + method.code().map(JarDiff::code).orElse(""));
		}
		final Map<String, String> out = new TreeMap<>();
		all.forEach((name, each) -> {
			final List<String> sorted = new ArrayList<>(each);
			sorted.sort(null);
			out.put(name, String.join("\n\n", sorted));
		});
		return out;
	}

	private static String notes(final List<Annotation> notes) {
		final StringBuilder out = new StringBuilder();
		for (Annotation note : notes) {
			out.append('@').append(note.className().stringValue());
			note.elements().forEach(e -> out.append(e.name().stringValue()).append('=').append(value(e.value())).append(','));
		}
		return plain(out.toString());
	}

	private static String value(final java.lang.classfile.AnnotationValue value) {
		return switch (value) {
			case java.lang.classfile.AnnotationValue.OfArray array -> array.values().stream().map(JarDiff::value).toList().toString();
			case java.lang.classfile.AnnotationValue.OfAnnotation note -> notes(List.of(note.annotation()));
			case java.lang.classfile.AnnotationValue.OfConstant constant -> constant.resolvedValue().toString();
			case java.lang.classfile.AnnotationValue.OfClass type -> type.className().stringValue();
			case java.lang.classfile.AnnotationValue.OfEnum type -> type.className().stringValue() + "." + type.constantName().stringValue();
		};
	}

	private static String plain(final String text) {
		return text.replaceAll("lambda\\$([A-Za-z0-9_]+)\\$\\d+", "lambda\\$$1").replace("LDC2_W", "LDC2").replace("LDC_W", "LDC");
	}

	private static String code(final CodeModel code) {
		final Map<Label, Integer> places = new HashMap<>();
		for (CodeElement e : code.elementList()) {
			if (e instanceof LabelTarget target) {
				places.put(target.label(), places.size());
			}
		}
		final StringBuilder out = new StringBuilder();
		for (CodeElement e : code.elementList()) {
			switch (e) {
				case LabelTarget target -> out.append('L').append(places.get(target.label()));
				case BranchInstruction jump -> out.append(jump.opcode()).append(" L").append(places.get(jump.target()));
				case TableSwitchInstruction many -> out.append("tableswitch ").append(places.get(many.defaultTarget())).append(cases(many.cases(), places));
				case LookupSwitchInstruction many -> out.append("lookupswitch ").append(places.get(many.defaultTarget())).append(cases(many.cases(), places));
				case ExceptionCatch caught -> out.append("catch ").append(places.get(caught.tryStart())).append(' ').append(places.get(caught.tryEnd())).append(' ').append(places.get(caught.handler()))
					.append(' ').append(caught.catchType().map(t -> t.asInternalName()).orElse("any"));
				case PseudoInstruction none -> { }
				case java.lang.classfile.Instruction each -> out.append(each);
				default -> { }
			}
			out.append('\n');
		}
		return plain(out.toString());
	}

	private static String cases(final List<SwitchCase> cases, final Map<Label, Integer> places) {
		final StringBuilder out = new StringBuilder();
		for (SwitchCase each : cases) {
			out.append(' ').append(each.caseValue()).append(':').append(places.get(each.target()));
		}
		return out.toString();
	}
}
