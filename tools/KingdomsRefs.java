import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.lang.model.element.*;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.tools.*;

/**
 * Reads Kingdoms' source with Java's own compiler and writes which class uses what of which other class, for
 * tools/kingdoms_move.py. Minecraft isn't needed: its names stay unknown, ours resolve among themselves.
 *
 * <pre>java tools/KingdomsRefs.java out.tsv kingdoms/src/main/java kingdoms/src/client/java kingdoms/src/gametest/java</pre>
 *
 * Lines: {@code use <class> <class used> <kind> <open?> <member>}, and
 * {@code decl <class> <member> <open?> <offset where its first modifier goes> <the types it sits in>}.
 */
public final class KingdomsRefs {
	private static final String OURS = "com.jaymoskingdoms.";

	private static TypeElement top(Element e) {
		for (Element c = e; c != null; c = c.getEnclosingElement()) {
			if (c.getEnclosingElement() instanceof PackageElement) {
				return c instanceof TypeElement type ? type : null;
			}
		}
		return null;
	}

	private static String open(Set<Modifier> flags) {
		return flags.contains(Modifier.PUBLIC) ? "public" : flags.contains(Modifier.PRIVATE) ? "private"
			: flags.contains(Modifier.PROTECTED) ? "protected" : "package";
	}

	/** Its name after the names of the types round it, without the outermost: {@code Inner.method/2}; the class itself is "". */
	private static String member(Element e) {
		String own = e.getKind() == ElementKind.CONSTRUCTOR ? "<init>" : e.getSimpleName().toString();
		if (e instanceof ExecutableElement call) {
			own += "/" + call.getParameters().size();
		}
		if (e.getEnclosingElement() instanceof PackageElement) {
			return "";
		}
		String round = member(e.getEnclosingElement());
		return round.isEmpty() ? own : round + "." + own;
	}

	private static final Pattern IMPORT = Pattern.compile("(?m)^import (static )?([a-z][\\w.]*)\\.(\\w+|\\*)(\\.\\w+|\\.\\*)?;");

	/**
	 * A file without its imports from Minecraft and the other mods, which aren't here to be read: javac looks long for each one it
	 * can't find. Spaces stand in for them, so that all else keeps its place. An import with the name of a class of ours stays, or
	 * the name would be taken for ours (Stats, Climate).
	 */
	private static JavaFileObject lean(Path path, Set<String> ours) throws Exception {
		String text = Files.readString(path);
		StringBuilder lean = new StringBuilder(text);
		Matcher m = IMPORT.matcher(text);
		while (m.find()) {
			String from = m.group(2) + ".";
			if (!from.startsWith(OURS) && !from.startsWith("java.") && !from.startsWith("javax.") && !ours.contains(m.group(3))) {
				for (int i = m.start(); i < m.end(); i++) {
					lean.setCharAt(i, ' ');
				}
			}
		}
		return new SimpleJavaFileObject(path.toUri(), JavaFileObject.Kind.SOURCE) {
			@Override
			public CharSequence getCharContent(boolean ignoreEncodingErrors) {
				return lean;
			}
		};
	}

