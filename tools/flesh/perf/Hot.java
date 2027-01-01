import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

/** Test-only: where a thread's processor time went in a flight recording, our own methods by what they took with all they called. Usage: java Hot.java file.jfr "Render thread" 40 */
public final class Hot {
	public static void main(final String[] args) throws Exception {
		final Map<String, Integer> with = new HashMap<>(), alone = new HashMap<>();
		int all = 0, ours = 0;
		final Map<String, Integer> kinds = new HashMap<>();
		final List<RecordedEvent> samples = new ArrayList<>();
		try (RecordingFile file = new RecordingFile(Path.of(args[0]))) {
			while (file.hasMoreEvents()) {
				final RecordedEvent event = file.readEvent();
				final String kind = event.getEventType().getName();
				if ((kind.equals("jdk.ExecutionSample") || kind.equals("jdk.CPUTimeSample")) && event.getStackTrace() != null) {
					samples.add(event);
					kinds.merge(kind, 1, Integer::sum);
				}
			}
		}
		final String use = kinds.containsKey("jdk.CPUTimeSample") ? "jdk.CPUTimeSample" : "jdk.ExecutionSample";
		for (RecordedEvent event : samples) {
			if (!event.getEventType().getName().equals(use)) {
				continue;
			}
			final RecordedThread thread = event.hasField("sampledThread") ? event.getThread("sampledThread") : event.hasField("eventThread") ? event.getThread("eventThread") : event.getThread();
			if (thread == null || !args[1].equals(thread.getJavaName())) {
				continue;
			}
			all++;
			final Set<String> seen = new HashSet<>();
			boolean first = true, mine = false;
			for (RecordedFrame frame : event.getStackTrace().getFrames()) {
				final String type = frame.getMethod().getType().getName(), name = type + "." + frame.getMethod().getName();
				if (first) {
					alone.merge(name, 1, Integer::sum);
					first = false;
				}
				if (type.startsWith("com.jaymos") && !type.contains(".test.perf.") && seen.add(name)) {
					with.merge(name, 1, Integer::sum);
					mine = true;
				}
			}
			ours += mine ? 1 : 0;
		}
		System.out.println(use + ", " + args[1] + ": " + all + " samples, ours somewhere in " + ours);
		final int total = Math.max(1, all), most = Integer.parseInt(args[2]);
		System.out.println("ours, with what they call:");
		with.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(most).forEach(e -> System.out.printf("%6.2f%% %s%n", 100.0 * e.getValue() / total, e.getKey()));
		System.out.println("anyone's, by themselves:");
		alone.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(20).forEach(e -> System.out.printf("%6.2f%% %s%n", 100.0 * e.getValue() / total, e.getKey()));
	}
}