	public static void main(String[] args) throws Exception {
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, null);
		List<File> files = new ArrayList<>();
		for (int i = 1; i < args.length; i++) {
			try (var walk = Files.walk(Path.of(args[i]))) {
				walk.filter(p -> p.toString().endsWith(".java")).forEach(p -> files.add(p.toFile()));
			}
		}
		Set<String> ours = new HashSet<>();
		files.forEach(f -> ours.add(f.getName().replace(".java", "")));
		List<JavaFileObject> sources = new ArrayList<>();
		for (File file : files) {
			sources.add(lean(file.toPath(), ours));
		}
		JavacTask task = (JavacTask) compiler.getTask(null, manager, problem -> { }, List.of("-proc:none", "-Xmaxerrs", "10000000",
			"--enable-preview", "--release", Integer.toString(Runtime.version().feature()), "-XDshould-stop.ifError=FLOW", "-Xlint:none"),
			null, sources);
		List<CompilationUnitTree> units = new ArrayList<>();
		task.parse().forEach(units::add);
		String[] reading = {""};
		task.addTaskListener(new TaskListener() {
			@Override
			public void started(TaskEvent event) {
				if (event.getKind() == TaskEvent.Kind.ANALYZE) {
					reading[0] = String.valueOf(event.getTypeElement());
				}
			}
		});
		// javac trips over a class now and then, for want of what Minecraft would have told it; asked again, it goes on with the next
		for (int tripped = 0; tripped < 500; tripped++) {
			try {
				task.analyze();
				break;
			} catch (RuntimeException | Error e) {
				System.err.println("tripped over " + reading[0]);
			}
		}
		Trees trees = Trees.instance(task);
		try (PrintWriter out = new PrintWriter(args[0], "UTF-8")) {
			for (CompilationUnitTree unit : units) {
				if (!(unit.getPackageName() + ".").startsWith(OURS)) {
					continue;
				}
				String name = Path.of(unit.getSourceFile().getName()).getFileName().toString().replace(".java", "");
				String me = unit.getPackageName() + "." + name;
				Set<String> uses = new TreeSet<>();
				new Uses(trees, me, uses).scan(unit, null);
				uses.forEach(u -> out.println("use\t" + me + "\t" + u));
				new Declared(trees.getSourcePositions(), unit, unit.getSourceFile().getCharContent(true).toString(), me, out)
					.scan(unit, new ArrayDeque<>());
			}
		}
		System.err.println("read " + units.size() + " files");
	}

	private static final class Uses extends TreePathScanner<Void, Void> {
		private final Trees trees;
		private final String me;
		private final Set<String> out;

		Uses(Trees trees, String me, Set<String> out) {
			this.trees = trees;
			this.me = me;
			this.out = out;
		}

		private void use() {
			Element used;
			try {
				used = this.trees.getElement(getCurrentPath());
			} catch (RuntimeException | Error e) {
				return;
			}
			if (used == null || used.getKind() == ElementKind.PACKAGE || used.getKind() == ElementKind.PARAMETER
				|| used.getKind() == ElementKind.LOCAL_VARIABLE || used.getKind() == ElementKind.TYPE_PARAMETER) {
				return;
			}
			TypeElement top = top(used);
			if (top == null || !top.getQualifiedName().toString().startsWith(OURS) || top.getQualifiedName().contentEquals(this.me)
				|| used instanceof TypeElement type && type.asType().getKind() == TypeKind.ERROR) {
				return;
			}
			// (what it sits in has to be open too: FarFolk.Talk, for a word of Talk's)
			for (Element e = used; e != null && !(e instanceof PackageElement); e = e.getEnclosingElement()) {
				this.out.add(top.getQualifiedName() + "\t" + e.getKind() + "\t" + open(e.getModifiers()) + "\t" + member(e));
			}
			// and so does the type a call answers with, or a field holds: "x.talk().text()" never names Talk
			var answer = used instanceof ExecutableElement call ? call.getReturnType() : used.asType();
			reach(answer, 0);
			if (used instanceof ExecutableElement call) {
				call.getParameters().forEach(p -> reach(p.asType(), 0));
			}
		}

		private void reach(javax.lang.model.type.TypeMirror type, int deep) {
			if (deep > 4 || !(type instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement of)) {
				return;
			}
			TypeElement top = top(of);
			if (top != null && top.getQualifiedName().toString().startsWith(OURS) && !top.getQualifiedName().contentEquals(this.me)) {
				for (Element e = of; e != null && !(e instanceof PackageElement); e = e.getEnclosingElement()) {
					this.out.add(top.getQualifiedName() + "\tREACHED\t" + open(e.getModifiers()) + "\t" + member(e));
				}
			}
			declared.getTypeArguments().forEach(a -> reach(a, deep + 1));
		}

		@Override
		public Void visitClass(ClassTree tree, Void nothing) {
			if (this.trees.getElement(getCurrentPath()) instanceof TypeElement type) {
				Set<TypeElement> above = new LinkedHashSet<>();
				above(type, above);
				for (TypeElement up : above) {
					TypeElement top = top(up);
					if (top == null || !top.getQualifiedName().toString().startsWith(OURS) || top.getQualifiedName().contentEquals(this.me)) {
						continue;
					}
					for (Element theirs : up.getEnclosedElements()) {
						for (Element ours : type.getEnclosedElements()) {
							if (theirs instanceof ExecutableElement a && ours instanceof ExecutableElement b && theirs.getKind() == ElementKind.METHOD
								&& a.getSimpleName().equals(b.getSimpleName()) && a.getParameters().size() == b.getParameters().size()
								&& !a.getModifiers().contains(Modifier.STATIC) && !a.getModifiers().contains(Modifier.PRIVATE)) {
								this.out.add(top.getQualifiedName() + "\tOVERRIDDEN\t" + open(a.getModifiers()) + "\t" + member(a) + "\t" + member(b));
							}
						}
					}
				}
			}
			return super.visitClass(tree, nothing);
		}

		private static void above(TypeElement type, Set<TypeElement> out) {
			List<javax.lang.model.type.TypeMirror> ups = new ArrayList<>(type.getInterfaces());
			ups.add(type.getSuperclass());
			for (var up : ups) {
				if (up instanceof DeclaredType declared && declared.asElement() instanceof TypeElement of && out.add(of)) {
					above(of, out);
				}
			}
		}

		@Override
		public Void visitIdentifier(IdentifierTree tree, Void nothing) {
			use();
			return super.visitIdentifier(tree, nothing);
		}

		@Override
		public Void visitMemberSelect(MemberSelectTree tree, Void nothing) {
			use();
			return super.visitMemberSelect(tree, nothing);
		}

		@Override
		public Void visitMemberReference(MemberReferenceTree tree, Void nothing) {
			use();
			return super.visitMemberReference(tree, nothing);
		}

		@Override
		public Void visitNewClass(NewClassTree tree, Void nothing) {
			use();
			return super.visitNewClass(tree, nothing);
		}
	}

	/** Every type, method and field that isn't open to all, and where the word that opens it goes. */
	private static final class Declared extends TreeScanner<Void, Deque<String>> {
		private final SourcePositions places;
		private final CompilationUnitTree unit;
		private final String text;
		private final String me;
		private final PrintWriter out;

		Declared(SourcePositions places, CompilationUnitTree unit, String text, String me, PrintWriter out) {
			this.places = places;
			this.unit = unit;
			this.text = text;
			this.me = me;
			this.out = out;
		}

		private void declare(Tree tree, ModifiersTree modifiers, String member) {
			String open = open(modifiers.getFlags());
			if (open.equals("public")) {
				return;
			}
			int at = skip((int) this.places.getStartPosition(this.unit, tree));
			for (AnnotationTree mark : modifiers.getAnnotations()) {
				if (this.places.getStartPosition(this.unit, mark) != at) {
					break;
				}
				at = skip((int) this.places.getEndPosition(this.unit, mark));
			}
			this.out.println("decl\t" + this.me + "\t" + member + "\t" + open + "\t" + at);
		}

		private int skip(int at) {
			while (true) {
				while (at < this.text.length() && Character.isWhitespace(this.text.charAt(at))) {
					at++;
				}
				if (this.text.startsWith("//", at)) {
					at = this.text.indexOf('\n', at);
				} else if (this.text.startsWith("/*", at)) {
					at = this.text.indexOf("*/", at) + 2;
				} else {
					return at;
				}
			}
		}

		@Override
		public Void visitClass(ClassTree tree, Deque<String> round) {
			String name = tree.getSimpleName().toString();
			if (name.isEmpty()) {
				return null;
			}
			String member = round.isEmpty() ? "" : round.peek().isEmpty() ? name : round.peek() + "." + name;
			declare(tree, tree.getModifiers(), member);
			round.push(member);
			boolean open = tree.getKind() == Tree.Kind.INTERFACE || tree.getKind() == Tree.Kind.ANNOTATION_TYPE;
			String before = member.isEmpty() ? "" : member + ".";
			for (Tree inside : tree.getMembers()) {
				if (inside instanceof ClassTree type) {
					type.accept(this, round);
				} else if (!open && inside instanceof MethodTree method && this.places.getStartPosition(this.unit, method) >= 0
					&& this.places.getEndPosition(this.unit, method) > 0) {
					declare(method, method.getModifiers(), before + method.getName() + "/" + method.getParameters().size());
				} else if (!open && inside instanceof VariableTree field && !field.toString().contains("/*public static final*/")) {
					declare(field, field.getModifiers(), before + field.getName());
				}
			}
			round.pop();
			return null;
		}
	}
}
